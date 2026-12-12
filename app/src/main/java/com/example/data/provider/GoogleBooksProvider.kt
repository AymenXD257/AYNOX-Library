package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.PriceFilter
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
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.text.NumberFormat
import java.util.Currency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@JsonClass(generateAdapter = true)
data class GoogleBooksResponse(
  val totalItems: Int = 0,
  val items: List<GoogleVolume> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class GoogleVolume(
  val id: String = "",
  val volumeInfo: GoogleVolumeInfo? = null,
  val saleInfo: GoogleSaleInfo? = null,
  val accessInfo: GoogleAccessInfo? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleVolumeInfo(
  val title: String = "",
  val subtitle: String? = null,
  val authors: List<String> = emptyList(),
  val publisher: String? = null,
  val publishedDate: String? = null,
  val description: String? = null,
  val industryIdentifiers: List<GoogleIndustryId> = emptyList(),
  val pageCount: Int? = null,
  val categories: List<String> = emptyList(),
  val imageLinks: GoogleImageLinks? = null,
  val language: String? = null,
  val previewLink: String? = null,
  val infoLink: String? = null,
  val averageRating: Double? = null,
  val ratingsCount: Int? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleIndustryId(
  val type: String = "",
  val identifier: String = "",
)

@JsonClass(generateAdapter = true)
data class GoogleImageLinks(
  val smallThumbnail: String? = null,
  val thumbnail: String? = null,
  val small: String? = null,
  val medium: String? = null,
  val large: String? = null,
  val extraLarge: String? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleSaleInfo(
  val saleability: String? = null,
  val isEbook: Boolean? = null,
  val listPrice: GooglePrice? = null,
  val retailPrice: GooglePrice? = null,
  val buyLink: String? = null,
)

@JsonClass(generateAdapter = true)
data class GooglePrice(
  val amount: Double? = null,
  val currencyCode: String? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleAccessInfo(
  val viewability: String? = null,
  val epub: GoogleFormatAccess? = null,
  val pdf: GoogleFormatAccess? = null,
  val webReaderLink: String? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleFormatAccess(
  val isAvailable: Boolean = false,
  val downloadLink: String? = null,
)

class GoogleBooksProvider(
  private val client: OkHttpClient,
  private val moshi: Moshi,
  private val baseUrl: String = "https://www.googleapis.com/books/v1/volumes",
) : BookProvider {

  override val descriptor =
    ProviderDescriptor(
      id = "google_books",
      name = "Google Books Store",
      tier = ProviderTier.PREMIUM,
      tagline = "Commercial ebooks, retail pricing, previews & official store links",
      supportedLanguages = listOf("ar", "en", "fr", "es", "de"),
      supportsIsbn = true,
      requiresAuth = false,
      authNote = "Official Google Books Volumes API — purchases via Google Play Books",
    )

  private val adapter by lazy { moshi.adapter(GoogleBooksResponse::class.java) }

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    return try {
      val response =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            val rawTerm = query.query.trim().ifBlank { "bestsellers" }
            val qParam =
              when (query.field) {
                SearchField.ALL -> rawTerm
                SearchField.TITLE -> "intitle:$rawTerm"
                SearchField.AUTHOR -> "inauthor:$rawTerm"
                SearchField.ISBN -> "isbn:${rawTerm.filter { it.isDigit() || it == 'X' || it == 'x' }.ifBlank { rawTerm }}"
                SearchField.PUBLISHER -> "inpublisher:$rawTerm"
                SearchField.SUBJECT -> "subject:$rawTerm"
              }
            val startIndex = (query.page.coerceAtLeast(1) - 1) * 20
            val builder =
              baseUrl.toHttpUrl().newBuilder()
                .addQueryParameter("q", qParam)
                .addQueryParameter("startIndex", startIndex.toString())
                .addQueryParameter("maxResults", "20")
                .addQueryParameter("printType", "books")

            when (query.priceFilter) {
              PriceFilter.PAID_ONLY -> builder.addQueryParameter("filter", "paid-ebooks")
              PriceFilter.FREE_ONLY -> builder.addQueryParameter("filter", "free-ebooks")
              PriceFilter.ALL -> builder.addQueryParameter("filter", "ebooks")
            }
            if (query.language != LanguageFilter.ALL) {
              builder.addQueryParameter("langRestrict", query.language.code)
            }
            if (query.sortOption == SortOption.DATE_DESC) {
              builder.addQueryParameter("orderBy", "newest")
            } else {
              builder.addQueryParameter("orderBy", "relevance")
            }

            val req = Request.Builder().url(builder.build()).get().build()
            client.newCall(req).executeCancellable { res ->
              if (!res.isSuccessful) {
                throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
              }
              val body = res.body?.string().orEmpty()
              adapter.fromJson(body) ?: GoogleBooksResponse()
            }
          }
        }

      val mapped = response.items.map { mapVolume(it) }
      val elapsed = System.currentTimeMillis() - startMs
      val startIndex = (query.page.coerceAtLeast(1) - 1) * 20
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = mapped,
        hasMore = startIndex + mapped.size < response.totalItems && mapped.isNotEmpty(),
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

  private fun mapVolume(vol: GoogleVolume): BookItem {
    val info = vol.volumeInfo
    val sale = vol.saleInfo
    val access = vol.accessInfo
    val isForSale = sale?.saleability == "FOR_SALE" || sale?.saleability == "FOR_SALE_AND_RENTAL"
    val isFree = sale?.saleability == "FREE" || (!isForSale && (access?.epub?.downloadLink != null || access?.pdf?.downloadLink != null))

    val priceObj = sale?.retailPrice ?: sale?.listPrice
    val formattedPrice =
      if (priceObj?.amount != null && !priceObj.currencyCode.isNullOrBlank()) {
        formatCurrency(priceObj.amount, priceObj.currencyCode)
      } else if (sale?.saleability == "FREE") {
        "Free"
      } else {
        null
      }

    val downloads = mutableListOf<BookDownloadOption>()
    val epubDownload = access?.epub?.takeIf { it.isAvailable && !it.downloadLink.isNullOrBlank() }?.downloadLink
    if (epubDownload != null) {
      downloads +=
        BookDownloadOption(
          format = BookFormat.EPUB,
          url = normalizeHttps(epubDownload),
          mimeType = "application/epub+zip",
          label = "EPUB",
        )
    }
    val pdfDownload = access?.pdf?.takeIf { it.isAvailable && !it.downloadLink.isNullOrBlank() }?.downloadLink
    if (pdfDownload != null) {
      downloads +=
        BookDownloadOption(
          format = BookFormat.PDF,
          url = normalizeHttps(pdfDownload),
          mimeType = "application/pdf",
          label = "PDF",
        )
    }

    val isbn13 = info?.industryIdentifiers?.firstOrNull { it.type == "ISBN_13" }?.identifier
    val isbn10 = info?.industryIdentifiers?.firstOrNull { it.type == "ISBN_10" }?.identifier
    val links = info?.imageLinks
    val cover =
      com.example.core.network.CoverUrlHelper.selectBestCoverUrl(
        listOf(links?.medium, links?.small, links?.thumbnail, links?.large, links?.smallThumbnail, links?.extraLarge),
      )

    val accessLabel =
      when {
        isForSale -> "Commercial • ${formattedPrice ?: "Paid Edition"}"
        downloads.isNotEmpty() -> "Google Books • Free Download"
        else -> "Google Books Preview"
      }

    return BookItem(
      id = "gb_${vol.id}",
      providerId = descriptor.id,
      providerName = descriptor.name,
      tier = ProviderTier.PREMIUM,
      title = info?.title?.ifBlank { "Untitled Volume" } ?: "Untitled Volume",
      subtitle = info?.subtitle?.takeIf { it.isNotBlank() },
      authors = info?.authors?.ifEmpty { listOf("Unknown Author") } ?: listOf("Unknown Author"),
      publisher = info?.publisher?.takeIf { it.isNotBlank() },
      isbn10 = isbn10,
      isbn13 = isbn13,
      description = info?.description,
      subjects = info?.categories.orEmpty(),
      language = info?.language ?: "en",
      publishedDate = info?.publishedDate,
      pageCount = info?.pageCount,
      coverUrl = cover,
      downloadOptions = downloads,
      previewUrl = (access?.webReaderLink ?: info?.previewLink ?: info?.infoLink)?.let(::normalizeHttps),
      buyUrl = sale?.buyLink?.let(::normalizeHttps),
      formattedPrice = formattedPrice,
      currency = priceObj?.currencyCode,
      isFree = isFree,
      isDrmProtected = isForSale,
      accessLabel = accessLabel,
      license = if (isForSale) "Commercial Storefront (DRM)" else "Google Books Public/Free",
      averageRating = info?.averageRating?.takeIf { it > 0.0 },
      ratingsCount = info?.ratingsCount?.takeIf { it > 0 },
      ratingsSource =
        if ((info?.averageRating ?: 0.0) > 0.0 || (info?.ratingsCount ?: 0) > 0) {
          "Google Books"
        } else {
          null
        },
    )
  }

  private fun formatCurrency(amount: Double, currencyCode: String): String =
    try {
      val nf = NumberFormat.getCurrencyInstance()
      nf.currency = Currency.getInstance(currencyCode)
      nf.format(amount)
    } catch (_: Exception) {
      "$currencyCode $amount"
    }

  private fun normalizeHttps(url: String): String =
    if (url.startsWith("http://")) url.replaceFirst("http://", "https://") else url
}
