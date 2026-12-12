package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchField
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
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element

enum class RestCatalogKind {
  OPENSTAX,
  OPEN_TEXTBOOK_LIBRARY,
  ARXIV,
  ZENODO_BOOKS,
  INSPIRE_HEP,
  NASA_NTRS,
  ERIC_ED,
  OSTI_GOV,
  WORLDBANK_DOCS,
  EUROPEPMC,
  PUBMED_BOOKSHELF,
  PLOS,
  BIORXIV,
  MEDRXIV,
  CROSSREF_BOOKS,
  POETRYDB,
  ALQURAN_CLOUD,
  HADITH_API,
}

data class RestCatalogSourceConfig(
  val descriptor: ProviderDescriptor,
  val kind: RestCatalogKind,
  val endpointUrl: String,
)

/**
 * Unified, lightweight REST adapter handling 18 verified public academic, textbook,
 * public-health, and classical-literature APIs using OkHttp + org.json / XmlPull DOM.
 */
class RestCatalogProvider(
  private val client: OkHttpClient,
  private val config: RestCatalogSourceConfig,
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
    if (query.language != LanguageFilter.ALL &&
      descriptor.supportedLanguages.isNotEmpty() &&
      query.language.code !in descriptor.supportedLanguages
    ) {
      return ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Filtered by language"),
      )
    }

    return try {
      val cleanQ = query.query.trim().ifBlank { "mathematics" }
      val items =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            when (config.kind) {
              RestCatalogKind.OPENSTAX -> searchOpenStax(cleanQ)
              RestCatalogKind.OPEN_TEXTBOOK_LIBRARY -> searchOpenTextbookLibrary(cleanQ)
              RestCatalogKind.ARXIV -> searchArxiv(cleanQ, query)
              RestCatalogKind.ZENODO_BOOKS -> searchZenodo(cleanQ, query)
              RestCatalogKind.INSPIRE_HEP -> searchInspireHep(cleanQ, query)
              RestCatalogKind.NASA_NTRS -> searchNasaNtrs(cleanQ, query)
              RestCatalogKind.ERIC_ED -> searchEric(cleanQ, query)
              RestCatalogKind.OSTI_GOV -> searchOsti(cleanQ, query)
              RestCatalogKind.WORLDBANK_DOCS -> searchWorldBank(cleanQ, query)
              RestCatalogKind.EUROPEPMC -> searchEuropePmc(cleanQ, query)
              RestCatalogKind.PUBMED_BOOKSHELF -> searchPubMedBookshelf(cleanQ, query)
              RestCatalogKind.PLOS -> searchPlos(cleanQ, query)
              RestCatalogKind.BIORXIV, RestCatalogKind.MEDRXIV -> searchRxiv(cleanQ, config.kind)
              RestCatalogKind.CROSSREF_BOOKS -> searchCrossrefBooks(cleanQ, query)
              RestCatalogKind.POETRYDB -> searchPoetryDb(cleanQ)
              RestCatalogKind.ALQURAN_CLOUD -> searchAlQuran(cleanQ)
              RestCatalogKind.HADITH_API -> searchHadith(cleanQ)
            }
          }
        }
      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = items.take(20),
        hasMore = items.size >= 15,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${items.size} items (${elapsed}ms)",
            resultCount = items.size,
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

  private suspend fun httpGet(url: String): String =
    client.newCall(Request.Builder().url(url).get().build()).executeCancellable { res ->
      if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
      res.body?.string().orEmpty()
    }

  private suspend fun searchOpenStax(cleanQ: String): List<BookItem> {
    val all =
      staticCatalogCache[descriptor.id] ?: run {
        val body = httpGet(config.endpointUrl)
        val root = JSONObject(body)
        val booksArr = root.optJSONArray("books") ?: JSONArray()
        val list = mutableListOf<BookItem>()
        for (i in 0 until booksArr.length()) {
          val obj = booksArr.optJSONObject(i) ?: continue
          val title = obj.optString("title").trim()
          if (title.isBlank()) continue
          val id = obj.optString("id", i.toString())
          val slug = obj.optString("slug")
          val desc = obj.optString("description").replace(Regex("<[^>]+>"), " ").trim().takeIf { it.isNotBlank() }
          val pdfUrl = obj.optString("high_resolution_pdf_url").ifBlank { obj.optString("low_resolution_pdf_url") }.takeIf { it.startsWith("http") }
          val cover = CoverUrlHelper.normalizeCoverUrl(obj.optString("cover_url"))
          val lang = obj.optString("language", "en").take(2).lowercase()
          val subjects = mutableListOf<String>()
          val subjArr = obj.optJSONArray("subjects")
          if (subjArr != null) {
            for (s in 0 until subjArr.length()) {
              subjArr.optString(s).trim().takeIf { it.isNotBlank() }?.let { subjects += it }
            }
          }
          val downloads = if (pdfUrl != null) listOf(BookDownloadOption(BookFormat.PDF, pdfUrl, "application/pdf", "PDF")) else emptyList()
          list +=
            BookItem(
              id = "openstax_$id",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = title,
              authors = listOf("OpenStax (Rice University)"),
              publisher = "OpenStax",
              description = desc,
              subjects = subjects.ifEmpty { listOf("Textbooks") },
              language = lang,
              coverUrl = cover,
              downloadOptions = downloads,
              previewUrl = if (slug.isNotBlank()) "https://openstax.org/details/$slug" else null,
              isFree = true,
              license = "CC BY 4.0",
              accessLabel = if (downloads.isNotEmpty()) "OpenStax • Direct PDF" else "OpenStax • Textbook",
            )
        }
        list
      }.also { if (it.isNotEmpty()) staticCatalogCache[descriptor.id] = it }
    return localFilter(all, cleanQ)
  }

  private suspend fun searchOpenTextbookLibrary(cleanQ: String): List<BookItem> {
    val all =
      staticCatalogCache[descriptor.id] ?: run {
        val body = httpGet(config.endpointUrl)
        val root = JSONObject(body)
        val dataArr = root.optJSONArray("data") ?: JSONArray()
        val list = mutableListOf<BookItem>()
        for (i in 0 until dataArr.length().coerceAtMost(350)) {
          val obj = dataArr.optJSONObject(i) ?: continue
          val title = obj.optString("title").trim()
          if (title.isBlank()) continue
          val id = obj.optString("id", i.toString())
          val desc = obj.optString("description").replace(Regex("<[^>]+>"), " ").trim().takeIf { it.isNotBlank() }
          val isbn = obj.optString("ISBN13").ifBlank { obj.optString("ISBN10") }.filter { it.isDigit() }
          val authors = mutableListOf<String>()
          val contribArr = obj.optJSONArray("contributors")
          if (contribArr != null) {
            for (c in 0 until contribArr.length()) {
              val cObj = contribArr.optJSONObject(c) ?: continue
              val name = listOf(cObj.optString("first_name"), cObj.optString("last_name")).filter { it.isNotBlank() }.joinToString(" ")
              if (name.isNotBlank()) authors += name
            }
          }
          val subjects = mutableListOf<String>()
          val subjArr = obj.optJSONArray("subjects")
          if (subjArr != null) {
            for (s in 0 until subjArr.length()) {
              subjArr.optJSONObject(s)?.optString("name")?.trim()?.takeIf { it.isNotBlank() }?.let { subjects += it }
            }
          }
          val downloads = mutableListOf<BookDownloadOption>()
          val fmtArr = obj.optJSONArray("formats")
          if (fmtArr != null) {
            for (f in 0 until fmtArr.length()) {
              val fObj = fmtArr.optJSONObject(f) ?: continue
              val fmtType = fObj.optString("format").lowercase()
              val fUrl = fObj.optString("url").trim()
              if (!fUrl.startsWith("http")) continue
              when {
                fmtType.contains("pdf") -> downloads += BookDownloadOption(BookFormat.PDF, fUrl, "application/pdf", "PDF")
                fmtType.contains("epub") -> downloads += BookDownloadOption(BookFormat.EPUB, fUrl, "application/epub+zip", "EPUB")
              }
            }
          }
          val webUrl = obj.optString("url").takeIf { it.startsWith("http") }
          list +=
            BookItem(
              id = "otl_$id",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = title,
              authors = authors.ifEmpty { listOf("Open Textbook Library") },
              publisher = "Open Education Network",
              isbn13 = isbn.takeIf { it.length >= 13 },
              isbn10 = isbn.takeIf { it.length == 10 },
              description = desc,
              subjects = subjects.ifEmpty { listOf("Open Textbooks") },
              language = "en",
              downloadOptions = downloads.distinctBy { it.url },
              previewUrl = webUrl,
              isFree = true,
              accessLabel = if (downloads.isNotEmpty()) "OTL • Free Textbook" else "OTL • Online",
            )
        }
        list
      }.also { if (it.isNotEmpty()) staticCatalogCache[descriptor.id] = it }
    return localFilter(all, cleanQ)
  }

  private suspend fun searchArxiv(cleanQ: String, query: SearchQuery): List<BookItem> {
    val start = ((query.page - 1).coerceAtLeast(0)) * 15
    val prefix =
      when (query.field) {
        SearchField.TITLE -> "ti:"
        SearchField.AUTHOR -> "au:"
        SearchField.SUBJECT -> "cat:"
        else -> "all:"
      }
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("search_query", "$prefix$cleanQ")
        .addQueryParameter("start", start.toString())
        .addQueryParameter("max_results", "15")
        .build()
    val xml = httpGet(url.toString())
    val factory =
      DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
      }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
    val entries = doc.getElementsByTagNameNS("*", "entry")
    val out = mutableListOf<BookItem>()
    for (i in 0 until entries.length) {
      val el = entries.item(i) as? Element ?: continue
      val title = el.getElementsByTagNameNS("*", "title").item(0)?.textContent?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
      if (title.isBlank()) continue
      val id = el.getElementsByTagNameNS("*", "id").item(0)?.textContent?.trim().orEmpty()
      val summary = el.getElementsByTagNameNS("*", "summary").item(0)?.textContent?.replace(Regex("\\s+"), " ")?.trim()
      val published = el.getElementsByTagNameNS("*", "published").item(0)?.textContent?.take(10)
      val authors = mutableListOf<String>()
      val authorNodes = el.getElementsByTagNameNS("*", "name")
      for (a in 0 until authorNodes.length) {
        authorNodes.item(a).textContent.trim().takeIf { it.isNotBlank() }?.let { authors += it }
      }
      var pdfUrl: String? = null
      var absUrl: String? = id.takeIf { it.startsWith("http") }
      val linkNodes = el.getElementsByTagNameNS("*", "link")
      for (l in 0 until linkNodes.length) {
        val linkEl = linkNodes.item(l) as? Element ?: continue
        val href = linkEl.getAttribute("href")
        val linkTitle = linkEl.getAttribute("title")
        val type = linkEl.getAttribute("type")
        if (linkTitle == "pdf" || type == "application/pdf") {
          pdfUrl = href
        } else if (absUrl == null && linkEl.getAttribute("rel") == "alternate") {
          absUrl = href
        }
      }
      if (pdfUrl == null && id.contains("/abs/")) {
        pdfUrl = id.replace("/abs/", "/pdf/") + ".pdf"
      }
      val downloads = if (pdfUrl != null) listOf(BookDownloadOption(BookFormat.PDF, pdfUrl, "application/pdf", "PDF")) else emptyList()
      out +=
        BookItem(
          id = "arxiv_${(id.ifBlank { title }).hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("arXiv Author") },
          publisher = "arXiv",
          description = summary,
          subjects = listOf("Science", "Preprints"),
          language = "en",
          publishedDate = published,
          downloadOptions = downloads,
          previewUrl = absUrl,
          isFree = true,
          accessLabel = "arXiv • Direct PDF",
        )
    }
    return out
  }

  private suspend fun searchZenodo(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("q", cleanQ)
        .addQueryParameter("type", "publication")
        .addQueryParameter("access_right", "open")
        .addQueryParameter("size", "15")
        .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
        .build()
    val root = JSONObject(httpGet(url.toString()))
    val hits = root.optJSONObject("hits")?.optJSONArray("hits") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until hits.length()) {
      val hit = hits.optJSONObject(i) ?: continue
      val meta = hit.optJSONObject("metadata") ?: continue
      val title = meta.optString("title").trim()
      if (title.isBlank()) continue
      val id = hit.optString("id", i.toString())
      val desc = meta.optString("description").replace(Regex("<[^>]+>"), " ").trim().takeIf { it.isNotBlank() }
      val authors = mutableListOf<String>()
      val creators = meta.optJSONArray("creators")
      if (creators != null) {
        for (c in 0 until creators.length()) {
          creators.optJSONObject(c)?.optString("name")?.trim()?.takeIf { it.isNotBlank() }?.let { authors += it }
        }
      }
      val downloads = mutableListOf<BookDownloadOption>()
      val files = hit.optJSONArray("files")
      if (files != null) {
        for (f in 0 until files.length()) {
          val fileObj = files.optJSONObject(f) ?: continue
          val key = fileObj.optString("key").lowercase()
          val selfLink = fileObj.optJSONObject("links")?.optString("self").orEmpty()
          if (!selfLink.startsWith("http")) continue
          val size = fileObj.optLong("size", 0L).takeIf { it > 0L }
          when {
            key.endsWith(".pdf") -> downloads += BookDownloadOption(BookFormat.PDF, selfLink, "application/pdf", "PDF", size)
            key.endsWith(".epub") -> downloads += BookDownloadOption(BookFormat.EPUB, selfLink, "application/epub+zip", "EPUB", size)
          }
        }
      }
      val htmlUrl = hit.optJSONObject("links")?.optString("self_html")?.takeIf { it.startsWith("http") }
      val stats = hit.optJSONObject("stats")
      val views =
        if (stats != null && stats.has("views") && !stats.isNull("views")) {
          stats.optInt("views", 0).takeIf { it > 0 }
        } else {
          null
        }
      val dlCount =
        if (stats != null && stats.has("downloads") && !stats.isNull("downloads")) {
          stats.optInt("downloads", 0).takeIf { it > 0 }
        } else {
          null
        }
      val thumbs = hit.optJSONObject("links")?.optJSONObject("thumbs")
      val zenodoThumb =
        CoverUrlHelper.normalizeCoverUrl(
          thumbs?.optString("250")?.ifBlank { thumbs.optString("100") }
            ?: hit.optJSONObject("links")?.optString("thumb250"),
        )
      out +=
        BookItem(
          id = "zenodo_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("Zenodo Open Access") },
          publisher = "Zenodo (CERN)",
          description = desc,
          subjects = listOf("Open Science"),
          language = meta.optString("language", "en").take(2).lowercase().ifBlank { "en" },
          publishedDate = meta.optString("publication_date").take(10).takeIf { it.isNotBlank() },
          coverUrl = zenodoThumb,
          downloadOptions = downloads.take(2),
          previewUrl = htmlUrl,
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "Zenodo • Open File" else "Zenodo • Record",
          viewsCount = views,
          viewsSource = if (views != null) "Zenodo" else null,
          downloadCount = dlCount,
          downloadsSource = if (dlCount != null) "Zenodo" else null,
        )
    }
    return out
  }

  private suspend fun searchInspireHep(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("q", cleanQ)
        .addQueryParameter("size", "15")
        .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
        .build()
    val hits = JSONObject(httpGet(url.toString())).optJSONObject("hits")?.optJSONArray("hits") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until hits.length()) {
      val hit = hits.optJSONObject(i) ?: continue
      val meta = hit.optJSONObject("metadata") ?: continue
      val title = meta.optJSONArray("titles")?.optJSONObject(0)?.optString("title")?.trim().orEmpty()
      if (title.isBlank()) continue
      val id = hit.optString("id", i.toString())
      val authors = mutableListOf<String>()
      val authArr = meta.optJSONArray("authors")
      if (authArr != null) {
        for (a in 0 until authArr.length().coerceAtMost(4)) {
          authArr.optJSONObject(a)?.optString("full_name")?.trim()?.takeIf { it.isNotBlank() }?.let { authors += it }
        }
      }
      val arxivId = meta.optJSONArray("arxiv_eprints")?.optJSONObject(0)?.optString("value").orEmpty()
      val downloads =
        if (arxivId.isNotBlank()) listOf(BookDownloadOption(BookFormat.PDF, "https://arxiv.org/pdf/$arxivId.pdf", "application/pdf", "PDF"))
        else emptyList()
      out +=
        BookItem(
          id = "inspire_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("INSPIRE-HEP") },
          publisher = "CERN INSPIRE-HEP",
          subjects = listOf("Physics", "Mathematics"),
          language = "en",
          publishedDate = meta.optString("earliest_date").take(10).takeIf { it.isNotBlank() },
          downloadOptions = downloads,
          previewUrl = "https://inspirehep.net/literature/$id",
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "INSPIRE-HEP • Direct PDF" else "INSPIRE-HEP • Record",
        )
    }
    return out
  }

  private suspend fun searchNasaNtrs(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("q", cleanQ)
        .addQueryParameter("page[size]", "15")
        .addQueryParameter("page[from]", (((query.page - 1).coerceAtLeast(0)) * 15).toString())
        .build()
    val results = JSONObject(httpGet(url.toString())).optJSONArray("results") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until results.length()) {
      val obj = results.optJSONObject(i) ?: continue
      val title = obj.optString("title").trim()
      if (title.isBlank()) continue
      val id = obj.optString("id", i.toString())
      val abstract = obj.optString("abstract").trim().takeIf { it.isNotBlank() }
      val downloads = mutableListOf<BookDownloadOption>()
      val dlArr = obj.optJSONArray("downloads")
      if (dlArr != null) {
        for (d in 0 until dlArr.length()) {
          val dl = dlArr.optJSONObject(d) ?: continue
          val pdfRel = dl.optJSONObject("links")?.optString("pdf").orEmpty()
          if (pdfRel.isNotBlank()) {
            val fullUrl = if (pdfRel.startsWith("http")) pdfRel else "https://ntrs.nasa.gov$pdfRel"
            downloads += BookDownloadOption(BookFormat.PDF, fullUrl, "application/pdf", "PDF")
            break
          }
        }
      }
      out +=
        BookItem(
          id = "nasa_ntrs_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf("NASA Technical Reports"),
          publisher = "NASA NTRS",
          description = abstract,
          subjects = listOf("Aerospace", "Engineering"),
          language = "en",
          publishedDate = obj.optString("distributionDate").take(10).takeIf { it.isNotBlank() },
          downloadOptions = downloads,
          previewUrl = "https://ntrs.nasa.gov/citations/$id",
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "NASA NTRS • Public PDF" else "NASA NTRS • Record",
        )
    }
    return out
  }

  private suspend fun searchEric(cleanQ: String, query: SearchQuery): List<BookItem> {
    val start = ((query.page - 1).coerceAtLeast(0)) * 15
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("search", cleanQ)
        .addQueryParameter("rows", "15")
        .addQueryParameter("start", start.toString())
        .addQueryParameter("format", "json")
        .build()
    val docs = JSONObject(httpGet(url.toString())).optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until docs.length()) {
      val doc = docs.optJSONObject(i) ?: continue
      val title = doc.optString("title").trim()
      if (title.isBlank()) continue
      val id = doc.optString("id", i.toString())
      val authors = mutableListOf<String>()
      val authArr = doc.optJSONArray("author")
      if (authArr != null) {
        for (a in 0 until authArr.length()) authArr.optString(a).trim().takeIf { it.isNotBlank() }?.let { authors += it }
      }
      val hasFullText = doc.optString("e_fulltextauth") == "Y" || doc.optString("e_fulltextauth") == "1"
      val pdfUrl = if (hasFullText && id.startsWith("ED")) "https://files.eric.ed.gov/fulltext/$id.pdf" else null
      val downloads = if (pdfUrl != null) listOf(BookDownloadOption(BookFormat.PDF, pdfUrl, "application/pdf", "PDF")) else emptyList()
      out +=
        BookItem(
          id = "eric_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("ERIC Education Library") },
          publisher = "U.S. Dept. of Education ERIC",
          description = doc.optString("description").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Education"),
          language = "en",
          publishedDate = doc.optString("publicationdateyear").takeIf { it.isNotBlank() },
          downloadOptions = downloads,
          previewUrl = "https://eric.ed.gov/?id=$id",
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "ERIC • Full-Text PDF" else "ERIC • Abstract",
        )
    }
    return out
  }

  private suspend fun searchOsti(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("q", cleanQ)
        .addQueryParameter("rows", "15")
        .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
        .build()
    val arr = JSONArray(httpGet(url.toString()))
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val title = obj.optString("title").trim()
      if (title.isBlank()) continue
      val ostiId = obj.optString("osti_id", i.toString())
      val authors = mutableListOf<String>()
      val authArr = obj.optJSONArray("authors")
      if (authArr != null) {
        for (a in 0 until authArr.length().coerceAtMost(4)) authArr.optString(a).trim().takeIf { it.isNotBlank() }?.let { authors += it }
      }
      var fullTextUrl: String? = null
      var citationUrl: String? = null
      val links = obj.optJSONArray("links")
      if (links != null) {
        for (l in 0 until links.length()) {
          val linkObj = links.optJSONObject(l) ?: continue
          val rel = linkObj.optString("rel")
          val href = linkObj.optString("href")
          if (rel == "fulltext" && href.startsWith("http")) fullTextUrl = href
          if (rel == "citation" && href.startsWith("http")) citationUrl = href
        }
      }
      val downloads =
        if (fullTextUrl != null) listOf(BookDownloadOption(BookFormat.PDF, fullTextUrl, "application/pdf", "PDF"))
        else emptyList()
      out +=
        BookItem(
          id = "osti_$ostiId",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("OSTI.GOV") },
          publisher = "U.S. DOE OSTI.GOV",
          description = obj.optString("description").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Science", "Energy"),
          language = obj.optString("language", "en").take(2).lowercase().ifBlank { "en" },
          publishedDate = obj.optString("publication_date").take(10).takeIf { it.isNotBlank() },
          downloadOptions = downloads,
          previewUrl = citationUrl ?: "https://www.osti.gov/biblio/$ostiId",
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "OSTI.GOV • Full Text" else "OSTI.GOV • Record",
        )
    }
    return out
  }

  private suspend fun searchWorldBank(cleanQ: String, query: SearchQuery): List<BookItem> {
    val start = ((query.page - 1).coerceAtLeast(0)) * 15
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("format", "json")
        .addQueryParameter("qterm", cleanQ)
        .addQueryParameter("rows", "15")
        .addQueryParameter("os", start.toString())
        .build()
    val docsObj = JSONObject(httpGet(url.toString())).optJSONObject("documents") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    val keys = docsObj.keys()
    while (keys.hasNext()) {
      val k = keys.next()
      if (k == "facets") continue
      val doc = docsObj.optJSONObject(k) ?: continue
      val title = doc.optString("display_title").ifBlank { doc.optString("title") }.trim()
      if (title.isBlank()) continue
      val pdfUrl = doc.optString("pdfurl").trim().takeIf { it.startsWith("http") }
      val webUrl = doc.optString("url").trim().takeIf { it.startsWith("http") }
      val downloads = if (pdfUrl != null) listOf(BookDownloadOption(BookFormat.PDF, pdfUrl, "application/pdf", "PDF")) else emptyList()
      out +=
        BookItem(
          id = "wb_$k",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf("World Bank Group"),
          publisher = "World Bank",
          subjects = listOf("Economics", "Development"),
          language = "en",
          publishedDate = doc.optString("docdt").take(10).takeIf { it.isNotBlank() },
          downloadOptions = downloads,
          previewUrl = webUrl ?: pdfUrl,
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "World Bank • Open PDF" else "World Bank • Report",
        )
    }
    return out
  }

  private suspend fun searchEuropePmc(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("query", "$cleanQ AND OPEN_ACCESS:y")
        .addQueryParameter("resultType", "core")
        .addQueryParameter("pageSize", "15")
        .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
        .addQueryParameter("format", "json")
        .build()
    val results = JSONObject(httpGet(url.toString())).optJSONObject("resultList")?.optJSONArray("result") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until results.length()) {
      val item = results.optJSONObject(i) ?: continue
      val title = item.optString("title").replace(Regex("<[^>]+>"), "").trim()
      if (title.isBlank()) continue
      val pmcid = item.optString("pmcid").trim()
      val id = item.optString("id", i.toString())
      val authors = item.optString("authorString").split(",").map { it.trim() }.filter { it.isNotBlank() }.take(4)
      val pdfUrl = if (pmcid.isNotBlank()) "https://europepmc.org/backend/ptpmcrender.fcgi?accid=$pmcid&blobtype=pdf" else null
      val downloads = if (pdfUrl != null) listOf(BookDownloadOption(BookFormat.PDF, pdfUrl, "application/pdf", "PDF")) else emptyList()
      val citedBy = item.optInt("citedByCount", 0).takeIf { it > 0 }
      out +=
        BookItem(
          id = "epmc_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("Europe PMC") },
          publisher = item.optString("journalTitle").ifBlank { "Europe PMC" },
          description = item.optString("abstractText").replace(Regex("<[^>]+>"), " ").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Life Sciences", "Medicine"),
          language = "en",
          publishedDate = item.optString("pubYear").takeIf { it.isNotBlank() },
          downloadOptions = downloads,
          previewUrl = "https://europepmc.org/article/MED/$id",
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "Europe PMC • Open PDF" else "Europe PMC • Open Access",
          citationsOrReadsCount = citedBy,
          citationsSource = if (citedBy != null) "Europe PMC Citations" else null,
        )
    }
    return out
  }

  private suspend fun searchPubMedBookshelf(cleanQ: String, query: SearchQuery): List<BookItem> {
    val base = config.endpointUrl.trimEnd('/')
    val start = ((query.page - 1).coerceAtLeast(0)) * 12
    val esearchUrl =
      "$base/esearch.fcgi".toHttpUrl().newBuilder()
        .addQueryParameter("db", "books")
        .addQueryParameter("term", cleanQ)
        .addQueryParameter("retstart", start.toString())
        .addQueryParameter("retmax", "12")
        .addQueryParameter("retmode", "json")
        .build()
    val idArr = JSONObject(httpGet(esearchUrl.toString())).optJSONObject("esearchresult")?.optJSONArray("idlist") ?: return emptyList()
    val ids = (0 until idArr.length()).mapNotNull { idArr.optString(it).takeIf { s -> s.isNotBlank() } }
    if (ids.isEmpty()) return emptyList()

    val esummaryUrl =
      "$base/esummary.fcgi".toHttpUrl().newBuilder()
        .addQueryParameter("db", "books")
        .addQueryParameter("id", ids.joinToString(","))
        .addQueryParameter("retmode", "json")
        .build()
    val resultObj = JSONObject(httpGet(esummaryUrl.toString())).optJSONObject("result") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (id in ids) {
      val rec = resultObj.optJSONObject(id) ?: continue
      val title = rec.optString("title").trim()
      if (title.isBlank()) continue
      val rid = rec.optString("rid")
      val authors = mutableListOf<String>()
      val authArr = rec.optJSONArray("authors")
      if (authArr != null) {
        for (a in 0 until authArr.length()) {
          authArr.optJSONObject(a)?.optString("name")?.trim()?.takeIf { it.isNotBlank() }?.let { authors += it }
        }
      }
      out +=
        BookItem(
          id = "ncbi_book_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("NCBI Bookshelf") },
          publisher = rec.optString("publisher").ifBlank { "NCBI / NIH" },
          subjects = listOf("Biomedical Books"),
          language = "en",
          publishedDate = rec.optString("pubdate").take(10).takeIf { it.isNotBlank() },
          previewUrl = if (rid.isNotBlank()) "https://www.ncbi.nlm.nih.gov/books/$rid/" else "https://www.ncbi.nlm.nih.gov/books/",
          isFree = true,
          accessLabel = "NCBI Bookshelf • Free Online Book",
        )
    }
    return out
  }

  private suspend fun searchPlos(cleanQ: String, query: SearchQuery): List<BookItem> {
    val start = ((query.page - 1).coerceAtLeast(0)) * 15
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("q", "everything:$cleanQ")
        .addQueryParameter("wt", "json")
        .addQueryParameter("rows", "15")
        .addQueryParameter("start", start.toString())
        .build()
    val docs = JSONObject(httpGet(url.toString())).optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until docs.length()) {
      val doc = docs.optJSONObject(i) ?: continue
      val title = doc.optString("title_display").trim()
      if (title.isBlank()) continue
      val doi = doc.optString("id").trim()
      val authors = mutableListOf<String>()
      val authArr = doc.optJSONArray("author_display")
      if (authArr != null) {
        for (a in 0 until authArr.length().coerceAtMost(4)) authArr.optString(a).trim().takeIf { it.isNotBlank() }?.let { authors += it }
      }
      val pdfUrl = if (doi.isNotBlank()) "https://journals.plos.org/plosone/article/file?id=$doi&type=printable" else null
      val downloads = if (pdfUrl != null) listOf(BookDownloadOption(BookFormat.PDF, pdfUrl, "application/pdf", "PDF")) else emptyList()
      out +=
        BookItem(
          id = "plos_${doi.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("PLOS Authors") },
          publisher = "PLOS Open Science",
          subjects = listOf("Science", "Open Access"),
          language = "en",
          publishedDate = doc.optString("publication_date").take(10).takeIf { it.isNotBlank() },
          downloadOptions = downloads,
          previewUrl = if (doi.isNotBlank()) "https://doi.org/$doi" else null,
          isFree = true,
          accessLabel = "PLOS • Open PDF",
        )
    }
    return out
  }

  private suspend fun searchRxiv(cleanQ: String, kind: RestCatalogKind): List<BookItem> {
    val all =
      staticCatalogCache[descriptor.id] ?: run {
        val body = httpGet(config.endpointUrl)
        val collection = JSONObject(body).optJSONArray("collection") ?: JSONArray()
        val list = mutableListOf<BookItem>()
        for (i in 0 until collection.length().coerceAtMost(120)) {
          val obj = collection.optJSONObject(i) ?: continue
          val title = obj.optString("title").trim()
          if (title.isBlank()) continue
          val doi = obj.optString("doi").trim()
          val server = if (kind == RestCatalogKind.MEDRXIV) "medrxiv" else "biorxiv"
          val version = obj.optString("version", "1").ifBlank { "1" }
          val articleUrl =
            if (doi.isNotBlank()) "https://www.$server.org/content/${doi}v$version"
            else null
          list +=
            BookItem(
              id = "${descriptor.id}_${doi.hashCode().toUInt()}",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = title,
              authors = obj.optString("authors").split(";").map { it.trim() }.filter { it.isNotBlank() }.take(4).ifEmpty { listOf(descriptor.name) },
              publisher = descriptor.name,
              description = obj.optString("abstract").trim().takeIf { it.isNotBlank() },
              subjects = listOf(obj.optString("category").ifBlank { "Life Sciences" }),
              language = "en",
              publishedDate = obj.optString("date").take(10).takeIf { it.isNotBlank() },
              downloadOptions = emptyList(),
              previewUrl = articleUrl ?: if (doi.isNotBlank()) "https://doi.org/$doi" else null,
              isFree = true,
              accessLabel = "${descriptor.name} • Browser Preview",
            )
        }
        list
      }.also { if (it.isNotEmpty()) staticCatalogCache[descriptor.id] = it }
    return localFilter(all, cleanQ)
  }

  private suspend fun searchCrossrefBooks(cleanQ: String, query: SearchQuery): List<BookItem> {
    val offset = ((query.page - 1).coerceAtLeast(0)) * 15
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("query", cleanQ)
        .addQueryParameter("filter", "type:book,type:monograph")
        .addQueryParameter("rows", "15")
        .addQueryParameter("offset", offset.toString())
        .build()
    val items = JSONObject(httpGet(url.toString())).optJSONObject("message")?.optJSONArray("items") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until items.length()) {
      val obj = items.optJSONObject(i) ?: continue
      val title = obj.optJSONArray("title")?.optString(0)?.trim().orEmpty()
      if (title.isBlank()) continue
      val doi = obj.optString("DOI").trim()
      val authors = mutableListOf<String>()
      val authArr = obj.optJSONArray("author")
      if (authArr != null) {
        for (a in 0 until authArr.length().coerceAtMost(4)) {
          val aObj = authArr.optJSONObject(a) ?: continue
          val name = listOf(aObj.optString("given"), aObj.optString("family")).filter { it.isNotBlank() }.joinToString(" ")
          if (name.isNotBlank()) authors += name
        }
      }
      val isbnArr = obj.optJSONArray("ISBN")
      val isbn = isbnArr?.optString(0)?.filter { it.isDigit() }
      val referencedBy = obj.optInt("is-referenced-by-count", 0).takeIf { it > 0 }
      out +=
        BookItem(
          id = "crossref_${doi.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf(obj.optString("publisher").ifBlank { "Crossref" }) },
          publisher = obj.optString("publisher").takeIf { it.isNotBlank() },
          isbn13 = isbn?.takeIf { it.length >= 13 },
          isbn10 = isbn?.takeIf { it.length == 10 },
          subjects = listOf("Academic Books"),
          language = obj.optString("language", "en").take(2).lowercase().ifBlank { "en" },
          previewUrl = obj.optString("URL").takeIf { it.startsWith("http") } ?: if (doi.isNotBlank()) "https://doi.org/$doi" else null,
          isFree = true,
          accessLabel = "Crossref Books • DOI Record",
          citationsOrReadsCount = referencedBy,
          citationsSource = if (referencedBy != null) "Crossref Citations" else null,
        )
    }
    return out
  }

  private suspend fun searchPoetryDb(cleanQ: String): List<BookItem> {
    val all =
      staticCatalogCache[descriptor.id] ?: run {
        val arr = JSONArray(httpGet(config.endpointUrl))
        val list = mutableListOf<BookItem>()
        for (i in 0 until arr.length().coerceAtMost(100)) {
          val author = arr.optString(i).trim()
          if (author.isBlank()) continue
          list +=
            BookItem(
              id = "poetrydb_${author.hashCode().toUInt()}",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = "Collected Works of $author",
              authors = listOf(author),
              publisher = "PoetryDB",
              subjects = listOf("Poetry", "Classical Literature"),
              language = "en",
              previewUrl = "https://poetrydb.org/author/${java.net.URLEncoder.encode(author, "UTF-8").replace("+", "%20")}",
              isFree = true,
              accessLabel = "PoetryDB • Classical Verse",
            )
        }
        list
      }.also { if (it.isNotEmpty()) staticCatalogCache[descriptor.id] = it }
    return localFilter(all, cleanQ)
  }

  private suspend fun searchAlQuran(cleanQ: String): List<BookItem> {
    val all =
      staticCatalogCache[descriptor.id] ?: run {
        val data = JSONObject(httpGet(config.endpointUrl)).optJSONArray("data") ?: JSONArray()
        val list = mutableListOf<BookItem>()
        for (i in 0 until data.length()) {
          val obj = data.optJSONObject(i) ?: continue
          val num = obj.optInt("number", i + 1)
          val arName = obj.optString("name").trim()
          val enName = obj.optString("englishName").trim()
          val trans = obj.optString("englishNameTranslation").trim()
          val rev = obj.optString("revelationType").trim()
          val ayahs = obj.optInt("numberOfAyahs", 0)
          list +=
            BookItem(
              id = "alquran_surah_$num",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = "$arName — $enName",
              subtitle = trans,
              authors = listOf("القرآن الكريم"),
              publisher = "AlQuran Cloud",
              description = "$rev • $ayahs verses ($trans)",
              subjects = listOf("Religion", "Arabic Classics", "Quran"),
              language = "ar",
              pageCount = ayahs,
              previewUrl = "https://api.alquran.cloud/v1/surah/$num/ar.alafasy",
              isFree = true,
              accessLabel = "AlQuran Cloud • Open API",
            )
        }
        list
      }.also { if (it.isNotEmpty()) staticCatalogCache[descriptor.id] = it }
    return localFilter(all, cleanQ)
  }

  private suspend fun searchHadith(cleanQ: String): List<BookItem> {
    val all =
      staticCatalogCache[descriptor.id] ?: run {
        val root = JSONObject(httpGet(config.endpointUrl))
        val list = mutableListOf<BookItem>()
        val keys = root.keys()
        while (keys.hasNext()) {
          val bookKey = keys.next()
          val obj = root.optJSONObject(bookKey) ?: continue
          val name = obj.optString("name").trim().ifBlank { bookKey }
          val col = obj.optJSONArray("collection") ?: continue
          for (j in 0 until col.length()) {
            val ed = col.optJSONObject(j) ?: continue
            val edName = ed.optString("name").trim()
            val lang = ed.optString("language").trim().lowercase().take(2).ifBlank { "ar" }
            val link = ed.optString("link").trim().takeIf { it.startsWith("http") }
            val comments = ed.optString("comments").trim().takeIf { it.isNotBlank() }
            list +=
              BookItem(
                id = "hadith_${edName.ifBlank { "$bookKey:$j" }.hashCode().toUInt()}",
                providerId = descriptor.id,
                providerName = descriptor.name,
                tier = ProviderTier.FREE,
                title = "$name (${ed.optString("language")})",
                authors = listOf(ed.optString("author").ifBlank { "Classical Hadith Collection" }),
                publisher = "Open Hadith JSON",
                description = comments,
                subjects = listOf("Religion", "Islamic Heritage"),
                language = if (lang == "en" || lang == "ar" || lang == "fr") lang else "ar",
                previewUrl = link,
                isFree = true,
                accessLabel = "Open Hadith • JSON Edition",
              )
          }
        }
        list
      }.also { if (it.isNotEmpty()) staticCatalogCache[descriptor.id] = it }
    return localFilter(all, cleanQ)
  }

  private fun localFilter(items: List<BookItem>, cleanQ: String): List<BookItem> =
    com.example.core.search.SearchRanker.filterCatalogItems(
      items = items,
      query = SearchQuery(query = cleanQ),
      maxItems = 25,
    )

  companion object {
    private val staticCatalogCache = ConcurrentHashMap<String, List<BookItem>>()

    fun clearSessionCache() {
      staticCatalogCache.clear()
    }
  }
}
