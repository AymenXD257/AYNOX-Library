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
import com.squareup.moshi.Moshi
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@JsonClass(generateAdapter = true)
data class ArchiveSearchResponse(
  val response: ArchiveDocsPayload? = null,
)

@JsonClass(generateAdapter = true)
data class ArchiveDocsPayload(
  val numFound: Int = 0,
  val start: Int = 0,
  val docs: List<ArchiveDoc> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class ArchiveDoc(
  val identifier: String = "",
  val title: Any? = null,
  val creator: Any? = null,
  val publisher: Any? = null,
  val subject: Any? = null,
  val language: Any? = null,
  val date: String? = null,
  val description: Any? = null,
  val isbn: Any? = null,
  val downloads: Int? = null,
  @Json(name = "num_reviews") val numReviews: Int? = null,
  @Json(name = "avg_rating") val avgRating: Double? = null,
  val format: List<String> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class ArchiveMetadataFilesResponse(
  val result: List<ArchiveFileEntry> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class ArchiveFileEntry(
  val name: String = "",
  val format: String? = null,
)

class InternetArchiveProvider(
  private val client: OkHttpClient,
  private val moshi: Moshi,
  private val searchUrl: String = "https://archive.org/advancedsearch.php",
  private val baseHostUrl: String = "https://archive.org",
) : BookProvider {

  override val descriptor =
    ProviderDescriptor(
      id = "internet_archive",
      name = "Internet Archive",
      tier = ProviderTier.FREE,
      tagline = "Millions of open-access Arabic, English & French PDFs/EPUBs",
      supportedLanguages = listOf("ar", "en", "fr", "es", "de"),
      supportsIsbn = true,
      requiresAuth = false,
      authNote = "Public Advanced Search & Metadata API",
    )

  private val searchAdapter by lazy { moshi.adapter(ArchiveSearchResponse::class.java) }
  private val filesAdapter by lazy { moshi.adapter(ArchiveMetadataFilesResponse::class.java) }

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    return try {
      val response =
        executeWithRetry(descriptor.name) {
          withContext(Dispatchers.IO) {
            val luceneQuery = buildLuceneQuery(query)
            val builder =
              searchUrl.toHttpUrl().newBuilder()
                .addQueryParameter("q", luceneQuery)
                .addQueryParameter("output", "json")
                .addQueryParameter("rows", "20")
                .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
                .addQueryParameter("fl[]", "identifier")
                .addQueryParameter("fl[]", "title")
                .addQueryParameter("fl[]", "creator")
                .addQueryParameter("fl[]", "publisher")
                .addQueryParameter("fl[]", "subject")
                .addQueryParameter("fl[]", "language")
                .addQueryParameter("fl[]", "date")
                .addQueryParameter("fl[]", "description")
                .addQueryParameter("fl[]", "isbn")
                .addQueryParameter("fl[]", "downloads")
                .addQueryParameter("fl[]", "num_reviews")
                .addQueryParameter("fl[]", "avg_rating")
                .addQueryParameter("fl[]", "format")

            val sortField =
              when (query.sortOption) {
                SortOption.RELEVANCE,
                SortOption.MOST_DOWNLOADED,
                SortOption.MOST_VIEWED,
                SortOption.MOST_LIKED,
                SortOption.MOST_CITED,
                SortOption.POPULARITY, -> "downloads desc"
                SortOption.HIGHEST_RATED -> "avg_rating desc"
                SortOption.TITLE_ASC -> "titleSorter asc"
                SortOption.AUTHOR_ASC -> "creatorSorter asc"
                SortOption.DATE_DESC -> "publicdate desc"
                SortOption.DATE_ASC -> "publicdate asc"
              }
            builder.addQueryParameter("sort[]", sortField)

            val req = Request.Builder().url(builder.build()).get().build()
            client.newCall(req).executeCancellable { res ->
              if (!res.isSuccessful) {
                throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
              }
              val body = res.body?.string().orEmpty()
              searchAdapter.fromJson(body) ?: ArchiveSearchResponse()
            }
          }
        }

      val payload = response.response ?: ArchiveDocsPayload()
      val mapped = payload.docs.filter { it.identifier.isNotBlank() }.map { mapDoc(it) }
      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = mapped,
        hasMore = payload.start + mapped.size < payload.numFound,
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

  /**
   * Resolves the real filename inside the Archive.org item via `/metadata/{id}/files`
   * so books whose uploaded PDF/EPUB isn't named `{identifier}.pdf` still download reliably.
   */
  override suspend fun resolveDownloadOption(
    book: BookItem,
    option: BookDownloadOption,
  ): BookDownloadOption {
    val identifier =
      ArchiveMetadataResolver.extractArchiveIdentifier(option.url)
        ?: ArchiveMetadataResolver.extractArchiveIdentifier(book.previewUrl.orEmpty())
        ?: book.id.takeIf { it.startsWith("ia_") }?.removePrefix("ia_")?.takeIf { it.isNotBlank() }
        ?: return option
    return ArchiveMetadataResolver.resolveArchiveOption(
      client = client,
      baseHostUrl = baseHostUrl,
      identifier = identifier,
      option = option,
    )
  }

  private fun buildLuceneQuery(query: SearchQuery): String {
    val parts = mutableListOf("mediatype:(texts)", "-access-restricted-item:true")
    val term = query.query.trim().replace("\"", "")
    if (term.isNotEmpty()) {
      when (query.field) {
        SearchField.ALL -> parts += "($term)"
        SearchField.TITLE -> parts += "title:($term)"
        SearchField.AUTHOR -> parts += "creator:($term)"
        SearchField.ISBN -> parts += "isbn:($term)"
        SearchField.PUBLISHER -> parts += "publisher:($term)"
        SearchField.SUBJECT -> parts += "subject:($term)"
      }
    }
    val langExpr =
      when (query.language) {
        LanguageFilter.ALL -> null
        LanguageFilter.ARABIC -> "(language:(Arabic) OR language:(ara) OR language:(ar))"
        LanguageFilter.ENGLISH -> "(language:(English) OR language:(eng) OR language:(en))"
        LanguageFilter.FRENCH -> "(language:(French) OR language:(fre) OR language:(fra) OR language:(fr))"
        LanguageFilter.SPANISH -> "(language:(Spanish) OR language:(spa) OR language:(es))"
        LanguageFilter.GERMAN -> "(language:(German) OR language:(ger) OR language:(deu) OR language:(de))"
      }
    if (langExpr != null) parts += langExpr
    return parts.joinToString(" AND ")
  }

  private fun mapDoc(doc: ArchiveDoc): BookItem {
    val id = doc.identifier.trim()
    val encodedId = ArchiveMetadataResolver.encodePathSegments(id)
    val host = baseHostUrl.trimEnd('/')
    val formatsLower = doc.format.map { it.lowercase() }
    val downloads = mutableListOf<BookDownloadOption>()
    val hasPlainEpub =
      formatsLower.any { it.contains("epub") && !it.contains("encrypt") && !it.contains("lcp") && !it.contains("drm") }
    val hasPlainPdf =
      formatsLower.any { it.contains("pdf") && !it.contains("encrypt") && !it.contains("drm") }
    if (hasPlainEpub) {
      downloads +=
        BookDownloadOption(
          format = BookFormat.EPUB,
          url = "$host/download/$encodedId/$encodedId.epub",
          mimeType = "application/epub+zip",
          label = "EPUB",
        )
    }
    if (hasPlainPdf || formatsLower.isEmpty()) {
      downloads +=
        BookDownloadOption(
          format = BookFormat.PDF,
          url = "$host/download/$encodedId/$encodedId.pdf",
          mimeType = "application/pdf",
          label = "PDF",
        )
    }

    val isbnList = asStringList(doc.isbn)
    val langs = asStringList(doc.language)
    return BookItem(
      id = "ia_$id",
      providerId = descriptor.id,
      providerName = descriptor.name,
      tier = ProviderTier.FREE,
      title = asString(doc.title).ifBlank { id },
      authors = asStringList(doc.creator).ifEmpty { listOf("Internet Archive Contributor") },
      publisher = asString(doc.publisher).takeIf { it.isNotBlank() },
      isbn10 = isbnList.firstOrNull { it.length == 10 },
      isbn13 = isbnList.firstOrNull { it.length == 13 },
      description = asString(doc.description).takeIf { it.isNotBlank() },
      subjects = asStringList(doc.subject).take(6),
      language = normalizeLang(langs.firstOrNull()),
      publishedDate = doc.date?.take(10),
      coverUrl = CoverUrlHelper.normalizeCoverUrl("$host/services/img/$encodedId"),
      downloadOptions = downloads,
      previewUrl = "$baseHostUrl/details/$id",
      isFree = true,
      isDrmProtected = false,
      accessLabel = "Open Archive • Free",
      license = "Internet Archive Open Text",
      downloadCount = doc.downloads?.takeIf { it > 0 },
      downloadsSource = if ((doc.downloads ?: 0) > 0) "Internet Archive" else null,
      averageRating = doc.avgRating?.takeIf { it > 0.0 },
      ratingsCount = doc.numReviews?.takeIf { it > 0 },
      ratingsSource = if ((doc.avgRating ?: 0.0) > 0.0 || (doc.numReviews ?: 0) > 0) "Internet Archive" else null,
    )
  }

  private fun asString(raw: Any?): String =
    when (raw) {
      is String -> raw
      is List<*> -> raw.firstOrNull()?.toString().orEmpty()
      else -> raw?.toString().orEmpty()
    }

  private fun asStringList(raw: Any?): List<String> =
    when (raw) {
      is String -> listOf(raw)
      is List<*> -> raw.mapNotNull { it?.toString()?.takeIf(String::isNotBlank) }
      else -> emptyList()
    }

  private fun normalizeLang(raw: String?): String {
    val l = raw?.lowercase().orEmpty()
    return when {
      l.contains("arab") || l == "ara" || l == "ar" -> "ar"
      l.contains("fren") || l == "fre" || l == "fra" || l == "fr" -> "fr"
      l.contains("span") || l == "spa" || l == "es" -> "es"
      l.contains("germ") || l == "ger" || l == "deu" || l == "de" -> "de"
      else -> "en"
    }
  }
}
