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
import com.example.core.network.executeCancellable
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
  val locations: List<OpenAlexLocation> = emptyList(),
  val concepts: List<OpenAlexConcept> = emptyList(),
  @Json(name = "cited_by_count") val citedByCount: Int? = null,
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
  @Json(name = "is_oa") val isOa: Boolean? = null,
  @Json(name = "pdf_url") val pdfUrl: String? = null,
  @Json(name = "landing_page_url") val landingPageUrl: String? = null,
  val source: OpenAlexSource? = null,
)

@JsonClass(generateAdapter = true)
data class OpenAlexSource(
  val type: String? = null,
  @Json(name = "display_name") val displayName: String? = null,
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
              SortOption.MOST_CITED, SortOption.POPULARITY -> builder.addQueryParameter("sort", "cited_by_count:desc")
              else -> builder.addQueryParameter("sort", "relevance_score:desc")
            }

            val req = Request.Builder().url(builder.build()).get().build()
            client.newCall(req).executeCancellable { res ->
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
    val candidateLocations =
      buildList {
        work.bestOaLocation?.let { add(it) }
        work.locations.forEach { if (it.isOa != false) add(it) }
      }
    val preferredPdfUrl =
      candidateLocations
        .asSequence()
        .mapNotNull { loc ->
          val pdf = loc.pdfUrl?.trim()?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
          if (isBlockedWafPdfHost(pdf)) return@mapNotNull null
          pdf to repositoryPreferenceScore(loc, pdf)
        }
        .sortedByDescending { it.second }
        .map { it.first }
        .firstOrNull()
        ?: work.openAccess?.oaUrl?.trim()?.takeIf {
          it.startsWith("http") && it.endsWith(".pdf", true) && !isBlockedWafPdfHost(it)
        }

    val downloads =
      if (!preferredPdfUrl.isNullOrBlank()) {
        listOf(
          BookDownloadOption(
            format = BookFormat.PDF,
            url = preferredPdfUrl,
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
    val preview =
      work.bestOaLocation?.landingPageUrl?.takeIf { it.startsWith("http") }
        ?: candidateLocations.firstNotNullOfOrNull { it.landingPageUrl?.takeIf { u -> u.startsWith("http") } }
        ?: work.openAccess?.oaUrl?.takeIf { it.startsWith("http") }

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
      previewUrl = preview,
      isFree = true,
      isDrmProtected = false,
      accessLabel = if (downloads.isNotEmpty()) "Open Access • Repository PDF" else "Open Access • Web",
      license = "Open Access Academic Monograph",
      citationsOrReadsCount = work.citedByCount?.takeIf { it > 0 },
      citationsSource = if ((work.citedByCount ?: 0) > 0) "OpenAlex Citations" else null,
    )
  }

  private fun repositoryPreferenceScore(loc: OpenAlexLocation, pdfUrl: String): Int {
    val host = runCatching { pdfUrl.toHttpUrl().host.lowercase() }.getOrDefault("")
    val lower = pdfUrl.lowercase()
    var score = 0
    if (loc.source?.type.equals("repository", ignoreCase = true)) score += 60
    if (OPEN_REPOSITORY_HOST_MARKERS.any { it in host || it in lower }) score += 50
    if (lower.endsWith(".pdf")) score += 10
    return score
  }

  private fun isBlockedWafPdfHost(url: String): Boolean {
    val host = runCatching { url.toHttpUrl().host.lowercase() }.getOrDefault(url.lowercase())
    return BLOCKED_WAF_PDF_HOSTS.any { host == it || host.endsWith(".$it") }
  }

  private companion object {
    val BLOCKED_WAF_PDF_HOSTS =
      setOf(
        "dl.acm.org",
        "biorxiv.org",
        "medrxiv.org",
        "sciencedirect.com",
        "onlinelibrary.wiley.com",
        "tandfonline.com",
        "jstor.org",
        "researchgate.net",
        "academia.edu",
      )

    val OPEN_REPOSITORY_HOST_MARKERS =
      listOf(
        "arxiv.org",
        "hal.science",
        "archives-ouvertes.fr",
        "zenodo.org",
        "europepmc.org",
        "ncbi.nlm.nih.gov/pmc",
        "library.oapen.org",
        "doabooks.org",
        "osf.io",
        "biblio.ugent.be",
        "core.ac.uk",
        "dspace",
        "eprints",
        "handle.net",
      )
  }
}
