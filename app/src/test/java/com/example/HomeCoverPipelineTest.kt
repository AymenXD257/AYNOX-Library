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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkModule
import com.example.core.recommendation.HomeCategoryId
import com.example.core.recommendation.RecommendationEngine
import com.example.core.search.QueryUnderstandingEngine
import com.example.core.search.SearchDomain
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.CachedBookEntity
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.OpenLibraryProvider
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.example.ui.components.BookCoverThumbnail
import com.example.ui.screens.BookDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.HomeViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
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
class HomeCoverPipelineTest {

  @get:Rule val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()
  private val bookAdapter = moshi.adapter(BookItem::class.java)

  private fun encodedImageBytes(
    format: Bitmap.CompressFormat,
    w: Int = 96,
    h: Int = 144,
    rgb: Int = android.graphics.Color.rgb(38, 94, 168),
  ): ByteArray {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(rgb)
    val out = ByteArrayOutputStream()
    bmp.compress(format, 95, out)
    bmp.recycle()
    return out.toByteArray()
  }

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
      val caps = ShadowNetworkCapabilities.newInstance()
      shadowCm.setNetworkCapabilities(activeNet, caps)
      shadowCm.networkCallbacks.forEach { cb -> cb.onLost(activeNet) }
    }
  }

  private fun waitForConditionMain(
    timeoutMs: Long = 6_000L,
    description: String = "condition",
    detail: () -> String = { "" },
    predicate: () -> Boolean,
  ) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
      if (predicate()) return
      Thread.sleep(20L)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(40L, TimeUnit.MILLISECONDS)
    val extra = detail().takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
    assertTrue("Timed out after ${timeoutMs}ms waiting for $description$extra", predicate())
  }

  private fun toCachedEntity(book: BookItem): CachedBookEntity =
    CachedBookEntity(
      bookId = book.id,
      title = book.title,
      normalizedTitle = SearchTextNormalizer.normalize(book.title),
      authors = book.primaryAuthor,
      normalizedAuthors = SearchTextNormalizer.normalize(book.primaryAuthor),
      subjects = book.subjects.joinToString("|"),
      language = book.language,
      providerId = book.providerId,
      bookJson = bookAdapter.toJson(book),
      cachedAt = System.currentTimeMillis(),
    )

  @Test
  fun `HomeScreen renders PNG JPEG WebP SVG and redirected covers while rejecting HTML error payloads`() {
    val app = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val container = app.container
    setNetworkOnline(app, true)

    val pngBytes = encodedImageBytes(Bitmap.CompressFormat.PNG)
    val jpgBytes = encodedImageBytes(Bitmap.CompressFormat.JPEG, rgb = android.graphics.Color.rgb(180, 72, 42))
    @Suppress("DEPRECATION")
    val webpBytes = encodedImageBytes(Bitmap.CompressFormat.WEBP, rgb = android.graphics.Color.rgb(34, 138, 92))
    val svgXml =
      """<svg xmlns="http://www.w3.org/2000/svg" width="96" height="144" viewBox="0 0 96 144"><rect width="96" height="144" fill="#2A5CA8"/></svg>"""

    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          when (request.path) {
            "/cover.png" ->
              MockResponse().setResponseCode(200).setHeader("Content-Type", "image/png").setBody(Buffer().write(pngBytes))
            "/cover.jpg" ->
              MockResponse().setResponseCode(200).setHeader("Content-Type", "image/jpeg").setBody(Buffer().write(jpgBytes))
            "/cover.webp" ->
              MockResponse().setResponseCode(200).setHeader("Content-Type", "image/webp").setBody(Buffer().write(webpBytes))
            "/cover.svg" ->
              MockResponse().setResponseCode(200).setHeader("Content-Type", "image/svg+xml").setBody(svgXml)
            "/redirect.jpg" ->
              MockResponse().setResponseCode(302).setHeader("Location", server.url("/cover.jpg").toString())
            "/fake-html-cover" ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<!doctype html><html><body>Not an image</body></html>")
            else -> MockResponse().setResponseCode(404)
          }
      }
    server.start()

    try {
      Coil.imageLoader(app).memoryCache?.clear()
      val books =
        listOf(
          BookItem(
            id = "hcp_png",
            providerId = "gutendex",
            providerName = "Project Gutenberg",
            tier = ProviderTier.FREE,
            title = "Topology PNG Monograph",
            authors = listOf("Author PNG"),
            subjects = listOf("Mathematics"),
            coverUrl = server.url("/cover.png").toString(),
            isFree = true,
            downloadCount = 900,
          ),
          BookItem(
            id = "hcp_jpg",
            providerId = "open_library",
            providerName = "Open Library",
            tier = ProviderTier.FREE,
            title = "Real Analysis JPEG",
            authors = listOf("Author JPG"),
            subjects = listOf("Mathematics"),
            coverUrl = server.url("/cover.jpg").toString(),
            isFree = true,
            downloadCount = 850,
          ),
          BookItem(
            id = "hcp_webp",
            providerId = "internet_archive",
            providerName = "Internet Archive",
            tier = ProviderTier.FREE,
            title = "Linear Algebra WebP",
            authors = listOf("Author WebP"),
            subjects = listOf("Mathematics"),
            coverUrl = server.url("/cover.webp").toString(),
            isFree = true,
            downloadCount = 800,
          ),
          BookItem(
            id = "hcp_svg",
            providerId = "openstax",
            providerName = "OpenStax",
            tier = ProviderTier.FREE,
            title = "Calculus SVG Card",
            authors = listOf("Author SVG"),
            subjects = listOf("Mathematics"),
            coverUrl = server.url("/cover.svg").toString(),
            isFree = true,
            downloadCount = 750,
          ),
          BookItem(
            id = "hcp_redir",
            providerId = "oersi_oer",
            providerName = "OERSI",
            tier = ProviderTier.FREE,
            title = "Differential Equations Redirect",
            authors = listOf("Author Redirect"),
            subjects = listOf("Mathematics"),
            coverUrl = server.url("/redirect.jpg").toString(),
            isFree = true,
            downloadCount = 700,
          ),
          BookItem(
            id = "hcp_html",
            providerId = "oersi_oer",
            providerName = "OERSI",
            tier = ProviderTier.FREE,
            title = "Broken HTML Thumbnail",
            authors = listOf("Author HTML"),
            subjects = listOf("Physics"),
            coverUrl = server.url("/fake-html-cover").toString(),
            isFree = true,
            downloadCount = 650,
          ),
        )

      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.preferencesStore.resetPersonalizationPreferences()
        container.libraryDao.upsertCachedBooks(books.map(::toCachedEntity))
      }

      val vm = HomeViewModel(container = container, autoDiscoverOnInit = false)
      waitForConditionMain(description = "HomeViewModel loads cached mathematics books") {
        vm.uiState.value.sections.any { it.id == HomeCategoryId.MATHEMATICS && it.books.size >= 4 }
      }

      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(420.dp).height(820.dp)) {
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

      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_mathematics"))
      waitForConditionMain(
        timeoutMs = 8_000L,
        description = "HomeScreen Mathematics covers finish loading",
        detail = {
          val loaded = composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().size
          val loading = composeRule.onAllNodesWithTag("cover_loading_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size
          val fallback = composeRule.onAllNodesWithTag("cover_fallback_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size
          "loaded=$loaded loading=$loading fallback=$fallback isOnline=${vm.isOnline.value}"
        },
      ) {
        val loaded = composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().size
        val loading = composeRule.onAllNodesWithTag("cover_loading_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size
        loaded >= 3 && loading == 0
      }

      // Scroll to Physics shelf containing the HTTP 200 text/html fake image and verify fallback renders cleanly
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_physics"))
      composeRule.waitForIdle()
      val diag = StringBuilder()
      waitForConditionMain(
        timeoutMs = 8_000L,
        description = "HTML payload rejected and falls back cleanly",
        detail = { diag.toString() },
      ) {
        val loaded = composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().size
        val loading = composeRule.onAllNodesWithTag("cover_loading_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size
        val fallback = composeRule.onAllNodesWithTag("cover_fallback_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size
        diag.clear()
        diag.append("loaded=$loaded loading=$loading fallback=$fallback physics=${vm.uiState.value.sections.firstOrNull { it.id == HomeCategoryId.PHYSICS }?.books?.map { it.id to it.coverUrl }}")
        loading == 0 && fallback >= 1
      }

      // Open See All dialog on Mathematics and verify cover rendering in dialog too
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_mathematics"))
      composeRule.onNodeWithTag("home_see_all_mathematics").performClick()
      composeRule.onNodeWithTag("home_see_all_dialog").assertIsDisplayed()
      waitForConditionMain(description = "See All dialog renders cover images") {
        composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
      }
    } finally {
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.preferencesStore.resetPersonalizationPreferences()
      }
      server.shutdown()
    }
  }

  @Test
  fun `OpenLibraryProvider and CoverUrlHelper prefer verified cover_i and archive img over speculative ISBN URLs`() = runBlocking {
    val server = MockWebServer()
    server.enqueue(
      MockResponse().setResponseCode(200).setBody(
        """
        {
          "numFound": 3,
          "start": 0,
          "docs": [
            {"key": "/works/OL10W", "title": "All Signals Book", "cover_i": 889911, "ia": ["all_signals_ia"], "isbn": ["9780134685991"]},
            {"key": "/works/OL11W", "title": "IA Plus ISBN Book", "ia": ["ia_preferred_book"], "isbn": ["9780321356680"]},
            {"key": "/works/OL12W", "title": "ISBN Only Book", "isbn": ["9780596009205"]}
          ]
        }
        """.trimIndent(),
      ),
    )
    server.start()
    try {
      val ol = OpenLibraryProvider(NetworkModule.createOkHttpClient(), moshi, baseUrl = server.url("/").toString())
      val items = ol.search(SearchQuery("Algorithms")).items
      assertEquals(3, items.size)
      assertEquals("https://covers.openlibrary.org/b/id/889911-M.jpg?default=false", items[0].coverUrl)
      assertEquals("https://archive.org/services/img/ia_preferred_book", items[1].coverUrl)
      assertEquals("https://covers.openlibrary.org/b/isbn/9780596009205-M.jpg?default=false", items[2].coverUrl)

      assertEquals(
        "https://archive.org/services/img/ia_preferred_book",
        CoverUrlHelper.selectBestCoverUrl(
          listOf(
            "https://covers.openlibrary.org/b/isbn/9780321356680-L.jpg?default=false",
            "https://archive.org/services/img/ia_preferred_book",
          ),
        ),
      )
      assertEquals(
        "https://covers.openlibrary.org/b/id/889911-M.jpg?default=false",
        CoverUrlHelper.selectBestCoverUrl(
          listOf(
            "https://archive.org/services/img/all_signals_ia",
            "https://covers.openlibrary.org/b/id/889911-M.jpg?default=false",
          ),
        ),
      )
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `HomeScreen renders local file covers offline and reloads failed remote covers when connectivity returns`() {
    val app = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val container = app.container
    setNetworkOnline(app, false)

    val pngBytes = encodedImageBytes(Bitmap.CompressFormat.PNG)
    val localCoverFile = File(app.cacheDir, "offline_home_cover_test.png").apply { writeBytes(pngBytes) }

    val allowRemoteSuccess = AtomicBoolean(false)
    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          if (request.path == "/recovered.png" && allowRemoteSuccess.get()) {
            MockResponse().setResponseCode(200).setHeader("Content-Type", "image/png").setBody(Buffer().write(pngBytes))
          } else {
            MockResponse().setResponseCode(503)
          }
      }
    server.start()

    try {
      Coil.imageLoader(app).memoryCache?.clear()
      val remoteUrl = server.url("/recovered.png").toString()
      val localBook =
        BookItem(
          id = "offline_local_1",
          providerId = "openstax",
          providerName = "OpenStax",
          tier = ProviderTier.FREE,
          title = "Local Cached Cover Book",
          authors = listOf("Local Author"),
          subjects = listOf("Mathematics"),
          coverUrl = "file://${localCoverFile.absolutePath}",
          isFree = true,
          downloadCount = 500,
        )
      val remoteBook =
        BookItem(
          id = "offline_remote_2",
          providerId = "open_library",
          providerName = "Open Library",
          tier = ProviderTier.FREE,
          title = "Recoverable Remote Cover",
          authors = listOf("Remote Author"),
          subjects = listOf("Mathematics"),
          coverUrl = remoteUrl,
          isFree = true,
          downloadCount = 400,
        )

      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.preferencesStore.resetPersonalizationPreferences()
        container.libraryDao.upsertCachedBooks(listOf(localBook, remoteBook).map(::toCachedEntity))
      }

      val vm = HomeViewModel(container = container, autoDiscoverOnInit = false)
      waitForConditionMain(description = "HomeViewModel loads offline cached books") {
        vm.uiState.value.sections.any { it.id == HomeCategoryId.MATHEMATICS && it.books.size == 2 }
      }

      val selectedDetailBook = mutableStateOf<BookItem?>(null)
      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme {
            val activeDetail = selectedDetailBook.value
            if (activeDetail == null) {
              Box(modifier = Modifier.width(420.dp).height(820.dp)) {
                HomeScreen(
                  viewModel = vm,
                  onOpenSearch = {},
                  onSelectCategory = {},
                  onOpenBookDetail = { clicked -> selectedDetailBook.value = clicked },
                  onOpenReader = {},
                  onOpenSettings = {},
                  onOpenAiAssistant = {},
                  onOpenDashboard = {},
                )
              }
            } else {
              BookDetailScreen(
                book = activeDetail,
                isDownloaded = false,
                isFavorite = false,
                isInQueue = false,
                isInCompare = false,
                matchScore = 88,
                matchReasons = emptyList(),
                similarBooks = emptyList(),
                downloadedIds = emptySet(),
                favoriteIds = emptySet(),
                downloadTask = null,
                collections = emptyList(),
                collectionIdsForBook = emptySet(),
                onBack = { selectedDetailBook.value = null },
                onToggleFavorite = {},
                onToggleQueue = {},
                onToggleCompare = {},
                onOpenCompare = {},
                onToggleBookInCollection = { _, _ -> },
                onCreateCollection = {},
                onShare = {},
                onDownload = {},
                onCancelDownload = {},
                onRetryDownload = {},
                onOpenReader = {},
                onOpenExternalUrl = {},
                onSelectSubject = {},
                onSearchAuthor = {},
                onOpenSimilarBook = {},
                onToggleSimilarFavorite = {},
              )
            }
          }
        }
      }

      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_mathematics"))
      // While offline: local file:// cover succeeds, remote 503 renders fallback
      waitForConditionMain(description = "Offline local cover loads and failed remote shows fallback") {
        val loaded = composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().size
        val fallback = composeRule.onAllNodesWithTag("cover_fallback_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size
        val loading = composeRule.onAllNodesWithTag("cover_loading_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size
        loaded == 1 && fallback >= 1 && loading == 0
      }

      // Restore network connectivity and allow HTTP 200 -> BookCoverThumbnail auto-reloads remote cover!
      allowRemoteSuccess.set(true)
      setNetworkOnline(app, true)

      waitForConditionMain(timeoutMs = 8_000L, description = "Remote cover auto-recovers after connectivity restoration") {
        val loaded = composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().size
        val loading = composeRule.onAllNodesWithTag("cover_loading_placeholder", useUnmergedTree = true).fetchSemanticsNodes().size
        loaded >= 2 && loading == 0
      }

      // Open BookDetailScreen from Home state and verify consistent cover rendering
      composeRule.runOnIdle {
        selectedDetailBook.value = remoteBook
      }
      waitForConditionMain(description = "BookDetailScreen renders the same cover URL") {
        composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
      }
    } finally {
      setNetworkOnline(app, true)
      localCoverFile.delete()
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.preferencesStore.resetPersonalizationPreferences()
      }
      server.shutdown()
    }
  }

  @Test
  fun `HomeViewModel prioritizes verified covers ahead of coverless papers and subpages without duplicate works`() {
    val app = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val container = app.container
    setNetworkOnline(app, false)

    val books = mutableListOf<BookItem>()
    // Coverless high-citation papers in OpenAlex / SSOAR & speculative ISBN OpenLibrary entries
    repeat(8) { i ->
      books +=
        BookItem(
          id = "coverless_oa_$i",
          providerId = "openalex_books",
          providerName = "OpenAlex",
          tier = ProviderTier.FREE,
          title = "Open Access Citation Paper $i",
          authors = listOf("Scholar OA $i"),
          subjects = listOf("Computer Science", "Open Access"),
          coverUrl = null,
          publishedDate = "2024",
          citationsOrReadsCount = 50_000 + i * 100,
          isFree = true,
        )
    }
    repeat(6) { i ->
      books +=
        BookItem(
          id = "wikisource_sub_$i",
          providerId = "wikisource_en",
          providerName = "Wikisource",
          tier = ProviderTier.FREE,
          title = "Classic Treatise/Chapter $i",
          authors = listOf("Wikisource Contributors"),
          subjects = listOf("Literature"),
          coverUrl = null,
          publishedDate = "2023",
          isFree = true,
        )
    }
    // Speculative ISBN-only cover book
    books +=
      BookItem(
        id = "ol_speculative_isbn",
        providerId = "open_library",
        providerName = "Open Library",
        tier = ProviderTier.FREE,
        title = "Speculative ISBN Mathematics",
        authors = listOf("Math Author X"),
        subjects = listOf("Mathematics"),
        coverUrl = "https://covers.openlibrary.org/b/isbn/9780134685991-M.jpg?default=false",
        publishedDate = "2020",
        downloadCount = 20_000,
        isFree = true,
      )
    // Distinct verified-cover books across key shelves (6 per category so dynamic shelves + all topic shelves remain populated)
    val coveredSpecs =
      buildList {
        (1..6).forEach { i -> add(Triple("cov_math_$i", "Calculus & Analysis Vol $i", listOf("Mathematics"))) }
        (1..6).forEach { i -> add(Triple("cov_psych_$i", "Cognitive Psychology Vol $i", listOf("Psychology"))) }
        (1..6).forEach { i -> add(Triple("cov_cs_$i", "Algorithms & Systems Vol $i", listOf("Computer Science", "Programming"))) }
        (1..6).forEach { i -> add(Triple("cov_lit_$i", "Classic World Novels Vol $i", listOf("Literature", "Novels"))) }
        (1..6).forEach { i -> add(Triple("cov_hist_$i", "World Civilizations Vol $i", listOf("History", "Open Access"))) }
      }
    coveredSpecs.forEachIndexed { idx, (id, title, subjs) ->
      books +=
        BookItem(
          id = id,
          providerId = if (idx % 2 == 0) "openstax" else "internet_archive",
          providerName = if (idx % 2 == 0) "OpenStax" else "Internet Archive",
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf("Verified Author $idx"),
          subjects = subjs,
          coverUrl = "https://covers.example.org/verified/$id.jpg",
          publishedDate = "${2010 + (idx % 15)}",
          downloadCount = 200 + idx,
          isFree = true,
        )
    }

    try {
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.preferencesStore.resetPersonalizationPreferences()
        container.libraryDao.upsertCachedBooks(books.map(::toCachedEntity))
      }

      val vm = HomeViewModel(container = container, autoDiscoverOnInit = false)
      waitForConditionMain(
        description = "HomeViewModel populates sections from mixed pool",
        detail = {
          val nonEmpty = vm.uiState.value.sections.filter { it.books.isNotEmpty() }.map { it.id.name to it.books.size }
          val dyn = vm.uiState.value.dynamicDiscoveryShelves.map { it.type.name to it.entries.size }
          "isLoading=${vm.uiState.value.isLoading} nonEmpty=$nonEmpty dyn=$dyn"
        },
      ) {
        !vm.uiState.value.isLoading &&
          vm.uiState.value.sections.count { it.books.isNotEmpty() } >= 4 &&
          vm.uiState.value.sections.any { it.id == HomeCategoryId.MATHEMATICS && it.books.isNotEmpty() }
      }

      val state = vm.uiState.value
      // Leading slot of populated Home shelves must be a verified cover (never buried behind coverless OpenAlex, Wikisource subpages, or /b/isbn/)
      val mathSec = state.sections.first { it.id == HomeCategoryId.MATHEMATICS }
      assertTrue(mathSec.books.isNotEmpty())
      assertTrue(
        "Mathematics must rank verified covers ahead of speculative /b/isbn/ URLs",
        mathSec.books.first().coverUrl?.contains("/verified/") == true,
      )

      val csSec = state.sections.firstOrNull { it.id == HomeCategoryId.CS_PROGRAMMING }
      assertTrue("CS shelf should be populated", csSec != null && csSec.books.isNotEmpty())
      assertTrue(
        "CS shelf must lead with verified cover ahead of 50k-citation coverless OpenAlex papers",
        csSec!!.books.first().coverUrl?.contains("/verified/") == true,
      )

      val litSec = state.sections.firstOrNull { it.id == HomeCategoryId.LITERATURE_NOVELS }
      assertTrue("Literature shelf should be populated", litSec != null && litSec.books.isNotEmpty())
      assertTrue(
        "Literature shelf must lead with verified cover ahead of Wikisource chapter subpages",
        litSec!!.books.first().coverUrl?.contains("/verified/") == true,
      )

      // Distinct works must preserve distinct cover URLs and have zero cross-section duplication
      val allShelfWorks =
        state.dynamicDiscoveryShelves.flatMap { s -> s.entries.map { RecommendationEngine.canonicalWorkKey(it.book) } } +
          state.sections.filter { it.id != HomeCategoryId.CONTINUE_READING }
            .flatMap { s -> s.books.map { RecommendationEngine.canonicalWorkKey(it) } }
      assertEquals("Zero cross-section work duplicates", allShelfWorks.size, allShelfWorks.toSet().size)

      val renderedCovers = state.sections.flatMap { it.books }.mapNotNull { it.coverUrl }
      assertEquals("Distinct books keep distinct cover URLs", renderedCovers.size, renderedCovers.toSet().size)
      assertNotEquals(0, renderedCovers.size)
    } finally {
      setNetworkOnline(app, true)
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.preferencesStore.resetPersonalizationPreferences()
      }
    }
  }

  @Test
  fun `QueryUnderstandingEngine and VerifiedSourceRegistry include cover-rich sources for Islamic Psychology CS and Literature`() {
    val islamicQu = QueryUnderstandingEngine.analyze(SearchQuery("Islamic Studies"))
    assertEquals(SearchDomain.ISLAMIC_HERITAGE, islamicQu.domain)

    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = NetworkModule.createOkHttpClient(),
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(NetworkModule.createOkHttpClient()) { OpdsServerConfig() },
      )

    val islamicRouted =
      VerifiedSourceRegistry.selectRelevantProviders(allProviders, SearchQuery("Islamic Studies")).map { it.descriptor.id }
    assertTrue("IslamHouse with covers must be routed for Islamic Studies", "islamhouse_api" in islamicRouted)

    val psychRouted =
      VerifiedSourceRegistry.selectRelevantProviders(allProviders, SearchQuery("Psychology")).map { it.descriptor.id }
    assertTrue(
      "Psychology should include cover-bearing book sources alongside academic repositories",
      psychRouted.any { it in setOf("open_library", "internet_archive", "openstax", "oersi_oer") },
    )

    val csRouted =
      VerifiedSourceRegistry.selectRelevantProviders(allProviders, SearchQuery("Computer Science Programming")).map { it.descriptor.id }
    assertTrue(
      "CS Programming should include cover-bearing sources alongside CS repositories",
      csRouted.any { it in setOf("open_library", "internet_archive", "oersi_oer") },
    )

    val litRouted =
      VerifiedSourceRegistry.selectRelevantProviders(allProviders, SearchQuery("classic literature")).map { it.descriptor.id }
    assertTrue(
      "Classic literature should include cover-bearing public catalogs",
      "gutendex" in litRouted && "open_library" in litRouted && "internet_archive" in litRouted,
    )
  }
}
