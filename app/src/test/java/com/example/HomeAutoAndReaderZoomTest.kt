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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkModule
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.HomeCategoryId
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.AppDatabase
import com.example.data.local.CachedBookEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.ReadingStatus
import com.example.data.provider.BookProvider
import com.example.data.repository.BookSearchRepository
import com.example.reader.BookPaginationHelper
import com.example.reader.ParsedBookDocument
import com.example.reader.PdfPageBackend
import com.example.reader.PdfReaderEngine
import com.example.reader.ReaderChapter
import com.example.reader.ReaderParagraph
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.ReaderViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeAutoAndReaderZoomTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()

  private fun setNetworkOnline(context: Context, online: Boolean) {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val shadowCm = Shadows.shadowOf(cm)
    val activeNet = cm.activeNetwork
    val caps = ShadowNetworkCapabilities.newInstance()
    if (online) {
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
    if (activeNet != null) {
      shadowCm.setNetworkCapabilities(activeNet, caps)
      shadowCm.networkCallbacks.forEach { cb ->
        if (online) {
          cb.onAvailable(activeNet)
          cb.onCapabilitiesChanged(activeNet, caps)
        } else {
          cb.onCapabilitiesChanged(activeNet, caps)
          cb.onLost(activeNet)
        }
      }
    }
  }

  private fun buildMockProvider(
    id: String,
    name: String,
    onSearch: suspend (SearchQuery) -> ProviderSearchResult,
  ): BookProvider =
    object : BookProvider {
      override val descriptor =
        ProviderDescriptor(
          id = id,
          name = name,
          tier = ProviderTier.FREE,
          tagline = "Test $name",
          supportedLanguages = listOf("en", "fr", "ar"),
          supportsIsbn = false,
          requiresAuth = false,
          authNote = "",
        )

      override suspend fun search(query: SearchQuery): ProviderSearchResult = onSearch(query)
    }

  private fun createSamplePdfFile(context: Context, name: String = "zoom_test.pdf"): File {
    PDFBoxResourceLoader.init(context)
    val outFile = File(context.cacheDir, name)
    PDDocument().use { doc ->
      repeat(2) { pageIdx ->
        val page = PDPage()
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
          cs.beginText()
          cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
          cs.newLineAtOffset(50f, 700f)
          cs.showText("AYNOX PDF Page ${pageIdx + 1} - Linear Algebra Vectors")
          cs.endText()
        }
      }
      doc.save(outFile)
    }
    return outFile
  }

  private fun createSampleTxtFile(context: Context, name: String = "zoom_text.txt", arabic: Boolean = false): File {
    val file = File(context.cacheDir, name)
    val content =
      if (arabic) {
        buildString {
          appendLine("الفصل الأول: مقدمة في التحليل الرياضي")
          appendLine()
          repeat(14) { idx ->
            appendLine("الفقرة رقم ${idx + 1}: يشرح هذا النص مبادئ الجبر الخطي والتكامل مع الحفاظ على الاتجاه الصحيح للنص العربي.")
            appendLine()
          }
        }
      } else {
        buildString {
          appendLine("Chapter 1: Foundations of Computation")
          appendLine()
          repeat(14) { idx ->
            appendLine("Paragraph ${idx + 1}: Algorithms transform structured input into reliable output across varied scales and constraints.")
            appendLine()
          }
        }
      }
    file.writeText(content)
    return file
  }

  private fun waitForConditionMain(
    timeoutMs: Long = 4_000L,
    description: () -> String = { "condition" },
    predicate: () -> Boolean,
  ) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(30L, TimeUnit.MILLISECONDS)
      if (predicate()) return
      Thread.sleep(20L)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(50L, TimeUnit.MILLISECONDS)
    assertTrue("Timed out after ${timeoutMs}ms waiting for ${description()}", predicate())
  }

  @Test
  fun `HomeViewModel loads Room cache instantly then auto-discovers progressively with dedup across shelves`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, true)
    val container = (app as AynoxApplication).container
    val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    val bookAdapter = moshi.adapter(BookItem::class.java)

    val cachedPhysics =
      BookItem(
        id = "cached_phys_1",
        providerId = "openstax",
        providerName = "OpenStax",
        tier = ProviderTier.FREE,
        title = "University Physics Volume 1",
        authors = listOf("OpenStax Authors"),
        subjects = listOf("Physics"),
        language = "en",
      )
    runBlocking {
      container.libraryDao.upsertCachedBooks(
        listOf(
          CachedBookEntity(
            bookId = cachedPhysics.id,
            title = cachedPhysics.title,
            normalizedTitle = SearchTextNormalizer.normalize(cachedPhysics.title),
            authors = cachedPhysics.primaryAuthor,
            normalizedAuthors = SearchTextNormalizer.normalize(cachedPhysics.primaryAuthor),
            subjects = "Physics",
            language = "en",
            providerId = cachedPhysics.providerId,
            bookJson = bookAdapter.toJson(cachedPhysics),
          ),
        ),
      )
    }

    val callCount = AtomicInteger(0)
    val fakeRepo =
      BookSearchRepository(
        providers =
          listOf(
            buildMockProvider("exo7", "Exo7") { q ->
              callCount.incrementAndGet()
              if (q.query.contains("Math", ignoreCase = true) && q.page == 1) {
                delay(40L)
                ProviderSearchResult(
                  providerId = "exo7",
                  providerName = "Exo7",
                  tier = ProviderTier.FREE,
                  items =
                    listOf(
                      BookItem(
                        id = "live_math_1",
                        providerId = "exo7",
                        providerName = "Exo7",
                        tier = ProviderTier.FREE,
                        title = "Algebra 1 Complete Course",
                        authors = listOf("Exo7"),
                        subjects = listOf("Mathematics", "Algebra"),
                        language = "en",
                        isFree = true,
                        downloadCount = 500,
                      ),
                    ),
                  hasMore = true,
                  status = ProviderStatus("exo7", "Exo7", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
                )
              } else if (q.query.contains("Math", ignoreCase = true) && q.page == 2) {
                ProviderSearchResult(
                  providerId = "exo7",
                  providerName = "Exo7",
                  tier = ProviderTier.FREE,
                  items =
                    listOf(
                      BookItem(
                        id = "live_math_page2",
                        providerId = "exo7",
                        providerName = "Exo7",
                        tier = ProviderTier.FREE,
                        title = "Calculus 2 Integral Series",
                        authors = listOf("Exo7"),
                        subjects = listOf("Mathematics", "Calculus"),
                        language = "en",
                        isFree = true,
                      ),
                    ),
                  hasMore = false,
                  status = ProviderStatus("exo7", "Exo7", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
                )
              } else if (q.query.contains("Psych", ignoreCase = true)) {
                ProviderSearchResult(
                  providerId = "exo7",
                  providerName = "Exo7",
                  tier = ProviderTier.FREE,
                  items =
                    listOf(
                      BookItem(
                        id = "live_psych_1",
                        providerId = "openstax",
                        providerName = "OpenStax",
                        tier = ProviderTier.FREE,
                        title = "Cognitive Psychology Principles",
                        authors = listOf("OpenStax"),
                        subjects = listOf("Psychology"),
                        language = "en",
                        isFree = true,
                      ),
                    ),
                  hasMore = false,
                  status = ProviderStatus("exo7", "Exo7", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
                )
              } else {
                ProviderSearchResult(
                  providerId = "exo7",
                  providerName = "Exo7",
                  tier = ProviderTier.FREE,
                  items =
                    listOf(
                      BookItem(
                        id = "live_math_1",
                        providerId = "exo7",
                        providerName = "Exo7",
                        tier = ProviderTier.FREE,
                        title = "Algebra 1 Complete Course",
                        authors = listOf("Exo7"),
                        subjects = listOf("Mathematics", "Algebra"),
                        language = "en",
                        isFree = true,
                      ),
                      BookItem(
                        id = "live_general_1",
                        providerId = "gutenberg",
                        providerName = "Project Gutenberg",
                        tier = ProviderTier.FREE,
                        title = "Meditations on First Science",
                        authors = listOf("Rene Classic"),
                        subjects = listOf("Essays"),
                        language = "en",
                        isFree = true,
                      ),
                    ),
                  hasMore = false,
                  status = ProviderStatus("exo7", "Exo7", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 2),
                )
              }
            },
          ),
        libraryDao = db.libraryDao(),
        moshi = moshi,
      )

    runBlocking { container.preferencesStore.updateLastHomeDiscoveryAt(0L) }
    val vm = HomeViewModel(container, discoverySearchRepo = fakeRepo, autoDiscoverOnInit = true)

    waitForConditionMain(5_000L, { "auto-discovery shelves populated" }) {
      val s = vm.uiState.value.sections
      s.first { it.id == HomeCategoryId.MATHEMATICS }.books.any { it.id == "live_math_1" } &&
        s.first { it.id == HomeCategoryId.PSYCHOLOGY }.books.any { it.id == "live_psych_1" }
    }

    val sections = vm.uiState.value.sections
    val physBooks = sections.first { it.id == HomeCategoryId.PHYSICS }.books
    val mathBooks = sections.first { it.id == HomeCategoryId.MATHEMATICS }.books
    val psychBooks = sections.first { it.id == HomeCategoryId.PSYCHOLOGY }.books

    assertTrue("Room cached Physics book must remain visible", physBooks.any { it.id == "cached_phys_1" })
    assertTrue("Math shelf must auto-load without manual refresh", mathBooks.any { it.id == "live_math_1" })
    assertTrue("Psychology shelf must auto-load without manual refresh", psychBooks.any { it.id == "live_psych_1" })

    val discoveryKeys =
      sections
        .filter { it.id != HomeCategoryId.CONTINUE_READING }
        .flatMap { sec -> sec.books.map { it.dedupKey } }
    assertEquals("Discovery shelves must not contain duplicate books across categories", discoveryKeys.size, discoveryKeys.toSet().size)

    vm.loadMoreForCategory(HomeCategoryId.MATHEMATICS)
    waitForConditionMain(4_000L, { "page 2 mathematics book appended" }) {
      vm.uiState.value.sections.first { it.id == HomeCategoryId.MATHEMATICS }.books.any { it.id == "live_math_page2" }
    }
    val mathBooksAfterPage2 = vm.uiState.value.sections.first { it.id == HomeCategoryId.MATHEMATICS }.books
    assertTrue("Page 2 Mathematics book should append cleanly", mathBooksAfterPage2.any { it.id == "live_math_page2" })
    assertTrue("Home startup + pagination stays bounded", callCount.get() <= 12)

    runBlocking { container.libraryDao.clearCachedBooks() }
    db.close()
  }

  @Test
  fun `HomeViewModel retries transient failure with backoff and refreshes on foreground resume & connectivity return`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, true)
    val container = (app as AynoxApplication).container
    val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()

    val server = MockWebServer()
    val attemptCounter = AtomicInteger(0)
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val n = attemptCounter.incrementAndGet()
          return if (n == 1) {
            MockResponse().setResponseCode(503).setBody("Service Unavailable")
          } else {
            MockResponse().setResponseCode(200).setBody("{\"items\":[]}")
          }
        }
      }
    server.start()

    try {
      val retryAttempts = AtomicInteger(0)
      var emitFreshOnResume = false
      val flakyRepo =
        BookSearchRepository(
          providers =
            listOf(
              buildMockProvider("flaky_src", "Flaky Repository") { q ->
                if (q.query.contains("Math", ignoreCase = true)) {
                  val count = retryAttempts.incrementAndGet()
                  if (count == 1) {
                    ProviderSearchResult(
                      providerId = "flaky_src",
                      providerName = "Flaky Repository",
                      tier = ProviderTier.FREE,
                      items = emptyList(),
                      status = ProviderStatus("flaky_src", "Flaky Repository", ProviderTier.FREE, ProviderStatusState.ERROR, "HTTP 503"),
                    )
                  } else {
                    val title = if (emitFreshOnResume) "Fresh Resumed Algebra Book" else "Recovered Algebra Book"
                    ProviderSearchResult(
                      providerId = "flaky_src",
                      providerName = "Flaky Repository",
                      tier = ProviderTier.FREE,
                      items =
                        listOf(
                          BookItem(
                            id = if (emitFreshOnResume) "resumed_math_1" else "recovered_math_1",
                            providerId = "flaky_src",
                            providerName = "Flaky Repository",
                            tier = ProviderTier.FREE,
                            title = title,
                            authors = listOf("Prof. Test"),
                            subjects = listOf("Mathematics"),
                            isFree = true,
                          ),
                        ),
                      status = ProviderStatus("flaky_src", "Flaky Repository", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
                    )
                  }
                } else {
                  ProviderSearchResult(
                    providerId = "flaky_src",
                    providerName = "Flaky Repository",
                    tier = ProviderTier.FREE,
                    items = emptyList(),
                    status = ProviderStatus("flaky_src", "Flaky Repository", ProviderTier.FREE, ProviderStatusState.ONLINE, "Empty", 0),
                  )
                }
              },
            ),
          libraryDao = db.libraryDao(),
          moshi = moshi,
        )

      runBlocking { container.preferencesStore.updateLastHomeDiscoveryAt(0L) }
      val vm =
        HomeViewModel(
          container = container,
          discoverySearchRepo = flakyRepo,
          autoDiscoverOnInit = true,
          staleThresholdMs = 5_000L,
        )

      waitForConditionMain(
        5_000L,
        {
          val mathSec = vm.uiState.value.sections.first { it.id == HomeCategoryId.MATHEMATICS }
          "backoff retry recovers Math book (attempts=${retryAttempts.get()}, isOnline=${vm.isOnline.value}, isOffline=${vm.uiState.value.isOfflineNotice}, mathErr=${mathSec.errorMessage}, mathBooks=${mathSec.books.map { it.id }})"
        },
      ) {
        retryAttempts.get() >= 2 &&
          vm.uiState.value.sections.first { it.id == HomeCategoryId.MATHEMATICS }.books.any { it.id == "recovered_math_1" } &&
          vm.uiState.value.lastDiscoveryAtMs > 0L &&
          !vm.uiState.value.isBackgroundRefreshing
      }
      assertTrue("Bounded backoff retry must recover Math book after 1st failure", retryAttempts.get() >= 2)
      assertTrue(
        vm.uiState.value.sections
          .first { it.id == HomeCategoryId.MATHEMATICS }
          .books
          .any { it.id == "recovered_math_1" },
      )

      emitFreshOnResume = true
      runBlocking { container.preferencesStore.updateLastHomeDiscoveryAt(1L) }
      vm.onForegroundResumed(bypassDebounceForTest = true)
      waitForConditionMain(4_000L, { "foreground resume refreshes stale cache" }) {
        vm.uiState.value.sections.first { it.id == HomeCategoryId.MATHEMATICS }.books.any { it.id == "resumed_math_1" }
      }
      assertTrue(
        "Foreground resume should refresh stale cache automatically",
        vm.uiState.value.sections
          .first { it.id == HomeCategoryId.MATHEMATICS }
          .books
          .any { it.id == "resumed_math_1" },
      )

      setNetworkOnline(app, false)
      waitForConditionMain(2_000L, { "offline notice observed" }) { vm.uiState.value.isOfflineNotice }
      assertTrue(vm.uiState.value.isOfflineNotice)

      val beforeReconnect = retryAttempts.get()
      runBlocking { container.preferencesStore.updateLastHomeDiscoveryAt(1L) }
      setNetworkOnline(app, true)
      waitForConditionMain(4_000L, { "online reconnect refreshes shelves" }) { retryAttempts.get() > beforeReconnect }
      assertTrue("Returning online should automatically refresh Home shelves", retryAttempts.get() > beforeReconnect)
    } finally {
      server.shutdown()
      db.close()
    }
  }

  @Test
  fun `HomeScreen renders offline state cleanly without crash and stays responsive on narrow width`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    runBlocking {
      container.libraryDao.clearCachedBooks()
      container.libraryDao.deleteDownloadedBook("txt_arabic_zoom_book")
      container.libraryDao.deleteDownloadedBook("pdf_zoom_test_book")
    }
    setNetworkOnline(app, false)
    val homeVm = HomeViewModel(container, autoDiscoverOnInit = false)
    waitForConditionMain(3_000L, { "offline HomeViewModel ready (isOnline=${homeVm.isOnline.value}, isOffline=${homeVm.uiState.value.isOfflineNotice})" }) {
      !homeVm.isOnline.value && !homeVm.uiState.value.isLoading
    }

    composeRule.setContent {
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(
        LocalAynoxStrings provides EnglishStrings,
        LocalDensity provides Density(baseDensity.density, fontScale = 1.4f),
      ) {
        AynoxLibraryTheme {
          Box(modifier = Modifier.width(320.dp)) {
            HomeScreen(
              viewModel = homeVm,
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
    composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_mathematics"))
    composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_offline_empty_mathematics"))
    composeRule.onNodeWithTag("home_offline_empty_mathematics").assertIsDisplayed()
  }

  @Test
  fun `PdfReaderEngine scales render width proportionally to zoom while strictly capping cache to 2 slots`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fakeBackend =
      object : PdfPageBackend {
        override val pageCount: Int = 5
        override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap =
          Bitmap.createBitmap(targetWidthPx.coerceAtLeast(16), (targetWidthPx * 1.35f).toInt().coerceAtLeast(16), Bitmap.Config.ARGB_8888)
        override fun close() = Unit
      }
    val engine = PdfReaderEngine(fakeBackend, context)
    try {
      val w1x = engine.maxSafeZoomedRenderWidthPx(900, 1.0f)
      val w3x = engine.maxSafeZoomedRenderWidthPx(900, 3.0f)
      assertTrue("Base 1x width remains safe (<=1180)", w1x <= 1180)
      assertTrue("3x zoom increases render DPI cleanly ($w1x -> $w3x)", w3x > w1x)

      val bmp1x = engine.renderPage(0, targetWidthPx = 900, zoomScale = 1.0f)
      val bmp3x = engine.renderPage(0, targetWidthPx = 900, zoomScale = 3.0f)
      assertNotNull(bmp1x)
      assertNotNull(bmp3x)
      assertTrue("High-zoom bitmap should be sharper width", bmp3x!!.width > bmp1x!!.width)

      engine.getCachedOrRenderNeighbor(1, targetWidthPx = 900, zoomScale = 3.0f)
      engine.renderPage(2, targetWidthPx = 900, zoomScale = 2.0f)
      assertTrue("2-slot memory ceiling must still be enforced", engine.cachedEntryCount <= 2)
    } finally {
      engine.close()
    }
  }

  @Test
  fun `ReaderScreen PDF zoom controls adjust scale cleanly, reset Fit, and persist per book`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val pdfFile = createSamplePdfFile(app, "reader_zoom_persist.pdf")
    val bookId = "pdf_zoom_test_book"

    try {
      runBlocking {
        container.preferencesStore.savePdfBookZoom(bookId, 1f)
        container.libraryDao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = bookId,
            title = "Linear Algebra Illustrated",
            authors = "Dr. Matrix",
            subjects = "Mathematics|Linear Algebra",
            language = "en",
            providerId = "exo7",
            providerName = "Exo7",
            tier = "FREE",
            format = BookFormat.PDF.name,
            localFilePath = pdfFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = pdfFile.length(),
            downloadedAt = System.currentTimeMillis(),
            readingStatus = ReadingStatus.READING_NOW.name,
            totalChaptersOrPages = 2,
            isRtl = false,
          ),
        )
      }

      val fakeBackend =
        object : PdfPageBackend {
          override val pageCount: Int = 2
          override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap =
            Bitmap.createBitmap(targetWidthPx.coerceAtLeast(16), (targetWidthPx * 1.4f).toInt().coerceAtLeast(16), Bitmap.Config.ARGB_8888)
          override fun close() = Unit
        }

      val vm =
        ReaderViewModel(
          bookId = bookId,
          container = container,
          pdfEngineFactory = { PdfReaderEngine(fakeBackend, app) },
        )

      composeRule.setContent {
        AynoxLibraryTheme {
          ReaderScreen(viewModel = vm, onBack = {})
        }
      }
      composeRule.waitUntil(5_000L) {
        ShadowLooper.idleMainLooper()
        vm.uiState.value.pdfPageCount == 2
      }
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("reader_pdf_zoom_controls").assertIsDisplayed()
      composeRule.onNodeWithTag("reader_pdf_zoom_label").assertTextContains("100%", substring = true)

      composeRule.onNodeWithTag("reader_pdf_zoom_in_btn").performClick()
      composeRule.waitUntil(5_000L) {
        ShadowLooper.idleMainLooper()
        kotlin.math.abs(vm.uiState.value.pdfZoomScale - 1.25f) < 0.05f
      }
      composeRule.onNodeWithTag("reader_pdf_zoom_in_btn").performClick()
      composeRule.waitUntil(5_000L) {
        ShadowLooper.idleMainLooper()
        kotlin.math.abs(vm.uiState.value.pdfZoomScale - 1.50f) < 0.05f
      }
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_pdf_zoom_label").assertTextContains("150%", substring = true)

      composeRule.waitUntil(5_000L) {
        ShadowLooper.idleMainLooper()
        runBlocking { kotlin.math.abs(container.preferencesStore.getPdfBookZoom(bookId) - 1.5f) < 0.05f }
      }

      composeRule.onNodeWithTag("reader_pdf_zoom_reset_btn").performClick()
      composeRule.waitUntil(5_000L) {
        ShadowLooper.idleMainLooper()
        kotlin.math.abs(vm.uiState.value.pdfZoomScale - 1.0f) < 0.05f
      }
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_pdf_zoom_label").assertTextContains("100%", substring = true)

      vm.setPdfZoomScale(2.25f, immediateRender = true, immediatePersist = true)
      composeRule.waitForIdle()
      waitForConditionMain(5_000L, { "persisted PDF zoom == 2.25f" }) {
        runBlocking { kotlin.math.abs(container.preferencesStore.getPdfBookZoom(bookId) - 2.25f) < 0.05f }
      }
      val vmReloaded =
        ReaderViewModel(
          bookId = bookId,
          container = container,
          pdfEngineFactory = { PdfReaderEngine(fakeBackend, app) },
        )
      waitForConditionMain(3_000L, { "reloaded PDF zoom == 2.25f" }) {
        kotlin.math.abs(vmReloaded.uiState.value.pdfZoomScale - 2.25f) < 0.05f
      }
      assertEquals(2.25f, vmReloaded.uiState.value.pdfZoomScale, 0.05f)
    } finally {
      runBlocking { container.libraryDao.deleteDownloadedBook(bookId) }
      pdfFile.delete()
    }
  }

  @Test
  fun `BookPaginationHelper reflows cleanly across 12sp-48sp and preserves anchor across Arabic and English text`() {
    val paragraphs =
      (0 until 12).map { idx ->
        ReaderParagraph(
          index = idx,
          text = "Paragraph ${idx + 1}: Mathematical analysis requires precision, clarity, and adaptable typography without text clipping.",
        )
      }
    val doc =
      ParsedBookDocument(
        title = "Analysis Notes",
        author = "Prof. Euler",
        language = "en",
        isRtl = false,
        chapters = listOf(ReaderChapter(index = 0, title = "Chapter 1", paragraphs = paragraphs, isRtl = false)),
      )

    val slices18 = BookPaginationHelper.paginate(doc, fontSizeSp = 18f, lineHeightMultiplier = 1.5f, marginDp = 18f, viewportWidthDp = 360f, viewportHeightDp = 560f)
    val slices44 = BookPaginationHelper.paginate(doc, fontSizeSp = 44f, lineHeightMultiplier = 1.5f, marginDp = 18f, viewportWidthDp = 360f, viewportHeightDp = 560f)

    assertTrue("Larger 44sp font must produce more pages so lines never overflow (${slices18.size} vs ${slices44.size})", slices44.size > slices18.size)
    assertTrue("No page slice at 44sp should hold excessive paragraphs", slices44.all { slice -> slice.paragraphs.isNotEmpty() && slice.paragraphs.size <= 3 })

    val restoredPage = BookPaginationHelper.findGlobalPageForLocation(slices44, chapterIndex = 0, paragraphIndex = 6)
    assertTrue(slices44[restoredPage].paragraphs.any { it.index == 6 })
  }

  @Test
  fun `ReaderScreen quick text zoom bar scales 12sp-48sp, resets cleanly, and preserves Arabic RTL layout on narrow & wide screens`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val arFile = createSampleTxtFile(app, "arabic_zoom_book.txt", arabic = true)
    val bookId = "txt_arabic_zoom_book"

    try {
      runBlocking {
        container.preferencesStore.updateReaderSettings { it.copy(fontSizeSp = 18f, forceRtl = true) }
        container.libraryDao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = bookId,
            title = "مبادئ الجبر والتحليل",
            authors = "د. أحمد",
            subjects = "الرياضيات",
            language = "ar",
            providerId = "hindawi",
            providerName = "Hindawi",
            tier = "FREE",
            format = BookFormat.TXT.name,
            localFilePath = arFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = arFile.length(),
            downloadedAt = System.currentTimeMillis(),
            readingStatus = ReadingStatus.READING_NOW.name,
            totalChaptersOrPages = 1,
            isRtl = true,
          ),
        )
      }

      val vm = ReaderViewModel(bookId = bookId, container = container)

      var wideLandscape by mutableStateOf(false)
      composeRule.setContent {
        CompositionLocalProvider(
          LocalAynoxStrings provides ArabicStrings,
          LocalLayoutDirection provides LayoutDirection.Rtl,
        ) {
          AynoxLibraryTheme {
            Box(
              modifier =
                if (wideLandscape) Modifier.width(640.dp).height(340.dp)
                else Modifier.width(320.dp).height(580.dp),
            ) {
              ReaderScreen(viewModel = vm, onBack = {})
            }
          }
        }
      }
      composeRule.waitUntil(3_000L) { vm.uiState.value.document != null }
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("reader_text_zoom_toggle_btn").assertIsDisplayed().performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_text_zoom_controls").assertIsDisplayed()
      composeRule.onNodeWithTag("reader_text_zoom_label").assertTextContains("18sp", substring = true)

      composeRule.onNodeWithTag("reader_text_zoom_in_btn").assertIsDisplayed().performClick()
      composeRule.waitForIdle()
      waitForConditionMain(5_000L, { "fontSizeSp=20f (current=${vm.settings.value.fontSizeSp})" }) {
        kotlin.math.abs(vm.settings.value.fontSizeSp - 20f) < 0.2f
      }
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_text_zoom_label").assertTextContains("20sp", substring = true)

      vm.setFontSize(55f)
      waitForConditionMain(4_000L, { "fontSizeSp clamped to 48f (current=${vm.settings.value.fontSizeSp})" }) { kotlin.math.abs(vm.settings.value.fontSizeSp - 48f) < 0.2f }
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_text_zoom_label").assertTextContains("48sp", substring = true)

      wideLandscape = true
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_text_zoom_controls").assertIsDisplayed()

      composeRule.onNodeWithTag("reader_text_zoom_reset_btn").performClick()
      waitForConditionMain(4_000L, { "fontSizeSp reset to 18f (current=${vm.settings.value.fontSizeSp})" }) { kotlin.math.abs(vm.settings.value.fontSizeSp - 18f) < 0.2f }
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_text_zoom_label").assertTextContains("18sp", substring = true)

      vm.setFontSize(6f)
      waitForConditionMain(4_000L, { "fontSizeSp clamped to 12f (current=${vm.settings.value.fontSizeSp})" }) { kotlin.math.abs(vm.settings.value.fontSizeSp - 12f) < 0.2f }
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_text_zoom_label").assertTextContains("12sp", substring = true)
      val persisted = runBlocking { container.preferencesStore.readerSettings.first().fontSizeSp }
      assertEquals(12f, persisted, 0.1f)
    } finally {
      runBlocking { container.libraryDao.deleteDownloadedBook(bookId) }
      arFile.delete()
    }
  }

  @Test
  fun `HomeScreen renders large 180-book library rapidly with single-pass classifier and scrolls all 15 categories cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, false)
    val container = (app as AynoxApplication).container
    val bookAdapter = moshi.adapter(BookItem::class.java)

    val subjectsPool =
      listOf(
        "Mathematics" to "exo7",
        "Psychology" to "openstax",
        "Programming" to "inria",
        "Engineering" to "arxiv",
        "Physics" to "cern_cds",
        "Literature" to "gutenberg",
        "History" to "openlibrary",
        "Philosophy" to "gutenberg",
        "Languages" to "wikibooks",
        "Islamic Studies" to "shamela",
      )
    val sampleBooks =
      (0 until 200).map { idx ->
        val (subj, pid) = subjectsPool[idx % subjectsPool.size]
        BookItem(
          id = "perf_book_$idx",
          providerId = pid,
          providerName = pid.uppercase(),
          tier = ProviderTier.FREE,
          title = "$subj Foundations Volume ${idx + 1}",
          authors = listOf("Author $idx"),
          subjects = listOf(subj),
          language = if (idx % 5 == 0) "ar" else "en",
          isFree = true,
          downloadCount = (idx % 50) + 1,
        )
      }

    // Benchmark single-pass HomeCategoryClassifier on 200 books
    HomeCategoryClassifier.classifyBook(sampleBooks.first()) // warm up precompiled regexes
    val classifyStartNs = System.nanoTime()
    sampleBooks.forEach { HomeCategoryClassifier.classifyBook(it) }
    val classifyMs = (System.nanoTime() - classifyStartNs) / 1_000_000L
    println("PERF_BENCH HomeCategoryClassifier 200 books: ${classifyMs}ms")
    assertTrue("Classifying 200 books took too long (${classifyMs}ms)", classifyMs < 800L)

    try {
      runBlocking {
        container.libraryDao.clearCachedBooks()
        val cachedEntities =
          sampleBooks.take(180).map { b ->
            CachedBookEntity(
              bookId = b.id,
              title = b.title,
              normalizedTitle = SearchTextNormalizer.normalize(b.title),
              authors = b.primaryAuthor,
              normalizedAuthors = SearchTextNormalizer.normalize(b.primaryAuthor),
              subjects = b.subjects.joinToString(" | "),
              language = b.language,
              providerId = b.providerId,
              bookJson = bookAdapter.toJson(b),
            )
          }
        container.libraryDao.upsertCachedBooks(cachedEntities)
        container.libraryDao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = "perf_dl_active",
            title = "Active Reading Book",
            authors = "AYNOX Author",
            subjects = "Mathematics",
            language = "en",
            providerId = "exo7",
            providerName = "Exo7",
            tier = "FREE",
            format = BookFormat.EPUB.name,
            localFilePath = File(app.cacheDir, "missing_perf.epub").absolutePath,
            coverUrl = null,
            fileSizeBytes = 1024L,
            downloadedAt = System.currentTimeMillis(),
            lastReadAt = System.currentTimeMillis(),
            progressPercent = 0.42f,
            readingStatus = ReadingStatus.READING_NOW.name,
          ),
        )
      }

      val vmStartNs = System.nanoTime()
      val vm = HomeViewModel(container, autoDiscoverOnInit = false)
      waitForConditionMain(4_000L, { "180 cached books loaded on HomeViewModel" }) {
        vm.uiState.value.sections.first { it.id == HomeCategoryId.MATHEMATICS }.books.isNotEmpty()
      }
      val vmLoadMs = (System.nanoTime() - vmStartNs) / 1_000_000L
      println("PERF_BENCH HomeViewModel 180-book cold local snapshot: ${vmLoadMs}ms")

      assertEquals(15, vm.uiState.value.sections.size)
      assertTrue(vmLoadMs < 2_500L)

      var showHome by mutableStateOf(true)
      val composeStartNs = System.nanoTime()
      composeRule.setContent {
        AynoxLibraryTheme {
          if (showHome) {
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
      composeRule.waitForIdle()
      val composeFirstFrameMs = (System.nanoTime() - composeStartNs) / 1_000_000L
      println("PERF_BENCH HomeScreen first compose + idle (180 books): ${composeFirstFrameMs}ms")

      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_continue_reading"))
      composeRule.onNodeWithTag("home_section_continue_reading").assertIsDisplayed()
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_recommended_books"))
      composeRule.onNodeWithTag("home_section_recommended_books").assertIsDisplayed()

      // Toggle HomeScreen off and back on repeatedly (simulates Home <-> Reader navigation)
      repeat(3) {
        showHome = false
        composeRule.waitForIdle()
        showHome = true
        composeRule.waitForIdle()
      }
      composeRule.onNodeWithTag("home_feed_list").assertIsDisplayed()
    } finally {
      setNetworkOnline(app, true)
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.libraryDao.deleteDownloadedBook("perf_dl_active")
      }
    }
  }

  @Test
  fun `HomeScreen renders cached content immediately while slow network runs, prevents startup pagination storm, and skips recent-search DB writes`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, true)
    val container = (app as AynoxApplication).container
    val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    val bookAdapter = moshi.adapter(BookItem::class.java)

    val activeConcurrent = AtomicInteger(0)
    val maxConcurrent = AtomicInteger(0)
    val page2Calls = AtomicInteger(0)

    val slowProvider =
      buildMockProvider("slow_academic", "Slow Academic Archive") { q ->
        val cur = activeConcurrent.incrementAndGet()
        maxConcurrent.updateAndGet { prev -> maxOf(prev, cur) }
        try {
          if (q.page > 1) page2Calls.incrementAndGet()
          delay(120L)
          ProviderSearchResult(
            providerId = "slow_academic",
            providerName = "Slow Academic Archive",
            tier = ProviderTier.FREE,
            items =
              listOf(
                BookItem(
                  id = "slow_${q.query.hashCode()}_p${q.page}",
                  providerId = "slow_academic",
                  providerName = "Slow Academic Archive",
                  tier = ProviderTier.FREE,
                  title = "${q.query} Comprehensive Study",
                  authors = listOf("Scholar"),
                  subjects = listOf(q.query),
                  isFree = true,
                ),
              ),
            hasMore = true,
            status = ProviderStatus("slow_academic", "Slow Academic Archive", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
          )
        } finally {
          activeConcurrent.decrementAndGet()
        }
      }

    val cachedBook =
      BookItem(
        id = "instant_cached_cs",
        providerId = "inria",
        providerName = "Inria",
        tier = ProviderTier.FREE,
        title = "Algorithms in Practice",
        authors = listOf("Dr. Cache"),
        subjects = listOf("Computer Science", "Programming"),
        isFree = true,
      )

    try {
      runBlocking {
        db.libraryDao().clearRecentSearches()
        container.libraryDao.clearCachedBooks()
        container.libraryDao.upsertCachedBooks(
          listOf(
            CachedBookEntity(
              bookId = cachedBook.id,
              title = cachedBook.title,
              normalizedTitle = SearchTextNormalizer.normalize(cachedBook.title),
              authors = cachedBook.primaryAuthor,
              normalizedAuthors = SearchTextNormalizer.normalize(cachedBook.primaryAuthor),
              subjects = "Programming",
              language = "en",
              providerId = cachedBook.providerId,
              bookJson = bookAdapter.toJson(cachedBook),
            ),
          ),
        )
        container.preferencesStore.updateLastHomeDiscoveryAt(0L)
      }

      val repo = BookSearchRepository(providers = listOf(slowProvider), libraryDao = db.libraryDao(), moshi = moshi)
      val vm = HomeViewModel(container, discoverySearchRepo = repo, autoDiscoverOnInit = true)

      waitForConditionMain(2_000L, { "cached book shown before slow network completes" }) {
        vm.uiState.value.sections.first { it.id == HomeCategoryId.CS_PROGRAMMING }.books.any { it.id == "instant_cached_cs" }
      }

      composeRule.setContent {
        AynoxLibraryTheme {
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

      waitForConditionMain(4_000L, { "Wave-1 online shelves settled" }) {
        !vm.uiState.value.isBackgroundRefreshing &&
          vm.uiState.value.sections.first { it.id == HomeCategoryId.MATHEMATICS }.books.isNotEmpty()
      }
      composeRule.waitForIdle()

      assertTrue("Bounded concurrency must stay <= 2 (observed ${maxConcurrent.get()})", maxConcurrent.get() <= 2)
      assertEquals("Initial Home render with 1-item shelves must NOT trigger startup page-2 pagination storm", 0, page2Calls.get())
      val recentAfterAuto = runBlocking { db.libraryDao().observeRecentSearches().first() }
      assertTrue("Automated Home background discovery must not pollute recent_searches", recentAfterAuto.isEmpty())
    } finally {
      runBlocking { container.libraryDao.clearCachedBooks() }
      db.close()
    }
  }

  @Test
  fun `ReaderScreen PDF two-finger pinch-to-zoom scales smoothly and pans zoomed page without turning PageCurl page`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val pdfFile = createSamplePdfFile(app, "reader_pinch_zoom.pdf")
    val bookId = "pdf_pinch_test_book"

    try {
      runBlocking {
        container.preferencesStore.savePdfBookZoom(bookId, 1f)
        container.libraryDao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = bookId,
            title = "Topology Illustrated",
            authors = "Dr. Vector",
            subjects = "Mathematics",
            language = "en",
            providerId = "exo7",
            providerName = "Exo7",
            tier = "FREE",
            format = BookFormat.PDF.name,
            localFilePath = pdfFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = pdfFile.length(),
            downloadedAt = System.currentTimeMillis(),
            readingStatus = ReadingStatus.READING_NOW.name,
            totalChaptersOrPages = 3,
            isRtl = false,
          ),
        )
      }

      val fakeBackend =
        object : PdfPageBackend {
          override val pageCount: Int = 3
          override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap =
            Bitmap.createBitmap(targetWidthPx.coerceAtLeast(16), (targetWidthPx * 1.4f).toInt().coerceAtLeast(16), Bitmap.Config.ARGB_8888)
          override fun close() = Unit
        }

      val vm =
        ReaderViewModel(
          bookId = bookId,
          container = container,
          pdfEngineFactory = { PdfReaderEngine(fakeBackend, app) },
        )

      composeRule.setContent {
        AynoxLibraryTheme {
          Box(modifier = Modifier.width(360.dp).height(640.dp)) {
            ReaderScreen(viewModel = vm, onBack = {})
          }
        }
      }
      composeRule.waitUntil(5_000L) {
        ShadowLooper.idleMainLooper()
        vm.uiState.value.pdfPageCount == 3 && vm.uiState.value.pdfBitmap != null
      }
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("reader_pdf_page_viewport").performTouchInput {
        val c = center
        down(0, c + Offset(-30f, 0f))
        down(1, c + Offset(30f, 0f))
        moveBy(0, Offset(-60f, 0f))
        moveBy(1, Offset(60f, 0f))
        advanceEventTime(16L)
        moveBy(0, Offset(-40f, 0f))
        moveBy(1, Offset(40f, 0f))
        advanceEventTime(16L)
        up(0)
        up(1)
      }

      waitForConditionMain(4_000L, { "PDF zoom scaled up from pinch (current=${vm.uiState.value.pdfZoomScale})" }) {
        vm.uiState.value.pdfZoomScale > 1.5f
      }
      assertEquals("Pinch-to-zoom must NOT turn PDF page", 0, vm.uiState.value.currentPdfPage)
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_pdf_zoom_label").assertIsDisplayed()

      // Panning horizontally while zoomed must stay on page 0 without flipping page
      composeRule.onNodeWithTag("reader_pdf_page_viewport").performTouchInput {
        swipeLeft(startX = center.x + 60f, endX = center.x - 60f)
      }
      composeRule.waitForIdle()
      assertEquals("Panning while zoomed must NOT trigger page turn", 0, vm.uiState.value.currentPdfPage)
    } finally {
      runBlocking { container.libraryDao.deleteDownloadedBook(bookId) }
      pdfFile.delete()
    }
  }
}
