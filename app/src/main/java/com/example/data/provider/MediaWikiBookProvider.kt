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

  private fun fetchWikiTexts(apiUrl: String, cleanQ: String, page: Int): List<BookItem> {
    val limit = 12
    val offset = ((page - 1).coerceAtLeast(0)) * limit
    val url =
      apiUrl.toHttpUrl().newBuilder()
        .addQueryParameter("action", "query")
        .addQueryParameter("list", "search")
        .addQueryParameter("srsearch", cleanQ)
        .addQueryParameter("srnamespace", "0")
        .addQueryParameter("srlimit", limit.toString())
        .addQueryParameter("sroffset", offset.toString())
        .addQueryParameter("format", "json")
        .build()

    val body =
      client.newCall(Request.Builder().url(url).get().build()).execute().use { res ->
        if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
        res.body?.string().orEmpty()
      }
    val arr = JSONObject(body).optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val item = arr.optJSONObject(i) ?: continue
      val pageId = item.optLong("pageid", i.toLong())
      val title = item.optString("title").trim()
      if (title.isBlank()) continue
      val snippet = item.optString("snippet").replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
      val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
      val articleUrl = "https://${config.host}/wiki/$slug"
      // Official Wikimedia WS-Export EPUB endpoint for Wikisource/Wikibooks
      val wsExportUrl =
        "https://ws-export.wmcloud.org/?format=epub&lang=${config.languageCode}&page=${URLEncoder.encode(title, "UTF-8")}"
      val downloads =
        if (config.host.contains("wikisource")) {
          listOf(BookDownloadOption(BookFormat.EPUB, wsExportUrl, "application/epub+zip", "EPUB"))
        } else {
          emptyList()
        }
      out +=
        BookItem(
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
          downloadOptions = downloads,
          previewUrl = articleUrl,
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "${descriptor.name} • Public Domain EPUB" else "${descriptor.name} • Online Text",
        )
    }
    return out
  }

  private fun fetchCommonsPdfs(apiUrl: String, cleanQ: String, page: Int): List<BookItem> {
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
        .addQueryParameter("iiprop", "url|size|mime")
        .addQueryParameter("format", "json")
        .build()

    val body =
      client.newCall(Request.Builder().url(url).get().build()).execute().use { res ->
        if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
        res.body?.string().orEmpty()
      }
    val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    val keys = pages.keys()
    while (keys.hasNext()) {
      val k = keys.next()
      val obj = pages.optJSONObject(k) ?: continue
      val title = obj.optString("title").removePrefix("File:").substringBeforeLast('.').replace('_', ' ').trim()
      val info = obj.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
      val fileUrl = info.optString("url").trim()
      if (!fileUrl.startsWith("http")) continue
      val size = info.optLong("size", 0L).takeIf { it > 0L }
      val descUrl = info.optString("descriptionurl").takeIf { it.startsWith("http") }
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
