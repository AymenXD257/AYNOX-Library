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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToString
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.network.NetworkModule
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.CachedBookEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.ReadingStatus
import com.example.reader.PdfPageBackend
import com.example.reader.PdfReaderEngine
import com.example.ui.screens.ReaderScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.ReaderViewModel
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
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
@Config(sdk = [36], qualifiers = "w412dp-h915dp-420dpi")
class InteractionBenchmarkTest {

  @get:Rule
  val composeRule = createComposeRule()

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

  private fun buildLargeEpub(file: File, chapterCount: Int = 28, paragraphsPerChapter: Int = 34) {
    ZipOutputStream(FileOutputStream(file)).use { zos ->
      zos.putNextEntry(ZipEntry("META-INF/container.xml"))
      zos.write(
        """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""
          .toByteArray(),
      )
      zos.closeEntry()

      val manifestItems = (1..chapterCount).joinToString("") { """<item id="ch$it" href="ch$it.xhtml" media-type="application/xhtml+xml"/>""" }
      val spineItems = (1..chapterCount).joinToString("") { """<itemref idref="ch$it"/>""" }
      zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
      zos.write(
        """<?xml version="1.0" encoding="utf-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Benchmark Comprehensive EPUB</dc:title><dc:creator>AYNOX Bench Author</dc:creator><dc:language>en</dc:language></metadata><manifest>$manifestItems</manifest><spine>$spineItems</spine></package>"""
          .toByteArray(),
      )
      zos.closeEntry()

      for (ch in 1..chapterCount) {
        zos.putNextEntry(ZipEntry("OEBPS/ch$ch.xhtml"))
        val paras = (1..paragraphsPerChapter).joinToString("") { p ->
          "<p>Chapter $ch paragraph $p explores distributed algorithms, linear algebra, functional analysis, and open scholarly texts for everyday reading speed verification.</p>"
        }
        zos.write("<html><body><h1>Chapter $ch Foundations</h1>$paras</body></html>".toByteArray())
        zos.closeEntry()
      }
    }
  }

  private fun sampleCachedBooks(count: Int): List<BookItem> {
    val subjectsPool =
      listOf(
        "Mathematics" to "exo7_cours",
        "Psychology" to "psyarxiv_osf",
        "Computer Science" to "hal_inria",
        "Engineering" to "engrxiv_osf",
        "Physics" to "arxiv",
        "Literature" to "gutendex",
        "History" to "open_library",
        "Philosophy" to "philpapers_oai",
      )
    return (0 until count).map { idx ->
      val (subj, pid) = subjectsPool[idx % subjectsPool.size]
      BookItem(
        id = "nav_bench_book_$idx",
        providerId = pid,
        providerName = pid.uppercase(),
        tier = ProviderTier.FREE,
        title = "$subj Foundations Vol ${idx + 1}",
        authors = listOf("Author ${idx % 12}"),
        subjects = listOf(subj),
        language = "en",
        isFree = true,
        downloadOptions =
          listOf(
            BookDownloadOption(
              format = BookFormat.EPUB,
              url = "https://example.org/b_$idx.epub",
              mimeType = "application/epub+zip",
              label = "EPUB",
            ),
          ),
      )
    }
  }

