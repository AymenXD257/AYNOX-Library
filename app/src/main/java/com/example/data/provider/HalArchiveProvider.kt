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
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeCancellable
import com.example.core.network.executeWithRetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class HalSourceConfig(
  val descriptor: ProviderDescriptor,
  val collectionPath: String = "",
  val fixedFilterQuery: String = "submitType_s:file",
  val defaultSubject: String = "Academic Research",
  val defaultLanguage: String = "fr",
  val baseUrl: String = "https://api.archives-ouvertes.fr/search",
)

/**
 * Official CCSD HAL Open Archives REST search client (v3 JSON API) covering
 * open-access French & international books, lecture notes, TEL theses, INRIA, CNRS, and Mathematics.
 */
class HalArchiveProvider(
  private val client: OkHttpClient,
  private val config: HalSourceConfig,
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
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Free open archive"),
      )
    }

    return try {
      val (items, totalFound) =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            val rows = 15
            val start = ((query.page - 1).coerceAtLeast(0)) * rows
            val cleanQ = query.query.trim().ifBlank { "mathematiques OR informatique OR science" }
            val halQ =
              when (query.field) {
                SearchField.TITLE -> "title_t:($cleanQ)"
                SearchField.AUTHOR -> "authFullName_t:($cleanQ)"
                SearchField.SUBJECT -> "domain_s:($cleanQ) OR keyword_t:($cleanQ)"
                else -> cleanQ
              }
            val fqParts = mutableListOf(config.fixedFilterQuery)
            if (query.language != LanguageFilter.ALL) {
              fqParts += "language_s:${query.language.code}"
            }

            val pathSuffix = if (config.collectionPath.isBlank()) "/" else "/${config.collectionPath.trim('/')}/"
            val url =
              "${config.baseUrl.trimEnd('/')}$pathSuffix".toHttpUrl().newBuilder()
                .addQueryParameter("q", halQ)
                .addQueryParameter("fq", fqParts.joinToString(" AND "))
                .addQueryParameter("wt", "json")
                .addQueryParameter("rows", rows.toString())
                .addQueryParameter("start", start.toString())
                .addQueryParameter("fl", "docid,title_s,authFullName_s,fileMain_s,uri_s,language_s,docType_s,producedDateY_i,domain_s")
                .build()

            val req = Request.Builder().url(url).get().build()
            client.newCall(req).executeCancellable { res ->
              if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
              parseHalResponse(res.body?.string().orEmpty(), start + rows)
            }
          }
        }

      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = items,
        hasMore = ((query.page) * 15) < totalFound,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${items.size} open-access documents (${elapsed}ms)",
            resultCount = totalFound,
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
        hasMore = false,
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

  private fun parseHalResponse(json: String, endOffset: Int): Pair<List<BookItem>, Int> {
    val root = JSONObject(json)
    val response = root.optJSONObject("response") ?: return emptyList<BookItem>() to 0
    val numFound = response.optInt("numFound", 0)
    val docs = response.optJSONArray("docs") ?: return emptyList<BookItem>() to numFound
    val out = mutableListOf<BookItem>()
    for (i in 0 until docs.length()) {
      val doc = docs.optJSONObject(i) ?: continue
      val docId = doc.optString("docid").trim()
      val title = extractStringList(doc.opt("title_s")).firstOrNull()?.trim().orEmpty()
      if (title.isBlank()) continue
      val authors = extractStringList(doc.opt("authFullName_s"))
      val fileMain = doc.optString("fileMain_s").trim().takeIf { it.startsWith("http") }
      val uri = doc.optString("uri_s").trim().takeIf { it.startsWith("http") }
      val lang = extractStringList(doc.opt("language_s")).firstOrNull()?.take(2)?.lowercase() ?: config.defaultLanguage
      val year = doc.optInt("producedDateY_i", 0).takeIf { it > 1900 }?.toString()
      val domains = extractStringList(doc.opt("domain_s"))
      val downloadOpts =
        if (fileMain != null) listOf(BookDownloadOption(BookFormat.PDF, fileMain, "application/pdf", "PDF"))
        else emptyList()

      out +=
        BookItem(
          id = "${descriptor.id}_${docId.ifBlank { i.toString() }}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("HAL Open Archive") },
          publisher = descriptor.name,
          subjects = (listOf(config.defaultSubject) + domains).distinct().take(4),
          language = lang,
          publishedDate = year,
          downloadOptions = downloadOpts,
          previewUrl = uri ?: fileMain,
          isFree = true,
          accessLabel = if (downloadOpts.isNotEmpty()) "${descriptor.name} • Open PDF" else "${descriptor.name} • Record",
        )
    }
    return out to numFound
  }

  private fun extractStringList(raw: Any?): List<String> =
    when (raw) {
      is String -> listOf(raw).filter { it.isNotBlank() }
      is JSONArray -> {
        val list = mutableListOf<String>()
        for (i in 0 until raw.length()) {
          val v = raw.optString(i).trim()
          if (v.isNotBlank()) list += v
        }
        list
      }
      else -> emptyList()
    }
}

