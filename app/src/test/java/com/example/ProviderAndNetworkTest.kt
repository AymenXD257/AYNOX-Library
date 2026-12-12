package com.example

import com.example.core.model.BookFormat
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
import com.example.core.network.NetworkModule
import com.example.data.local.LibraryDao
import com.example.data.local.OpdsServerConfig
import com.example.data.local.RecentSearchEntity
import com.example.data.local.SearchCacheEntity
import com.example.data.provider.AppleBooksProvider
import com.example.data.provider.BookProvider
import com.example.data.provider.GoogleBooksProvider
import com.example.data.provider.GutendexProvider
import com.example.data.provider.InternetArchiveProvider
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.OpenAlexBooksProvider
import com.example.data.provider.OpenLibraryProvider
import com.example.data.repository.BookSearchRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProviderAndNetworkTest {

  private lateinit var server: MockWebServer
  private val moshi = NetworkModule.createMoshi()
  private val client = NetworkModule.createOkHttpClient(5, 5, 5)

  @Before
  fun setup() {
    server = MockWebServer()
    server.start()
  }

  @After
  fun tearDown() {
    server.shutdown()
  }

  @Test
  fun `gutendex parses epub, normalizes https, and handles pagination`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "count": 100,
            "next": "https://gutendex.com/books/?page=2",
            "results": [
              {
                "id": 1342,
                "title": "Pride and Prejudice",
                "authors": [{"name": "Austen, Jane"}],
                "subjects": ["Fiction"],
                "languages": ["en"],
                "formats": {
                  "application/epub+zip": "http://www.gutenberg.org/ebooks/1342.epub3.images",
                  "image/jpeg": "http://www.gutenberg.org/cache/epub/1342/pg1342.cover.medium.jpg"
                }
              }
            ]
          }
          """.trimIndent(),
        ),
    )

    val provider = GutendexProvider(client, moshi, server.url("/books").toString())
    val result = provider.search(SearchQuery("pride", language = LanguageFilter.ENGLISH, page = 1))

    assertEquals(ProviderStatusState.ONLINE, result.status.state)
    assertTrue(result.hasMore)
    assertEquals(1, result.items.size)
    val book = result.items.first()
    assertEquals("Jane Austen", book.primaryAuthor)
    assertEquals("https://www.gutenberg.org/ebooks/1342.epub3.images", book.downloadOptions.first().url)
    assertTrue(book.coverUrl!!.startsWith("https://"))
  }

  @Test
  fun `open library resolves public scans and skips download for borrowable items`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "numFound": 2,
            "start": 0,
            "docs": [
              {
                "key": "/works/OL1W",
                "title": "Public Scan Book",
                "author_name": ["Author One"],
                "isbn": ["9780140449136"],
                "language": ["eng"],
                "ia": ["publicscan1"],
                "public_scan_b": true,
                "ebook_access": "public"
              },
              {
                "key": "/works/OL2W",
                "title": "Borrowable Book",
                "author_name": ["Author Two"],
                "language": ["ara"],
                "ia": ["borrowable1"],
                "public_scan_b": false,
                "ebook_access": "borrowable"
              }
            ]
          }
          """.trimIndent(),
        ),
    )

    val provider = OpenLibraryProvider(client, moshi, server.url("/search.json").toString())
    val res = provider.search(SearchQuery("9780140449136", field = SearchField.ISBN))

    assertEquals(2, res.items.size)
    assertTrue(res.items[0].hasDownloadableFile)
    assertFalse(res.items[1].hasDownloadableFile)
    assertTrue(res.items[1].isRtlLanguage)
    assertTrue(res.items[1].isDrmProtected)
  }

  @Test
  fun `internet archive resolves exact filename via metadata endpoint`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "response": {
              "numFound": 1,
              "start": 0,
              "docs": [
                {
                  "identifier": "muqaddima_ibn_khaldun",
                  "title": "المقدمة",
                  "creator": "ابن خلدون",
                  "language": "Arabic",
                  "format": ["Text PDF"]
                }
              ]
            }
          }
          """.trimIndent(),
        ),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "result": [
              {"name": "muqaddima_original.pdf", "format": "Text PDF"}
            ]
          }
          """.trimIndent(),
        ),
    )

    val base = server.url("").toString().trimEnd('/')
    val provider = InternetArchiveProvider(client, moshi, "$base/advancedsearch.php", base)
    val searchRes = provider.search(SearchQuery("ابن خلدون", language = LanguageFilter.ARABIC))
    assertEquals(1, searchRes.items.size)
    val book = searchRes.items.first()
    assertTrue(book.isRtlLanguage)

    val resolved = provider.resolveDownloadOption(book, book.downloadOptions.first())
    assertTrue(resolved.url.endsWith("/download/muqaddima_ibn_khaldun/muqaddima_original.pdf"))
  }

  @Test
  fun `google books and apple books map paid commercial pricing cleanly`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "totalItems": 1,
            "items": [
              {
                "id": "vol123",
                "volumeInfo": {
                  "title": "Designing Data Systems",
                  "authors": ["Martin Kleppmann"],
                  "language": "en",
                  "industryIdentifiers": [{"type": "ISBN_13", "identifier": "9781449373320"}]
                },
                "saleInfo": {
                  "saleability": "FOR_SALE",
                  "retailPrice": {"amount": 29.99, "currencyCode": "USD"},
                  "buyLink": "https://play.google.com/store/books/details?id=vol123"
                },
                "accessInfo": {
                  "webReaderLink": "https://play.google.com/books/reader?id=vol123"
                }
              }
            ]
          }
          """.trimIndent(),
        ),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "resultCount": 1,
            "results": [
              {
                "trackId": 9988,
                "trackName": "Clean Architecture",
                "artistName": "Robert Martin",
                "formattedPrice": "$19.99",
                "price": 19.99,
                "currency": "USD",
                "trackViewUrl": "https://books.apple.com/book/id9988",
                "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/100x100bb.jpg"
              }
            ]
          }
          """.trimIndent(),
        ),
    )

    val gb = GoogleBooksProvider(client, moshi, server.url("/volumes").toString())
    val gbRes = gb.search(SearchQuery("Data", priceFilter = PriceFilter.PAID_ONLY))
    assertEquals(1, gbRes.items.size)
    assertFalse(gbRes.items.first().isFree)
    assertTrue(gbRes.items.first().isDrmProtected)
    assertEquals("9781449373320", gbRes.items.first().isbn13)

    val ab = AppleBooksProvider(client, moshi, server.url("/search").toString())
    val abRes = ab.search(SearchQuery("Architecture"))
    assertEquals(1, abRes.items.size)
    assertEquals("$19.99", abRes.items.first().formattedPrice)
    assertTrue(abRes.items.first().coverUrl!!.contains("300x300bb"))
  }

  @Test
  fun `opds provider sends basic auth and parses atom feed`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          <?xml version="1.0" encoding="UTF-8"?>
          <feed xmlns="http://www.w3.org/2005/Atom" xmlns:opds="http://opds-spec.org/2010/catalog">
            <entry>
              <id>urn:opds:1</id>
              <title>Modern Arabic Prose</title>
              <author><name>Taha Hussein</name></author>
              <link rel="http://opds-spec.org/acquisition" type="application/epub+zip" href="/books/prose.epub" />
              <opds:price currencycode="USD">9.50</opds:price>
            </entry>
          </feed>
          """.trimIndent(),
        ),
    )

    val provider =
      OpdsPremiumProvider(client) {
        OpdsServerConfig(
          isEnabled = true,
          serverName = "University Press OPDS",
          catalogUrl = server.url("/opds").toString(),
          username = "reader",
          password = "secret",
        )
      }

    val res = provider.search(SearchQuery("Prose"))
    val recorded = server.takeRequest()
    assertTrue(recorded.getHeader("Authorization")!!.startsWith("Basic "))
    assertEquals(1, res.items.size)
    assertEquals(BookFormat.EPUB, res.items.first().downloadOptions.first().format)
    assertEquals("USD 9.50", res.items.first().formattedPrice)
  }

  @Test
  fun `retry interceptor recovers from transient 503 and failing provider does not block healthy ones`() = runTest {
    // First attempt 503, second attempt 200
    server.enqueue(MockResponse().setResponseCode(503))
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody("""{"count": 1, "results": [{"id": 1, "title": "Recovered Book", "authors": [{"name": "A"}]}]}"""),
    )

    val healthyProvider = GutendexProvider(client, moshi, server.url("/books").toString())
    val failingProvider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor("failing", "Broken Server", ProviderTier.FREE, "", listOf("en"), false, false, "")

        override suspend fun search(query: SearchQuery): ProviderSearchResult =
          ProviderSearchResult(
            providerId = "failing",
            providerName = "Broken Server",
            tier = ProviderTier.FREE,
            items = emptyList(),
            status = ProviderStatus("failing", "Broken Server", ProviderTier.FREE, ProviderStatusState.ERROR, "Timeout"),
          )
      }

    val repo = BookSearchRepository(listOf(failingProvider, healthyProvider), NoOpLibraryDao(), moshi)
    val unified = repo.search(SearchQuery("Recovered", sortOption = SortOption.TITLE_ASC), isOnline = true)

    assertEquals(1, unified.books.size)
    assertEquals("Recovered Book", unified.books.first().title)
    assertEquals(2, unified.providerStatuses.size)
    assertEquals(ProviderStatusState.ERROR, unified.providerStatuses[0].state)
    assertEquals(ProviderStatusState.ONLINE, unified.providerStatuses[1].state)
  }

  @Test
  fun `openalex parses open access books and direct pdf links`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "meta": {"count": 1, "page": 1, "per_page": 20},
            "results": [
              {
                "id": "https://openalex.org/W12345",
                "display_name": "Open Access Computing",
                "publication_year": 2024,
                "language": "en",
                "authorships": [{"author": {"display_name": "Ada Lovelace"}}],
                "open_access": {"is_oa": true, "oa_url": "https://example.org/book.pdf"},
                "best_oa_location": {"pdf_url": "https://example.org/book.pdf", "landing_page_url": "https://example.org/book"}
              }
            ]
          }
          """.trimIndent(),
        ),
    )

    val provider = OpenAlexBooksProvider(client, moshi, server.url("/works").toString())
    val res = provider.search(SearchQuery("Computing"))
    assertEquals(1, res.items.size)
    assertEquals(BookFormat.PDF, res.items.first().downloadOptions.first().format)
    assertEquals("Ada Lovelace", res.items.first().primaryAuthor)
  }

  @Test
  fun `search repository filters by publisher, format, availability, and year`() = runTest {
    val provider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor("mixed", "Mixed Catalog", ProviderTier.FREE, "", listOf("en"), false, false, "")

        override suspend fun search(query: SearchQuery): ProviderSearchResult =
          ProviderSearchResult(
            providerId = "mixed",
            providerName = "Mixed Catalog",
            tier = ProviderTier.FREE,
            items =
              listOf(
                com.example.core.model.BookItem(
                  id = "m1",
                  providerId = "mixed",
                  providerName = "Mixed Catalog",
                  tier = ProviderTier.FREE,
                  title = "Modern Kotlin Architecture",
                  authors = listOf("Samir"),
                  publisher = "O'Reilly Media",
                  publishedDate = "2023",
                  downloadOptions = listOf(com.example.core.model.BookDownloadOption(BookFormat.EPUB, "https://example.org/a.epub", "application/epub+zip", "EPUB")),
                ),
                com.example.core.model.BookItem(
                  id = "m2",
                  providerId = "mixed",
                  providerName = "Mixed Catalog",
                  tier = ProviderTier.FREE,
                  title = "Classic Treatise",
                  authors = listOf("Ancient"),
                  publisher = "University Press",
                  publishedDate = "1985",
                  previewUrl = "https://example.org/preview",
                ),
              ),
            status = ProviderStatus("mixed", "Mixed Catalog", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 2),
          )
      }

    val repo = BookSearchRepository(listOf(provider), NoOpLibraryDao(), moshi)
    val res =
      repo.search(
        SearchQuery(
          query = "O'Reilly",
          field = SearchField.PUBLISHER,
          formatFilter = com.example.core.model.FormatFilter.EPUB,
          availabilityFilter = com.example.core.model.AvailabilityFilter.DOWNLOADABLE_ONLY,
          yearFilter = com.example.core.model.YearFilter.RECENT_5_YEARS,
        ),
        isOnline = true,
      )
    assertEquals(1, res.books.size)
    assertEquals("m1", res.books.first().id)
  }

  private class NoOpLibraryDao : LibraryDao {
    override fun observeDownloadedBooks() = flowOf(emptyList<com.example.data.local.DownloadedBookEntity>())
    override suspend fun getDownloadedBooksOnce() = emptyList<com.example.data.local.DownloadedBookEntity>()
    override suspend fun getDownloadedBook(bookId: String) = null
    override suspend fun getDownloadedBookByHash(fileHash: String) = null
    override suspend fun getDownloadedBookBySourceUrl(sourceUrl: String) = null
    override fun observeDownloadedBook(bookId: String) = flowOf(null)
    override suspend fun upsertDownloadedBook(book: com.example.data.local.DownloadedBookEntity) = Unit
    override suspend fun setDownloadedBookFavorite(bookId: String, isFavorite: Boolean) = Unit
    override suspend fun updateReadingStatus(bookId: String, status: String) = Unit
    override suspend fun updateBookSortOrder(bookId: String, sortOrder: Int) = Unit
    override suspend fun setHiddenFromReadingNow(bookId: String, hidden: Boolean) = Unit
    override suspend fun updateReadingProgress(bookId: String, chapterIndex: Int, scrollOffset: Int, pdfPage: Int, totalCount: Int, progress: Float, lastReadAt: Long, isRtl: Boolean) = Unit
    override suspend fun deleteDownloadedBook(bookId: String) = Unit
    override suspend fun countDownloadedBooksByFilePath(path: String) = 0
    override suspend fun countDownloadedBooksByCoverUrl(coverUrl: String) = 0

    override fun observeAllDownloadedFormats() = flowOf(emptyList<com.example.data.local.DownloadedBookFormatEntity>())
    override suspend fun getAllDownloadedFormatsOnce() = emptyList<com.example.data.local.DownloadedBookFormatEntity>()
    override fun observeDownloadedFormatsForBook(bookId: String) = flowOf(emptyList<com.example.data.local.DownloadedBookFormatEntity>())
    override suspend fun getDownloadedFormatsForBook(bookId: String) = emptyList<com.example.data.local.DownloadedBookFormatEntity>()
    override suspend fun getDownloadedFormat(bookId: String, format: String): com.example.data.local.DownloadedBookFormatEntity? = null
    override suspend fun getDownloadedFormatByHash(fileHash: String): com.example.data.local.DownloadedBookFormatEntity? = null
    override suspend fun getDownloadedFormatBySourceUrl(sourceUrl: String): com.example.data.local.DownloadedBookFormatEntity? = null
    override suspend fun upsertDownloadedFormat(entry: com.example.data.local.DownloadedBookFormatEntity) = Unit
    override suspend fun updateFormatReadingProgress(bookId: String, format: String, chapterIndex: Int, scrollOffset: Int, pdfPage: Int, totalCount: Int, progress: Float, lastReadAt: Long, isRtl: Boolean) = Unit
    override suspend fun deleteDownloadedFormat(bookId: String, format: String) = Unit
    override suspend fun deleteAllFormatsForBook(bookId: String) = Unit
    override suspend fun countDownloadedFormatsByFilePath(path: String) = 0

    override fun observeFavorites() = flowOf(emptyList<com.example.data.local.FavoriteBookEntity>())
    override suspend fun getFavoritesOnce() = emptyList<com.example.data.local.FavoriteBookEntity>()
    override suspend fun upsertFavorite(favorite: com.example.data.local.FavoriteBookEntity) = Unit
    override suspend fun deleteFavorite(bookId: String) = Unit
    override suspend fun isFavorite(bookId: String) = false

    override fun observeCollections() = flowOf(emptyList<com.example.data.local.CollectionEntity>())
    override suspend fun getCollectionsOnce() = emptyList<com.example.data.local.CollectionEntity>()
    override suspend fun getCollectionById(id: Long): com.example.data.local.CollectionEntity? = null
    override suspend fun insertCollection(collection: com.example.data.local.CollectionEntity) = 1L
    override suspend fun renameCollection(id: Long, name: String) = Unit
    override suspend fun updateCollectionDetails(
      id: Long,
      name: String,
      colorHex: String,
      coverPresetId: String,
      customCoverPath: String?,
    ) = Unit
    override suspend fun updateCollectionSortOrder(id: Long, sortOrder: Int) = Unit
    override suspend fun deleteCollection(id: Long) = Unit
    override suspend fun deleteCollectionLinksByCollection(collectionId: Long) = Unit
    override fun observeAllCollectionBooks() = flowOf(emptyList<com.example.data.local.CollectionBookEntity>())
    override suspend fun getAllCollectionBooksOnce() = emptyList<com.example.data.local.CollectionBookEntity>()
    override suspend fun getMaxCollectionBookSortOrder(collectionId: Long) = -1
    override suspend fun updateCollectionBookSortOrder(collectionId: Long, bookId: String, sortOrder: Int) = Unit
    override suspend fun addBookToCollection(entry: com.example.data.local.CollectionBookEntity) = Unit
    override suspend fun removeBookFromCollection(collectionId: Long, bookId: String) = Unit
    override suspend fun bulkRemoveBooksFromCollection(collectionId: Long, bookIds: List<String>) = Unit
    override suspend fun removeBookFromAllCollections(bookId: String) = Unit

    override fun observeBookmarks(bookId: String) = flowOf(emptyList<com.example.data.local.BookmarkEntity>())
    override suspend fun getAllBookmarksOnce() = emptyList<com.example.data.local.BookmarkEntity>()
    override suspend fun insertBookmark(bookmark: com.example.data.local.BookmarkEntity) = Unit
    override suspend fun deleteBookmark(id: Long) = Unit

    override fun observeHighlights(bookId: String) = flowOf(emptyList<com.example.data.local.HighlightEntity>())
    override suspend fun getAllHighlightsOnce() = emptyList<com.example.data.local.HighlightEntity>()
    override suspend fun insertHighlight(highlight: com.example.data.local.HighlightEntity) = Unit
    override suspend fun updateHighlight(id: Long, colorKey: String, note: String) = Unit
    override suspend fun deleteHighlight(id: Long) = Unit

    override suspend fun getSearchCache(key: String): SearchCacheEntity? = null
    override suspend fun upsertSearchCache(entry: SearchCacheEntity) = Unit
    override suspend fun pruneExpiredCache(now: Long) = Unit
    override suspend fun pruneSearchCacheToLimit(maxRows: Int) = Unit
    override suspend fun clearAllSearchCache() = Unit

    override fun observeRecentSearches(): Flow<List<RecentSearchEntity>> = flowOf(emptyList())
    override suspend fun upsertRecentSearch(entry: RecentSearchEntity) = Unit
    override suspend fun clearRecentSearches() = Unit

    override fun observeReadingQueue() = flowOf(emptyList<com.example.data.local.ReadingQueueEntity>())
    override suspend fun getReadingQueueOnce() = emptyList<com.example.data.local.ReadingQueueEntity>()
    override suspend fun upsertReadingQueue(entry: com.example.data.local.ReadingQueueEntity) = Unit
    override suspend fun removeFromReadingQueue(bookId: String) = Unit

    override fun observeReadingSessions() = flowOf(emptyList<com.example.data.local.ReadingSessionEntity>())
    override suspend fun insertReadingSession(session: com.example.data.local.ReadingSessionEntity) = Unit
    override suspend fun clearReadingSessions() = Unit

    override fun observeDismissedRecommendations() = flowOf(emptyList<com.example.data.local.DismissedRecommendationEntity>())
    override suspend fun dismissRecommendation(entry: com.example.data.local.DismissedRecommendationEntity) = Unit
    override suspend fun clearDismissedRecommendations() = Unit

    override fun observeCachedBooks() = flowOf(emptyList<com.example.data.local.CachedBookEntity>())
    override fun observeCachedBookCountMeta() = flowOf(emptyList<com.example.data.local.CachedBookCountMeta>())
    override suspend fun getCachedBooksOnce() = emptyList<com.example.data.local.CachedBookEntity>()
    override suspend fun getCachedBook(bookId: String): com.example.data.local.CachedBookEntity? = null
    override suspend fun searchCachedBooks(norm: String) = emptyList<com.example.data.local.CachedBookEntity>()
    override suspend fun upsertCachedBooks(entries: List<com.example.data.local.CachedBookEntity>) = Unit
    override suspend fun pruneCachedBooksToLimit(maxRows: Int) = Unit
    override suspend fun clearCachedBooks() = Unit

    override suspend fun getAiResponseCache(key: String): com.example.data.local.AiResponseCacheEntity? = null
    override suspend fun upsertAiResponseCache(entry: com.example.data.local.AiResponseCacheEntity) = Unit
    override suspend fun pruneExpiredAiCache(now: Long) = Unit
    override suspend fun getAiUsageCounter(dateKey: String): com.example.data.local.AiUsageCounterEntity? = null
    override fun observeAiUsageCounter(dateKey: String) = flowOf(null)
    override suspend fun upsertAiUsageCounter(counter: com.example.data.local.AiUsageCounterEntity) = Unit
    override fun observeAllStudySummaries() = flowOf(emptyList<com.example.data.local.StudySummaryEntity>())
    override fun observeBookSummaries(bookId: String) = flowOf(emptyList<com.example.data.local.StudySummaryEntity>())
    override suspend fun getAllStudySummariesOnce() = emptyList<com.example.data.local.StudySummaryEntity>()
    override suspend fun upsertStudySummary(summary: com.example.data.local.StudySummaryEntity) = Unit
    override suspend fun deleteStudySummary(id: String) = Unit
    override fun observeAllStudyQuizzes() = flowOf(emptyList<com.example.data.local.StudyQuizEntity>())
    override fun observeBookQuizzes(bookId: String) = flowOf(emptyList<com.example.data.local.StudyQuizEntity>())
    override suspend fun getAllStudyQuizzesOnce() = emptyList<com.example.data.local.StudyQuizEntity>()
    override suspend fun upsertStudyQuiz(quiz: com.example.data.local.StudyQuizEntity) = Unit
    override suspend fun updateQuizAttempt(id: String, bestScore: Int, attempts: Int) = Unit
    override suspend fun deleteStudyQuiz(id: String) = Unit
    override fun observeAllFlashcards() = flowOf(emptyList<com.example.data.local.FlashcardEntity>())
    override fun observeBookFlashcards(bookId: String) = flowOf(emptyList<com.example.data.local.FlashcardEntity>())
    override suspend fun getAllFlashcardsOnce() = emptyList<com.example.data.local.FlashcardEntity>()
    override suspend fun upsertFlashcards(cards: List<com.example.data.local.FlashcardEntity>) = Unit
    override suspend fun upsertFlashcard(card: com.example.data.local.FlashcardEntity) = Unit
    override suspend fun deleteFlashcard(id: String) = Unit
    override suspend fun deleteBookFlashcards(bookId: String) = Unit
    override fun observeBookChatMessages(bookId: String) = flowOf(emptyList<com.example.data.local.AiBookMessageEntity>())
    override suspend fun insertBookChatMessage(msg: com.example.data.local.AiBookMessageEntity) = Unit
    override suspend fun clearBookChatMessages(bookId: String) = Unit
    override fun observePendingSyncOps() = flowOf(emptyList<com.example.data.local.SyncPendingOpEntity>())
    override suspend fun getPendingSyncOpsOnce() = emptyList<com.example.data.local.SyncPendingOpEntity>()
    override suspend fun upsertPendingSyncOp(op: com.example.data.local.SyncPendingOpEntity) = Unit
    override suspend fun deletePendingSyncOp(opKey: String) = Unit
    override suspend fun clearPendingSyncOps() = Unit
    override suspend fun getCachedTranslation(cacheKey: String): com.example.data.local.CachedTranslationEntity? = null
    override suspend fun upsertCachedTranslation(entry: com.example.data.local.CachedTranslationEntity) = Unit
    override fun observeTranslationCacheBytes() = flowOf(0L)
    override fun observeTranslationCacheCount() = flowOf(0)
    override suspend fun getTranslationCacheBytesOnce() = 0L
    override suspend fun clearTranslationCacheForBook(bookId: String) = Unit
    override suspend fun clearAllTranslationCache() = Unit
    override fun observeLocalAiModels() = flowOf(emptyList<com.example.data.local.LocalAiModelEntity>())
    override suspend fun getLocalAiModelsOnce() = emptyList<com.example.data.local.LocalAiModelEntity>()
    override suspend fun getLocalAiModel(modelId: String): com.example.data.local.LocalAiModelEntity? = null
    override suspend fun getSelectedLocalAiModel(): com.example.data.local.LocalAiModelEntity? = null
    override suspend fun upsertLocalAiModel(model: com.example.data.local.LocalAiModelEntity) = Unit
    override suspend fun clearSelectedLocalAiModel() = Unit
    override suspend fun markLocalAiModelSelected(modelId: String) = Unit
    override suspend fun deleteLocalAiModel(modelId: String) = Unit
  }
}
