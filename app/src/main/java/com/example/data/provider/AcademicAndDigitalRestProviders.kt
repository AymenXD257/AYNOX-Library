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
import com.example.core.model.SearchQuery
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeCancellable
import com.example.core.network.executeWithRetry
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element

enum class AcademicRestKind {
  LOC_BOOKS,
  CHRONICLING_AMERICA,
  THESES_FR,
  DBLP,
  SEMANTIC_SCHOLAR,
  OPENAIRE_GRAPH,
  DATACITE_COMMONS,
  OSF_PREPRINTS,
  FIGSHARE_OPEN,
  LIBRIVOX,
  SEFARIA,
  BCCAMPUS_OPEN,
  ISLAMHOUSE,
  TANZIL_QURAN,
  HATHITRUST_BIB,
  QURANENC,
  HADEETHENC,
  TURATH_CLASSICAL,
  QURAN_COM_V4,
}

data class AcademicRestConfig(
  val descriptor: ProviderDescriptor,
  val kind: AcademicRestKind,
  val endpointUrl: String,
)

/**
 * Lightweight OkHttp + org.json / XML DOM adapter for 15 newly verified academic, historical,
 * French thesis, computer science, textbook, and Arabic/Islamic heritage catalogs.
 */
class AcademicRestProvider(
  private val client: OkHttpClient,
  private val config: AcademicRestConfig,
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
      val cleanQ = query.query.trim().ifBlank { descriptor.primaryCategory.defaultQuery }
      val items =
        executeWithRetry(descriptor.name, maxAttempts = 2) {
          withContext(Dispatchers.IO) {
            when (config.kind) {
              AcademicRestKind.LOC_BOOKS -> searchLocBooks(cleanQ, query)
              AcademicRestKind.CHRONICLING_AMERICA -> searchChroniclingAmerica(cleanQ, query)
              AcademicRestKind.THESES_FR -> searchThesesFr(cleanQ, query)
              AcademicRestKind.DBLP -> searchDblp(cleanQ)
              AcademicRestKind.SEMANTIC_SCHOLAR -> searchSemanticScholar(cleanQ, query)
              AcademicRestKind.OPENAIRE_GRAPH -> searchOpenAire(cleanQ, query)
              AcademicRestKind.DATACITE_COMMONS -> searchDataCite(cleanQ, query)
              AcademicRestKind.OSF_PREPRINTS -> searchOsfPreprints(cleanQ, query)
              AcademicRestKind.FIGSHARE_OPEN -> searchFigshare(cleanQ, query)
              AcademicRestKind.LIBRIVOX -> searchLibriVox(cleanQ)
              AcademicRestKind.SEFARIA -> searchSefaria(cleanQ)
              AcademicRestKind.BCCAMPUS_OPEN -> searchBcCampus(cleanQ, query)
              AcademicRestKind.ISLAMHOUSE -> searchIslamHouse(cleanQ, query)
              AcademicRestKind.TANZIL_QURAN -> searchTanzil(cleanQ)
              AcademicRestKind.HATHITRUST_BIB -> searchHathiTrust(cleanQ)
              AcademicRestKind.QURANENC -> searchQuranEnc(cleanQ, query)
              AcademicRestKind.HADEETHENC -> searchHadeethEnc(cleanQ, query)
              AcademicRestKind.TURATH_CLASSICAL -> searchTurathClassical(cleanQ)
              AcademicRestKind.QURAN_COM_V4 -> searchQuranComV4(cleanQ)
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

  override suspend fun resolveDownloadOption(
    book: BookItem,
    option: BookDownloadOption,
  ): BookDownloadOption {
    if (config.kind != AcademicRestKind.THESES_FR && config.kind != AcademicRestKind.OSF_PREPRINTS) {
      return option
    }
    return withContext(Dispatchers.IO) {
      val req =
        Request.Builder()
          .url(option.url)
          .header("Range", "bytes=0-1023")
          .header("Accept", "application/pdf, application/epub+zip, */*;q=0.5")
          .get()
          .build()
      client.newCall(req).executeCancellable { res ->
        if (!res.isSuccessful) {
          throw IllegalStateException("${descriptor.name} returned HTTP ${res.code}. Open the official source page instead.")
        }
        val contentType = res.header("Content-Type")?.lowercase().orEmpty()
        val disposition = res.header("Content-Disposition")?.lowercase().orEmpty()
        val rawBytes =
          res.body?.byteStream()?.use { inp ->
            val buf = ByteArray(1024)
            var total = 0
            while (total < buf.size) {
              val n = inp.read(buf, total, buf.size - total)
              if (n <= 0) break
              total += n
            }
            buf.copyOf(total)
          } ?: ByteArray(0)
        validateResolvedMagicBytes(descriptor.name, option, contentType, disposition, rawBytes)
        val finalUrl = res.request.url.toString()
        if (finalUrl.startsWith("http")) option.copy(url = finalUrl) else option
      }
    }
  }

  private suspend fun httpGet(url: String): String {
    val req =
      Request.Builder()
        .url(url)
        .header("Accept", "application/json, application/xml, text/xml, */*")
        .header("User-Agent", "AYNOX-Library/1.0 (Android)")
        .get()
        .build()
    return client.newCall(req).executeCancellable { res ->
      if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
      res.body?.string().orEmpty()
    }
  }

  private suspend fun searchLocBooks(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("q", cleanQ)
        .addQueryParameter("fo", "json")
        .addQueryParameter("c", "15")
        .addQueryParameter("sp", query.page.coerceAtLeast(1).toString())
        .build()
    val results = JSONObject(httpGet(url.toString())).optJSONArray("results") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until results.length()) {
      val obj = results.optJSONObject(i) ?: continue
      val title = obj.optString("title").trim()
      if (title.isBlank()) continue
      val itemId = obj.optString("id").ifBlank { i.toString() }
      val authors = optStringList(obj.optJSONArray("contributor"))
      val subjects = optStringList(obj.optJSONArray("subject"))
      val desc = optStringList(obj.optJSONArray("description")).firstOrNull()
      val imageUrls = optStringList(obj.optJSONArray("image_url"))
      val pdfUrl =
        optStringList(obj.optJSONArray("resources"))
          .firstOrNull { it.endsWith(".pdf", ignoreCase = true) }
      val preview = obj.optString("url").takeIf { it.startsWith("http") } ?: itemId.takeIf { it.startsWith("http") }
      val downloads =
        if (pdfUrl != null) listOf(BookDownloadOption(BookFormat.PDF, pdfUrl, "application/pdf", "PDF"))
        else emptyList()
      out +=
        BookItem(
          id = "loc_${itemId.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("Library of Congress") },
          publisher = "Library of Congress",
          description = desc,
          subjects = subjects.ifEmpty { listOf("History", "Public Domain") }.take(5),
          language = optStringList(obj.optJSONArray("language")).firstOrNull()?.take(2)?.lowercase() ?: "en",
          publishedDate = obj.optString("date").take(10).takeIf { it.isNotBlank() },
          coverUrl = CoverUrlHelper.selectBestCoverUrl(imageUrls),
          downloadOptions = downloads,
          previewUrl = preview,
          isFree = true,
          accessLabel = "Library of Congress • Public Domain",
        )
    }
    return out
  }

  private suspend fun searchChroniclingAmerica(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("terms", cleanQ)
        .addQueryParameter("format", "json")
        .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
        .build()
    val items = JSONObject(httpGet(url.toString())).optJSONArray("items") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until items.length().coerceAtMost(15)) {
      val obj = items.optJSONObject(i) ?: continue
      val title = obj.optString("title").trim()
      if (title.isBlank()) continue
      val lccn = obj.optString("lccn").ifBlank { i.toString() }
      val pub = obj.optString("publisher").takeIf { it.isNotBlank() }
      val startY = obj.optString("start_year").takeIf { it.isNotBlank() }
      val endY = obj.optString("end_year").takeIf { it.isNotBlank() }
      val span = listOfNotNull(startY, endY).joinToString("–").takeIf { it.isNotBlank() }
      val itemUrl = obj.optString("url").takeIf { it.startsWith("http") }
      out +=
        BookItem(
          id = "loc_chron_$lccn",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOfNotNull(pub ?: "Chronicling America"),
          publisher = pub ?: "Library of Congress / NEH",
          description = optStringList(obj.optJSONArray("note")).firstOrNull() ?: "Historical periodical ($span)",
          subjects = optStringList(obj.optJSONArray("subject")).ifEmpty { listOf("History", "Periodicals") },
          language = "en",
          publishedDate = startY,
          previewUrl = itemUrl?.removeSuffix(".json"),
          isFree = true,
          accessLabel = "Chronicling America • Public Archive",
        )
    }
    return out
  }

  private suspend fun searchThesesFr(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("q", cleanQ)
        .addQueryParameter("nombre", "15")
        .addQueryParameter("debut", (((query.page - 1).coerceAtLeast(0)) * 15).toString())
        .build()
    val root = JSONObject(httpGet(url.toString()))
    val arr = root.optJSONArray("theses") ?: root.optJSONArray("results") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val title =
        obj.optString("titrePrincipal")
          .ifBlank { obj.optString("titreEN") }
          .ifBlank { obj.optString("title") }
          .trim()
      if (title.isBlank()) continue
      val id = obj.optString("id").ifBlank { i.toString() }
      val authors = mutableListOf<String>()
      val authArr = obj.optJSONArray("auteurs")
      if (authArr != null) {
        for (a in 0 until authArr.length()) {
          val aObj = authArr.optJSONObject(a) ?: continue
          val name = listOf(aObj.optString("prenom"), aObj.optString("nom")).filter { it.isNotBlank() }.joinToString(" ")
          if (name.isNotBlank()) authors += name
        }
      }
      val discipline = obj.optString("discipline").takeIf { it.isNotBlank() }
      val etablissement = obj.optString("etabSoutenanceN").takeIf { it.isNotBlank() }
      val date = obj.optString("dateSoutenance").take(10).takeIf { it.isNotBlank() }
      val isAccessible = obj.optString("accessible") == "oui" || obj.optBoolean("accessible", false)
      val pdfLink = if (isAccessible && id.isNotBlank()) "https://theses.fr/$id/document" else null
      val downloads =
        if (pdfLink != null) listOf(BookDownloadOption(BookFormat.PDF, pdfLink, "application/pdf", "PDF"))
        else emptyList()
      out +=
        BookItem(
          id = "thesesfr_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("theses.fr Author") },
          publisher = etablissement ?: "ABES theses.fr",
          description = discipline?.let { "Discipline: $it" },
          subjects = listOfNotNull(discipline, "Doctoral Theses", "France"),
          language = "fr",
          publishedDate = date,
          downloadOptions = downloads,
          previewUrl = "https://theses.fr/$id",
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "theses.fr • Open Thesis" else "theses.fr • Thesis Index",
        )
    }
    return out
  }

  private suspend fun searchDblp(cleanQ: String): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("q", cleanQ)
        .addQueryParameter("format", "json")
        .addQueryParameter("h", "15")
        .build()
    val hits =
      JSONObject(httpGet(url.toString()))
        .optJSONObject("result")
        ?.optJSONObject("hits")
        ?.optJSONArray("hit")
        ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until hits.length()) {
      val hit = hits.optJSONObject(i) ?: continue
      val info = hit.optJSONObject("info") ?: continue
      val title = info.optString("title").trim().trimEnd('.')
      if (title.isBlank()) continue
      val id = hit.optString("@id").ifBlank { i.toString() }
      val authors = mutableListOf<String>()
      val authorField = info.optJSONObject("authors")?.opt("author")
      when (authorField) {
        is JSONArray -> {
          for (a in 0 until authorField.length().coerceAtMost(4)) {
            val txt = authorField.optJSONObject(a)?.optString("text") ?: authorField.optString(a)
            if (txt.isNotBlank()) authors += txt.trim()
          }
        }
        is JSONObject -> {
          val txt = authorField.optString("text").trim()
          if (txt.isNotBlank()) authors += txt
        }
      }
      val ee = info.optString("ee").takeIf { it.startsWith("http") }
      val dblpUrl = info.optString("url").takeIf { it.startsWith("http") }
      out +=
        BookItem(
          id = "dblp_${id.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("DBLP Contributor") },
          publisher = info.optString("venue").takeIf { it.isNotBlank() } ?: "DBLP Computer Science",
          subjects = listOf("Computer Science", "Bibliography"),
          language = "en",
          publishedDate = info.optString("year").takeIf { it.isNotBlank() },
          previewUrl = ee ?: dblpUrl,
          isFree = true,
          accessLabel = "DBLP • Bibliographic Record",
        )
    }
    return out
  }

  private suspend fun searchSemanticScholar(cleanQ: String, query: SearchQuery): List<BookItem> {
    val offset = ((query.page - 1).coerceAtLeast(0)) * 15
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("query", cleanQ)
        .addQueryParameter("offset", offset.toString())
        .addQueryParameter("limit", "15")
        .addQueryParameter("fields", "title,authors,year,abstract,openAccessPdf,url,venue,citationCount")
        .build()
    val data = JSONObject(httpGet(url.toString())).optJSONArray("data") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until data.length()) {
      val obj = data.optJSONObject(i) ?: continue
      val title = obj.optString("title").trim()
      if (title.isBlank()) continue
      val paperId = obj.optString("paperId").ifBlank { i.toString() }
      val authors = mutableListOf<String>()
      val authArr = obj.optJSONArray("authors")
      if (authArr != null) {
        for (a in 0 until authArr.length().coerceAtMost(4)) {
          authArr.optJSONObject(a)?.optString("name")?.trim()?.takeIf { it.isNotBlank() }?.let { authors += it }
        }
      }
      val pdfUrl = obj.optJSONObject("openAccessPdf")?.optString("url")?.takeIf { it.startsWith("http") }
      val downloads =
        if (pdfUrl != null) listOf(BookDownloadOption(BookFormat.PDF, pdfUrl, "application/pdf", "PDF"))
        else emptyList()
      val citationCount = obj.optInt("citationCount", 0).takeIf { it > 0 }
      out +=
        BookItem(
          id = "s2_${paperId.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("Semantic Scholar") },
          publisher = obj.optString("venue").takeIf { it.isNotBlank() } ?: "Semantic Scholar",
          description = obj.optString("abstract").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Academic Research"),
          language = "en",
          publishedDate = obj.optString("year").takeIf { it.isNotBlank() && it != "0" },
          downloadOptions = downloads,
          previewUrl = obj.optString("url").takeIf { it.startsWith("http") },
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "Semantic Scholar • Open PDF" else "Semantic Scholar • Index",
          citationsOrReadsCount = citationCount,
          citationsSource = if (citationCount != null) "Semantic Scholar Citations" else null,
        )
    }
    return out
  }

  private suspend fun searchOpenAire(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("search", cleanQ)
        .addQueryParameter("type", "publications")
        .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
        .addQueryParameter("pageSize", "15")
        .build()
    val results = JSONObject(httpGet(url.toString())).optJSONArray("results") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until results.length()) {
      val obj = results.optJSONObject(i) ?: continue
      val title = obj.optString("mainTitle").ifBlank { obj.optString("title") }.trim()
      if (title.isBlank()) continue
      val id = obj.optString("id").ifBlank { i.toString() }
      val authors = mutableListOf<String>()
      val authArr = obj.optJSONArray("authors")
      if (authArr != null) {
        for (a in 0 until authArr.length().coerceAtMost(4)) {
          val aObj = authArr.optJSONObject(a)
          val fullName = aObj?.optString("fullName")?.ifBlank { aObj.optString("name") }?.trim()
          if (!fullName.isNullOrBlank()) authors += fullName
        }
      }
      val pids = obj.optJSONArray("pids")
      val doi = (0 until (pids?.length() ?: 0)).firstNotNullOfOrNull { idx ->
        val p = pids?.optJSONObject(idx)
        if (p?.optString("scheme").equals("doi", ignoreCase = true)) p?.optString("value")?.takeIf { it.isNotBlank() } else null
      }
      out +=
        BookItem(
          id = "openaire_${id.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("OpenAIRE Research Graph") },
          publisher = obj.optString("publisher").takeIf { it.isNotBlank() } ?: "OpenAIRE",
          description = optStringList(obj.optJSONArray("descriptions")).firstOrNull()?.takeIf { it.isNotBlank() },
          subjects = listOf("European Research", "Open Access"),
          language = obj.optJSONObject("language")?.optString("code")?.take(2)?.lowercase()?.ifBlank { "en" } ?: "en",
          publishedDate = obj.optString("publicationDate").take(10).takeIf { it.isNotBlank() },
          previewUrl = doi?.let { "https://doi.org/$it" } ?: "https://explore.openaire.eu/search/publication?articleId=$id",
          isFree = true,
          accessLabel = "OpenAIRE • Open Graph",
        )
    }
    return out
  }

  private suspend fun searchDataCite(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("query", cleanQ)
        .addQueryParameter("page[size]", "15")
        .addQueryParameter("page[number]", query.page.coerceAtLeast(1).toString())
        .build()
    val data = JSONObject(httpGet(url.toString())).optJSONArray("data") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until data.length()) {
      val item = data.optJSONObject(i) ?: continue
      val attr = item.optJSONObject("attributes") ?: continue
      val title = attr.optJSONArray("titles")?.optJSONObject(0)?.optString("title")?.trim().orEmpty()
      if (title.isBlank()) continue
      val doi = attr.optString("doi").trim()
      val authors = mutableListOf<String>()
      val creators = attr.optJSONArray("creators")
      if (creators != null) {
        for (c in 0 until creators.length().coerceAtMost(4)) {
          creators.optJSONObject(c)?.optString("name")?.trim()?.takeIf { it.isNotBlank() }?.let { authors += it }
        }
      }
      out +=
        BookItem(
          id = "datacite_${(doi.ifBlank { i.toString() }).hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("DataCite Author") },
          publisher = attr.optString("publisher").takeIf { it.isNotBlank() } ?: "DataCite",
          description = attr.optJSONArray("descriptions")?.optJSONObject(0)?.optString("description")?.takeIf { it.isNotBlank() },
          subjects = listOf("Research Commons", "DOI"),
          language = attr.optString("language").take(2).lowercase().ifBlank { "en" },
          publishedDate = attr.optString("publicationYear").takeIf { it.isNotBlank() && it != "0" },
          previewUrl = attr.optString("url").takeIf { it.startsWith("http") } ?: if (doi.isNotBlank()) "https://doi.org/$doi" else null,
          isFree = true,
          accessLabel = "DataCite • DOI Record",
        )
    }
    return out
  }

  private suspend fun searchOsfPreprints(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("filter[title]", cleanQ)
        .addQueryParameter("page[size]", "15")
        .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
        .build()
    val data = JSONObject(httpGet(url.toString())).optJSONArray("data") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until data.length()) {
      val item = data.optJSONObject(i) ?: continue
      val attr = item.optJSONObject("attributes") ?: continue
      val title = attr.optString("title").trim()
      if (title.isBlank()) continue
      val id = item.optString("id").ifBlank { i.toString() }
      val links = item.optJSONObject("links")
      val html = links?.optString("html")?.takeIf { it.startsWith("http") }
      val download = links?.optString("preprint_doi")?.takeIf { it.startsWith("http") }
      val pdfLink = html?.let { "${it.trimEnd('/')}/download" }
      val downloads =
        if (pdfLink != null) listOf(BookDownloadOption(BookFormat.PDF, pdfLink, "application/pdf", "PDF"))
        else emptyList()
      out +=
        BookItem(
          id = "osf_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf("OSF Preprints"),
          publisher = "Center for Open Science",
          description = attr.optString("description").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Preprints", "Open Science"),
          language = "en",
          publishedDate = attr.optString("date_published").take(10).takeIf { it.isNotBlank() },
          downloadOptions = downloads,
          previewUrl = html ?: download,
          isFree = true,
          accessLabel = "OSF Preprints • Open Access",
        )
    }
    return out
  }

  private suspend fun searchFigshare(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("search_for", cleanQ)
        .addQueryParameter("page_size", "15")
        .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
        .build()
    val arr = JSONArray(httpGet(url.toString()))
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val title = obj.optString("title").replace(Regex("<[^>]+>"), "").trim()
      if (title.isBlank()) continue
      val id = obj.optString("id").ifBlank { i.toString() }
      val html = obj.optString("url_public_html").takeIf { it.startsWith("http") }
      val views =
        if (obj.has("views") && !obj.isNull("views")) {
          obj.optInt("views", 0).takeIf { it > 0 }
        } else {
          null
        }
      val dlCount =
        if (obj.has("downloads") && !obj.isNull("downloads")) {
          obj.optInt("downloads", 0).takeIf { it > 0 }
        } else {
          null
        }
      out +=
        BookItem(
          id = "figshare_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf("Figshare Researcher"),
          publisher = "Figshare Open Repository",
          subjects = listOf("Science", "Engineering"),
          language = "en",
          publishedDate = obj.optString("published_date").take(10).takeIf { it.isNotBlank() },
          coverUrl = CoverUrlHelper.normalizeCoverUrl(obj.optString("thumb")),
          previewUrl = html,
          isFree = true,
          accessLabel = "Figshare • Open Science",
          viewsCount = views,
          viewsSource = if (views != null) "Figshare" else null,
          downloadCount = dlCount,
          downloadsSource = if (dlCount != null) "Figshare" else null,
        )
    }
    return out
  }

  private suspend fun searchLibriVox(cleanQ: String): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("title", "^$cleanQ")
        .addQueryParameter("format", "json")
        .addQueryParameter("limit", "15")
        .build()
    val books = JSONObject(httpGet(url.toString())).optJSONArray("books") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until books.length()) {
      val obj = books.optJSONObject(i) ?: continue
      val title = obj.optString("title").trim()
      if (title.isBlank()) continue
      val id = obj.optString("id").ifBlank { i.toString() }
      val authors = mutableListOf<String>()
      val authArr = obj.optJSONArray("authors")
      if (authArr != null) {
        for (a in 0 until authArr.length()) {
          val aObj = authArr.optJSONObject(a) ?: continue
          val name = listOf(aObj.optString("first_name"), aObj.optString("last_name")).filter { it.isNotBlank() }.joinToString(" ")
          if (name.isNotBlank()) authors += name
        }
      }
      val textUrl = obj.optString("url_text_source").takeIf { it.startsWith("http") }
      val librivoxUrl = obj.optString("url_librivox").takeIf { it.startsWith("http") }
      val downloads =
        if (textUrl != null && textUrl.endsWith(".epub", true))
          listOf(BookDownloadOption(BookFormat.EPUB, textUrl, "application/epub+zip", "EPUB"))
        else emptyList()
      out +=
        BookItem(
          id = "librivox_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("LibriVox Public Domain") },
          publisher = "LibriVox",
          description = obj.optString("description").replace(Regex("<[^>]+>"), " ").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Public Domain", "Literature"),
          language = obj.optString("language", "en").take(2).lowercase().ifBlank { "en" },
          downloadOptions = downloads,
          previewUrl = textUrl ?: librivoxUrl,
          isFree = true,
          accessLabel = "LibriVox • Public Domain",
        )
    }
    return out
  }

  private suspend fun searchSefaria(cleanQ: String): List<BookItem> {
    val cached =
      sessionCache[descriptor.id] ?: run {
        val arr = JSONArray(httpGet(config.endpointUrl))
        val list = mutableListOf<BookItem>()
        collectSefariaBooks(arr, "Humanities", list)
        list
      }.also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
    return localFilter(cached, cleanQ)
  }

  private fun collectSefariaBooks(arr: JSONArray, category: String, out: MutableList<BookItem>) {
    for (i in 0 until arr.length()) {
      if (out.size >= 300) return
      val obj = arr.optJSONObject(i) ?: continue
      val title = obj.optString("title").trim()
      if (title.isNotBlank()) {
        val slug = title.replace(' ', '_')
        out +=
          BookItem(
            id = "sefaria_${slug.hashCode().toUInt()}",
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = ProviderTier.FREE,
            title = title,
            authors = listOf("Classical Canon"),
            publisher = "Sefaria Open Library",
            subjects = listOf(category, "History & Humanities"),
            language = "en",
            previewUrl = "https://www.sefaria.org/$slug",
            isFree = true,
            accessLabel = "Sefaria • Open Canon",
          )
      }
      obj.optJSONArray("contents")?.let { nested ->
        collectSefariaBooks(nested, obj.optString("category").ifBlank { category }, out)
      }
    }
  }

  private suspend fun searchBcCampus(cleanQ: String, query: SearchQuery): List<BookItem> {
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("search", cleanQ)
        .addQueryParameter("per_page", "15")
        .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
        .addQueryParameter("_embed", "1")
        .build()
    val arr = JSONArray(httpGet(url.toString()))
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val title = obj.optJSONObject("title")?.optString("rendered")?.replace(Regex("<[^>]+>"), "")?.trim().orEmpty()
      if (title.isBlank()) continue
      val id = obj.optString("id").ifBlank { i.toString() }
      val excerpt = obj.optJSONObject("excerpt")?.optString("rendered")?.replace(Regex("<[^>]+>"), " ")?.trim()
      val link = obj.optString("link").takeIf { it.startsWith("http") }
      val embeddedAuthor =
        obj.optJSONObject("_embedded")
          ?.optJSONArray("author")
          ?.optJSONObject(0)
          ?.optString("name")
          ?.trim()
          ?.takeIf { it.isNotBlank() }
      val coverUrl =
        CoverUrlHelper.selectBestCoverUrl(
          candidates =
            listOf(
              obj.optJSONObject("_embedded")
                ?.optJSONArray("wp:featuredmedia")
                ?.optJSONObject(0)
                ?.optString("source_url"),
              obj.optString("jetpack_featured_media_url"),
            ),
          baseUrl = config.endpointUrl,
        )
      out +=
        BookItem(
          id = "bccampus_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf(embeddedAuthor ?: "BCcampus OpenEd"),
          publisher = "BCcampus Open Education",
          description = excerpt?.takeIf { it.isNotBlank() },
          subjects = listOf("Open Textbooks", "Higher Education"),
          language = "en",
          publishedDate = obj.optString("date").take(10).takeIf { it.isNotBlank() },
          coverUrl = coverUrl,
          previewUrl = link,
          isFree = true,
          license = "CC BY 4.0",
          accessLabel = "BCcampus • Open Textbook",
        )
    }
    return out
  }

  private suspend fun searchIslamHouse(cleanQ: String, query: SearchQuery): List<BookItem> {
    val langSegment =
      when (query.language) {
        LanguageFilter.FRENCH -> "fr"
        LanguageFilter.ENGLISH -> "en"
        LanguageFilter.SPANISH -> "es"
        LanguageFilter.GERMAN -> "de"
        else -> "ar"
      }
    val url = config.endpointUrl.replace("{lang}", langSegment)
    val items =
      sessionCache["${descriptor.id}_$langSegment"] ?: run {
        val data = JSONObject(httpGet(url)).optJSONArray("data") ?: JSONArray()
        val list = mutableListOf<BookItem>()
        for (i in 0 until data.length()) {
          val obj = data.optJSONObject(i) ?: continue
          val title = obj.optString("title").trim()
          if (title.isBlank()) continue
          val id = obj.optString("id").ifBlank { i.toString() }
          val authors = mutableListOf<String>()
          val prepared = obj.optJSONArray("prepared_by")
          if (prepared != null) {
            for (p in 0 until prepared.length()) {
              prepared.optJSONObject(p)?.optString("title")?.trim()?.takeIf { it.isNotBlank() }?.let { authors += it }
            }
          }
          val downloads = mutableListOf<BookDownloadOption>()
          val imageCandidates = mutableListOf<String?>()
          imageCandidates += obj.optJSONObject("image")?.optString("url")
          imageCandidates += obj.optString("image").takeIf { it.isNotBlank() && !it.trimStart().startsWith("{") }
          imageCandidates += obj.optString("cover").takeIf { it.isNotBlank() }
          imageCandidates += obj.optString("thumbnail").takeIf { it.isNotBlank() }
          val attachments = obj.optJSONArray("attachments")
          if (attachments != null) {
            for (a in 0 until attachments.length()) {
              val att = attachments.optJSONObject(a) ?: continue
              val attUrl = att.optString("url").trim()
              val ext = att.optString("extension_type").lowercase()
              if (attUrl.startsWith("http") && ext.contains("pdf")) {
                downloads += BookDownloadOption(BookFormat.PDF, attUrl, "application/pdf", "PDF")
              } else if (attUrl.startsWith("http") && ext.contains("epub")) {
                downloads += BookDownloadOption(BookFormat.EPUB, attUrl, "application/epub+zip", "EPUB")
              } else if (attUrl.isNotBlank() && (ext == "jpg" || ext == "jpeg" || ext == "png" || ext == "webp" || ext == "image")) {
                imageCandidates += attUrl
              }
            }
          }
          val coverUrl =
            CoverUrlHelper.selectBestCoverUrl(
              candidates = imageCandidates,
              baseUrl = "https://islamhouse.com",
            )
          list +=
            BookItem(
              id = "islamhouse_${langSegment}_$id",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = title,
              authors = authors.ifEmpty { listOf("IslamHouse Library") },
              publisher = "IslamHouse.com",
              description = obj.optString("description").trim().takeIf { it.isNotBlank() },
              subjects = listOf("Islamic Heritage", "Books"),
              language = langSegment,
              coverUrl = coverUrl,
              downloadOptions = downloads.distinctBy { it.url },
              previewUrl = obj.optString("full_url").takeIf { it.startsWith("http") },
              isFree = true,
              accessLabel = if (downloads.isNotEmpty()) "IslamHouse • Direct PDF" else "IslamHouse • Free",
            )
        }
        list
      }.also { if (it.isNotEmpty()) sessionCache["${descriptor.id}_$langSegment"] = it }
    return localFilter(items, cleanQ)
  }

  private suspend fun searchTanzil(cleanQ: String): List<BookItem> {
    val all =
      sessionCache[descriptor.id] ?: run {
        val xml = httpGet(config.endpointUrl)
        val factory =
          DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
          }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val suras = doc.getElementsByTagName("sura")
        val list = mutableListOf<BookItem>()
        for (i in 0 until suras.length) {
          val el = suras.item(i) as? Element ?: continue
          val idx = el.getAttribute("index").ifBlank { (i + 1).toString() }
          val arName = el.getAttribute("name")
          val tname = el.getAttribute("tname")
          val ename = el.getAttribute("ename")
          val ayas = el.getAttribute("ayas").toIntOrNull()
          val type = el.getAttribute("type")
          if (arName.isBlank() && ename.isBlank()) continue
          list +=
            BookItem(
              id = "tanzil_sura_$idx",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = "سورة $arName — $tname ($ename)",
              authors = listOf("Tanzil Project"),
              publisher = "Tanzil Verified Quran Text",
              description = "$type • $ayas ayahs • Unicode Verified Edition",
              subjects = listOf("Quran", "Islamic Heritage", "Arabic"),
              language = "ar",
              pageCount = ayas,
              previewUrl = "https://tanzil.net/#$idx:1",
              isFree = true,
              accessLabel = "Tanzil • Public Domain Text",
            )
        }
        list
      }.also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
    return localFilter(all, cleanQ)
  }

  private suspend fun searchHathiTrust(cleanQ: String): List<BookItem> {
    val digitsOnly = cleanQ.filter { it.isDigit() || it == 'X' || it == 'x' }
    if (digitsOnly.length !in 10..13) {
      return emptyList()
    }
    val url = "${config.endpointUrl.trimEnd('/')}/$digitsOnly.json"
    val root = JSONObject(httpGet(url))
    val items = root.optJSONArray("items") ?: return emptyList()
    val recordsObj = root.optJSONObject("records")
    val firstRecordTitle =
      recordsObj?.keys()?.asSequence()?.firstOrNull()?.let { k ->
        recordsObj.optJSONObject(k)?.optJSONArray("titles")?.optString(0)?.trim()
      } ?: "HathiTrust Volume (ISBN $digitsOnly)"
    val out = mutableListOf<BookItem>()
    for (i in 0 until items.length().coerceAtMost(10)) {
      val item = items.optJSONObject(i) ?: continue
      val htid = item.optString("htid").ifBlank { i.toString() }
      val itemUrl = item.optString("itemURL").takeIf { it.startsWith("http") }
      val rights = item.optString("usRightsString").ifBlank { item.optString("rightsCode") }
      out +=
        BookItem(
          id = "ht_$htid",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = firstRecordTitle,
          authors = listOf("HathiTrust Digital Library"),
          publisher = "HathiTrust",
          isbn13 = digitsOnly.takeIf { it.length == 13 },
          isbn10 = digitsOnly.takeIf { it.length == 10 },
          description = "Rights: $rights",
          subjects = listOf("Digital Library", "History & Humanities"),
          language = "en",
          previewUrl = itemUrl,
          isFree = true,
          accessLabel = "HathiTrust • Catalog Record",
        )
    }
    return out
  }

  private suspend fun searchQuranEnc(cleanQ: String, query: SearchQuery): List<BookItem> {
    val base = config.endpointUrl.trimEnd('/')
    val langSegment =
      when (query.language) {
        LanguageFilter.ARABIC -> "ar"
        LanguageFilter.FRENCH -> "fr"
        LanguageFilter.SPANISH -> "es"
        LanguageFilter.GERMAN -> "de"
        LanguageFilter.ENGLISH -> "en"
        else -> ""
      }
    val cacheKey = "${descriptor.id}_${langSegment.ifBlank { "all" }}"
    val items =
      sessionCache[cacheKey] ?: run {
        val listUrl =
          if (langSegment.isNotBlank()) "$base/translations/list/$langSegment"
          else "$base/translations/list/"
        val raw = httpGet(listUrl).trim()
        val arr =
          if (raw.startsWith("[")) JSONArray(raw)
          else {
            val root = JSONObject(raw)
            root.optJSONArray("translations")
              ?: root.optJSONArray("data")
              ?: JSONArray()
          }
        val list = mutableListOf<BookItem>()
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val key = obj.optString("key").trim().ifBlank { obj.optString("id").trim() }
          val title = obj.optString("title").trim()
          if (title.isBlank()) continue
          val langIso = obj.optString("language_iso_code").trim().lowercase().ifBlank { langSegment.ifBlank { "en" } }
          val desc = obj.optString("description").trim().takeIf { it.isNotBlank() }
          val epubUrl = obj.optString("epub_url").trim().takeIf { it.startsWith("http") }
          val pdfUrl = obj.optString("pdf_url").trim().takeIf { it.startsWith("http") }
          val pdfPureUrl = obj.optString("pdf_pure_url").trim().takeIf { it.startsWith("http") }
          val legacyFileUrl = obj.optString("file").trim().takeIf { it.startsWith("http") }
          val downloads =
            buildList {
              if (epubUrl != null) {
                add(BookDownloadOption(BookFormat.EPUB, epubUrl, "application/epub+zip", "EPUB"))
              }
              val primaryPdf = pdfUrl ?: pdfPureUrl ?: legacyFileUrl?.takeIf { it.endsWith(".pdf", ignoreCase = true) }
              if (primaryPdf != null) {
                add(BookDownloadOption(BookFormat.PDF, primaryPdf, "application/pdf", "PDF"))
              } else if (legacyFileUrl != null && legacyFileUrl.endsWith(".epub", ignoreCase = true) && epubUrl == null) {
                add(BookDownloadOption(BookFormat.EPUB, legacyFileUrl, "application/epub+zip", "EPUB"))
              } else if (legacyFileUrl != null && legacyFileUrl.endsWith(".txt", ignoreCase = true)) {
                add(BookDownloadOption(BookFormat.TXT, legacyFileUrl, "text/plain", "TXT"))
              }
            }
          list +=
            BookItem(
              id = "quranenc_${key.ifBlank { i.toString() }}",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = title,
              authors = listOf("QuranEnc Project"),
              publisher = "QuranEnc.com",
              description = desc ?: "Verified Quran translation & tafsir edition ($langIso)",
              subjects = listOf("Quran", "Tafsir", "Quran Translations", "Islamic Studies"),
              language = langIso,
              downloadOptions = downloads,
              previewUrl = if (key.isNotBlank()) "https://quranenc.com/$langIso/browse/$key" else "https://quranenc.com",
              isFree = true,
              accessLabel = "QuranEnc • Open Access",
            )
        }
        list
      }.also { if (it.isNotEmpty()) sessionCache[cacheKey] = it }
    return localFilter(items, cleanQ)
  }

  private suspend fun searchHadeethEnc(cleanQ: String, query: SearchQuery): List<BookItem> {
    val base = config.endpointUrl.trimEnd('/')
    val langSegment =
      when (query.language) {
        LanguageFilter.FRENCH -> "fr"
        LanguageFilter.ENGLISH -> "en"
        LanguageFilter.SPANISH -> "es"
        LanguageFilter.GERMAN -> "de"
        LanguageFilter.ARABIC -> "ar"
        else -> if (BookItem.containsArabicScript(cleanQ)) "ar" else "en"
      }
    val genericTerms = setOf("islamic studies", "hadith", "sunnah", "islam", "arabic")
    val isSpecificPhrase = cleanQ.isNotBlank() && cleanQ.lowercase() !in genericTerms

    val raw =
      if (isSpecificPhrase) {
        val searchUrl =
          "$base/hadeeths/search/".toHttpUrl().newBuilder()
            .addQueryParameter("phrase", cleanQ)
            .addQueryParameter("language", langSegment)
            .addQueryParameter("per_page", "20")
            .build()
        val phraseResp =
          try {
            httpGet(searchUrl.toString())
          } catch (c: CancellationException) {
            throw c
          } catch (_: Throwable) {
            null
          }
        phraseResp?.takeIf { it.isNotBlank() && it.contains("\"title\"") }
          ?: httpGet("$base/hadeeths/list/?language=$langSegment&category_id=1&per_page=20&page=${query.page.coerceAtLeast(1)}")
      } else {
        httpGet("$base/hadeeths/list/?language=$langSegment&category_id=1&per_page=20&page=${query.page.coerceAtLeast(1)}")
      }

    val trimmed = raw.trim()
    val arr =
      if (trimmed.startsWith("[")) JSONArray(trimmed)
      else JSONObject(trimmed).optJSONArray("data") ?: JSONArray()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val title = obj.optString("title").trim()
      if (title.isBlank()) continue
      val id = obj.optString("id").trim().ifBlank { i.toString() }
      val grade = obj.optString("grade").trim().takeIf { it.isNotBlank() }
      val attribution = obj.optString("attribution").trim().takeIf { it.isNotBlank() }
      val explanation = obj.optString("explanation").trim().takeIf { it.isNotBlank() }
      val hadeethBody = obj.optString("hadeeth").trim().takeIf { it.isNotBlank() }
      val desc = listOfNotNull(grade, explanation ?: hadeethBody).joinToString(" — ").takeIf { it.isNotBlank() }
      val categories = optStringList(obj.optJSONArray("categories"))
      out +=
        BookItem(
          id = "hadeethenc_${langSegment}_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf(attribution ?: "HadeethEnc Scholars"),
          publisher = "HadeethEnc.com",
          description = desc,
          subjects = (categories + listOf("Hadith", "Sunnah", "Islamic Studies")).distinct(),
          language = langSegment,
          previewUrl = "https://hadeethenc.com/$langSegment/browse/hadith/$id",
          isFree = true,
          accessLabel = "HadeethEnc • Open Hadith",
        )
    }
    return out
  }

  private suspend fun searchTurathClassical(cleanQ: String): List<BookItem> {
    val searchTerm =
      cleanQ.trim()
        .takeUnless { it.isBlank() || it.equals("islamic studies", ignoreCase = true) || it.equals("arabic", ignoreCase = true) }
        ?: "تفسير"
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("q", searchTerm)
        .build()
    val raw = httpGet(url.toString()).trim()
    if (!raw.startsWith("{") && !raw.startsWith("[")) return emptyList()
    val arr =
      if (raw.startsWith("[")) JSONArray(raw)
      else {
        val root = JSONObject(raw)
        root.optJSONArray("data")
          ?: root.optJSONArray("hits")
          ?: root.optJSONArray("books")
          ?: root.optJSONArray("results")
          ?: JSONArray()
      }
    val seenBookIds = LinkedHashSet<String>()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val meta =
        obj.optJSONObject("meta")
          ?: obj.optString("meta").trim().takeIf { it.startsWith("{") }?.let { rawMeta ->
            runCatching { JSONObject(rawMeta) }.getOrNull()
          }
      val bookId =
        obj.optString("book_id").trim()
          .ifBlank { meta?.optString("book_id")?.trim().orEmpty() }
          .ifBlank { obj.optString("id").trim() }
          .ifBlank { i.toString() }
      val title =
        obj.optString("name").trim()
          .ifBlank { obj.optString("title").trim() }
          .ifBlank { meta?.optString("book_name")?.trim().orEmpty() }
          .ifBlank { meta?.optString("title")?.trim().orEmpty() }
      if (title.isBlank() || !seenBookIds.add(bookId)) continue
      val author =
        obj.optString("author").trim()
          .ifBlank { obj.optString("auth").trim() }
          .ifBlank { obj.optString("author_name").trim() }
          .ifBlank { meta?.optString("author_name")?.trim().orEmpty() }
      val cat =
        obj.optString("cat").trim()
          .ifBlank { obj.optString("category").trim() }
          .ifBlank { meta?.optString("cat_name")?.trim().orEmpty() }
      val snippet =
        obj.optString("snip").replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
          .ifBlank { obj.optString("text").replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim() }
          .ifBlank { obj.optString("snippet").trim() }
          .takeIf { it.isNotBlank() }
      val numericBookId = bookId.toLongOrNull()
      val bookUrl = if (numericBookId != null) "https://app.turath.io/book/$numericBookId" else "https://turath.io"
      out +=
        BookItem(
          id = "turath_$bookId",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf(author.ifBlank { "Classical Arabic Heritage" }),
          publisher = "Turath.io Digital Heritage",
          description = snippet ?: "Classical Arabic Islamic Heritage Work",
          subjects = listOfNotNull(cat.takeIf { it.isNotBlank() }, "Classical Islamic Heritage", "Shamela Corpus", "Islamic Studies"),
          language = "ar",
          previewUrl = bookUrl,
          isFree = true,
          accessLabel = "Turath • Classical Heritage",
        )
    }
    return out
  }

  private suspend fun searchQuranComV4(cleanQ: String): List<BookItem> {
    val base = config.endpointUrl.trimEnd('/')
    val cached =
      sessionCache[descriptor.id] ?: run {
        val list = mutableListOf<BookItem>()
        var tafsirErr: Throwable? = null
        var chaptersErr: Throwable? = null

        try {
          val tafsirsJson = JSONObject(httpGet("$base/resources/tafsirs"))
          val tafsirs = tafsirsJson.optJSONArray("tafsirs") ?: JSONArray()
          for (i in 0 until tafsirs.length()) {
            val obj = tafsirs.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim().ifBlank { i.toString() }
            val name = obj.optString("name").trim()
            val localizedName = obj.optJSONObject("translated_name")?.optString("name")?.trim().orEmpty()
            val displayTitle = name.ifBlank { localizedName }
            if (displayTitle.isBlank()) continue
            val authorName = obj.optString("author_name").trim().ifBlank { "Quran.com Scholars" }
            val langName = obj.optString("language_name").trim().lowercase()
            val langCode =
              when {
                langName.startsWith("arab") -> "ar"
                langName.startsWith("fren") -> "fr"
                langName.startsWith("span") -> "es"
                else -> "en"
              }
            val slug = obj.optString("slug").trim()
            list +=
              BookItem(
                id = "qurancom_tafsir_$id",
                providerId = descriptor.id,
                providerName = descriptor.name,
                tier = ProviderTier.FREE,
                title = if (localizedName.isNotBlank() && localizedName != displayTitle) "$displayTitle ($localizedName)" else displayTitle,
                authors = listOf(authorName),
                publisher = "Quran.com Foundation",
                description = "Classical & scholarly Quran Tafsir ($langName)",
                subjects = listOf("Tafsir", "Quran", "Islamic Studies"),
                language = langCode,
                previewUrl = "https://quran.com/1/tafsirs/${slug.ifBlank { id }}",
                isFree = true,
                accessLabel = "Quran.com • Tafsir",
              )
          }
        } catch (c: CancellationException) {
          throw c
        } catch (t: Throwable) {
          tafsirErr = t
        }

        try {
          val chaptersJson = JSONObject(httpGet("$base/chapters"))
          val chapters = chaptersJson.optJSONArray("chapters") ?: JSONArray()
          for (i in 0 until chapters.length()) {
            val obj = chapters.optJSONObject(i) ?: continue
            val id = obj.optInt("id", i + 1)
            val nameSimple = obj.optString("name_simple").trim()
            val nameArabic = obj.optString("name_arabic").trim()
            val engMeaning = obj.optJSONObject("translated_name")?.optString("name")?.trim().orEmpty()
            val title = listOfNotNull(nameArabic.takeIf { it.isNotBlank() }, nameSimple.takeIf { it.isNotBlank() }, engMeaning.takeIf { it.isNotBlank() }).joinToString(" — ")
            if (title.isBlank()) continue
            val verses = obj.optInt("verses_count", 0).takeIf { it > 0 }
            val place = obj.optString("revelation_place").trim()
            list +=
              BookItem(
                id = "qurancom_chapter_$id",
                providerId = descriptor.id,
                providerName = descriptor.name,
                tier = ProviderTier.FREE,
                title = title,
                authors = listOf("Quran.com Foundation"),
                publisher = "Quran.com v4",
                description = "Surah $id • ${verses ?: 0} verses • $place",
                subjects = listOf("Quran", "Surah", "Islamic Studies"),
                language = "ar",
                pageCount = verses,
                previewUrl = "https://quran.com/$id",
                isFree = true,
                accessLabel = "Quran.com • Open Scripture",
              )
          }
        } catch (c: CancellationException) {
          throw c
        } catch (t: Throwable) {
          chaptersErr = t
        }

        if (list.isEmpty() && tafsirErr != null && chaptersErr != null) {
          throw tafsirErr!!
        }
        list
      }.also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
    return localFilter(cached, cleanQ)
  }

  private fun localFilter(items: List<BookItem>, cleanQ: String): List<BookItem> =
    com.example.core.search.SearchRanker.filterCatalogItems(
      items = items,
      query = SearchQuery(query = cleanQ),
      maxItems = 25,
    )

  private fun optStringList(arr: JSONArray?): List<String> {
    if (arr == null) return emptyList()
    return (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).trim().takeIf { it.isNotBlank() } }
  }

  companion object {
    private val sessionCache = ConcurrentHashMap<String, List<BookItem>>()

    fun clearSessionCache() {
      sessionCache.clear()
    }

    internal fun validateResolvedMagicBytes(
      providerName: String,
      option: BookDownloadOption,
      contentTypeLower: String,
      dispositionLower: String,
      rawBytes: ByteArray,
    ) {
      val mime = contentTypeLower.substringBefore(';').trim()
      val nonBookMime =
        mime == "text/html" ||
          mime == "application/xhtml+xml" ||
          mime == "application/json" ||
          mime == "application/problem+json" ||
          mime == "text/xml" ||
          mime == "application/xml" ||
          "officedocument" in mime ||
          "msword" in mime ||
          "vnd.ms-" in mime ||
          "opendocument" in mime
      val nonBookDisp =
        listOf(".docx", ".doc", ".odt", ".pptx", ".ppt", ".xlsx", ".xls", ".html", ".htm", ".xml", ".json")
          .any { ext -> ext in dispositionLower }
      if (nonBookMime || nonBookDisp) {
        throw IllegalStateException(
          "$providerName returned ${mime.ifBlank { "non-book content" }} instead of a ${option.format.label} book.",
        )
      }
      val latin = String(rawBytes, Charsets.ISO_8859_1)
      val trimmedLower = latin.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
      if (trimmedLower.startsWith("<!doctype") ||
        trimmedLower.startsWith("<html") ||
        trimmedLower.startsWith("<head") ||
        trimmedLower.startsWith("<?xml") ||
        trimmedLower.startsWith("{\"")
      ) {
        throw IllegalStateException(
          "$providerName returned a web landing or error page instead of a direct ${option.format.label}.",
        )
      }
      when (option.format) {
        BookFormat.PDF -> {
          if (!latin.contains("%PDF-")) {
            throw IllegalStateException(
              "$providerName did not return a valid PDF document. Open the official source page instead.",
            )
          }
        }
        BookFormat.EPUB -> {
          val isPk = rawBytes.size >= 2 && rawBytes[0] == 'P'.code.toByte() && rawBytes[1] == 'K'.code.toByte()
          if (!isPk) {
            throw IllegalStateException(
              "$providerName did not return a valid EPUB archive. Open the official source page instead.",
            )
          }
        }
        else -> Unit
      }
    }
  }
}
