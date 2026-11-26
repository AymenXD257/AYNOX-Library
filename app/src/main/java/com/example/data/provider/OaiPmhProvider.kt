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
import com.example.core.network.NetworkErrorMapper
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
    val items =
      executeWithRetry(descriptor.name, maxAttempts = 2) {
        withContext(Dispatchers.IO) {
          val url =
            config.endpointUrl.toHttpUrl().newBuilder()
              .addQueryParameter("verb", "ListRecords")
              .addQueryParameter("metadataPrefix", config.metadataPrefix)
              .build()
          client.newCall(Request.Builder().url(url).get().build()).execute().use { res ->
            if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
            parseOaiDcXml(res.body?.string().orEmpty())
          }
        }
      }
    if (items.isNotEmpty()) {
      sessionCache[descriptor.id] = items
    }
    return items
  }

  internal fun parseOaiDcXml(xml: String): List<BookItem> {
    val trimmed = xml.trim()
    if (trimmed.isBlank() || !trimmed.startsWith("<")) return emptyList()
    val factory =
      DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
      }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(trimmed.toByteArray(Charsets.UTF_8)))
    val recordNodes = doc.getElementsByTagNameNS("*", "record")
    val fallbackNodes = if (recordNodes.length > 0) recordNodes else doc.getElementsByTagName("record")

    val books = mutableListOf<BookItem>()
    for (i in 0 until fallbackNodes.length) {
      val rec = fallbackNodes.item(i) as? Element ?: continue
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
      var previewUrl: String? = null
      identifiers.distinct().forEach { link ->
        when {
          link.endsWith(".pdf", true) || link.contains("/download/", true) || link.contains("bitstream", true) ->
            downloadOptions += BookDownloadOption(BookFormat.PDF, link, "application/pdf", "PDF")
          link.endsWith(".epub", true) ->
            downloadOptions += BookDownloadOption(BookFormat.EPUB, link, "application/epub+zip", "EPUB")
          else -> if (previewUrl == null) previewUrl = link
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
          downloadOptions = downloadOptions.distinctBy { it.url },
          previewUrl = previewUrl,
          isFree = true,
          accessLabel = if (downloadOptions.isNotEmpty()) "${descriptor.name} • Open Access" else "${descriptor.name} • OAI-PMH",
        )
    }
    return books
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
    private val sessionCache = ConcurrentHashMap<String, List<BookItem>>()

    fun clearSessionCache() {
      sessionCache.clear()
    }
  }
}
