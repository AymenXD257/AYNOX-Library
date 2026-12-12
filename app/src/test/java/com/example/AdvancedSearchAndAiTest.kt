package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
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
import com.example.core.model.SortOption
import com.example.core.network.NetworkModule
import com.example.core.recommendation.RecommendationEngine
import com.example.core.recommendation.UserTasteProfile
import com.example.core.search.DuplicateAndComparisonHelper
import com.example.core.search.SearchRanker
import com.example.core.search.SearchTextNormalizer
import com.example.core.search.UserSearchSignals
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.CachedBookEntity
import com.example.data.local.CollectionBookEntity
import com.example.data.local.CollectionEntity
import com.example.data.local.DismissedRecommendationEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FavoriteBookEntity
import com.example.data.local.LibraryDao
import com.example.data.local.ReadingQueueEntity
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.ReadingStatus
import com.example.data.local.RecentSearchEntity
import com.example.data.local.SearchCacheEntity
import com.example.data.provider.BookProvider
import com.example.data.repository.AiAssistantClient
import com.example.data.repository.AiAssistantRepository
import com.example.data.repository.AiUserContext
import com.example.data.repository.BookSearchRepository
import com.example.reader.BookPaginationHelper
import com.example.reader.ParsedBookDocument
import com.example.reader.ReaderChapter
import com.example.reader.ReaderParagraph
import com.example.ui.viewmodel.ReadingDashboardStats
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class AdvancedSearchAndAiUnitTest {

  private val moshi = NetworkModule.createMoshi()

  @Test
  fun `normalizer strips arabic tashkeel, tatweel, letter variants, and french accents`() {
    val arabicVariant1 = SearchTextNormalizer.normalize("المُـقَـدِّمَـةُ لأِبْنِ خَلْدُونَ")
    val arabicVariant2 = SearchTextNormalizer.normalize("المقدمه لابني خلدون")
    assertTrue(SearchTextNormalizer.containsNormalized("مُقَدِّمَةُ ابْنِ خَلْدُونَ", "مقدمه ابن خلدون"))
    assertFalse(arabicVariant1.contains("ـ"))
    assertEquals("المدرسه", SearchTextNormalizer.normalize("الْمَدْرَسَةُ"))

    val french = SearchTextNormalizer.normalize("L'Étranger — Café & Philosophie")
    assertEquals("l etranger cafe philosophie", french)
    assertEquals("مقدمه", SearchTextNormalizer.normalize("مُقَدِّمَة"))
    assertTrue(arabicVariant2.isNotEmpty())
  }

  @Test
  fun `search ranker prioritizes exact title, isbn, and user signals`() {
    val query = SearchQuery(query = "Clean Architecture", sortOption = SortOption.RELEVANCE)
    val exactBook =
      sampleBook(
        id = "b_exact",
        title = "Clean Architecture",
        authors = listOf("Robert C. Martin"),
        subjects = listOf("Software Engineering"),
        downloadable = true,
      )
    val looseBook =
      sampleBook(
        id = "b_loose",
        title = "Introduction to Garden Architecture",
        authors = listOf("Someone Else"),
        subjects = listOf("Gardening"),
        downloadable = false,
      )

    val ranked =
      SearchRanker.rankBooks(
        listOf(looseBook, exactBook),
        query,
        UserSearchSignals(
          preferredSubjects = setOf("software engineering"),
          favoriteAuthors = setOf("robert c martin"),
        ),
      )

    assertEquals("b_exact", ranked.first().id)
    assertTrue(SearchRanker.scoreBook(exactBook, query) > SearchRanker.scoreBook(looseBook, query))
  }

  @Test
  fun `searchStream emits fast provider progressively before slow provider and isolates failures`() = runTest {
    val fastProvider =
      fakeProvider("fast", "Fast Open Library") {
        ProviderSearchResult(
          providerId = "fast",
          providerName = "Fast Open Library",
          tier = ProviderTier.FREE,
          items = listOf(sampleBook("fast_1", "Principles of Physics", listOf("Feynman"), downloadable = true)),
          status = ProviderStatus("fast", "Fast Open Library", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1, 12L),
        )
      }
    val slowProvider =
      fakeProvider("slow", "Slow Archive") {
        delay(60L)
        ProviderSearchResult(
          providerId = "slow",
          providerName = "Slow Archive",
          tier = ProviderTier.FREE,
          items = listOf(sampleBook("slow_1", "Advanced Physics", listOf("Landau"), downloadable = true)),
          status = ProviderStatus("slow", "Slow Archive", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1, 60L),
        )
      }
    val brokenProvider =
      fakeProvider("broken", "Broken Mirror") {
        throw RuntimeException("DNS failure")
      }

    val dao = InMemoryLibraryDao()
    val repo = BookSearchRepository(listOf(fastProvider, slowProvider, brokenProvider), dao, moshi)

    val emissions = repo.searchStream(SearchQuery("Physics"), isOnline = true).toList()
    assertTrue("Expected multiple progressive emissions", emissions.size >= 3)
    assertTrue(emissions.first().isPartial)
    assertFalse(emissions.last().isPartial)
    assertEquals(2, emissions.last().books.size)
    assertTrue(emissions.last().elapsedMs >= 0L)
    assertTrue(emissions.last().providerStatuses.any { it.state == ProviderStatusState.ERROR })
    assertTrue(emissions.last().providerStatuses.any { it.state == ProviderStatusState.ONLINE })

    // Verify predictive buildLiveSuggestions picks up indexed cached books and recent search
    val suggestions = repo.buildLiveSuggestions("phys", dao.recentFlow.value)
    assertTrue(suggestions.matchingCachedBooks.isNotEmpty())
    assertTrue(suggestions.similarQueries.any { it.equals("Physics", ignoreCase = true) })
  }

  @Test
  fun `searchStream supports stale while revalidate when cache is expired`() = runTest {
    var networkCalls = 0
    val provider =
      fakeProvider("gutendex", "Project Gutenberg") {
        networkCalls++
        ProviderSearchResult(
          providerId = "gutendex",
          providerName = "Project Gutenberg",
          tier = ProviderTier.FREE,
          items = listOf(sampleBook("fresh_1", "Fresh Odyssey", listOf("Homer"), downloadable = true)),
          status = ProviderStatus("gutendex", "Project Gutenberg", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
        )
      }
    val dao = InMemoryLibraryDao()
    val repo = BookSearchRepository(listOf(provider), dao, moshi)

    // First online search populates cache
    val first = repo.searchStream(SearchQuery("Odyssey"), isOnline = true, ttlMinutes = 60).toList()
    assertEquals(1, networkCalls)
    assertFalse(first.last().fromCache)

    // Expire cache timestamp in DAO to simulate stale entry
    val existing = dao.searchCache.values.first()
    dao.searchCache[existing.cacheKey] = existing.copy(expiresAt = System.currentTimeMillis() - 10_000L)
    repo.clearInMemoryCaches()

    // Second online search emits stale cache first, then revalidates from network
    val emissions = repo.searchStream(SearchQuery("Odyssey"), isOnline = true, ttlMinutes = 60).toList()
    assertEquals(2, emissions.size)
    assertTrue(emissions[0].fromCache)
    assertTrue(emissions[0].revalidating)
    assertFalse(emissions[1].fromCache)
    assertFalse(emissions[1].revalidating)
    assertEquals(2, networkCalls)
  }

  @Test
  fun `ai assistant grounds recommendations against real catalog and handles offline fallback`() = runTest {
    val verifiedBook =
      sampleBook(
        id = "ol_algo_1",
        title = "Introduction to Algorithms",
        authors = listOf("Thomas Cormen"),
        subjects = listOf("Computer Science", "Algorithms"),
        downloadable = true,
      )
    val provider =
      fakeProvider("open_library", "Open Library") {
        ProviderSearchResult(
          providerId = "open_library",
          providerName = "Open Library",
          tier = ProviderTier.FREE,
          items = listOf(verifiedBook),
          status = ProviderStatus("open_library", "Open Library", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
        )
      }
    val dao = InMemoryLibraryDao()
    val searchRepo = BookSearchRepository(listOf(provider), dao, moshi)

    val mockClient =
      object : AiAssistantClient {
        override suspend fun generateStructuredGuidance(prompt: String): String =
          """
          {
            "assistantSummary": "Start with foundational algorithm analysis before advanced data structures.",
            "searchQueries": ["Introduction to Algorithms"],
            "readingPathSteps": [
              {
                "stage": "Beginner",
                "stepTitle": "Core Algorithms",
                "searchKeyword": "Introduction to Algorithms",
                "rationale": "Builds complexity & sorting fundamentals."
              }
            ]
          }
          """.trimIndent()

        override fun streamSummary(prompt: String): Flow<String> = flow {
          emit("• Key concept 1")
          emit("• Key concept 1\n• Key concept 2")
        }
      }

    val aiRepo = AiAssistantRepository(mockClient, searchRepo)
    val turn =
      aiRepo.askAssistant(
        userPrompt = "Recommend an algorithms study path",
        context = AiUserContext(readingLevel = "Beginner", preferredLanguage = LanguageFilter.ENGLISH),
        isOnline = true,
      )

    assertFalse(turn.usedFallback)
    assertTrue(turn.replyText.contains("foundational algorithm"))
    assertEquals(1, turn.verifiedBooks.size)
    assertEquals("ol_algo_1", turn.verifiedBooks.first().id)
    assertEquals(1, turn.readingPathSteps.size)
    assertNotNull(turn.readingPathSteps.first().verifiedBook)

    // Verify offline fallback never throws and uses cached books
    val offlineTurn = aiRepo.askAssistant("Algorithms", AiUserContext(), isOnline = false)
    assertTrue(offlineTurn.usedFallback)
    assertTrue(offlineTurn.verifiedBooks.isNotEmpty())
  }

  @Test
  fun `ai assistant handles client exception gracefully with catalog fallback`() = runTest {
    val provider =
      fakeProvider("open_library", "Open Library") {
        ProviderSearchResult(
          providerId = "open_library",
          providerName = "Open Library",
          tier = ProviderTier.FREE,
          items = listOf(sampleBook("b_fb", "History of Science", listOf("Sarton"), downloadable = true)),
          status = ProviderStatus("open_library", "Open Library", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
        )
      }
    val searchRepo = BookSearchRepository(listOf(provider), InMemoryLibraryDao(), moshi)
    val failingClient =
      object : AiAssistantClient {
        override suspend fun generateStructuredGuidance(prompt: String): String =
          throw IllegalStateException("App Check failed")

        override fun streamSummary(prompt: String): Flow<String> = flowOf("")
      }

    val aiRepo = AiAssistantRepository(failingClient, searchRepo)
    val result = aiRepo.askAssistant("History of Science", AiUserContext(), isOnline = true)
    assertTrue(result.usedFallback)
    assertNotNull(result.errorNote)
    assertEquals("b_fb", result.verifiedBooks.first().id)
  }

  @Test
  fun `book pagination helper slices chapters accurately for ltr and arabic rtl`() {
    val doc =
      ParsedBookDocument(
        title = "مقدمة",
        author = "ابن خلدون",
        language = "ar",
        isRtl = true,
        chapters =
          listOf(
            ReaderChapter(
              index = 0,
              title = "الفصل الأول",
              isRtl = true,
              paragraphs =
                (0 until 18).map { idx ->
                  ReaderParagraph(
                    index = idx,
                    text = "هذا نص عربي تجريبي للفقرة رقم $idx يتناول العمران البشري والاجتماع الإنساني والتاريخ.",
                  )
                },
            ),
            ReaderChapter(
              index = 1,
              title = "الفصل الثاني",
              isRtl = true,
              paragraphs = listOf(ReaderParagraph(index = 0, text = "بداية الفصل الثاني.")),
            ),
          ),
      )

    val slices =
      BookPaginationHelper.paginate(
        document = doc,
        fontSizeSp = 19f,
        lineHeightMultiplier = 1.6f,
        marginDp = 22f,
        viewportWidthDp = 360f,
        viewportHeightDp = 520f,
      )

    assertTrue("Expected multi-page slicing", slices.size >= 3)
    assertTrue(slices.all { it.isRtl })
    assertEquals(0, slices.first().globalPageIndex)
    assertEquals(1, slices.last().chapterIndex)

    val jumpPage = BookPaginationHelper.findGlobalPageForLocation(slices, chapterIndex = 1, paragraphIndex = 0)
    assertEquals(slices.last().globalPageIndex, jumpPage)
  }

  @Test
  fun `recommendation engine scores reasons, filters dismissed books, and finds similar books`() {
    val profile =
      UserTasteProfile(
        favoriteSubjects = setOf("philosophy", "history"),
        favoriteAuthors = setOf("ibn khaldun"),
        preferredLanguage = "ar",
        recentKeywords = listOf("civilization"),
        dismissedIds = setOf("dismissed_id"),
      )

    val strongMatch =
      sampleBook(
        id = "rec_1",
        title = "Civilization and History",
        authors = listOf("Ibn Khaldun"),
        subjects = listOf("History", "Philosophy"),
        language = "ar",
        downloadable = true,
      )
    val dismissed =
      sampleBook(
        id = "dismissed_id",
        title = "Dismissed Book",
        authors = listOf("Ibn Khaldun"),
        subjects = listOf("Philosophy"),
      )
    val weakMatch =
      sampleBook(
        id = "rec_2",
        title = "Cooking Basics",
        authors = listOf("Chef A"),
        subjects = listOf("Cooking"),
        language = "en",
        downloadable = false,
      )

    val ranked = RecommendationEngine.rankRecommendations(listOf(weakMatch, dismissed, strongMatch), profile)
    assertEquals(2, ranked.size)
    assertFalse(ranked.any { it.book.id == "dismissed_id" })
    assertEquals("rec_1", ranked.first().book.id)
    assertTrue(ranked.first().matchScore > ranked.last().matchScore)
    assertTrue(ranked.first().reason.isNotBlank())

    val similar = RecommendationEngine.findSimilarBooks(strongMatch, listOf(weakMatch, strongMatch, dismissed.copy(id = "sim_1")))
    assertEquals(1, similar.size)
    assertEquals("sim_1", similar.first().id)
  }

  @Test
  fun `duplicate helper detects matching hashes and edition comparison ranks best free downloadable choice`() {
    val d1 =
      DownloadedBookEntity(
        bookId = "dl_1",
        title = "The Republic",
        authors = "Plato",
        language = "en",
        providerId = "gutendex",
        providerName = "Project Gutenberg",
        tier = "FREE",
        format = "EPUB",
        localFilePath = "/tmp/1.epub",
        coverUrl = null,
        fileSizeBytes = 100_000,
        downloadedAt = 1000L,
        lastReadAt = 5000L,
        progressPercent = 0.5f,
        fileHash = "sha256_abc",
      )
    val d2 = d1.copy(bookId = "dl_2", localFilePath = "/tmp/2.epub", progressPercent = 0f, lastReadAt = 0L)
    val groups = DuplicateAndComparisonHelper.findLibraryDuplicates(listOf(d1, d2))
    assertEquals(1, groups.size)
    assertEquals(2, groups.first().books.size)

    val freeEpub = sampleBook("ed_free", "The Republic", listOf("Plato"), downloadable = true, isFree = true)
    val paidPreview = sampleBook("ed_paid", "The Republic", listOf("Plato"), downloadable = false, isFree = false)
    val comparison = DuplicateAndComparisonHelper.compareEditions(listOf(paidPreview, freeEpub), emptySet())
    assertTrue(comparison.first { it.book.id == "ed_free" }.isBestChoice)
    assertFalse(comparison.first { it.book.id == "ed_paid" }.isBestChoice)
  }

  @Test
  fun `reading dashboard stats aggregates real reading sessions and returns honest zeros when empty`() {
    val emptyStats = ReadingDashboardStats.compute(emptyList(), emptyList(), AppPreferences())
    assertEquals(0, emptyStats.totalMinutes)
    assertEquals(0, emptyStats.todayMinutes)
    assertEquals(0, emptyStats.currentStreakDays)
    assertEquals(24, emptyStats.minutesByHour.size)
    assertEquals(42, emptyStats.dailyActivityLast42Days.size)

    val now =
      Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 20)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
      }.timeInMillis

    val sessions =
      listOf(
        ReadingSessionEntity(
          id = 1L,
          bookId = "b1",
          bookTitle = "Al-Muqaddimah",
          author = "Ibn Khaldun",
          startedAt = now,
          durationSeconds = 1800, // 30 mins
          pagesOrChaptersRead = 24,
          format = "EPUB",
        ),
        ReadingSessionEntity(
          id = 2L,
          bookId = "b1",
          bookTitle = "Al-Muqaddimah",
          author = "Ibn Khaldun",
          startedAt = now - 86_400_000L, // yesterday
          durationSeconds = 1200, // 20 mins
          pagesOrChaptersRead = 16,
          format = "EPUB",
        ),
      )

    val stats = ReadingDashboardStats.compute(sessions, emptyList(), AppPreferences(dailyGoalMinutes = 25), nowMs = now)
    assertEquals(50, stats.totalMinutes)
    assertEquals(30, stats.todayMinutes)
    assertEquals(24, stats.todayPages)
    assertEquals(20, stats.peakHour)
    assertEquals(50, stats.peakHourMinutes)
    assertEquals(2, stats.currentStreakDays)
    assertEquals(40, stats.totalPagesOrChapters)
    assertTrue(stats.avgPagesPerHour > 40f)
  }

  private fun fakeProvider(
    id: String,
    name: String,
    block: suspend () -> ProviderSearchResult,
  ): BookProvider =
    object : BookProvider {
      override val descriptor = ProviderDescriptor(id, name, ProviderTier.FREE, "", listOf("en", "ar"), false, false, "")
      override suspend fun search(query: SearchQuery): ProviderSearchResult = block()
    }

  private fun sampleBook(
    id: String,
    title: String,
    authors: List<String>,
    subjects: List<String> = emptyList(),
    language: String = "en",
    downloadable: Boolean = true,
    isFree: Boolean = true,
  ): BookItem =
    BookItem(
      id = id,
      providerId = "open_library",
      providerName = "Open Library",
      tier = if (isFree) ProviderTier.FREE else ProviderTier.PREMIUM,
      title = title,
      authors = authors,
      subjects = subjects,
      language = language,
      isFree = isFree,
      formattedPrice = if (isFree) null else "$12.99",
      downloadOptions =
        if (downloadable) {
          listOf(BookDownloadOption(BookFormat.EPUB, "https://example.org/$id.epub", "application/epub+zip", "EPUB"))
        } else {
          emptyList()
        },
      previewUrl = if (!downloadable) "https://example.org/$id/preview" else null,
    )

  private class InMemoryLibraryDao : LibraryDao {
    val searchCache = LinkedHashMap<String, SearchCacheEntity>()
    val recentFlow = MutableStateFlow<List<RecentSearchEntity>>(emptyList())
    val cachedBooks = LinkedHashMap<String, CachedBookEntity>()

    override fun observeDownloadedBooks() = flowOf(emptyList<DownloadedBookEntity>())
    override suspend fun getDownloadedBooksOnce() = emptyList<DownloadedBookEntity>()
    override suspend fun getDownloadedBook(bookId: String) = null
    override suspend fun getDownloadedBookByHash(fileHash: String) = null
    override suspend fun getDownloadedBookBySourceUrl(sourceUrl: String) = null
    override fun observeDownloadedBook(bookId: String) = flowOf(null)
    override suspend fun upsertDownloadedBook(book: DownloadedBookEntity) = Unit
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

    override fun observeFavorites() = flowOf(emptyList<FavoriteBookEntity>())
    override suspend fun getFavoritesOnce() = emptyList<FavoriteBookEntity>()
    override suspend fun upsertFavorite(favorite: FavoriteBookEntity) = Unit
    override suspend fun deleteFavorite(bookId: String) = Unit
    override suspend fun isFavorite(bookId: String) = false

    override fun observeCollections() = flowOf(emptyList<CollectionEntity>())
    override suspend fun getCollectionsOnce() = emptyList<CollectionEntity>()
    override suspend fun getCollectionById(id: Long): CollectionEntity? = null
    override suspend fun insertCollection(collection: CollectionEntity) = 1L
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
    override fun observeAllCollectionBooks() = flowOf(emptyList<CollectionBookEntity>())
    override suspend fun getAllCollectionBooksOnce() = emptyList<CollectionBookEntity>()
    override suspend fun getMaxCollectionBookSortOrder(collectionId: Long) = -1
    override suspend fun updateCollectionBookSortOrder(collectionId: Long, bookId: String, sortOrder: Int) = Unit
    override suspend fun addBookToCollection(entry: CollectionBookEntity) = Unit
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

    override suspend fun getSearchCache(key: String): SearchCacheEntity? = searchCache[key]
    override suspend fun upsertSearchCache(entry: SearchCacheEntity) {
      searchCache[entry.cacheKey] = entry
    }
    override suspend fun pruneExpiredCache(now: Long) {
      searchCache.entries.removeIf { it.value.expiresAt < now }
    }
    override suspend fun pruneSearchCacheToLimit(maxRows: Int) = Unit
    override suspend fun clearAllSearchCache() = searchCache.clear()

    override fun observeRecentSearches(): Flow<List<RecentSearchEntity>> = recentFlow
    override suspend fun upsertRecentSearch(entry: RecentSearchEntity) {
      recentFlow.value = (listOf(entry) + recentFlow.value.filterNot { it.query == entry.query }).take(20)
    }
    override suspend fun clearRecentSearches() {
      recentFlow.value = emptyList()
    }

    override fun observeReadingQueue() = flowOf(emptyList<ReadingQueueEntity>())
    override suspend fun getReadingQueueOnce() = emptyList<ReadingQueueEntity>()
    override suspend fun upsertReadingQueue(entry: ReadingQueueEntity) = Unit
    override suspend fun removeFromReadingQueue(bookId: String) = Unit

    override fun observeReadingSessions() = flowOf(emptyList<ReadingSessionEntity>())
    override suspend fun insertReadingSession(session: ReadingSessionEntity) = Unit
    override suspend fun clearReadingSessions() = Unit

    override fun observeDismissedRecommendations() = flowOf(emptyList<DismissedRecommendationEntity>())
    override suspend fun dismissRecommendation(entry: DismissedRecommendationEntity) = Unit
    override suspend fun clearDismissedRecommendations() = Unit

    override fun observeCachedBooks() = flowOf(cachedBooks.values.toList())
    override fun observeCachedBookCountMeta() =
      flowOf(
        cachedBooks.values.map {
          com.example.data.local.CachedBookCountMeta(
            bookId = it.bookId,
            title = it.title,
            authors = it.authors,
            subjects = it.subjects,
            language = it.language,
            providerId = it.providerId,
          )
        },
      )
    override suspend fun getCachedBooksOnce() = cachedBooks.values.toList()
    override suspend fun getCachedBook(bookId: String): CachedBookEntity? = cachedBooks[bookId]
    override suspend fun searchCachedBooks(norm: String): List<CachedBookEntity> =
      cachedBooks.values.filter {
        it.normalizedTitle.contains(norm) || it.normalizedAuthors.contains(norm) || it.subjects.lowercase().contains(norm)
      }
    override suspend fun upsertCachedBooks(entries: List<CachedBookEntity>) {
      entries.forEach { cachedBooks[it.bookId] = it }
    }
    override suspend fun pruneCachedBooksToLimit(maxRows: Int) = Unit
    override suspend fun clearCachedBooks() = cachedBooks.clear()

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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdvancedSearchAndAiRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `explore navigates to full screen filter page and applies filters back to explore`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_explore").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("toggle_filters_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("filter_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("filter_list").performScrollToNode(hasTestTag("filter_sort_date_desc"))
    composeTestRule.onNodeWithTag("filter_sort_date_desc").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("filters_apply_btn").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("discover_search_input").assertIsDisplayed()
  }

  @Test
  fun `home opens statistics dashboard and aynox ai assistant screens`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("home_dashboard_shortcut").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dashboard_edit_goals_btn").assertIsDisplayed()

    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.onBackPressedDispatcher.onBackPressed()
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("home_ai_card").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_assistant_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_prompt_input").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_send_btn").assertIsDisplayed()
  }

  @Test
  fun `room migration 2 to 3 adds new tables and columns without losing downloaded books`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_test_${System.currentTimeMillis()}.db"
    val helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(2) {
              override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS downloaded_books (
                    bookId TEXT NOT NULL PRIMARY KEY,
                    title TEXT NOT NULL,
                    authors TEXT NOT NULL,
                    language TEXT NOT NULL,
                    providerId TEXT NOT NULL,
                    providerName TEXT NOT NULL,
                    tier TEXT NOT NULL,
                    format TEXT NOT NULL,
                    localFilePath TEXT NOT NULL,
                    coverUrl TEXT,
                    fileSizeBytes INTEGER NOT NULL,
                    downloadedAt INTEGER NOT NULL,
                    lastReadAt INTEGER NOT NULL,
                    currentChapterIndex INTEGER NOT NULL,
                    currentScrollOffset INTEGER NOT NULL,
                    currentPdfPage INTEGER NOT NULL,
                    totalChaptersOrPages INTEGER NOT NULL,
                    progressPercent REAL NOT NULL,
                    isRtl INTEGER NOT NULL,
                    subtitle TEXT,
                    publisher TEXT,
                    isbn TEXT,
                    description TEXT,
                    subjects TEXT NOT NULL DEFAULT '',
                    isFavorite INTEGER NOT NULL DEFAULT 0,
                    isImported INTEGER NOT NULL DEFAULT 0,
                    fileHash TEXT
                  )
                  """.trimIndent(),
                )
                db.execSQL(
                  "CREATE TABLE IF NOT EXISTS favorite_books (bookId TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, authors TEXT NOT NULL, language TEXT NOT NULL, providerId TEXT NOT NULL, providerName TEXT NOT NULL, tier TEXT NOT NULL, coverUrl TEXT, isFree INTEGER NOT NULL, bookJson TEXT NOT NULL, addedAt INTEGER NOT NULL)",
                )
                db.execSQL(
                  "CREATE TABLE IF NOT EXISTS collections (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
                )
                db.execSQL(
                  "CREATE TABLE IF NOT EXISTS collection_books (collectionId INTEGER NOT NULL, bookId TEXT NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(collectionId, bookId))",
                )
                db.execSQL(
                  "CREATE TABLE IF NOT EXISTS bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, bookId TEXT NOT NULL, chapterIndex INTEGER NOT NULL, chapterTitle TEXT NOT NULL, scrollOffset INTEGER NOT NULL, pdfPage INTEGER NOT NULL, snippet TEXT NOT NULL, createdAt INTEGER NOT NULL)",
                )
                db.execSQL(
                  "CREATE TABLE IF NOT EXISTS highlights (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, bookId TEXT NOT NULL, chapterIndex INTEGER NOT NULL, paragraphIndex INTEGER NOT NULL, pdfPage INTEGER NOT NULL, selectedText TEXT NOT NULL, colorKey TEXT NOT NULL, note TEXT NOT NULL, createdAt INTEGER NOT NULL)",
                )
                db.execSQL(
                  "CREATE TABLE IF NOT EXISTS search_cache (cacheKey TEXT NOT NULL PRIMARY KEY, payloadJson TEXT NOT NULL, cachedAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL)",
                )
                db.execSQL(
                  "CREATE TABLE IF NOT EXISTS recent_searches (query TEXT NOT NULL PRIMARY KEY, fieldName TEXT NOT NULL, searchedAt INTEGER NOT NULL)",
                )
                db.execSQL(
                  "INSERT INTO downloaded_books (bookId, title, authors, language, providerId, providerName, tier, format, localFilePath, coverUrl, fileSizeBytes, downloadedAt, lastReadAt, currentChapterIndex, currentScrollOffset, currentPdfPage, totalChaptersOrPages, progressPercent, isRtl) VALUES ('b_old', 'Existing Book', 'Author', 'en', 'gutendex', 'Project Gutenberg', 'FREE', 'EPUB', '/tmp/old.epub', NULL, 1024, 100, 200, 1, 0, 0, 10, 0.2, 0)",
                )
              }

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            },
          )
          .build(),
      )
    helper.writableDatabase.close()

    val migratedDb =
      Room.databaseBuilder(context, AppDatabase::class.java, dbName)
        .addMigrations(
          AppDatabase.MIGRATION_1_2,
          AppDatabase.MIGRATION_2_3,
          AppDatabase.MIGRATION_3_4,
          AppDatabase.MIGRATION_4_5,
          AppDatabase.MIGRATION_5_6,
          AppDatabase.MIGRATION_6_7,
          AppDatabase.MIGRATION_7_8,
          AppDatabase.MIGRATION_8_9,
          AppDatabase.MIGRATION_9_10,
          AppDatabase.MIGRATION_10_11,
        )
        .allowMainThreadQueries()
        .build()

    val book = migratedDb.libraryDao().getDownloadedBook("b_old")
    assertNotNull(book)
    assertEquals("Existing Book", book!!.title)
    assertEquals(ReadingStatus.TO_READ.name, book.readingStatus)

    migratedDb.libraryDao().insertReadingSession(
      ReadingSessionEntity(
        bookId = "b_old",
        bookTitle = "Existing Book",
        author = "Author",
        startedAt = 1000L,
        durationSeconds = 300,
        pagesOrChaptersRead = 5,
        format = "EPUB",
      ),
    )
    migratedDb.close()
    context.deleteDatabase(dbName)
  }
}