  @Test
  fun `benchmark_01_epub_first_page_rendering_cold_and_warm`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, false)
    val epubFile = File(app.cacheDir, "bench_large_28ch.epub")
    buildLargeEpub(epubFile, chapterCount = 28, paragraphsPerChapter = 34)
    val bookId = "bench_epub_28ch"
    val coldContainer = AppContainer(app)

    try {
      runBlocking {
        coldContainer.libraryDao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = bookId,
            title = "Benchmark Comprehensive EPUB",
            authors = "AYNOX Bench Author",
            subjects = "Mathematics|Computer Science",
            language = "en",
            providerId = "gutendex",
            providerName = "Project Gutenberg",
            tier = "FREE",
            format = BookFormat.EPUB.name,
            localFilePath = epubFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = epubFile.length(),
            downloadedAt = System.currentTimeMillis(),
            readingStatus = ReadingStatus.READING_NOW.name,
            totalChaptersOrPages = 28,
            isRtl = false,
          ),
        )
      }

      var activeVm by mutableStateOf<ReaderViewModel?>(null)
      var readerInstanceKey by mutableIntStateOf(0)

      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(380.dp).height(760.dp)) {
              val vm = activeVm
              if (vm != null) {
                androidx.compose.runtime.key(readerInstanceKey) {
                  ReaderScreen(viewModel = vm, onBack = {})
                }
              }
            }
          }
        }
      }
      composeRule.waitForIdle()

      // COLD: Fresh AppContainer + fresh ReaderViewModel + first visible page rendered
      val coldStartNs = System.nanoTime()
      val coldVm = ReaderViewModel(bookId = bookId, container = coldContainer)
      activeVm = coldVm
      readerInstanceKey++
      composeRule.waitUntil(10_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
        val st = coldVm.uiState.value
        !st.isLoading && st.document != null &&
          composeRule.onAllNodes(hasTestTag("reader_page_curl_box")).fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.waitForIdle()
      val coldEpubFirstPageMs = (System.nanoTime() - coldStartNs) / 1_000_000.0
      composeRule.onNodeWithTag("reader_page_curl_box").assertIsDisplayed()
      val loadedChapterCountCold = coldVm.uiState.value.document?.chapters?.size ?: 0

      // Wait briefly so any background progressive chapter loading settles before warm reopen
      composeRule.waitUntil(5_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(15L, TimeUnit.MILLISECONDS)
        (coldVm.uiState.value.document?.chapters?.size ?: 0) >= 28
      }

      // Close reader content cleanly before warm reopen
      activeVm = null
      readerInstanceKey++
      composeRule.waitForIdle()

      // WARM: Re-opening same EPUB book on warmed AppContainer
      val warmStartNs = System.nanoTime()
      val warmVm = ReaderViewModel(bookId = bookId, container = coldContainer)
      activeVm = warmVm
      readerInstanceKey++
      composeRule.waitUntil(10_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
        val st = warmVm.uiState.value
        !st.isLoading && st.document != null &&
          composeRule.onAllNodes(hasTestTag("reader_page_curl_box")).fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.waitForIdle()
      val warmEpubFirstPageMs = (System.nanoTime() - warmStartNs) / 1_000_000.0
      composeRule.onNodeWithTag("reader_page_curl_box").assertIsDisplayed()

      println(
        "INTERACTION_BENCH_EPUB coldFirstPageMs=%.2f warmFirstPageMs=%.2f initialChapters=%d finalChapters=%d"
          .format(
            coldEpubFirstPageMs,
            warmEpubFirstPageMs,
            loadedChapterCountCold,
            warmVm.uiState.value.document?.chapters?.size ?: 0,
          ),
      )
    } finally {
      runBlocking { coldContainer.libraryDao.deleteDownloadedBook(bookId) }
      epubFile.delete()
      setNetworkOnline(app, true)
    }
  }

  @Test
  fun `benchmark_02_pdf_first_page_rendering_cold_and_warm`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, false)
    val pdfFile = File(app.cacheDir, "bench_sample_20p.pdf").apply { writeText("%PDF-1.4\n") }
    val bookId = "bench_pdf_20p"
    val coldContainer = AppContainer(app)

    fun newBackend(): PdfPageBackend =
      object : PdfPageBackend {
        override val pageCount: Int = 20
        override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap {
          Thread.sleep(10L) // Deterministic rasterization cost per page
          return Bitmap.createBitmap(
            targetWidthPx.coerceAtLeast(16),
            (targetWidthPx * 1.4f).toInt().coerceAtLeast(16),
            Bitmap.Config.ARGB_8888,
          )
        }
        override fun close() = Unit
      }

    try {
      runBlocking {
        coldContainer.preferencesStore.savePdfBookZoom(bookId, 1.0f)
        coldContainer.libraryDao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = bookId,
            title = "Linear Algebra PDF",
            authors = "Prof. Matrix",
            subjects = "Mathematics",
            language = "en",
            providerId = "exo7_cours",
            providerName = "Exo7",
            tier = "FREE",
            format = BookFormat.PDF.name,
            localFilePath = pdfFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = pdfFile.length(),
            downloadedAt = System.currentTimeMillis(),
            readingStatus = ReadingStatus.READING_NOW.name,
            totalChaptersOrPages = 20,
            isRtl = false,
          ),
        )
      }

      var activeVm by mutableStateOf<ReaderViewModel?>(null)
      var readerInstanceKey by mutableIntStateOf(0)

      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(380.dp).height(760.dp)) {
              val vm = activeVm
              if (vm != null) {
                androidx.compose.runtime.key(readerInstanceKey) {
                  ReaderScreen(viewModel = vm, onBack = {})
                }
              }
            }
          }
        }
      }
      composeRule.waitForIdle()

      // COLD PDF open -> first visible rendered page
      val coldStartNs = System.nanoTime()
      val coldVm =
        ReaderViewModel(
          bookId = bookId,
          container = coldContainer,
          pdfEngineFactory = { PdfReaderEngine(newBackend(), app) },
        )
      activeVm = coldVm
      readerInstanceKey++
      composeRule.waitUntil(10_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
        val st = coldVm.uiState.value
        !st.isLoading && st.pdfBitmap != null && !st.isRenderingPdf &&
          composeRule.onAllNodesWithTag("reader_pdf_curl_box").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.waitForIdle()
      val coldPdfFirstPageMs = (System.nanoTime() - coldStartNs) / 1_000_000.0
      assertNotNull(coldVm.uiState.value.pdfBitmap)

      // Turn to page 2 (index 1)
      val turnStartNs = System.nanoTime()
      coldVm.goToPdfPage(1)
      composeRule.waitUntil(5_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
        coldVm.uiState.value.currentPdfPage == 1 && !coldVm.uiState.value.isRenderingPdf && coldVm.uiState.value.pdfBitmap != null
      }
      composeRule.waitForIdle()
      val pdfPageTurnMs = (System.nanoTime() - turnStartNs) / 1_000_000.0

      activeVm = null
      readerInstanceKey++
      composeRule.waitForIdle()

      // WARM PDF open (prefs/Room/caches warm)
      val warmStartNs = System.nanoTime()
      val warmVm =
        ReaderViewModel(
          bookId = bookId,
          container = coldContainer,
          pdfEngineFactory = { PdfReaderEngine(newBackend(), app) },
        )
      activeVm = warmVm
      readerInstanceKey++
      composeRule.waitUntil(10_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
        val st = warmVm.uiState.value
        !st.isLoading && st.pdfBitmap != null && !st.isRenderingPdf &&
          composeRule.onAllNodesWithTag("reader_pdf_curl_box").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.waitForIdle()
      val warmPdfFirstPageMs = (System.nanoTime() - warmStartNs) / 1_000_000.0

      println(
        "INTERACTION_BENCH_PDF coldFirstPageMs=%.2f warmFirstPageMs=%.2f pageTurnMs=%.2f"
          .format(coldPdfFirstPageMs, warmPdfFirstPageMs, pdfPageTurnMs),
      )
    } finally {
      runBlocking { coldContainer.libraryDao.deleteDownloadedBook(bookId) }
      pdfFile.delete()
      setNetworkOnline(app, true)
    }
  }

  @Test
  fun `benchmark_03_navigation_tabs_settings_profile_and_tap_to_reader`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, false)
    val moshi = NetworkModule.createMoshi()
    val bookAdapter = moshi.adapter(BookItem::class.java)
    val freshContainer = AppContainer(app)
    val cachedBooks = sampleCachedBooks(60)
    val epubFile = File(app.cacheDir, "nav_bench_book.epub")
    buildLargeEpub(epubFile, chapterCount = 24, paragraphsPerChapter = 30)
    val epubBookId = "nav_epub_hero"

    try {
      runBlocking {
        freshContainer.libraryDao.clearCachedBooks()
        freshContainer.libraryDao.upsertCachedBooks(
          cachedBooks.map { b ->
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
          },
        )
        freshContainer.preferencesStore.updateLastHomeDiscoveryAt(System.currentTimeMillis())
        freshContainer.libraryDao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = epubBookId,
            title = "Nav Bench Algorithms EPUB",
            authors = "Dr. Nav",
            subjects = "Computer Science",
            language = "en",
            providerId = "hal_inria",
            providerName = "HAL INRIA",
            tier = "FREE",
            format = BookFormat.EPUB.name,
            localFilePath = epubFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = epubFile.length(),
            downloadedAt = System.currentTimeMillis(),
            lastReadAt = System.currentTimeMillis(),
            readingStatus = ReadingStatus.READING_NOW.name,
            totalChaptersOrPages = 24,
            isRtl = false,
          ),
        )
      }

      composeRule.setContent {
        Box(modifier = Modifier.width(380.dp).height(760.dp)) {
          AynoxAppRoot(container = freshContainer)
        }
      }
      composeRule.waitUntil(5_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(15L, TimeUnit.MILLISECONDS)
        composeRule.onAllNodesWithTag("home_feed_list").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("home_feed_list")
        .performScrollToNode(hasTestTag("home_section_continue_reading"))
      composeRule.waitUntil(5_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(15L, TimeUnit.MILLISECONDS)
        composeRule.onAllNodesWithTag("home_continue_reading_$epubBookId").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.waitForIdle()

      fun measureStep(name: String, action: () -> Unit, condition: () -> Boolean): Double {
        val startNs = System.nanoTime()
        action()
        try {
          composeRule.waitUntil(8_000L) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
            condition()
          }
        } catch (t: Throwable) {
          println("BENCH_DIAGNOSTIC failed step=$name")
          runCatching { println(composeRule.onAllNodes(androidx.compose.ui.test.isRoot())[0].printToString()) }
          throw t
        }
        composeRule.waitForIdle()
        return (System.nanoTime() - startNs) / 1_000_000.0
      }

      // === COLD PASS ===
      val coldTapToReaderMs =
        measureStep(
          name = "coldTapToReader",
          action = { composeRule.onNodeWithTag("home_continue_reading_$epubBookId").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("reader_page_curl_box").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val coldReaderToHomeMs =
        measureStep(
          name = "coldReaderToHome",
          action = { composeRule.onNodeWithContentDescription("Back to library").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("home_feed_list").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val coldHomeToLibraryMs =
        measureStep(
          name = "coldHomeToLibrary",
          action = { composeRule.onNodeWithTag("nav_library").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("library_tab_all").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val coldLibraryToExploreMs =
        measureStep(
          name = "coldLibraryToExplore",
          action = { composeRule.onNodeWithTag("nav_explore").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("discover_search_input").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val coldExploreToAiMs =
        measureStep(
          name = "coldExploreToAi",
          action = { composeRule.onNodeWithTag("nav_ai").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("ai_assistant_screen").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val coldAiToSettingsMs =
        measureStep(
          name = "coldAiToSettings",
          action = { composeRule.onNodeWithTag("nav_settings").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("settings_screen").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val coldSettingsToProfileDashboardMs =
        measureStep(
          name = "coldSettingsToProfileDashboard",
          action = { composeRule.onNodeWithTag("settings_open_dashboard_btn").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("dashboard_screen").fetchSemanticsNodes().isNotEmpty()
          },
        )

      // Back to Settings, then Home
      composeRule.onNode(hasContentDescription("Close")).performClick()
      composeRule.waitForIdle()
      val coldSettingsToHomeMs =
        measureStep(
          name = "coldSettingsToHome",
          action = { composeRule.onNodeWithTag("nav_home").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("home_feed_list").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val coldBottomTabsTotalMs =
        coldHomeToLibraryMs + coldLibraryToExploreMs + coldExploreToAiMs + coldAiToSettingsMs + coldSettingsToHomeMs

      // === WARM PASS ===
      if (composeRule.onAllNodesWithTag("home_continue_reading_$epubBookId").fetchSemanticsNodes().isEmpty()) {
        composeRule.onNodeWithTag("home_feed_list")
          .performScrollToNode(hasTestTag("home_section_continue_reading"))
        composeRule.waitForIdle()
      }
      val warmTapToReaderMs =
        measureStep(
          name = "warmTapToReader",
          action = { composeRule.onNodeWithTag("home_continue_reading_$epubBookId").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("reader_page_curl_box").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val warmReaderToHomeMs =
        measureStep(
          name = "warmReaderToHome",
          action = { composeRule.onNodeWithContentDescription("Back to library").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("home_feed_list").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val warmHomeToLibraryMs =
        measureStep(
          name = "warmHomeToLibrary",
          action = { composeRule.onNodeWithTag("nav_library").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("library_tab_all").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val warmLibraryToExploreMs =
        measureStep(
          name = "warmLibraryToExplore",
          action = { composeRule.onNodeWithTag("nav_explore").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("discover_search_input").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val warmExploreToAiMs =
        measureStep(
          name = "warmExploreToAi",
          action = { composeRule.onNodeWithTag("nav_ai").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("ai_assistant_screen").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val warmAiToSettingsMs =
        measureStep(
          name = "warmAiToSettings",
          action = { composeRule.onNodeWithTag("nav_settings").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("settings_screen").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val warmSettingsToProfileDashboardMs =
        measureStep(
          name = "warmSettingsToProfileDashboard",
          action = { composeRule.onNodeWithTag("settings_open_dashboard_btn").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("dashboard_screen").fetchSemanticsNodes().isNotEmpty()
          },
        )

      composeRule.onNode(hasContentDescription("Close")).performClick()
      composeRule.waitForIdle()
      val warmSettingsToHomeMs =
        measureStep(
          name = "warmSettingsToHome",
          action = { composeRule.onNodeWithTag("nav_home").performClick() },
          condition = {
            composeRule.onAllNodesWithTag("home_feed_list").fetchSemanticsNodes().isNotEmpty()
          },
        )

      val warmBottomTabsTotalMs =
        warmHomeToLibraryMs + warmLibraryToExploreMs + warmExploreToAiMs + warmAiToSettingsMs + warmSettingsToHomeMs

      assertTrue(coldTapToReaderMs >= 0.0)
      println(
        "INTERACTION_BENCH_NAV_COLD tapToReaderMs=%.2f readerToHomeMs=%.2f homeToLibraryMs=%.2f libraryToExploreMs=%.2f exploreToAiMs=%.2f aiToSettingsMs=%.2f settingsToProfileDashMs=%.2f settingsToHomeMs=%.2f bottomTabsCycleMs=%.2f"
          .format(
            coldTapToReaderMs,
            coldReaderToHomeMs,
            coldHomeToLibraryMs,
            coldLibraryToExploreMs,
            coldExploreToAiMs,
            coldAiToSettingsMs,
            coldSettingsToProfileDashboardMs,
            coldSettingsToHomeMs,
            coldBottomTabsTotalMs,
          ),
      )
      println(
        "INTERACTION_BENCH_NAV_WARM tapToReaderMs=%.2f readerToHomeMs=%.2f homeToLibraryMs=%.2f libraryToExploreMs=%.2f exploreToAiMs=%.2f aiToSettingsMs=%.2f settingsToProfileDashMs=%.2f settingsToHomeMs=%.2f bottomTabsCycleMs=%.2f"
          .format(
            warmTapToReaderMs,
            warmReaderToHomeMs,
            warmHomeToLibraryMs,
            warmLibraryToExploreMs,
            warmExploreToAiMs,
            warmAiToSettingsMs,
            warmSettingsToProfileDashboardMs,
            warmSettingsToHomeMs,
            warmBottomTabsTotalMs,
          ),
      )
    } finally {
      runBlocking {
        freshContainer.libraryDao.clearCachedBooks()
        freshContainer.libraryDao.deleteDownloadedBook(epubBookId)
      }
      epubFile.delete()
      setNetworkOnline(app, true)
    }
  }
}
