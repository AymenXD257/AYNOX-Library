package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookFormat
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkModule
import com.example.core.recommendation.HomeCategoryId
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.PageTurnStyle
import com.example.data.local.PdfFitMode
import com.example.data.local.ReaderThemeMode
import com.example.data.provider.BookProvider
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.DownloadRepository
import com.example.reader.PdfPageBackend
import com.example.reader.PdfReaderEngine
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.ReaderViewModel
import com.example.ui.viewmodel.SettingsViewModel
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class AynoxReliabilityAboutZoomTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  private fun setNetworkOnline(online: Boolean) {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val activeNet = cm.activeNetwork
    val shadowCm = Shadows.shadowOf(cm)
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
  fun `PdfReaderEngine recovers from OutOfMemoryError by halving render width and blocks post-close renders cleanly`() = runBlocking {
    val requestedWidths = mutableListOf<Int>()
    var closedFlag = false
    val backend =
      object : PdfPageBackend {
        override val pageCount: Int = 3

        override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap {
          if (closedFlag) throw IllegalStateException("closed")
          requestedWidths.add(targetWidthPx)
          if (targetWidthPx > 1400) {
            throw OutOfMemoryError("Simulated tight heap at ${targetWidthPx}px")
          }
          return Bitmap.createBitmap(targetWidthPx.coerceAtLeast(100), 200, Bitmap.Config.ARGB_8888)
        }

        override fun close() {
          closedFlag = true
        }
      }

    val engine = PdfReaderEngine(backend, context)
    val bmp = engine.renderPage(pageIndex = 0, targetWidthPx = 1000, nightInvert = false, zoomScale = 4.0f)
    assertNotNull(bmp)
    assertTrue("First attempt should exceed 1400px then halve to <= 1400px", requestedWidths.size >= 2)
    assertTrue("Recovered bitmap width must fit safe heap threshold", bmp.width <= 1400)

    engine.close()
    assertTrue("Backend must be closed on engine.close()", closedFlag)
    val afterClose = runCatching { engine.renderPage(0, 800, nightInvert = false, zoomScale = 1.0f) }
    assertTrue("Rendering after close must fail safely with IllegalStateException instead of native crash", afterClose.isFailure)
  }

  @Test
  fun `ReaderViewModel surfaces corrupted EPUB error in UI state without crashing`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val brokenEpub = File(context.cacheDir, "corrupted_test.epub").apply {
      writeText("NOT_A_VALID_ZIP_OR_EPUB_FILE")
    }
    val bookId = "corrupt_epub_${System.currentTimeMillis()}"

    try {
      runBlocking {
        container.libraryDao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = bookId,
            title = "Damaged Book",
            authors = "Tester",
            language = "en",
            providerId = "local_import",
            providerName = "Device File",
            tier = "FREE",
            format = BookFormat.EPUB.name,
            localFilePath = brokenEpub.absolutePath,
            coverUrl = null,
            fileSizeBytes = brokenEpub.length(),
            downloadedAt = System.currentTimeMillis(),
            isImported = true,
          ),
        )
      }

      val vm = ReaderViewModel(bookId, container)
      waitForConditionMain(4_000L, { "Corrupted EPUB yields safe error state without crash" }) {
        !vm.uiState.value.isLoading && !vm.uiState.value.errorMessage.isNullOrBlank()
      }
      assertFalse(vm.uiState.value.errorMessage.isNullOrBlank())
    } finally {
      runBlocking { container.libraryDao.deleteDownloadedBook(bookId) }
      brokenEpub.delete()
    }
  }

  @Test
  fun `DownloadRepository importLocalBook deletes orphaned copied files when import validation fails`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val tmpRoot = File(context.cacheDir, "import_orphan_${System.currentTimeMillis()}").apply { mkdirs() }
    val emptyCorruptPdf = File(tmpRoot, "bad_book.pdf").apply { writeBytes(ByteArray(0)) }
    val booksDir = File(context.filesDir, "books")
    val beforeFiles = booksDir.listFiles()?.map { it.name }?.toSet() ?: emptySet()

    val repo =
      DownloadRepository(
        context = context,
        client = NetworkModule.createOkHttpClient(),
        libraryDao = db.libraryDao(),
        providers = emptyList(),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
      )

    try {
      val result = repo.importLocalBook(Uri.fromFile(emptyCorruptPdf))
      assertTrue("Empty PDF must return failure", result.isFailure)
      val afterFiles = booksDir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
      assertEquals("No orphan files should remain in books dir on failed import", beforeFiles, afterFiles)
    } finally {
      db.close()
      tmpRoot.deleteRecursively()
    }
  }

  @Test
  fun `HomeViewModel recovers cleanly when category discovery provider throws runtime exception`() {
    setNetworkOnline(true)
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val failingProvider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor(
            id = "broken_src",
            name = "Broken Source",
            tier = ProviderTier.FREE,
            tagline = "Test failure",
            supportedLanguages = listOf("en"),
            supportsIsbn = false,
            requiresAuth = false,
            authNote = "",
            primaryCategory = LibraryCategory.MATH_STATS,
          )

        override suspend fun search(query: SearchQuery): ProviderSearchResult {
          throw RuntimeException("Simulated unexpected provider failure")
        }
      }
    val fakeSearchRepo =
      BookSearchRepository(
        providers = listOf(failingProvider),
        libraryDao = container.libraryDao,
        moshi = NetworkModule.createMoshi(),
      )
    val vm = HomeViewModel(container, discoverySearchRepo = fakeSearchRepo, autoDiscoverOnInit = false)

    vm.discoverCategoryBooks(HomeCategoryId.MATHEMATICS)
    waitForConditionMain(3_000L, { "Category discovery handles exception and clears loading state" }) {
      val sec = vm.uiState.value.sections.firstOrNull { it.id == HomeCategoryId.MATHEMATICS }
      sec != null && !sec.isLoading && !sec.errorMessage.isNullOrBlank()
    }
    val mathSection = vm.uiState.value.sections.first { it.id == HomeCategoryId.MATHEMATICS }
    assertFalse(mathSection.isLoading)
    assertFalse(mathSection.errorMessage.isNullOrBlank())
  }

  @Test
  fun `AboutScreen displays AYNOX identity, BuildConfig version, live features, EN AR FR localization, and Licenses dialog`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val settingsVm = SettingsViewModel(container)
    var backClicked = false

    composeRule.setContent {
      CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
        AynoxLibraryTheme {
          AboutScreen(
            viewModel = settingsVm,
            onBack = { backClicked = true },
            onOpenExternalUrl = {},
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("about_screen").assertIsDisplayed()
    composeRule.onNodeWithTag("about_brand_logo").assertIsDisplayed()
    composeRule.onNodeWithTag("about_version_badge").assertTextContains(BuildConfig.VERSION_NAME, substring = true)
    composeRule.onNodeWithTag("about_features_section").assertIsDisplayed()
    composeRule.onNodeWithTag("about_scroll_list").performScrollToNode(hasTestTag("about_languages_section"))
    composeRule.onNodeWithTag("about_languages_section").assertIsDisplayed()
    composeRule.onNodeWithTag("about_scroll_list").performScrollToNode(hasTestTag("about_privacy_section"))
    composeRule.onNodeWithTag("about_privacy_section").assertIsDisplayed()

    composeRule.onNodeWithTag("about_scroll_list").performScrollToNode(hasTestTag("about_licenses_btn"))
    composeRule.onNodeWithTag("about_licenses_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("about_licenses_dialog").assertIsDisplayed()
    composeRule.onNodeWithText(EnglishStrings.close).performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("about_back_btn").performClick()
    assertTrue(backClicked)
  }

  @Test
  fun `SettingsScreen in Arabic RTL scrolls to About button and navigates to About`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val settingsVm = SettingsViewModel(container)
    var aboutOpened = false

    composeRule.setContent {
      CompositionLocalProvider(LocalAynoxStrings provides ArabicStrings, LocalLayoutDirection provides LayoutDirection.Rtl) {
        AynoxLibraryTheme {
          SettingsScreen(
            viewModel = settingsVm,
            onOpenDownloads = {},
            onOpenDashboard = {},
            onOpenExternalUrl = {},
            onOpenAbout = { aboutOpened = true },
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("settings_open_about_btn"))
    composeRule.onNodeWithTag("settings_open_about_btn").performClick()
    assertTrue("Clicking Settings About item must invoke onOpenAbout", aboutOpened)
  }

  @Test
  fun `AboutScreen renders French localization cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val settingsVm = SettingsViewModel(container)

    composeRule.setContent {
      CompositionLocalProvider(LocalAynoxStrings provides FrenchStrings) {
        AynoxLibraryTheme {
          AboutScreen(
            viewModel = settingsVm,
            onBack = {},
            onOpenExternalUrl = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText(FrenchStrings.aboutTitle).assertIsDisplayed()
    composeRule.onNodeWithTag("about_scroll_list").performScrollToNode(hasTestTag("about_licenses_btn"))
    composeRule.onNodeWithText(FrenchStrings.aboutLicensesBtnLabel).assertIsDisplayed()
  }

  @Test
  fun `ReaderImageZoomSheet customizes FitMode, 8x maxZoom, rotation, stays isolated from ReaderSettings, and resets cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val prefs = container.preferencesStore
    val pdfFile = File(context.cacheDir, "custom_zoom_${System.currentTimeMillis()}.pdf").apply {
      writeText("%PDF-1.4\n%fake-for-backend\n")
    }
    val bookId = "zoom_custom_ar_${System.currentTimeMillis()}"

    runBlocking {
      prefs.updateReaderSettings {
        it.copy(
          fontSizeSp = 24f,
          marginDp = 28f,
          themeMode = ReaderThemeMode.SEPIA,
          pageTurnStyle = PageTurnStyle.CURL,
          forceRtl = true,
        )
      }
      prefs.resetImageZoomSettings()
      container.libraryDao.upsertDownloadedBook(
        DownloadedBookEntity(
          bookId = bookId,
          title = "مبادئ الجبر الهندسي",
          authors = "مؤلف عربي",
          language = "ar",
          providerId = "local_import",
          providerName = "Local",
          tier = "FREE",
          format = BookFormat.PDF.name,
          localFilePath = pdfFile.absolutePath,
          coverUrl = null,
          fileSizeBytes = 1024L,
          downloadedAt = System.currentTimeMillis(),
          isRtl = true,
        ),
      )
    }

    val fakeBackend =
      object : PdfPageBackend {
        override val pageCount: Int = 3
        override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap =
          Bitmap.createBitmap(targetWidthPx.coerceAtLeast(320), 460, Bitmap.Config.ARGB_8888)
        override fun close() = Unit
      }

    val vm =
      ReaderViewModel(
        bookId = bookId,
        container = container,
        pdfEngineFactory = { _ -> PdfReaderEngine(fakeBackend, context) },
      )

    try {
      waitForConditionMain(4_000L, { "PDF pages loaded" }) {
        vm.uiState.value.pdfPageCount == 3 && vm.uiState.value.pdfBitmap != null
      }

      composeRule.setContent {
        CompositionLocalProvider(
          LocalAynoxStrings provides ArabicStrings,
          LocalLayoutDirection provides LayoutDirection.Rtl,
          LocalDensity provides Density(2f, 1f),
        ) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(390.dp).height(760.dp)) {
              ReaderScreen(viewModel = vm, onBack = {})
            }
          }
        }
      }
      composeRule.waitForIdle()

      // Customize FitWidth, max zoom up to 8x, and rotate 90 degrees via ReaderImageZoomSheet
      composeRule.onNodeWithTag("reader_pdf_zoom_customize_btn").assertIsDisplayed().performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_image_zoom_sheet").assertIsDisplayed()

      composeRule.onNodeWithTag("pdf_fit_width_chip").performClick()
      composeRule.onNodeWithTag("pdf_rotate_btn").performClick()
      vm.setPdfMaxZoomScale(8.0f)
      vm.setPdfDoubleTapZoomScale(3.5f)
      composeRule.waitForIdle()

      waitForConditionMain(2_000L, { "ImageZoomSettings updated cleanly" }) {
        val iz = vm.imageZoomSettings.value
        iz.fitMode == PdfFitMode.FIT_WIDTH && iz.rotationDegrees == 90 && iz.maxZoomScale >= 7.9f
      }
      composeRule.onNodeWithTag("pdf_rotation_label").assertTextContains("90", substring = true)

      composeRule.onNodeWithTag("pdf_zoom_settings_reset_defaults_btn").performClick()
      composeRule.waitForIdle()

      waitForConditionMain(2_000L, { "Image zoom defaults restored cleanly" }) {
        val iz = vm.imageZoomSettings.value
        iz.fitMode == PdfFitMode.FIT_PAGE && iz.rotationDegrees == 0 && iz.maxZoomScale == 5.0f
      }

      // Verify typography settings were completely isolated & untouched
      val readerPrefs = vm.settings.value
      assertEquals(24f, readerPrefs.fontSizeSp, 0.01f)
      assertEquals(28f, readerPrefs.marginDp, 0.01f)
      assertEquals(ReaderThemeMode.SEPIA, readerPrefs.themeMode)

      // Restoring default appearance/reader typography preserves image zoom settings cleanly
      runBlocking {
        prefs.updateImageZoomSettings { it.copy(fitMode = PdfFitMode.FIT_WIDTH, maxZoomScale = 8.0f, rotationDegrees = 180) }
        prefs.restoreDefaultAppearanceAndReaderSettings()
        val preserved = prefs.imageZoomSettings.first()
        assertEquals(PdfFitMode.FIT_WIDTH, preserved.fitMode)
        assertEquals(8.0f, preserved.maxZoomScale, 0.01f)
        assertEquals(180, preserved.rotationDegrees)
      }
    } finally {
      runBlocking {
        prefs.resetImageZoomSettings()
        container.libraryDao.deleteDownloadedBook(bookId)
      }
      pdfFile.delete()
    }
  }

  @Test
  fun `ReaderScreen shows directional pan nudges at 650pct zoom and restores Arabic RTL 3D PageCurl immediately after Reset Zoom`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val prefs = container.preferencesStore
    val pdfFile = File(context.cacheDir, "curl_rtl_zoom_${System.currentTimeMillis()}.pdf").apply {
      writeText("%PDF-1.4\n%fake-for-backend\n")
    }
    val bookId = "curl_rtl_zoom_${System.currentTimeMillis()}"

    runBlocking {
      prefs.updateReaderSettings {
        it.copy(
          pageTurnStyle = PageTurnStyle.CURL,
          forceRtl = true,
        )
      }
      prefs.updateImageZoomSettings {
        it.copy(
          fitMode = PdfFitMode.FIT_PAGE,
          maxZoomScale = 8.0f,
          doubleTapZoomScale = 3.0f,
          rotationDegrees = 0,
        )
      }
      container.libraryDao.upsertDownloadedBook(
        DownloadedBookEntity(
          bookId = bookId,
          title = "الهندسة التحليلية",
          authors = "مؤلف عربي",
          language = "ar",
          providerId = "local_import",
          providerName = "Local",
          tier = "FREE",
          format = BookFormat.PDF.name,
          localFilePath = pdfFile.absolutePath,
          coverUrl = null,
          fileSizeBytes = 1024L,
          downloadedAt = System.currentTimeMillis(),
          isRtl = true,
        ),
      )
    }

    val fakeBackend =
      object : PdfPageBackend {
        override val pageCount: Int = 3
        override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap =
          Bitmap.createBitmap(targetWidthPx.coerceAtLeast(320), 460, Bitmap.Config.ARGB_8888)
        override fun close() = Unit
      }

    val vm =
      ReaderViewModel(
        bookId = bookId,
        container = container,
        pdfEngineFactory = { _ -> PdfReaderEngine(fakeBackend, context) },
      )

    try {
      waitForConditionMain(4_000L, { "PDF pages loaded" }) {
        vm.uiState.value.pdfPageCount == 3 && vm.uiState.value.pdfBitmap != null
      }

      composeRule.setContent {
        CompositionLocalProvider(
          LocalAynoxStrings provides ArabicStrings,
          LocalLayoutDirection provides LayoutDirection.Rtl,
          LocalDensity provides Density(2f, 1f),
        ) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(390.dp).height(760.dp)) {
              ReaderScreen(viewModel = vm, onBack = {})
            }
          }
        }
      }
      composeRule.waitForIdle()

      // Zoom to 6.5x (allowed because maxZoomScale = 8.0f) -> pan controls appear & page curl stays locked
      vm.setPdfZoomScale(6.5f, immediateRender = true, immediatePersist = false)
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_pdf_zoom_label").assertTextContains("650%", substring = true)
      composeRule.onNodeWithTag("reader_pdf_pan_controls").assertIsDisplayed()
      composeRule.onNodeWithTag("reader_pdf_pan_right_btn").performClick()
      composeRule.onNodeWithTag("reader_pdf_pan_down_btn").performClick()

      // Drag on zoomed viewport must NOT advance PDF page while zoomed in
      composeRule.onNodeWithTag("reader_pdf_page_viewport").performTouchInput {
        down(Offset(width * 0.25f, height * 0.5f))
        moveBy(Offset(width * 0.5f, 0f))
        up()
      }
      composeRule.waitForIdle()
      assertEquals(0, vm.uiState.value.currentPdfPage)

      // Tap Reset Zoom -> returns to 100%, hides pan controls, and unlocks Arabic RTL 3D PageCurl (drag toward right flips to page 1 in RTL)
      composeRule.onNodeWithTag("reader_pdf_zoom_reset_btn").performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("reader_pdf_zoom_label").assertTextContains("100%", substring = true)

      composeRule.onNodeWithTag("reader_pdf_page_viewport").performTouchInput {
        swipeRight(startX = width * 0.28f, endX = width * 0.86f, durationMillis = 180L)
      }
      composeRule.waitUntil(3_000L) {
        composeRule.mainClock.advanceTimeBy(80L)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(30L, TimeUnit.MILLISECONDS)
        vm.uiState.value.currentPdfPage == 1
      }
    } finally {
      runBlocking {
        prefs.resetImageZoomSettings()
        container.libraryDao.deleteDownloadedBook(bookId)
      }
      pdfFile.delete()
    }
  }
}
