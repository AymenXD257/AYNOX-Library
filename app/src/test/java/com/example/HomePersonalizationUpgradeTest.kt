package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.filter.IslamicFilterMode
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkModule
import com.example.core.recommendation.DynamicHomeShelfType
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.HomeCategoryId
import com.example.core.recommendation.RecommendationEngine
import com.example.core.recommendation.RecommendationReasonType
import com.example.core.recommendation.UserTasteProfile
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.BookViewSignal
import com.example.data.local.CachedBookEntity
import com.example.data.local.CategoryExploreSignal
import com.example.data.local.DismissedRecommendationEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FavoriteBookEntity
import com.example.data.local.ReadingQueueEntity
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.ReadingStatus
import com.example.data.local.RecentSearchEntity
import com.example.ui.components.BookCoverThumbnail
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.HomeViewModel
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomePersonalizationUpgradeTest {

  @get:Rule val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()
  private val bookAdapter = moshi.adapter(BookItem::class.java)

  private fun setNetworkOnline(context: Context, online: Boolean) {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val activeNet = cm.activeNetwork
    val shadowCm = Shadows.shadowOf(cm)
    if (online && activeNet != null) {
      val caps = ShadowNetworkCapabilities.newInstance()
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
      shadowCm.setNetworkCapabilities(activeNet, caps)
      shadowCm.networkCallbacks.forEach { cb ->
        cb.onAvailable(activeNet)
        cb.onCapabilitiesChanged(activeNet, caps)
      }
    } else if (!online && activeNet != null) {
      shadowCm.networkCallbacks.forEach { cb -> cb.onLost(activeNet) }
    }
  }

  private fun waitForConditionMain(
    timeoutMs: Long = 4_000L,
    description: () -> String = { "condition" },
    predicate: () -> Boolean,
  ) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
      if (predicate()) return
      Thread.sleep(20L)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(40L, TimeUnit.MILLISECONDS)
    assertTrue("Timed out after ${timeoutMs}ms waiting for ${description()}", predicate())
  }

  private fun sampleBook(
    id: String,
    title: String,
    author: String,
    subjects: List<String>,
    language: String = "en",
    coverUrl: String? = "https://covers.example.org/$id.jpg",
    popularity: Int = 200,
    description: String? = "A comprehensive study on ${subjects.joinToString(", ")}.",
  ): BookItem =
    BookItem(
      id = id,
      providerId = "openstax",
      providerName = "OpenStax",
      tier = ProviderTier.FREE,
      title = title,
      authors = listOf(author),
      subjects = subjects,
      description = description,
      language = language,
      coverUrl = coverUrl,
      isFree = true,
      downloadCount = popularity,
      averageRating = 4.5,
      ratingsCount = popularity,
    )

  private fun createPngBytes(width: Int, height: Int): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.rgb(38, 92, 168))
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    return out.toByteArray()
  }

  // ==================== 1. RELEVANCE & EXPLANATIONS ====================

  @Test
  fun `personalized ranking prioritizes subject author search language and description signals with reasons`() {
    val now = 1_800_000_000_000L
    val favBook =
      sampleBook(
        id = "anchor_math",
        title = "Linear Algebra Done Right",
        author = "Sheldon Axler",
        subjects = listOf("Mathematics", "Linear Algebra", "Vector Spaces"),
      )
    val profile =
      UserTasteProfile.fromLocalData(
        downloaded = emptyList(),
        favorites =
          listOf(
            FavoriteBookEntity(
              bookId = favBook.id,
              title = favBook.title,
              authors = favBook.primaryAuthor,
              language = "en",
              providerId = favBook.providerId,
              providerName = favBook.providerName,
              tier = "FREE",
              coverUrl = favBook.coverUrl,
              isFree = true,
              bookJson = bookAdapter.toJson(favBook),
              addedAt = now - 3_600_000L,
            ),
          ),
        queue = emptyList(),
        recentSearches = listOf(RecentSearchEntity(query = "Eigenvalues Matrices", fieldName = "ALL", searchedAt = now - 7_200_000L)),
        preferredCategories = setOf("Mathematics"),
        appLanguageCode = "en",
        dismissedIds = emptySet(),
        knownBooksById = mapOf(favBook.id to favBook),
        nowMs = now,
      )

    val strongMatch =
      sampleBook(
        id = "cand_strong",
        title = "Spectral Theory and Matrices",
        author = "Sheldon Axler",
        subjects = listOf("Mathematics", "Linear Algebra"),
        description = "Eigenvalues, matrices, inner product spaces, and spectral theorems.",
      )
    val unrelatedMatch =
      sampleBook(
        id = "cand_weak",
        title = "Mediterranean Culinary Recipes",
        author = "Chef Antoine",
        subjects = listOf("Cooking", "Gastronomy"),
        language = "fr",
        description = "Traditional olive oil pastries and coastal stews.",
        popularity = 200,
      )

    val ranked = RecommendationEngine.rankRecommendations(listOf(unrelatedMatch, strongMatch), profile, limit = 5)
    assertEquals("cand_strong", ranked.first().book.id)
    assertTrue("Strong match score (${ranked.first().matchScore}) must comfortably exceed unrelated (${ranked.last().matchScore})", ranked.first().matchScore > ranked.last().matchScore + 25)
    assertTrue(ranked.first().reason.isNotBlank())
  }

  // ==================== 2. WEIGHTS & TIME DECAY ====================

  @Test
  fun `behavioral weights rank favorites and sustained reading above single click and apply exponential time decay`() {
    val now = 1_800_000_000_000L
    val favBook =
      sampleBook(
        id = "fav_phys",
        title = "Quantum Mechanics Essentials",
        author = "Richard Feyn",
        subjects = listOf("Physics", "Quantum"),
      )
    // One accidental click on a Romance novel must NEVER overpower favorites & reading time
    val singleClick =
      BookViewSignal(
        bookId = "clicked_romance",
        dedupKey = "clicked_romance",
        title = "Summer in Paris",
        authors = "Claire Dupont",
        subjects = "Romance|Drama",
        language = "en",
        openCount = 1,
        lastOpenedAt = now - 10_000L,
      )
    // Recent intense search / category explore vs 60-day old stale reading
    val staleHistoryBook =
      DownloadedBookEntity(
        bookId = "old_dl",
        title = "Botany 1900 Archive",
        authors = "Old Botanist",
        subjects = "Botany|Gardening",
        language = "en",
        providerId = "gutenberg",
        providerName = "Gutenberg",
        tier = "FREE",
        format = "EPUB",
        localFilePath = "/tmp/old.epub",
        coverUrl = null,
        fileSizeBytes = 1024L,
        downloadedAt = now - 65L * 86_400_000L,
        lastReadAt = now - 65L * 86_400_000L,
        progressPercent = 0.2f,
      )

    val profile =
      UserTasteProfile.fromLocalData(
        downloaded = listOf(staleHistoryBook),
        favorites =
          listOf(
            FavoriteBookEntity(
              bookId = favBook.id,
              title = favBook.title,
              authors = favBook.primaryAuthor,
              language = "en",
              providerId = favBook.providerId,
              providerName = favBook.providerName,
              tier = "FREE",
              coverUrl = null,
              isFree = true,
              bookJson = bookAdapter.toJson(favBook),
              addedAt = now - 2L * 86_400_000L,
            ),
          ),
        queue = emptyList(),
        recentSearches = emptyList(),
        preferredCategories = emptySet(),
        appLanguageCode = "en",
        dismissedIds = emptySet(),
        readingSessions =
          listOf(
            ReadingSessionEntity(
              bookId = favBook.id,
              bookTitle = favBook.title,
              author = favBook.primaryAuthor,
              startedAt = now - 86_400_000L,
              durationSeconds = 2_400,
              pagesOrChaptersRead = 28,
              format = "EPUB",
            ),
          ),
        bookViews = listOf(singleClick),
        exploredCategories = listOf(CategoryExploreSignal("PHYSICS", count = 4, lastExploredAt = now - 86_400_000L)),
        knownBooksById = mapOf(favBook.id to favBook),
        nowMs = now,
      )

    val candPhysics = sampleBook("c_phys", "Statistical Physics", "Dr. Bohr", listOf("Physics"))
    val candRomance = sampleBook("c_rom", "Autumn Romance", "Claire Dupont", listOf("Romance"))
    val candOldBotany = sampleBook("c_bot", "Garden Flowers", "Old Botanist", listOf("Botany", "Gardening"))

    val ranked = RecommendationEngine.rankRecommendations(listOf(candRomance, candOldBotany, candPhysics), profile, limit = 3)
    assertEquals("Favorite + sustained reading must outrank single click & stale history", "c_phys", ranked.first().book.id)

    val halfLifeRecent = UserTasteProfile.decayFactor(now - 1L * 86_400_000L, now, halfLifeDays = 14.0)
    val halfLifeOld = UserTasteProfile.decayFactor(now - 60L * 86_400_000L, now, halfLifeDays = 14.0)
    assertTrue("Recent interaction decay ($halfLifeRecent) must be significantly higher than 60d old ($halfLifeOld)", halfLifeRecent > halfLifeOld * 4.0)
  }

  // ==================== 3. COLD-START & DIVERSITY CAPS ====================

  @Test
  fun `cold start produces diverse multi-category recommendations and caps category and author dominance`() {
    val emptyProfile = UserTasteProfile.fromLocalData(
      downloaded = emptyList(),
      favorites = emptyList(),
      queue = emptyList(),
      recentSearches = emptyList(),
      preferredCategories = emptySet(),
      appLanguageCode = "en",
      dismissedIds = emptySet(),
    )
    assertFalse(emptyProfile.hasBehavioralHistory)

    val pool =
      listOf(
        sampleBook("m1", "Calculus Volume 1", "Prof. Math", listOf("Mathematics"), popularity = 9900),
        sampleBook("m2", "Calculus Volume 2", "Prof. Math", listOf("Mathematics"), popularity = 9800),
        sampleBook("m3", "Calculus Volume 3", "Prof. Math", listOf("Mathematics"), popularity = 9700),
        sampleBook("m4", "Linear Algebra Notes", "Dr. Vector", listOf("Mathematics", "Algebra"), popularity = 9600),
        sampleBook("cs1", "Algorithms Illuminated", "Tim Author", listOf("Computer Science", "Programming"), popularity = 8500),
        sampleBook("ph1", "Modern Physics", "Dr. Planck", listOf("Physics"), popularity = 8300),
        sampleBook("ps1", "Cognitive Psychology", "Dr. Mind", listOf("Psychology"), popularity = 8100),
        sampleBook("hi1", "World History", "Dr. Clio", listOf("History"), popularity = 7900),
        sampleBook("lit1", "Classic Poetry", "Poet One", listOf("Literature", "Novels"), popularity = 7700),
      )

    val ranked = RecommendationEngine.rankRecommendations(pool, emptyProfile, limit = 6, maxPerCategory = 2, maxPerAuthor = 1)
    assertEquals(6, ranked.size)
    val categoriesRepresented = ranked.mapNotNull { HomeCategoryClassifier.classifyTopics(it.book).firstOrNull() }.toSet()
    assertTrue("Cold start should cover at least 4 distinct categories, got $categoriesRepresented", categoriesRepresented.size >= 4)
    val mathAuthorCount = ranked.count { it.book.primaryAuthor == "Prof. Math" }
    assertTrue("Same author must be capped (observed $mathAuthorCount)", mathAuthorCount <= 2)
  }

  // ==================== 4. EDITION COLLAPSE & ZERO CROSS-SECTION DUPLICATION ====================

  @Test
  fun `canonicalWorkKey collapses editions and discovery bundle has zero duplicates across dynamic shelves`() {
    val pool =
      listOf(
        sampleBook("rep_1", "The Republic", "Plato", listOf("Philosophy"), coverUrl = null, popularity = 100),
        sampleBook("rep_2", "The Republic (2nd Edition) [PDF]", "Plato", listOf("Philosophy"), coverUrl = "https://covers.example.org/rep.jpg", popularity = 900),
        sampleBook("rep_3", "The Republic (Illustrated)", "Plato", listOf("Philosophy"), coverUrl = null, popularity = 300),
      ) +
        (1..20).map { idx ->
          val subj =
            when (idx % 5) {
              0 -> "Mathematics"
              1 -> "Computer Science"
              2 -> "Physics"
              3 -> "History"
              else -> "Psychology"
            }
          sampleBook("b_$idx", "$subj Treatise $idx", "Author $idx", listOf(subj), popularity = 100 + idx * 50)
        }

    val anchor = pool.first { it.id == "b_1" }
    val profile =
      UserTasteProfile.fromLocalData(
        downloaded = emptyList(),
        favorites =
          listOf(
            FavoriteBookEntity(
              bookId = anchor.id,
              title = anchor.title,
              authors = anchor.primaryAuthor,
              language = "en",
              providerId = anchor.providerId,
              providerName = anchor.providerName,
              tier = "FREE",
              coverUrl = anchor.coverUrl,
              isFree = true,
              bookJson = bookAdapter.toJson(anchor),
            ),
          ),
        queue = emptyList(),
        recentSearches = emptyList(),
        preferredCategories = setOf("Computer Science"),
        appLanguageCode = "en",
        dismissedIds = emptySet(),
        knownBooksById = pool.associateBy { it.id },
      )

    val bundle = RecommendationEngine.buildHomeDiscoveryBundle(pool, profile)
    assertTrue(bundle.shelves.any { it.type == DynamicHomeShelfType.FOR_YOU })
    assertTrue(bundle.shelves.any { it.type == DynamicHomeShelfType.DISCOVER_SOMETHING_NEW })

    val allEntries = bundle.shelves.flatMap { it.entries }
    val allWorkKeys = allEntries.map { RecommendationEngine.canonicalWorkKey(it.book) }
    assertEquals("No work/edition should repeat across dynamic discovery shelves", allWorkKeys.size, allWorkKeys.toSet().size)
    // Only the best edition of Plato's The Republic can appear, and it should prefer the one with a coverUrl
    val republicAppearances = allEntries.filter { it.book.id.startsWith("rep_") }
    assertTrue("At most 1 edition of The Republic may appear, got ${republicAppearances.map { it.book.id }}", republicAppearances.size <= 1)
    if (republicAppearances.isNotEmpty()) {
      assertEquals("Should pick richer edition with cover", "rep_2", republicAppearances.first().book.id)
    }
  }

  // ==================== 5. DISMISSAL / NEGATIVE DAMPING & SESSION ROTATION ====================

  @Test
  fun `dismissed works are excluded with negative damping and sessionSeed rotates deterministically`() {
    val dismissedBook =
      sampleBook("dis_1", "Astrology Secrets", "Mystic Bob", listOf("Astrology", "Occult"))
    val similarDismissedBook =
      sampleBook("dis_2", "Zodiac Horoscopes Daily", "Mystic Bob", listOf("Astrology", "Occult"), popularity = 9000)
    val pool =
      listOf(dismissedBook, similarDismissedBook) +
        (1..12).map { i ->
          sampleBook("sci_$i", "Physics Monograph $i", "Scientist $i", listOf("Physics"), popularity = 500 + i * 20)
        }

    val pSeed1 =
      UserTasteProfile.fromLocalData(
        downloaded = emptyList(),
        favorites = emptyList(),
        queue = emptyList(),
        recentSearches = emptyList(),
        preferredCategories = emptySet(),
        appLanguageCode = "en",
        dismissedIds = setOf("dis_1"),
        dismissedEntries = listOf(DismissedRecommendationEntity("dis_1")),
        knownBooksById = mapOf("dis_1" to dismissedBook),
        sessionSeed = 1L,
      )
    val pSeed1Again = pSeed1.copy()
    val pSeed2 = pSeed1.copy(sessionSeed = 2L)

    val r1a = RecommendationEngine.rankRecommendations(pool, pSeed1, limit = 10).map { it.book.id }
    val r1b = RecommendationEngine.rankRecommendations(pool, pSeed1Again, limit = 10).map { it.book.id }
    val r2 = RecommendationEngine.rankRecommendations(pool, pSeed2, limit = 10).map { it.book.id }

    assertFalse("Dismissed book must never appear", "dis_1" in r1a)
    assertEquals("Same session seed must produce identical deterministic order", r1a, r1b)
    assertNotEquals("Different sessionSeed should gently rotate ties", r1a, r2)
    // Negative damping should push dis_2 (same dismissed author & subject) below physics books
    val idxDis2 = r1a.indexOf("dis_2")
    assertTrue("Negative damping must demote book by dismissed author/subject ($r1a)", idxDis2 == -1 || idxDis2 >= r1a.size - 2)
  }

  // ==================== 6. OFFLINE, REACTIVE REBUILD & ISLAMIC FILTER ON HOME ====================

  @Test
  fun `HomeViewModel works offline from cache, rebuilds reactively on actions, dismisses Not Interested, and enforces Islamic filter`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    setNetworkOnline(app, false)

    val books =
      (1..20).map { i ->
        val subj =
          when (i % 5) {
            0 -> "Mathematics"
            1 -> "Computer Science"
            2 -> "Physics"
            3 -> "History"
            else -> "Psychology"
          }
        sampleBook("off_b_$i", "$subj Foundations $i", "Author $i", listOf(subj), popularity = 100 + i * 10)
      } +
        sampleBook(
          id = "flagged_atheism",
          title = "Why God Does Not Exist: Atheism Manifesto",
          author = "Richard Advocacy",
          subjects = listOf("Atheism advocacy", "Philosophy"),
          description = "Promoting atheism and rejection of religious beliefs.",
          popularity = 9999,
        )

    try {
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.preferencesStore.resetPersonalizationPreferences()
        container.preferencesStore.setIslamicFilterMode(IslamicFilterMode.HIDE_RESTRICTED)
        container.libraryDao.upsertCachedBooks(
          books.map { b ->
            CachedBookEntity(
              bookId = b.id,
              title = b.title,
              normalizedTitle = SearchTextNormalizer.normalize(b.title),
              authors = b.primaryAuthor,
              normalizedAuthors = SearchTextNormalizer.normalize(b.primaryAuthor),
              subjects = b.subjects.joinToString("|"),
              language = b.language,
              providerId = b.providerId,
              bookJson = bookAdapter.toJson(b),
            )
          },
        )
      }

      val vm = HomeViewModel(container, autoDiscoverOnInit = false)
      waitForConditionMain(4_000L, { "offline dynamic shelves populated from cache" }) {
        vm.uiState.value.dynamicDiscoveryShelves.isNotEmpty()
      }

      val initialIds = vm.uiState.value.dynamicDiscoveryShelves.flatMap { s -> s.entries.map { it.book.id } }
      assertFalse("Islamic HIDE_RESTRICTED filter must exclude restricted book from dynamic shelves", "flagged_atheism" in initialIds)

      // No duplicates across dynamic discovery shelves AND ordered discovery sections
      val allShelfWorkKeys =
        vm.uiState.value.dynamicDiscoveryShelves.flatMap { s ->
          s.entries.map { RecommendationEngine.canonicalWorkKey(it.book) }
        } +
          vm.uiState.value.sections
            .filter { it.id != HomeCategoryId.CONTINUE_READING }
            .flatMap { s -> s.books.map { RecommendationEngine.canonicalWorkKey(it) } }
      assertEquals("Zero cross-section duplicate works across entire Home", allShelfWorkKeys.size, allShelfWorkKeys.toSet().size)

      // Render HomeScreen offline and click Not Interested on first dynamic card
      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(380.dp).height(760.dp)) {
              HomeScreen(
                viewModel = vm,
                onOpenSearch = {},
                onSelectCategory = {},
                onOpenBookDetail = {},
                onOpenReader = {},
                onOpenSettings = {},
                onOpenAiAssistant = {},
                onOpenDashboard = {},
              )
            }
          }
        }
      }
      composeRule.waitForIdle()
      val firstCardBook = vm.uiState.value.dynamicDiscoveryShelves.first().entries.first().book
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_dynamic_shelf_for_you"))
      composeRule.onNodeWithTag("home_dynamic_shelf_for_you").assertIsDisplayed()
      composeRule.onNodeWithTag("home_not_interested_${firstCardBook.id}").performClick()

      waitForConditionMain(4_000L, { "dismissed book removed reactively from dynamic shelves" }) {
        vm.uiState.value.dynamicDiscoveryShelves
          .flatMap { it.entries }
          .none { it.book.id == firstCardBook.id }
      }

      // Trigger reactive favorite -> Because you read shelf appears!
      val csAnchor = books.first { it.id == "off_b_6" }
      vm.toggleFavorite(csAnchor)
      waitForConditionMain(4_000L, { "Because you read shelf appears reactively after favorite" }) {
        vm.uiState.value.dynamicDiscoveryShelves.any { it.type == DynamicHomeShelfType.BECAUSE_YOU_READ }
      }
    } finally {
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.preferencesStore.resetPersonalizationPreferences()
        container.preferencesStore.setIslamicFilterMode(IslamicFilterMode.SHOW_ALL)
      }
      setNetworkOnline(app, true)
    }
  }

  // ==================== 7. COVER IMAGE LOADING & FALLBACKS ====================

  @Test
  fun `CoverUrlHelper and BookCoverThumbnail load valid images and fall back cleanly on 404 or 1x1 pixel`() {
    assertEquals("https://covers.openlibrary.org/b/id/123-L.jpg?default=false", CoverUrlHelper.normalizeCoverUrl("http://covers.openlibrary.org/b/id/123-L.jpg"))
    assertEquals("http://127.0.0.1:8080/c.png", CoverUrlHelper.normalizeCoverUrl("http://127.0.0.1:8080/c.png"))

    val server = MockWebServer()
    val validPng = createPngBytes(64, 96)
    val tinyPng = createPngBytes(1, 1)
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          when (request.path) {
            "/valid.png" ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "image/png")
                .setBody(Buffer().write(validPng))
            "/pixel.png" ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "image/png")
                .setBody(Buffer().write(tinyPng))
            else -> MockResponse().setResponseCode(404)
          }
      }
    server.start()

    try {
      val validUrl = server.url("/valid.png").toString()
      val missingUrl = server.url("/missing.png").toString()
      val pixelUrl = server.url("/pixel.png").toString()

      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(360.dp).height(480.dp)) {
              androidx.compose.foundation.layout.Row {
                BookCoverThumbnail(validUrl, "Valid Cover Book", isPremium = false, modifier = Modifier.width(100.dp).height(150.dp))
                BookCoverThumbnail(missingUrl, "Missing Cover Book", isPremium = false, modifier = Modifier.width(100.dp).height(150.dp))
                BookCoverThumbnail(pixelUrl, "Tracking Pixel Book", isPremium = true, modifier = Modifier.width(100.dp).height(150.dp))
                BookCoverThumbnail(null, "Null Cover Book", isPremium = false, modifier = Modifier.width(100.dp).height(150.dp))
              }
            }
          }
        }
      }

      composeRule.waitUntil(5_000L) {
        composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
          composeRule.onAllNodesWithTag("cover_fallback_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size >= 3
      }
      assertEquals(1, composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().size)
      assertTrue(composeRule.onAllNodesWithTag("cover_fallback_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size >= 3)
    } finally {
      server.shutdown()
    }
  }

  // ==================== 8. MULTILINGUAL STRINGS SANITY ====================

  @Test
  fun `Arabic and French dynamic discovery localization strings are populated and non-empty`() {
    listOf(EnglishStrings, ArabicStrings, FrenchStrings).forEach { s ->
      assertTrue(s.becauseYouReadFormat.contains("%s"))
      assertTrue(s.popularInInterestsTopicFormat.contains("%s"))
      assertTrue(s.discoverSomethingNewTitle.isNotBlank())
      assertTrue(s.exploreOtherCategoriesTitle.isNotBlank())
      assertTrue(s.notInterestedLabel.isNotBlank())
      assertTrue(s.matchBadgeFormat.contains("%d"))
    }
  }

  // ==================== 9. LARGE DATASET RECOMMENDATION PERFORMANCE ====================

  @Test
  fun `benchmark_recommendation_800_books_on_device_bundle_runs_under_budget`() {
    val topics =
      listOf(
        listOf("Mathematics", "Calculus"),
        listOf("Computer Science", "Algorithms"),
        listOf("Physics", "Quantum"),
        listOf("Psychology", "Cognitive"),
        listOf("History", "Medieval"),
        listOf("Philosophy", "Ethics"),
        listOf("Literature", "Novels"),
        listOf("Islamic Studies", "Hadith"),
      )
    val pool =
      (0 until 800).map { i ->
        val subj = topics[i % topics.size]
        sampleBook(
          id = "perf_$i",
          title = "${subj.first()} Treatise $i${if (i % 10 == 0) " (2nd Edition)" else ""}",
          author = "Author ${i % 90}",
          subjects = subj,
          language = if (i % 4 == 0) "ar" else "en",
          popularity = (i * 37) % 10_000,
        )
      }
    val profile =
      UserTasteProfile.fromLocalData(
        downloaded = emptyList(),
        favorites =
          listOf(
            FavoriteBookEntity(
              bookId = pool[1].id,
              title = pool[1].title,
              authors = pool[1].primaryAuthor,
              language = "en",
              providerId = "openstax",
              providerName = "OpenStax",
              tier = "FREE",
              coverUrl = null,
              isFree = true,
              bookJson = bookAdapter.toJson(pool[1]),
            ),
          ),
        queue = emptyList(),
        recentSearches = listOf(RecentSearchEntity(query = "Algorithms", fieldName = "ALL")),
        preferredCategories = setOf("Computer Science", "Physics"),
        appLanguageCode = "en",
        dismissedIds = emptySet(),
        knownBooksById = pool.associateBy { it.id },
      )

    // Warm up
    RecommendationEngine.buildHomeDiscoveryBundle(pool, profile)

    val iterations = 10
    val startNs = System.nanoTime()
    repeat(iterations) { idx ->
      val bundle =
        RecommendationEngine.buildHomeDiscoveryBundle(
          pool = pool,
          profile = profile.copy(sessionSeed = idx.toLong()),
        )
      assertTrue(bundle.shelves.isNotEmpty())
    }
    val totalMs = (System.nanoTime() - startNs) / 1_000_000.0
    val avgMs = totalMs / iterations
    println("BENCH_REC_800_BOOKS total10xMs=%.2f avgSingleBundleMs=%.2f".format(totalMs, avgMs))
    assertTrue("800-book Home discovery bundle averaged %.2f ms (expected < 250ms)".format(avgMs), avgMs < 250.0)
  }
}
