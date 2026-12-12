package com.example.data.provider

import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.PriceFilter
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
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@JsonClass(generateAdapter = true)
data class AppleBooksResponse(
  val resultCount: Int = 0,
  val results: List<AppleBookEntry> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class AppleBookEntry(
  val trackId: Long = 0L,
  val trackName: String = "",
  val artistName: String = "",
  val formattedPrice: String? = null,
  val price: Double? = null,
  val currency: String? = null,
  val trackViewUrl: String? = null,
  val artworkUrl100: String? = null,
  val artworkUrl60: String? = null,
  val genres: List<String> = emptyList(),
  val releaseDate: String? = null,
  val description: String? = null,
  val averageUserRating: Double? = null,
  val userRatingCount: Int? = null,
  val averageUserRatingForCurrentVersion: Double? = null,
  val userRatingCountForCurrentVersion: Int? = null,
)

class AppleBooksProvider(
  private val client: OkHttpClient,
  private val moshi: Moshi,
  private val baseUrl: String = "https://itunes.apple.com/search",
) : BookProvider {

  override val descriptor =
    ProviderDescriptor(
      id = "apple_books",
      name = "Apple Books Store",
      tier = ProviderTier.PREMIUM,
      tagline = "Commercial ebooks catalog with storefront pricing & metadata",
      supportedLanguages = listOf("ar", "en", "fr", "es", "de"),
      supportsIsbn = true,
      requiresAuth = false,
      authNote = "Public iTunes Search API — purchases handled in Apple Books storefront",
    )

  private val adapter by lazy { moshi.adapter(AppleBooksResponse::class.java) }

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    return try {
      val response =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            val term = query.query.trim().ifBlank { "philosophy" }
            val country =
              when (query.language) {
                LanguageFilter.ARABIC -> "SA"
                LanguageFilter.FRENCH -> "FR"
                LanguageFilter.SPANISH -> "ES"
                LanguageFilter.GERMAN -> "DE"
                else -> "US"
              }
            val builder =
              baseUrl.toHttpUrl().newBuilder()
                .addQueryParameter("term", term)
                .addQueryParameter("media", "ebook")
                .addQueryParameter("country", country)
                .addQueryParameter("limit", "20")

            val req = Request.Builder().url(builder.build()).get().build()
            client.newCall(req).executeCancellable { res ->
              if (!res.isSuccessful) {
                throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
              }
              val body = res.body?.string().orEmpty()
              adapter.fromJson(body) ?: AppleBooksResponse()
            }
          }
        }

      val mapped =
        response.results
          .map { entry -> mapEntry(entry, query.language) }
          .filter { book ->
            when (query.priceFilter) {
              PriceFilter.ALL -> true
              PriceFilter.FREE_ONLY -> book.isFree
              PriceFilter.PAID_ONLY -> !book.isFree
            }
          }

      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = mapped,
        hasMore = false,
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

  private fun mapEntry(entry: AppleBookEntry, langHint: LanguageFilter): BookItem {
    val isFree = (entry.price ?: 0.0) <= 0.0 || entry.formattedPrice.equals("Free", ignoreCase = true)
    val cover =
      CoverUrlHelper.selectBestCoverUrl(
        candidates =
          listOfNotNull(entry.artworkUrl100, entry.artworkUrl60).map { raw ->
            raw
              .replace("100x100bb", "300x300bb", ignoreCase = true)
              .replace("60x60bb", "300x300bb", ignoreCase = true)
          },
      )
    val detectedLang =
      when {
        BookItem.containsArabicScript(entry.trackName) -> "ar"
        langHint != LanguageFilter.ALL -> langHint.code
        else -> "en"
      }

    val avgRating =
      (entry.averageUserRating ?: entry.averageUserRatingForCurrentVersion)?.takeIf { it > 0.0 }
    val ratingCnt =
      (entry.userRatingCount ?: entry.userRatingCountForCurrentVersion)?.takeIf { it > 0 }

    return BookItem(
      id = "apple_${entry.trackId}",
      providerId = descriptor.id,
      providerName = descriptor.name,
      tier = ProviderTier.PREMIUM,
      title = entry.trackName.ifBlank { "Apple Books Edition" },
      authors = listOf(entry.artistName.ifBlank { "Unknown Author" }),
      description = cleanHtml(entry.description),
      subjects = entry.genres.take(5),
      language = detectedLang,
      publishedDate = entry.releaseDate?.take(10),
      coverUrl = cover,
      downloadOptions = emptyList(), // Apple Books store items are DRM-protected; open official storefront
      previewUrl = entry.trackViewUrl,
      buyUrl = entry.trackViewUrl,
      formattedPrice = entry.formattedPrice ?: if (isFree) "Free" else "Paid",
      currency = entry.currency,
      isFree = isFree,
      isDrmProtected = !isFree,
      accessLabel =
        if (isFree) "Apple Books Store • Free"
        else "Apple Books • ${entry.formattedPrice ?: "Commercial"}",
      averageRating = avgRating,
      ratingsCount = ratingCnt,
      ratingsSource = if (avgRating != null || ratingCnt != null) "Apple Books" else null,
    )
  }

  private fun cleanHtml(raw: String?): String? =
    raw
      ?.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
      ?.replace(Regex("<[^>]+>"), "")
      ?.trim()
      ?.takeIf { it.isNotBlank() }
}