/**
 * Huma-Num ISIDORE open humanities & social sciences search API adapter.
 */
class IsidoreProvider(
  private val client: OkHttpClient,
  private val baseUrl: String = "https://api.isidore.science/resource/search",
) : BookProvider {

  override val descriptor =
    ProviderDescriptor(
      id = "isidore",
      name = "ISIDORE Humanities",
      tier = ProviderTier.FREE,
      tagline = "CNRS Huma-Num open humanities & social sciences books and theses",
      supportedLanguages = listOf("fr", "en", "es"),
      supportsIsbn = false,
      requiresAuth = false,
      authNote = "No authentication required",
    )

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    if (query.tierScope == ProviderTier.PREMIUM) {
      return ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Free open archive"),
      )
    }

    return try {
      val items =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            val cleanQ = query.query.trim().ifBlank { "histoire" }
            val url =
              baseUrl.toHttpUrl().newBuilder()
                .addQueryParameter("q", cleanQ)
                .addQueryParameter("output", "json")
                .addQueryParameter("replies", "12")
                .build()
            client.newCall(Request.Builder().url(url).get().build()).executeCancellable { res ->
              if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
              parseIsidoreResponse(res.body?.string().orEmpty())
            }
          }
        }
      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = items,
        hasMore = false,
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "${items.size} ISIDORE records (${elapsed}ms)", items.size, elapsed),
      )
    } catch (t: Throwable) {
      val failure = NetworkErrorMapper.map(t, descriptor.name)
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, if (failure.isOfflineOrDns) ProviderStatusState.OFFLINE else ProviderStatusState.ERROR, failure.userMessage, 0, System.currentTimeMillis() - startMs),
      )
    }
  }

  private fun parseIsidoreResponse(json: String): List<BookItem> {
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
    val replies = root.optJSONObject("response")?.optJSONObject("replies")?.optJSONObject("content") ?: return emptyList()
    val rawReply = replies.opt("reply") ?: return emptyList()
    val arr =
      when (rawReply) {
        is JSONArray -> rawReply
        is JSONObject -> JSONArray().apply { put(rawReply) }
        else -> return emptyList()
      }

    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val rec = arr.optJSONObject(i) ?: continue
      val uri = rec.optString("@uri").ifBlank { rec.optString("uri") }
      val meta = rec.optJSONObject("isidore") ?: rec
      val titleObj = meta.opt("title")
      val title = extractText(titleObj).ifBlank { continue }
      val authors = extractAllText(meta.opt("creator")).ifEmpty { listOf("ISIDORE Contributor") }
      val date = extractText(meta.opt("date")).take(10).takeIf { it.isNotBlank() }
      val enrichedUri = extractText(meta.opt("url")).ifBlank { uri }.takeIf { it.startsWith("http") }
      out +=
        BookItem(
          id = "isidore_${(uri.ifBlank { title }).hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors,
          publisher = descriptor.name,
          subjects = listOf("Humanities", "Open Science"),
          language = "fr",
          publishedDate = date,
          previewUrl = enrichedUri,
          isFree = true,
          accessLabel = "ISIDORE • Open Archive",
        )
    }
    return out
  }

  private fun extractText(raw: Any?): String = extractAllText(raw).firstOrNull().orEmpty()

  private fun extractAllText(raw: Any?): List<String> =
    when (raw) {
      is String -> listOf(raw.trim()).filter { it.isNotBlank() }
      is JSONObject -> listOfNotNull(raw.optString("$").ifBlank { raw.optString("content") }.trim().takeIf { it.isNotBlank() })
      is JSONArray -> {
        val out = mutableListOf<String>()
        for (i in 0 until raw.length()) {
          out += extractAllText(raw.opt(i))
        }
        out
      }
      else -> emptyList()
    }
}
