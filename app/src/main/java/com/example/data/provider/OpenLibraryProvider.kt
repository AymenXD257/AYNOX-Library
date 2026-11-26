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
data class OpenLibrarySearchResponse(
  val numFound: Int = 0,
  val start: Int = 0,
  val docs: List<OpenLibraryDoc> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OpenLibraryDoc(
  val key: String = "",
  val title: String = "",
  val subtitle: String? = null,
  @Json(name = "author_name") val authorName: List<String> = emptyList(),
  val publisher: List<String> = emptyList(),
  val isbn: List<String> = emptyList(),
  val subject: List<String> = emptyList(),
  val language: List<String> = emptyList(),
  @Json(name = "first_publish_year") val firstPublishYear: Int? = null,
  @Json(name = "number_of_pages_median") val numberOfPagesMedian: Int? = null,
  @Json(name = "edition_count") val editionCount: Int? = null,
  @Json(name = "cover_i") val coverId: Long? = null,
  val ia: List<String> = emptyList(),
  @Json(name = "ebook_access") val ebookAccess: String? = null,
  @Json(name = "public_scan_b") val publicScan: Boolean? = null,
)

class OpenLibraryProvider(
  private val client: OkHttpClient,
  private val moshi: Moshi,
  private val baseUrl: String = "https://openlibrary.org/search.json",
  private val archiveBaseUrl: String = "https://archive.org",
) : BookProvider {

  override val descriptor =
    ProviderDescriptor(
      id = "open_library",
      name = "Open Library",
      tier = ProviderTier.FREE,
      tagline = "Open catalog with ISBN search, covers & public scans",
      supportedLanguages = listOf("ar", "en", "fr", "es", "de"),
      supportsIsbn = true,
      requiresAuth = false,
      authNote = "Public Search API — no key required",
    )

  private val adapter by lazy { moshi.adapter(OpenLibrarySearchResponse::class.java) }

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    return try {
      val response =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            val builder = baseUrl.toHttpUrl().newBuilder()
            val trimmed = query.query.trim().ifBlank { "literature" }
            when (query.field) {
              SearchField.ALL -> builder.addQueryParameter("q", trimmed)
              SearchField.TITLE -> builder.addQueryParameter("title", trimmed)
              SearchField.AUTHOR -> builder.addQueryParameter("author", trimmed)
              SearchField.ISBN -> builder.addQueryParameter("isbn", trimmed.filter { it.isDigit() || it == 'X' || it == 'x' }.ifBlank { trimmed })
              SearchField.PUBLISHER -> builder.addQueryParameter("publisher", trimmed)
              SearchField.SUBJECT -> builder.addQueryParameter("subject", trimmed)
            }
            if (query.language != LanguageFilter.ALL) {
              builder.addQueryParameter("language", query.language.iso6392)
            }
            when (query.sortOption) {
              SortOption.DATE_DESC -> builder.addQueryParameter("sort", "new")
              SortOption.DATE_ASC -> builder.addQueryParameter("sort", "old")
              SortOption.TITLE_ASC -> builder.addQueryParameter("sort", "title")
              SortOption.POPULARITY -> builder.addQueryParameter("sort", "editions")
              SortOption.RELEVANCE, SortOption.AUTHOR_ASC -> Unit
            }
            builder.addQueryParameter("page", query.page.coerceAtLeast(1).toString())
            builder.addQueryParameter("limit", "20")
            builder.addQueryParameter(
              "fields",
              "key,title,subtitle,author_name,publisher,isbn,subject,language,first_publish_year,number_of_pages_median,edition_count,cover_i,ia,ebook_access,public_scan_b",
            )

            val req = Request.Builder().url(builder.build()).get().build()
            client.newCall(req).execute().use { res ->
              if (!res.isSuccessful) {
                throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
              }
              val body = res.body?.string().orEmpty()
              adapter.fromJson(body) ?: OpenLibrarySearchResponse()
            }
          }
        }

      val mapped = response.docs.map { doc -> mapDoc(doc) }
      val elapsed = System.currentTimeMillis() - startMs
      val hasMore = response.start + mapped.size < response.numFound
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = mapped,
        hasMore = hasMore,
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

  override suspend fun resolveDownloadOption(
    book: BookItem,
    option: BookDownloadOption,
  ): BookDownloadOption {
    val iaId = ArchiveMetadataResolver.extractArchiveIdentifier(option.url) ?: return option
    return ArchiveMetadataResolver.resolveArchiveOption(
      client = client,
      baseHostUrl = archiveBaseUrl,
      identifier = iaId,
      option = option,
    )
  }

  private fun mapDoc(doc: OpenLibraryDoc): BookItem {
    val downloads = mutableListOf<BookDownloadOption>()
    val iaId = doc.ia.firstOrNull()?.takeIf { it.isNotBlank() }
    val isPublicDownloadable = doc.publicScan == true || doc.ebookAccess == "public"

    if (isPublicDownloadable && iaId != null) {
      val host = archiveBaseUrl.trimEnd('/')
      downloads +=
        BookDownloadOption(
          format = BookFormat.EPUB,
          url = "$host/download/$iaId/$iaId.epub",
          mimeType = "application/epub+zip",
          label = "EPUB (IA)",
        )
      downloads +=
        BookDownloadOption(
          format = BookFormat.PDF,
          url = "$host/download/$iaId/$iaId.pdf",
          mimeType = "application/pdf",
          label = "PDF (IA)",
        )
    }

    val isbn13 = doc.isbn.firstOrNull { it.length == 13 }
    val isbn10 = doc.isbn.firstOrNull { it.length == 10 }
    val coverUrl = doc.coverId?.let { "https://covers.openlibrary.org/b/id/$it-M.jpg" }
    val previewUrl = if (doc.key.isNotBlank()) "https://openlibrary.org${doc.key}" else null

    val accessLabel =
      when {
        isPublicDownloadable && iaId != null -> "Public Scan • Free Download"
        doc.ebookAccess == "borrowable" -> "Open Library Borrow (Web)"
        else -> "Catalog Metadata & Preview"
      }

    return BookItem(
      id = "ol_${doc.key.trimStart('/').replace('/', '_')}",
      providerId = descriptor.id,
      providerName = descriptor.name,
      tier = ProviderTier.FREE,
      title = doc.title.ifBlank { "Untitled Edition" },
      subtitle = doc.subtitle?.takeIf { it.isNotBlank() },
      authors = doc.authorName.ifEmpty { listOf("Unknown Author") },
      publisher = doc.publisher.firstOrNull()?.takeIf { it.isNotBlank() },
      isbn10 = isbn10,
      isbn13 = isbn13,
      subjects = doc.subject.take(6),
      language = normalizeLang(doc.language.firstOrNull()),
      publishedDate = doc.firstPublishYear?.toString(),
      pageCount = doc.numberOfPagesMedian,
      coverUrl = coverUrl,
      downloadOptions = downloads,
      previewUrl = previewUrl,
      isFree = true,
      isDrmProtected = doc.ebookAccess == "borrowable",
      accessLabel = accessLabel,
      license = if (isPublicDownloadable) "Public Domain / Open Scan" else "Open Library Lending",
      downloadCount = doc.editionCount,
    )
  }

  private fun normalizeLang(iso6392: String?): String =
    when (iso6392?.lowercase()) {
      "ara" -> "ar"
      "eng" -> "en"
      "fre", "fra" -> "fr"
      "spa" -> "es"
      "ger", "deu" -> "de"
      else -> iso6392?.take(2)?.lowercase() ?: "en"
    }
}
