package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.filter.ContentClassificationKind
import com.example.core.filter.ContentFilterCandidate
import com.example.core.filter.IslamicContentFilter
import com.example.core.filter.IslamicContentFilterConfig
import com.example.core.filter.IslamicFilterMode
import com.example.core.filter.RestrictedContentCategory
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkModule
import com.example.core.recommendation.HomeCategoryId
import com.example.data.local.AppDatabase
import com.example.data.local.BookmarkEntity
import com.example.data.local.CachedBookEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.ReadingStatus
import com.example.data.provider.BookProvider
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.DownloadRepository
import com.example.data.repository.RemoteLibraryBookDto
import com.example.data.repository.RemoteProfileDto
import com.example.ui.components.FilteredBooksReviewDialog
import com.example.ui.components.HiddenBooksNoticeBanner
import com.example.ui.components.RestrictedContentBadge
import com.example.ui.components.SafeDeleteRestrictedBookDialog
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.LibraryViewModel
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IslamicContentFilterTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var app: Application
  private lateinit var prefs: PreferencesStore
  private val moshi = NetworkModule.createMoshi()

  @Before
  fun setUp() = runBlocking {
    app = ApplicationProvider.getApplicationContext()
    prefs = PreferencesStore(app)
    prefs.restoreDefaultIslamicFilter()
  }

  @After
  fun tearDown() = runBlocking {
    prefs.restoreDefaultIslamicFilter()
  }

  private fun sampleBook(
    id: String,
    title: String,
    subtitle: String? = null,
    description: String? = null,
    subjects: List<String> = emptyList(),
    publisher: String? = null,
    language: String = "en",
  ): BookItem =
    BookItem(
      id = id,
      providerId = "open_library",
      providerName = "Open Library",
      tier = ProviderTier.FREE,
      title = title,
      subtitle = subtitle,
      authors = listOf("Sample Author"),
      description = description,
      subjects = subjects,
      publisher = publisher,
      language = language,
    )

  private suspend fun waitUntilMain(
    timeoutMs: Long = 4_000L,
    description: () -> String = { "condition" },
    predicate: suspend () -> Boolean,
  ) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(30L, TimeUnit.MILLISECONDS)
      if (predicate()) return
      delay(30L)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(50L, TimeUnit.MILLISECONDS)
    assertTrue("Timed out after ${timeoutMs}ms waiting for ${description()}", predicate())
  }

  @Test
  fun `classification detects explicit atheism, anti-religious propaganda, and belief rejection in EN AR FR`() {
    val cfg = IslamicContentFilterConfig(mode = IslamicFilterMode.HIDE_RESTRICTED)

    val atheismEn =
      sampleBook(
        id = "ath_en",
        title = "The God Delusion",
        subtitle = "Why atheism is the only rational path",
        description = "Case for atheism and why God does not exist.",
        subjects = listOf("Atheism advocacy", "Freethought"),
      )
    val resEn = IslamicContentFilter.classify(atheismEn, cfg)
    assertEquals(ContentClassificationKind.EXPLICIT_RESTRICTED_ADVOCACY, resEn.kind)
    assertTrue(RestrictedContentCategory.ATHEISM_ADVOCACY in resEn.matchedCategories)
    assertTrue(resEn.isEffectivelyRestricted)

    val propagandaAr =
      sampleBook(
        id = "prop_ar",
        title = "وهم الإله ودعاية الإلحاد",
        description = "كتاب يروج لرفض الأديان والهجوم على الأديان السماوية",
        subjects = listOf("مهاجمة الدين", "دعاية معادية للدين"),
        language = "ar",
      )
    val resAr = IslamicContentFilter.classify(propagandaAr, cfg)
    assertEquals(ContentClassificationKind.EXPLICIT_RESTRICTED_ADVOCACY, resAr.kind)
    assertTrue(resAr.isFlaggedByConfig)

    val rejectionFr =
      sampleBook(
        id = "rej_fr",
        title = "Manifeste athée : Pourquoi je ne crois pas en Dieu",
        description = "Traité d'athéisme et de rejet des religions.",
        subjects = listOf("athéisme militant", "rejet de la religion"),
        language = "fr",
      )
    val resFr = IslamicContentFilter.classify(rejectionFr, cfg)
    assertEquals(ContentClassificationKind.EXPLICIT_RESTRICTED_ADVOCACY, resFr.kind)
    assertTrue(resFr.isEffectivelyRestricted)
  }

  @Test
  fun `classification protects neutral academic works, religious refutations, and unclassified books from false positives`() {
    val cfg = IslamicContentFilterConfig(mode = IslamicFilterMode.HIDE_RESTRICTED)

    val academicHistory =
      sampleBook(
        id = "acad_1",
        title = "The Cambridge Companion to Atheism",
        description = "An Oxford handbook and academic study of the history of atheism and philosophy of religion.",
        subjects = listOf("Philosophy of Religion", "Comparative Religion", "History of Atheism"),
        publisher = "Cambridge University Press",
      )
    val acadRes = IslamicContentFilter.classify(academicHistory, cfg)
    assertEquals(ContentClassificationKind.NEUTRAL_ACADEMIC_RESEARCH, acadRes.kind)
    assertFalse(acadRes.isFlaggedByConfig)
    assertFalse(acadRes.shouldHideInDiscovery(cfg))

    val islamicRefutationAr =
      sampleBook(
        id = "ref_ar",
        title = "الرد على الإلحاد وبراهين وجود الله",
        description = "حوار مع صديقي الملحد ودحض شبهات الملحدين من منظور العقيدة الإسلامية",
        subjects = listOf("Islamic Studies", "Aqeedah"),
        language = "ar",
      )
    val refArRes = IslamicContentFilter.classify(islamicRefutationAr, cfg)
    assertEquals(ContentClassificationKind.RELIGIOUS_DISCUSSION_OR_REFUTATION, refArRes.kind)
    assertFalse(refArRes.isFlaggedByConfig)
    assertFalse(refArRes.shouldHideInDiscovery(cfg))

    val refutationEn =
      sampleBook(
        id = "ref_en",
        title = "The Case Against Atheism: Answering New Atheist Arguments",
        description = "An Islamic refutation and defense of religion examining proofs of God.",
        subjects = listOf("Islamic Apologetics", "Theology"),
      )
    val refEnRes = IslamicContentFilter.classify(refutationEn, cfg)
    assertEquals(ContentClassificationKind.RELIGIOUS_DISCUSSION_OR_REFUTATION, refEnRes.kind)
    assertFalse(refEnRes.isFlaggedByConfig)

    val shortUnknown = sampleBook(id = "unk_1", title = "Linear Algebra")
    val unkRes = IslamicContentFilter.classify(shortUnknown, cfg)
    assertEquals(ContentClassificationKind.UNCLASSIFIED, unkRes.kind)
    assertFalse(unkRes.isFlaggedByConfig)
  }

  @Test
  fun `PreferencesStore persists modes, categories, all-disabled sentinel, custom topics, overrides, and restore defaults`() =
    runBlocking {
      val initial = prefs.appPreferences.first()
      assertEquals(IslamicFilterMode.SHOW_ALL, initial.islamicFilterMode)
      assertEquals(RestrictedContentCategory.entries.toSet(), initial.enabledRestrictedCategories)
      assertTrue(initial.customRestrictedTopics.isEmpty())
      assertTrue(initial.approvedRestrictedBookIds.isEmpty())

      prefs.setIslamicFilterMode(IslamicFilterMode.MARK_RESTRICTED)
      prefs.addCustomRestrictedTopic("Gnosticism")
      prefs.addCustomRestrictedTopic("Nihilist Manifesto")
      prefs.setBookFilterOverride("ath_en", allowed = true)

      // Disabling every built-in category must persist empty set cleanly without falling back to all defaults.
      RestrictedContentCategory.entries.forEach { cat ->
        prefs.setRestrictedCategoryEnabled(cat, enabled = false)
      }

      val updated = prefs.appPreferences.first()
      assertEquals(IslamicFilterMode.MARK_RESTRICTED, updated.islamicFilterMode)
      assertTrue(updated.enabledRestrictedCategories.isEmpty())
      assertEquals(setOf("Gnosticism", "Nihilist Manifesto"), updated.customRestrictedTopics)
      assertEquals(setOf("ath_en"), updated.approvedRestrictedBookIds)

      val customBook =
        sampleBook(
          id = "custom_1",
          title = "Notes on Gnosticism",
          description = "Esoteric study",
        )
      val cfg = updated.toIslamicFilterConfig()
      val customCls = IslamicContentFilter.classify(customBook, cfg)
      assertTrue(customCls.isFlaggedByConfig)
      assertEquals(listOf("Gnosticism"), customCls.matchedCustomTopics)
      assertTrue(customCls.shouldShowMarkedBadge(cfg))

      prefs.removeCustomRestrictedTopic("Gnosticism")
      assertEquals(setOf("Nihilist Manifesto"), prefs.appPreferences.first().customRestrictedTopics)

      prefs.restoreDefaultIslamicFilter()
      val restored = prefs.appPreferences.first()
      assertEquals(IslamicFilterMode.SHOW_ALL, restored.islamicFilterMode)
      assertEquals(RestrictedContentCategory.entries.toSet(), restored.enabledRestrictedCategories)
      assertTrue(restored.customRestrictedTopics.isEmpty())
      assertTrue(restored.approvedRestrictedBookIds.isEmpty())
    }

  @Test
  fun `HomeViewModel and LibraryViewModel hide restricted books in HIDE mode and respect per-book manual override`() =
    runBlocking {
      val container = (app as AynoxApplication).container
      container.libraryDao.clearCachedBooks()
      val flaggedEntity =
        DownloadedBookEntity(
          bookId = "local_ath_1",
          title = "Why I Am an Atheist Manifesto",
          authors = "Test Author",
          language = "en",
          providerId = "open_library",
          providerName = "Open Library",
          tier = "FREE",
          format = "EPUB",
          localFilePath = File(app.filesDir, "test_ath_book.epub").absolutePath,
          coverUrl = null,
          fileSizeBytes = 1024L,
          downloadedAt = System.currentTimeMillis(),
          lastReadAt = System.currentTimeMillis(),
          progressPercent = 0.4f,
          readingStatus = ReadingStatus.READING_NOW.name,
          subjects = "Atheism advocacy, Rejection of religion",
        )
      val safeEntity =
        DownloadedBookEntity(
          bookId = "local_safe_1",
          title = "الرد على الإلحاد وبراهين الإيمان",
          authors = "د. علي",
          language = "ar",
          providerId = "hindawi",
          providerName = "Hindawi",
          tier = "FREE",
          format = "EPUB",
          localFilePath = File(app.filesDir, "test_safe_book.epub").absolutePath,
          coverUrl = null,
          fileSizeBytes = 1024L,
          downloadedAt = System.currentTimeMillis(),
          lastReadAt = System.currentTimeMillis(),
          progressPercent = 0.5f,
          readingStatus = ReadingStatus.READING_NOW.name,
          subjects = "Islamic Studies",
          isRtl = true,
        )
      container.libraryDao.upsertDownloadedBook(flaggedEntity)
      container.libraryDao.upsertDownloadedBook(safeEntity)

      val stubRepo =
        BookSearchRepository(
          providers = emptyList(),
          libraryDao = container.libraryDao,
          moshi = container.moshi,
        )

      prefs.setIslamicFilterMode(IslamicFilterMode.HIDE_RESTRICTED)
      val homeVm =
        HomeViewModel(
          container = container,
          discoverySearchRepo = stubRepo,
          autoDiscoverOnInit = false,
        )
      val libVm = LibraryViewModel(container)
      val readingNowSub = launch { libVm.readingNowBooks.collect {} }

      try {
        waitUntilMain(description = { "HomeViewModel filtered initial snapshot" }) {
          val st = homeVm.uiState.value
          val ids = st.sections.flatMap { it.books }.map { it.id }.toSet()
          "local_safe_1" in ids && "local_ath_1" !in ids && st.hiddenFilteredCount >= 1
        }
        val homeState = homeVm.uiState.value
        assertTrue(homeState.hiddenFilteredBooks.any { it.book.id == "local_ath_1" })

        waitUntilMain(description = { "LibraryViewModel readingNowBooks filtered" }) {
          val ids = libVm.readingNowBooks.value.map { it.bookId }
          "local_safe_1" in ids && "local_ath_1" !in ids
        }

        // Grant per-book manual override -> book immediately reappears without auto-deletion
        homeVm.setBookFilterOverride("local_ath_1", allowed = true)
        waitUntilMain(description = { "HomeViewModel override restores local_ath_1" }) {
          val ids = homeVm.uiState.value.sections.flatMap { it.books }.map { it.id }.toSet()
          "local_ath_1" in ids
        }
        waitUntilMain(description = { "LibraryViewModel readingNowBooks restores local_ath_1" }) {
          val ids = libVm.readingNowBooks.value.map { it.bookId }
          "local_ath_1" in ids
        }
      } finally {
        readingNowSub.cancel()
        container.libraryDao.deleteDownloadedBook("local_ath_1")
        container.libraryDao.deleteDownloadedBook("local_safe_1")
      }
    }

  @Test
  fun `DiscoverViewModel filters search results, live suggestions, and similar books in HIDE mode and marks in MARK mode`() =
    runBlocking {
      val container = (app as AynoxApplication).container
      container.libraryDao.clearCachedBooks()
      val restrictedCachedBook =
        sampleBook(
          id = "disc_ath_1",
          title = "Why God Does Not Exist: Case for Atheism",
          description = "Explicit anti-religious propaganda advocating disbelief.",
          subjects = listOf("Atheism advocacy", "Anti-religious propaganda"),
        )
      val academicCachedBook =
        sampleBook(
          id = "disc_acad_1",
          title = "Oxford Handbook of Atheism and Comparative Religion",
          description = "Neutral academic overview of the philosophy of religion.",
          subjects = listOf("Philosophy of Religion", "Comparative Religion"),
          publisher = "Oxford University Press",
        )
      val bookAdapter = container.moshi.adapter(BookItem::class.java)
      container.libraryDao.upsertCachedBooks(
        listOf(
          CachedBookEntity(
            bookId = restrictedCachedBook.id,
            title = restrictedCachedBook.title,
            normalizedTitle = restrictedCachedBook.title.lowercase(),
            authors = restrictedCachedBook.primaryAuthor,
            normalizedAuthors = restrictedCachedBook.primaryAuthor.lowercase(),
            subjects = restrictedCachedBook.subjects.joinToString(", "),
            language = "en",
            providerId = "open_library",
            bookJson = bookAdapter.toJson(restrictedCachedBook),
            cachedAt = System.currentTimeMillis(),
          ),
          CachedBookEntity(
            bookId = academicCachedBook.id,
            title = academicCachedBook.title,
            normalizedTitle = academicCachedBook.title.lowercase(),
            authors = academicCachedBook.primaryAuthor,
            normalizedAuthors = academicCachedBook.primaryAuthor.lowercase(),
            subjects = academicCachedBook.subjects.joinToString(", "),
            language = "en",
            providerId = "open_library",
            bookJson = bookAdapter.toJson(academicCachedBook),
            cachedAt = System.currentTimeMillis(),
          ),
        ),
      )

      prefs.setIslamicFilterMode(IslamicFilterMode.HIDE_RESTRICTED)
      val discoverVm = DiscoverViewModel(container)
      discoverVm.setPreSearchMode(true)

      waitUntilMain(description = { "DiscoverViewModel liveSuggestions filtered in HIDE mode" }) {
        val ids = discoverVm.uiState.value.liveSuggestions.matchingCachedBooks.map { it.id }
        "disc_acad_1" in ids && "disc_ath_1" !in ids
      }

      val similarHide = discoverVm.findSimilarForBook(academicCachedBook).map { it.id }
      assertFalse("disc_ath_1" in similarHide)

      prefs.setIslamicFilterMode(IslamicFilterMode.MARK_RESTRICTED)
      waitUntilMain(description = { "DiscoverViewModel switches to MARK_RESTRICTED" }) {
        val st = discoverVm.uiState.value
        val ids = st.liveSuggestions.matchingCachedBooks.map { it.id }
        "disc_ath_1" in st.markedRestrictedBookIds &&
          "disc_acad_1" !in st.markedRestrictedBookIds &&
          "disc_ath_1" in ids
      }

      container.libraryDao.clearCachedBooks()
    }

  @Test
  fun `EN AR FR localization provides filter strings and Restricted badge labels`() {
    assertEquals("Restricted / ممنوع", EnglishStrings.restrictedBadgeLabel)
    assertEquals("ممنوع / Restricted", ArabicStrings.restrictedBadgeLabel)
    assertEquals("Restreint / ممنوع", FrenchStrings.restrictedBadgeLabel)

    assertTrue(EnglishStrings.islamicFilterSectionTitle.isNotBlank())
    assertTrue(ArabicStrings.islamicFilterSectionTitle.isNotBlank())
    assertTrue(FrenchStrings.islamicFilterSectionTitle.isNotBlank())

    assertEquals(
      EnglishStrings.islamicFilterModeHideRestricted,
      EnglishStrings.islamicFilterModeLabelFor(IslamicFilterMode.HIDE_RESTRICTED),
    )
    assertEquals(
      ArabicStrings.islamicFilterModeMarkRestricted,
      ArabicStrings.islamicFilterModeLabelFor(IslamicFilterMode.MARK_RESTRICTED),
    )
    assertEquals(
      FrenchStrings.restrictedCatRejectionOfBeliefs,
      FrenchStrings.restrictedCategoryLabel(RestrictedContentCategory.REJECTION_OF_RELIGIOUS_BELIEFS),
    )
  }

  @Test
  fun `privacy check ensures cloud sync DTOs contain zero Islamic content filter fields`() {
    val profileFieldNames = RemoteProfileDto::class.java.declaredFields.map { it.name }.toSet()
    val libraryDtoFieldNames = RemoteLibraryBookDto::class.java.declaredFields.map { it.name }.toSet()
    val prohibitedSyncFieldNames =
      setOf(
        "islamicFilterMode",
        "enabledRestrictedCategories",
        "customRestrictedTopics",
        "approvedRestrictedBookIds",
        "filterConfig",
        "classificationResult",
      )

    assertTrue(profileFieldNames.intersect(prohibitedSyncFieldNames).isEmpty())
    assertTrue(libraryDtoFieldNames.intersect(prohibitedSyncFieldNames).isEmpty())
  }

  @Test
  fun `safe deletion removes only targeted book after explicit call and preserves bookmarks, sessions, and shared files`() =
    runBlocking {
      val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
      val dao = db.libraryDao()
      val sharedFile = File(app.cacheDir, "shared_filter_test_${System.nanoTime()}.epub").apply {
        writeText("dummy epub payload")
      }
      val distinctFile = File(app.cacheDir, "distinct_filter_test_${System.nanoTime()}.epub").apply {
        writeText("restricted book payload")
      }
      val downloadRepo =
        DownloadRepository(
          context = app,
          client = NetworkModule.createDownloadOkHttpClient(),
          libraryDao = dao,
          providers = emptyList(),
          scope = this,
        )

      try {
        val restrictedEntity =
          DownloadedBookEntity(
            bookId = "del_restricted_1",
            title = "Anti-Religious Manifesto",
            authors = "Author X",
            language = "en",
            providerId = "open_library",
            providerName = "Open Library",
            tier = "FREE",
            format = "EPUB",
            localFilePath = distinctFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = distinctFile.length(),
            downloadedAt = 1000L,
            lastReadAt = 2000L,
          )
        val companionEntity =
          DownloadedBookEntity(
            bookId = "keep_safe_1",
            title = "Sahih Al-Bukhari Summary",
            authors = "Imam Bukhari",
            language = "ar",
            providerId = "hindawi",
            providerName = "Hindawi",
            tier = "FREE",
            format = "EPUB",
            localFilePath = sharedFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = sharedFile.length(),
            downloadedAt = 1000L,
            lastReadAt = 3000L,
          )
        dao.upsertDownloadedBook(restrictedEntity)
        dao.upsertDownloadedBook(companionEntity)
        dao.insertBookmark(
          BookmarkEntity(
            bookId = "keep_safe_1",
            chapterIndex = 0,
            chapterTitle = "Intro",
            scrollOffset = 10,
            pdfPage = 0,
            snippet = "Bookmark preserved",
            createdAt = 1234L,
          ),
        )
        dao.insertReadingSession(
          ReadingSessionEntity(
            bookId = "keep_safe_1",
            bookTitle = companionEntity.title,
            author = companionEntity.authors,
            startedAt = 1500L,
            durationSeconds = 300,
            pagesOrChaptersRead = 4,
            format = "EPUB",
          ),
        )

        // Switching to HIDE_RESTRICTED does NOT auto-delete anything from Room or disk
        prefs.setIslamicFilterMode(IslamicFilterMode.HIDE_RESTRICTED)
        assertNotNull(dao.getDownloadedBook("del_restricted_1"))
        assertTrue(distinctFile.exists())

        // Explicit deletion removes only del_restricted_1 and preserves companion book, bookmarks, sessions
        downloadRepo.deleteDownloadedBook(restrictedEntity)
        assertNull(dao.getDownloadedBook("del_restricted_1"))
        assertFalse(distinctFile.exists())
        assertNotNull(dao.getDownloadedBook("keep_safe_1"))
        assertTrue(sharedFile.exists())
        assertEquals(1, dao.observeBookmarks("keep_safe_1").first().size)
        assertEquals(1, dao.observeReadingSessions().first().size)
      } finally {
        sharedFile.delete()
        distinctFile.delete()
        db.close()
      }
    }

  @Test
  fun `Compose UI renders Restricted badge in EN and AR, hidden banner, review dialog override, and safe delete confirm`() {
    val flaggedBook =
      sampleBook(
        id = "ui_ath_1",
        title = "Atheism Advocacy Book",
        description = "Explicit atheism advocacy and rejection of religious beliefs.",
      )
    val cls =
      IslamicContentFilter.classify(
        flaggedBook,
        IslamicContentFilterConfig(mode = IslamicFilterMode.MARK_RESTRICTED),
      )
    val downloaded =
      DownloadedBookEntity(
        bookId = "ui_ath_1",
        title = flaggedBook.title,
        authors = flaggedBook.primaryAuthor,
        language = "en",
        providerId = "open_library",
        providerName = "Open Library",
        tier = "FREE",
        format = "EPUB",
        localFilePath = "/tmp/ui_ath_1.epub",
        coverUrl = null,
        fileSizeBytes = 128L,
        downloadedAt = 1000L,
      )
    var overrideToggledTo: Boolean? = null
    var safeDeleteConfirmed = false

    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(LocalAynoxStrings provides ArabicStrings) {
          RestrictedContentBadge(bookId = flaggedBook.id)
        }
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          HiddenBooksNoticeBanner(hiddenCount = 1, onReviewClick = {})
          FilteredBooksReviewDialog(
            candidates =
              listOf(
                ContentFilterCandidate(
                  book = flaggedBook,
                  classification = cls,
                  downloadedEntity = downloaded,
                ),
              ),
            onToggleOverride = { _, allow -> overrideToggledTo = allow },
            onDeleteDownloadedBook = { safeDeleteConfirmed = true },
            onDismiss = {},
          )
        }
      }
    }

    composeRule.onAllNodesWithTag("restricted_badge_ui_ath_1", useUnmergedTree = true).assertCountEquals(2)
    composeRule.onNodeWithText("ممنوع / Restricted").assertExists()
    composeRule.onNodeWithText("Restricted / ممنوع").assertIsDisplayed()
    composeRule.onNodeWithTag("hidden_books_banner").assertExists()
    composeRule.onNodeWithTag("filtered_books_review_dialog").assertIsDisplayed()

    composeRule.onNodeWithTag("allow_book_ui_ath_1").performClick()
    assertEquals(true, overrideToggledTo)

    composeRule.onNodeWithTag("safe_delete_filtered_ui_ath_1").performClick()
    composeRule.onNodeWithTag("confirm_safe_delete_book_btn").performClick()
    assertTrue(safeDeleteConfirmed)
  }
}
