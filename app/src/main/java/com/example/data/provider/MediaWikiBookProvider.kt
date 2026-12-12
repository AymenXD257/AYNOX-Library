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
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeCancellable
import com.example.core.network.executeWithRetry
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class MediaWikiSourceConfig(
  val descriptor: ProviderDescriptor,
  val host: String,
  val languageCode: String,
  val projectLabel: String,
  val isCommonsPdfSearch: Boolean = false,
  val baseUrlOverride: String? = null,
)

/**
 * Official MediaWiki Action API client supporting Wikisource (en/ar/fr/de/es),
 * Wikibooks (en/ar/fr/de/es), Wikiversity (en/ar/fr), and Wikimedia Commons public-domain PDFs.
 */
class MediaWikiBookProvider(
  private val client: OkHttpClient,
  private val config: MediaWikiSourceConfig,
) : BookProvider {

  override val descriptor: ProviderDescriptor = config.descriptor

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    if (query.tierScope == ProviderTier.PREMIUM) {
      return skippedResult(startMs, "Free public domain source")
    }
    if (!config.isCommonsPdfSearch &&
      query.language != LanguageFilter.ALL &&
      query.language.code != config.languageCode
    ) {
      return skippedResult(startMs, "Filtered by language")
    }

    return try {
      val books =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            val cleanQ =
              query.query.trim().ifBlank {
                when (config.languageCode) {
                  "ar" -> "الرياضيات"
                  "fr" -> "mathématiques"
                  "de" -> "Mathematik"
                  "es" -> "matemáticas"
                  else -> "mathematics"
                }
              }
            val apiUrl = config.baseUrlOverride ?: "https://${config.host}/w/api.php"
            if (config.isCommonsPdfSearch) {
              fetchCommonsPdfs(apiUrl, cleanQ, query.page)
            } else {
              fetchWikiTexts(apiUrl, cleanQ, query.page)
            }
          }
        }
      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = books,
        hasMore = books.size >= 12,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${books.size} ${config.projectLabel} works (${elapsed}ms)",
            resultCount = books.size,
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

  private suspend fun fetchWikiTexts(apiUrl: String, cleanQ: String, page: Int): List<BookItem> {
    val limit = 12
    val offset = ((page - 1).coerceAtLeast(0)) * limit
    val url =
      apiUrl.toHttpUrl().newBuilder()
        .addQueryParameter("action", "query")
        .addQueryParameter("generator", "search")
        .addQueryParameter("gsrsearch", cleanQ)
        .addQueryParameter("gsrnamespace", "0")
        .addQueryParameter("gsrlimit", limit.toString())
        .addQueryParameter("gsroffset", offset.toString())
        .addQueryParameter("prop", "pageimages|extracts")
        .addQueryParameter("piprop", "thumbnail")
        .addQueryParameter("pithumbsize", "320")
        .addQueryParameter("exintro", "1")
        .addQueryParameter("explaintext", "1")
        .addQueryParameter("exchars", "220")
        .addQueryParameter("exlimit", "max")
        .addQueryParameter("format", "json")
        .build()

    val body =
      client.newCall(Request.Builder().url(url).get().build()).executeCancellable { res ->
        if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
        res.body?.string().orEmpty()
      }
    val queryObj = JSONObject(body).optJSONObject("query") ?: return emptyList()
    val pagesObj = queryObj.optJSONObject("pages")
    val out = mutableListOf<BookItem>()

    if (pagesObj != null) {
      val pageObjects = mutableListOf<JSONObject>()
      val keys = pagesObj.keys()
      while (keys.hasNext()) {
        pagesObj.optJSONObject(keys.next())?.let { pageObjects += it }
      }
      pageObjects.sortBy { it.optInt("index", Int.MAX_VALUE) }
      for (obj in pageObjects) {
        val pageId = obj.optLong("pageid", 0L)
        val title = obj.optString("title").trim()
        if (title.isBlank()) continue
        val snippet =
          obj.optString("extract")
            .ifBlank { obj.optString("snippet") }
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val coverUrl =
          com.example.core.network.CoverUrlHelper.normalizeCoverUrl(
            obj.optJSONObject("thumbnail")?.optString("source"),
          )
        out += buildWikiBookItem(pageId, title, snippet, coverUrl)
      }
      return out
    }

    val arr = queryObj.optJSONArray("search") ?: return emptyList()
    for (i in 0 until arr.length()) {
      val item = arr.optJSONObject(i) ?: continue
      val pageId = item.optLong("pageid", i.toLong())
      val title = item.optString("title").trim()
      if (title.isBlank()) continue
      val snippet = item.optString("snippet").replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
      val coverUrl =
        com.example.core.network.CoverUrlHelper.normalizeCoverUrl(
          item.optJSONObject("thumbnail")?.optString("source"),
        )
      out += buildWikiBookItem(pageId, title, snippet, coverUrl)
    }
    return out
  }

  private fun buildWikiBookItem(
    pageId: Long,
    title: String,
    snippet: String,
    coverUrl: String?,
  ): BookItem {
    val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
    val articleUrl = "https://${config.host}/wiki/$slug"
    val wsExportUrl =
      "https://ws-export.wmcloud.org/?format=epub&lang=${config.languageCode}&page=${URLEncoder.encode(title, "UTF-8")}"
    val downloads =
      if (config.host.contains("wikisource")) {
        listOf(BookDownloadOption(BookFormat.EPUB, wsExportUrl, "application/epub+zip", "EPUB"))
      } else {
        emptyList()
      }
    return BookItem(
      id = "${descriptor.id}_$pageId",
      providerId = descriptor.id,
      providerName = descriptor.name,
      tier = ProviderTier.FREE,
      title = title,
      authors = listOf("${config.projectLabel} Contributors"),
      publisher = config.projectLabel,
      description = snippet.takeIf { it.isNotBlank() },
      subjects = listOf(config.projectLabel),
      language = config.languageCode,
      coverUrl = coverUrl,
      downloadOptions = downloads,
      previewUrl = articleUrl,
      isFree = true,
      accessLabel = if (downloads.isNotEmpty()) "${descriptor.name} • Public Domain EPUB" else "${descriptor.name} • Online Text",
    )
  }

  private suspend fun fetchCommonsPdfs(apiUrl: String, cleanQ: String, page: Int): List<BookItem> {
    val limit = 12
    val offset = ((page - 1).coerceAtLeast(0)) * limit
    val url =
      apiUrl.toHttpUrl().newBuilder()
        .addQueryParameter("action", "query")
        .addQueryParameter("generator", "search")
        .addQueryParameter("gsrnamespace", "6")
        .addQueryParameter("gsrsearch", "filetype:pdf $cleanQ")
        .addQueryParameter("gsrlimit", limit.toString())
        .addQueryParameter("gsroffset", offset.toString())
        .addQueryParameter("prop", "imageinfo")
        .addQueryParameter("iiprop", "url|size|mime|thumburl")
        .addQueryParameter("iiurlwidth", "320")
        .addQueryParameter("format", "json")
        .build()

    val body =
      client.newCall(Request.Builder().url(url).get().build()).executeCancellable { res ->
        if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
        res.body?.string().orEmpty()
      }
    val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    val keys = pages.keys()
    while (keys.hasNext()) {
      val k = keys.next()
      val obj = pages.optJSONObject(k) ?: continue
      val rawTitle = obj.optString("title").trim()
      val title = rawTitle.removePrefix("File:").substringBeforeLast('.').replace('_', ' ').trim()
      val info = obj.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
      val fileUrl = info.optString("url").trim()
      if (!fileUrl.startsWith("http")) continue
      val mime = info.optString("mime").trim().substringBefore(';').lowercase()
      val cleanUrl = fileUrl.lowercase().substringBefore('?')
      val isDjvu = "djvu" in mime || cleanUrl.endsWith(".djvu") || cleanUrl.endsWith(".djv") || rawTitle.lowercase().endsWith(".djvu")
      val isVerifiedPdf = mime == "application/pdf" || (mime.isBlank() && cleanUrl.endsWith(".pdf"))
      if (isDjvu || !isVerifiedPdf) continue
      val size = info.optLong("size", 0L).takeIf { it > 0L }
      val descUrl = info.optString("descriptionurl").takeIf { it.startsWith("http") }
      val thumbUrl = com.example.core.network.CoverUrlHelper.normalizeCoverUrl(info.optString("thumburl"))
      out +=
        BookItem(
          id = "${descriptor.id}_$k",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title.ifBlank { "Commons PDF" },
          authors = listOf("Wikimedia Commons"),
          publisher = "Wikimedia Commons",
          subjects = listOf("Public Domain", "Open Archive"),
          language = "en",
          coverUrl = thumbUrl,
          downloadOptions =
            listOf(
              BookDownloadOption(BookFormat.PDF, fileUrl, "application/pdf", "PDF", size),
            ),
          previewUrl = descUrl ?: fileUrl,
          isFree = true,
          fileSizeBytes = size,
          accessLabel = "Wikimedia Commons • Direct PDF",
        )
    }
    return out
  }

  private fun skippedResult(startMs: Long, msg: String): ProviderSearchResult =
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
          state = ProviderStatusState.ONLINE,
          message = msg,
          latencyMs = System.currentTimeMillis() - startMs,
        ),
    )
}
