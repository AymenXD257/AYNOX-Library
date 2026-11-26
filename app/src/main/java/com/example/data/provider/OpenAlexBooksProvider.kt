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
import com.example.core.model.SortOption
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeWithRetry
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@JsonClass(generateAdapter = true)
data class OpenAlexResponse(
  val meta: OpenAlexMeta? = null,
  val results: List<OpenAlexWork> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OpenAlexMeta(
  val count: Int = 0,
  val page: Int = 1,
  @Json(name = "per_page") val perPage: Int = 20,
)

@JsonClass(generateAdapter = true)
data class OpenAlexWork(
  val id: String = "",
  val title: String? = null,
  @Json(name = "display_name") val displayName: String? = null,
  @Json(name = "publication_year") val publicationYear: Int? = null,
  val language: String? = null,
  val authorships: List<OpenAlexAuthorship> = emptyList(),
  @Json(name = "open_access") val openAccess: OpenAlexOa? = null,
  @Json(name = "best_oa_location") val bestOaLocation: OpenAlexLocation? = null,
  val concepts: List<OpenAlexConcept> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OpenAlexAuthorship(
  val author: OpenAlexAuthor? = null,
)

@JsonClass(generateAdapter = true)
data class OpenAlexAuthor(
  @Json(name = "display_name") val displayName: String? = null,
)

@JsonClass(generateAdapter = true)
data class OpenAlexOa(
  @Json(name = "is_oa") val isOa: Boolean = false,
  @Json(name = "oa_url") val oaUrl: String? = null,
)

@JsonClass(generateAdapter = true)
data class OpenAlexLocation(
  @Json(name = "pdf_url") val pdfUrl: String? = null,
  @Json(name = "landing_page_url") val landingPageUrl: String? = null,
)

@JsonClass(generateAdapter = true)
data class OpenAlexConcept(
  @Json(name = "display_name") val displayName: String? = null,
)

class OpenAlexBooksProvider(
  private val client: OkHttpClient,
  private val moshi: Moshi,
  private val baseUrl: String = "https://api.openalex.org/works",
) : BookProvider {

  override val descriptor =
    ProviderDescriptor(
      id = "openalex_books",
      name = "OpenAlex Open Books",
      tier = ProviderTier.FREE,
      tagline = "Open-access academic books & monographs with direct PDF links",
      supportedLanguages = listOf("ar", "en", "fr", "es", "de"),
      supportsIsbn = false,
      requiresAuth = false,
      authNote = "Public OpenAlex REST API — no key required",
    )

  private val adapter by lazy { moshi.adapter(OpenAlexResponse::class.java) }

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    if (query.field == SearchField.ISBN) {
      return ProviderSearchResult(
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
            state = ProviderStatusState.ONLINE,
            message = "ISBN search not indexed on OpenAlex",
            resultCount = 0,
          ),
      )
    }

    return try {
      val response =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            val filters = mutableListOf("is_oa:true", "type:book")
            if (query.language != LanguageFilter.ALL) {
              filters += "language:${query.language.code}"
            }
            val term = query.query.trim().ifBlank { "history" }
            val builder =
              baseUrl.toHttpUrl().newBuilder()
                .addQueryParameter("filter", filters.joinToString(","))
                .addQueryParameter("search", term)
                .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
                .addQueryParameter("per-page", "20")

            when (query.sortOption) {
              SortOption.DATE_DESC -> builder.addQueryParameter("sort", "publication_year:desc")
              SortOption.TITLE_ASC -> builder.addQueryParameter("sort", "display_name:asc")
              SortOption.POPULARITY -> builder.addQueryParameter("sort", "cited_by_count:desc")
              else -> builder.addQueryParameter("sort", "relevance_score:desc")
            }

            val req = Request.Builder().url(builder.build()).get().build()
            client.newCall(req).execute().use { res ->
              if (!res.isSuccessful) {
                throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
              }
              val body = res.body?.string().orEmpty()
              adapter.fromJson(body) ?: OpenAlexResponse()
            }
          }
        }

      val mapped = response.results.map { mapWork(it) }
      val elapsed = System.currentTimeMillis() - startMs
      val total = response.meta?.count ?: mapped.size
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = mapped,
        hasMore = query.page * 20 < total,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${mapped.size} results (${elapsed}ms)",
            resultCount = mapped.size,
            latencyMs = elapsed,
          ),
      )
    } catch (t: Throwable) {
      val failure = NetworkErrorMapper.map(t, descriptor.name)
      val state =
        when {
          failure.isRateLimit -> ProviderStatusState.RATE_LIMITED
          failure.isOfflineOrDns -> ProviderStatusState.OFFLINE
          else -> ProviderStatusState.ERROR
        }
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
            state = state,
            message = failure.userMessage,
            latencyMs = System.currentTimeMillis() - startMs,
          ),
      )
    }
  }

  private fun mapWork(work: OpenAlexWork): BookItem {
    val pdfUrl = work.bestOaLocation?.pdfUrl ?: work.openAccess?.oaUrl?.takeIf { it.endsWith(".pdf", true) }
    val downloads =
      if (!pdfUrl.isNullOrBlank()) {
        listOf(
          BookDownloadOption(
            format = BookFormat.PDF,
            url = pdfUrl,
            mimeType = "application/pdf",
            label = "PDF",
          ),
        )
      } else {
        emptyList()
      }

    val authors = work.authorships.mapNotNull { it.author?.displayName }.filter { it.isNotBlank() }
    val title = (work.title ?: work.displayName ?: "Open Access Book").trim()
    val shortId = work.id.substringAfterLast('/').ifBlank { title.hashCode().toString() }

    return BookItem(
      id = "oa_$shortId",
      providerId = descriptor.id,
      providerName = descriptor.name,
      tier = ProviderTier.FREE,
      title = title,
      authors = authors.ifEmpty { listOf("Academic Author") },
      subjects = work.concepts.mapNotNull { it.displayName }.take(5),
      language = work.language ?: "en",
      publishedDate = work.publicationYear?.toString(),
      downloadOptions = downloads,
      previewUrl = work.bestOaLocation?.landingPageUrl ?: work.openAccess?.oaUrl,
      isFree = true,
      isDrmProtected = false,
      accessLabel = if (downloads.isNotEmpty()) "Open Access • Free PDF" else "Open Access • Web",
      license = "Open Access Academic Monograph",
    )
  }
}
