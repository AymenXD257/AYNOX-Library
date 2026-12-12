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
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeCancellable
import com.example.core.network.executeWithRetry
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@JsonClass(generateAdapter = true)
data class GutendexResponse(
  val count: Int = 0,
  val next: String? = null,
  val previous: String? = null,
  val results: List<GutendexBook> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class GutendexBook(
  val id: Int,
  val title: String = "",
  val authors: List<GutendexPerson> = emptyList(),
  val subjects: List<String> = emptyList(),
  val bookshelves: List<String> = emptyList(),
  val languages: List<String> = emptyList(),
  @Json(name = "download_count") val downloadCount: Int = 0,
  val formats: Map<String, String> = emptyMap(),
)

@JsonClass(generateAdapter = true)
data class GutendexPerson(
  val name: String = "",
  @Json(name = "birth_year") val birthYear: Int? = null,
  @Json(name = "death_year") val deathYear: Int? = null,
)

class GutendexProvider(
  private val client: OkHttpClient,
  private val moshi: Moshi,
  private val baseUrl: String = "https://gutendex.com/books",
) : BookProvider {

  override val descriptor =
    ProviderDescriptor(
      id = "gutendex",
      name = "Project Gutenberg",
      tier = ProviderTier.FREE,
      tagline = "70,000+ classic public-domain EPUBs & texts",
      supportedLanguages = listOf("en", "fr", "ar", "es", "de"),
      supportsIsbn = false,
      requiresAuth = false,
      authNote = "Public JSON API — no key required",
    )

  private val adapter by lazy { moshi.adapter(GutendexResponse::class.java) }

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
            message = "ISBN search skipped (not indexed by Gutenberg)",
            resultCount = 0,
          ),
      )
    }

    return try {
      val response =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            val urlBuilder = baseUrl.toHttpUrl().newBuilder()
            val trimmed = query.query.trim()
            if (trimmed.isNotEmpty()) {
              if (query.field == SearchField.SUBJECT) {
                urlBuilder.addQueryParameter("topic", trimmed)
              } else {
                urlBuilder.addQueryParameter("search", trimmed)
              }
            }
            if (query.language != LanguageFilter.ALL) {
              urlBuilder.addQueryParameter("languages", query.language.code)
            }
            val sortParam =
              when (query.sortOption) {
                SortOption.RELEVANCE,
                SortOption.MOST_DOWNLOADED,
                SortOption.MOST_VIEWED,
                SortOption.MOST_LIKED,
                SortOption.HIGHEST_RATED,
                SortOption.MOST_CITED,
                SortOption.POPULARITY, -> "popular"
                SortOption.TITLE_ASC, SortOption.AUTHOR_ASC, SortOption.DATE_ASC -> "ascending"
                SortOption.DATE_DESC -> "descending"
              }
            urlBuilder.addQueryParameter("sort", sortParam)
            urlBuilder.addQueryParameter("page", query.page.coerceAtLeast(1).toString())

            val req = Request.Builder().url(urlBuilder.build()).get().build()
            client.newCall(req).executeCancellable { res ->
              if (!res.isSuccessful) {
                throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
              }
              val body = res.body?.string().orEmpty()
              adapter.fromJson(body) ?: GutendexResponse()
            }
          }
        }

      val mapped = response.results.map { book -> mapBook(book) }
      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = mapped,
        hasMore = response.next != null,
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

  private fun mapBook(book: GutendexBook): BookItem {
    val downloads = mutableListOf<BookDownloadOption>()
    val epubUrl =
      book.formats["application/epub+zip"]
        ?: book.formats.entries.firstOrNull { it.key.contains("epub") }?.value
    if (!epubUrl.isNullOrBlank()) {
      downloads +=
        BookDownloadOption(
          format = BookFormat.EPUB,
          url = normalizeHttps(epubUrl),
          mimeType = "application/epub+zip",
          label = "EPUB",
        )
    }
    val txtUrl =
      book.formats["text/plain; charset=utf-8"]
        ?: book.formats["text/plain; charset=us-ascii"]
        ?: book.formats["text/plain"]
    if (!txtUrl.isNullOrBlank()) {
      downloads +=
        BookDownloadOption(
          format = BookFormat.TXT,
          url = normalizeHttps(txtUrl),
          mimeType = "text/plain",
          label = "Plain Text",
        )
    }
    val htmlUrl =
      book.formats["text/html"]
        ?: book.formats["text/html; charset=utf-8"]
        ?: book.formats.entries.firstOrNull { it.key.startsWith("text/html") }?.value
    if (!htmlUrl.isNullOrBlank()) {
      downloads +=
        BookDownloadOption(
          format = BookFormat.HTML,
          url = normalizeHttps(htmlUrl),
          mimeType = "text/html",
          label = "HTML",
        )
    }

    val cover = CoverUrlHelper.normalizeCoverUrl(book.formats["image/jpeg"])
    val authors =
      book.authors.map { person ->
        // Normalize "Austen, Jane" -> "Jane Austen" cleanly
        val parts = person.name.split(",").map { it.trim() }
        if (parts.size == 2 && parts[1].isNotEmpty()) "${parts[1]} ${parts[0]}" else person.name
      }.filter { it.isNotBlank() }

    return BookItem(
      id = "gutendex_${book.id}",
      providerId = descriptor.id,
      providerName = descriptor.name,
      tier = ProviderTier.FREE,
      title = book.title.ifBlank { "Untitled Classic" },
      authors = authors.ifEmpty { listOf("Public Domain Author") },
      subjects = (book.subjects + book.bookshelves).distinct().take(6),
      language = book.languages.firstOrNull() ?: "en",
      coverUrl = cover,
      downloadOptions = downloads,
      previewUrl = "https://www.gutenberg.org/ebooks/${book.id}",
      isFree = true,
      isDrmProtected = false,
      accessLabel = "Public Domain • Free",
      license = "Public Domain (Project Gutenberg)",
      downloadCount = book.downloadCount?.takeIf { it > 0 },
      downloadsSource = if ((book.downloadCount ?: 0) > 0) "Project Gutenberg" else null,
    )
  }

  private fun normalizeHttps(url: String): String =
    if (url.startsWith("http://")) url.replaceFirst("http://", "https://") else url
}
