package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.FormatFilter
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeCancellable
import com.example.core.network.executeWithRetry
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import org.w3c.dom.Node

data class OaiPmhSourceConfig(
  val descriptor: ProviderDescriptor,
  val endpointUrl: String,
  val metadataPrefix: String = "oai_dc",
  val defaultSubject: String = "Open Access",
  val defaultLanguage: String = "en",
)

/**
 * Lightweight OAI-PMH 2.0 `oai_dc` (Dublin Core XML) adapter supporting academic book
 * repositories (OAPEN, DOAB, Persée, Érudit, OpenEdition Books, PhilArchive, UN Digital Library).
 * Fetches and caches the initial ListRecords harvest per session so live queries filter instantaneously.
 */
class OaiPmhProvider(
  private val client: OkHttpClient,
  private val config: OaiPmhSourceConfig,
) : BookProvider {

  override val descriptor: ProviderDescriptor = config.descriptor

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    if (query.tierScope == ProviderTier.PREMIUM) {
      return ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Free open repository"),
      )
    }

    return try {
      val harvested = loadOrHarvestRecords()
      val filtered = filterRecords(harvested, query)
      val pageSize = 20
      val offset = ((query.page - 1).coerceAtLeast(0)) * pageSize
      val paged =
        if (offset >= filtered.size) emptyList()
        else filtered.subList(offset, (offset + pageSize).coerceAtMost(filtered.size))
      val elapsed = System.currentTimeMillis() - startMs

      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = paged,
        hasMore = offset + paged.size < filtered.size,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${filtered.size} OAI-PMH items (${elapsed}ms)",
            resultCount = filtered.size,
            latencyMs = elapsed,
          ),
      )
    } catch (t: Throwable) {
      val failure = NetworkErrorMapper.map(t, descriptor.name)
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state =
              when {
                failure.isRateLimit -> ProviderStatusState.RATE_LIMITED
                failure.isOfflineOrDns -> ProviderStatusState.OFFLINE
                else -> ProviderStatusState.ERROR
              },
            message = failure.userMessage,
            latencyMs = System.currentTimeMillis() - startMs,
          ),
      )
    }
  }

  private suspend fun loadOrHarvestRecords(): List<BookItem> {
    sessionCache[descriptor.id]?.let { return it }
    val collected = mutableListOf<BookItem>()
    var token: String? = null
    var pagesFetched = 0
    val maxPages = 3 // initial page + up to 2 bounded resumptionToken follow-up pages
    while (pagesFetched < maxPages) {
      val page =
        executeWithRetry(descriptor.name, maxAttempts = 2) {
          withContext(Dispatchers.IO) {
            val builder =
              config.endpointUrl.toHttpUrl().newBuilder()
                .addQueryParameter("verb", "ListRecords")
            if (token != null) {
              builder.addQueryParameter("resumptionToken", token)
            } else {
              builder.addQueryParameter("metadataPrefix", config.metadataPrefix)
            }
            val url = builder.build()
            client.newCall(Request.Builder().url(url).get().build()).executeCancellable { res ->
              if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
              parseOaiDcPage(res.body?.string().orEmpty())
            }
          }
        }
      collected += page.items
      pagesFetched++
      val nextToken = page.resumptionToken
      if (collected.size >= MIN_USABLE_RECORDS || nextToken.isNullOrBlank()) {
        break
      }
      token = nextToken
    }
    val deduped = collected.distinctBy { it.id }
    if (deduped.isNotEmpty()) {
      sessionCache[descriptor.id] = deduped
    }
    return deduped
  }

  internal data class OaiParsedPage(
    val items: List<BookItem>,
    val resumptionToken: String?,
  )

  internal fun parseOaiDcXml(xml: String): List<BookItem> = parseOaiDcPage(xml).items

  internal fun parseOaiDcPage(xml: String): OaiParsedPage {
    val trimmed = xml.trimStart('\uFEFF').trim()
    if (trimmed.isBlank() || !trimmed.startsWith("<")) return OaiParsedPage(emptyList(), null)
    val factory =
      DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
      }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(trimmed.toByteArray(Charsets.UTF_8)))
    val recordNodes = doc.getElementsByTagNameNS("*", "record")
    val fallbackNodes = if (recordNodes.length > 0) recordNodes else doc.getElementsByTagName("record")

    val tokenNodes = doc.getElementsByTagNameNS("*", "resumptionToken")
    val fallbackTokenNodes = if (tokenNodes.length > 0) tokenNodes else doc.getElementsByTagName("resumptionToken")
    val resumptionToken =
      if (fallbackTokenNodes.length > 0) fallbackTokenNodes.item(0)?.textContent?.trim()?.takeIf { it.isNotBlank() }
      else null

    val books = mutableListOf<BookItem>()
    for (i in 0 until fallbackNodes.length) {
      val rec = fallbackNodes.item(i) as? Element ?: continue
      val headerNodes = rec.getElementsByTagNameNS("*", "header")
      val headerEl = (if (headerNodes.length > 0) headerNodes.item(0) else rec.getElementsByTagName("header").item(0)) as? Element
      if (headerEl?.getAttribute("status")?.trim()?.equals("deleted", ignoreCase = true) == true) {
        continue
      }
      var title = ""
      var description: String? = null
      var publisher: String? = null
      var language = config.defaultLanguage
      var publishedDate: String? = null
      var oaiId = ""
      val authors = mutableListOf<String>()
      val subjects = mutableListOf<String>()
      val identifiers = mutableListOf<String>()

      val idEls = rec.getElementsByTagNameNS("*", "identifier")
      for (k in 0 until idEls.length) {
        val txt = idEls.item(k).textContent.trim()
        if (txt.isNotBlank()) {
          if (oaiId.isBlank() && !txt.startsWith("http")) oaiId = txt
          if (txt.startsWith("http://") || txt.startsWith("https://")) identifiers += txt
        }
      }
      val relEls = rec.getElementsByTagNameNS("*", "relation")
      for (k in 0 until relEls.length) {
        val txt = relEls.item(k).textContent.trim()
        if (txt.startsWith("http://") || txt.startsWith("https://")) identifiers += txt
      }
      var hasPdfFormat = false
      val fmtEls = rec.getElementsByTagNameNS("*", "format")
      for (k in 0 until fmtEls.length) {
        val txt = fmtEls.item(k).textContent.trim()
        if (txt.equals("application/pdf", ignoreCase = true) || txt.equals("pdf", ignoreCase = true)) {
          hasPdfFormat = true
        }
        if (txt.startsWith("http://") || txt.startsWith("https://")) identifiers += txt
      }

      val dcTitles = rec.getElementsByTagNameNS("*", "title")
      if (dcTitles.length > 0) title = dcTitles.item(0).textContent.trim()
      if (title.isBlank()) continue

      val dcCreators = rec.getElementsByTagNameNS("*", "creator")
      for (k in 0 until dcCreators.length) {
        val txt = dcCreators.item(k).textContent.trim()
        if (txt.isNotBlank()) authors += txt
      }

      val dcSubjects = rec.getElementsByTagNameNS("*", "subject")
      for (k in 0 until dcSubjects.length) {
        val txt = dcSubjects.item(k).textContent.trim()
        if (txt.isNotBlank()) subjects += txt
      }

      val dcDescriptions = rec.getElementsByTagNameNS("*", "description")
      if (dcDescriptions.length > 0) {
        description = dcDescriptions.item(0).textContent.trim().takeIf { it.isNotBlank() }
      }

      val dcPublishers = rec.getElementsByTagNameNS("*", "publisher")
      if (dcPublishers.length > 0) {
        publisher = dcPublishers.item(0).textContent.trim().takeIf { it.isNotBlank() }
      }

      val dcLanguages = rec.getElementsByTagNameNS("*", "language")
      if (dcLanguages.length > 0) {
        val rawLang = dcLanguages.item(0).textContent.trim().lowercase()
        language =
          when {
            rawLang.startsWith("ara") || rawLang.startsWith("ar") -> "ar"
            rawLang.startsWith("fre") || rawLang.startsWith("fra") || rawLang.startsWith("fr") -> "fr"
            rawLang.startsWith("ger") || rawLang.startsWith("deu") || rawLang.startsWith("de") -> "de"
            rawLang.startsWith("spa") || rawLang.startsWith("es") -> "es"
            rawLang.isNotBlank() -> rawLang.take(2)
            else -> config.defaultLanguage
          }
      }

      val dcDates = rec.getElementsByTagNameNS("*", "date")
      if (dcDates.length > 0) {
        publishedDate = dcDates.item(0).textContent.trim().take(10).takeIf { it.isNotBlank() }
      }

      val downloadOptions = mutableListOf<BookDownloadOption>()
      val coverCandidates = mutableListOf<String>()
      var previewUrl: String? = null
      identifiers.distinct().forEach { link ->
        val lower = link.lowercase()
        val isNumdamItemPdf = hasPdfFormat && NUMDAM_ITEM_REGEX.matches(link)
        val isLandingPage =
          lower.endsWith(".htm") ||
            lower.endsWith(".html") ||
            lower.endsWith(".xhtml") ||
            lower.contains("/handle/") ||
            lower.contains("doi.org/") ||
            lower.contains("/view/")
        val isDirectPdf =
          lower.endsWith(".pdf") ||
            lower.contains(".pdf?") ||
            lower.contains("/cgi/viewcontent.cgi") ||
            (!isLandingPage && (lower.contains("/bitstream/") || lower.contains("/download/") || lower.contains("/pdf/")))
        when {
          isNumdamItemPdf -> {
            downloadOptions += BookDownloadOption(BookFormat.PDF, "${link.trimEnd('/')}.pdf", "application/pdf", "PDF")
            if (previewUrl == null) previewUrl = link
          }
          isDirectPdf ->
            downloadOptions += BookDownloadOption(BookFormat.PDF, link, "application/pdf", "PDF")
          lower.endsWith(".epub") || lower.contains(".epub?") ->
            downloadOptions += BookDownloadOption(BookFormat.EPUB, link, "application/epub+zip", "EPUB")
          lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.webpCheck() ||
            lower.contains(".jpg?") || lower.contains(".png?") || lower.contains("/thumbnail") || lower.contains("/coverimage") || lower.contains("/cover/") ->
            coverCandidates += link
          !lower.contains("openarchives.org") && !lower.contains("purl.org/dc") && !lower.contains("w3.org/") ->
            if (previewUrl == null) previewUrl = link
        }
      }

      books +=
        BookItem(
          id = "${descriptor.id}_${(oaiId.ifBlank { title }).hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.distinct().ifEmpty { listOf(publisher ?: descriptor.name) },
          publisher = publisher ?: descriptor.name,
          description = description,
          subjects = (subjects + config.defaultSubject).distinct().take(5),
          language = language,
          publishedDate = publishedDate,
          coverUrl = CoverUrlHelper.selectBestCoverUrl(coverCandidates),
          downloadOptions = downloadOptions.distinctBy { it.url },
          previewUrl = previewUrl,
          isFree = true,
          accessLabel = if (downloadOptions.isNotEmpty()) "${descriptor.name} • Open Access" else "${descriptor.name} • Metadata Record",
        )
    }
    return OaiParsedPage(books, resumptionToken)
  }

  private fun filterRecords(records: List<BookItem>, query: SearchQuery): List<BookItem> {
    val formatFiltered =
      when (query.formatFilter) {
        FormatFilter.ALL -> records
        else -> records.filter { item -> item.downloadOptions.any { it.format == query.formatFilter.format } }
      }
    return com.example.core.search.SearchRanker.filterCatalogItems(
      items = formatFiltered,
      query = query,
      maxItems = 25,
    )
  }

  companion object {
    private const val MIN_USABLE_RECORDS = 5
    private val NUMDAM_ITEM_REGEX = Regex("""^https?://(?:www\.)?numdam\.org/item/[^/?#]+/?$""", RegexOption.IGNORE_CASE)
    private val sessionCache = ConcurrentHashMap<String, List<BookItem>>()

    private fun String.webpCheck(): Boolean = endsWith(".webp")

    fun clearSessionCache() {
      sessionCache.clear()
    }
  }
}
