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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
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
import com.example.data.local.SearchCacheEntity
import com.example.data.provider.BookProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import com.example.reader.EpubParser
import com.example.reader.PdfPageBackend
import com.example.reader.PdfReaderEngine
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.HomeViewModel
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class PerformanceBenchmarkTest {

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

  private fun sampleBooks(count: Int): List<BookItem> {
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
        "Languages" to "wikibooks_fr",
        "Islamic Studies" to "turath_classical",
      )
    return (0 until count).map { idx ->
      val (subj, pid) = subjectsPool[idx % subjectsPool.size]
      BookItem(
        id = "bench_book_$idx",
        providerId = pid,
        providerName = pid.uppercase(),
        tier = ProviderTier.FREE,
        title = "$subj Comprehensive Foundations Vol ${idx + 1}",
        subtitle = "University Lecture Edition $idx",
        authors = listOf("Prof. Author ${idx % 17}"),
        subjects = listOf(subj, "Academic"),
        language = if (idx % 4 == 0) "ar" else if (idx % 3 == 0) "fr" else "en",
        publishedDate = "${1995 + (idx % 30)}",
        isFree = true,
        downloadCount = (idx % 80) + 10,
        downloadOptions =
          listOf(
            BookDownloadOption(
              format = BookFormat.PDF,
              url = "https://example.org/book_$idx.pdf",
              mimeType = "application/pdf",
              label = "PDF",
            ),
          ),
      )
    }
  }

  private fun usedHeapBytes(): Long {
    val rt = Runtime.getRuntime()
    return rt.totalMemory() - rt.freeMemory()
  }

  @Test
  fun `benchmark_01_cold_startup_and_app_root_first_frame`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, false)
    val moshi = NetworkModule.createMoshi()
    val bookAdapter = moshi.adapter(BookItem::class.java)
    val books = sampleBooks(60)
    val existingContainer = (app as AynoxApplication).container
    runBlocking {
      existingContainer.libraryDao.clearCachedBooks()
      existingContainer.libraryDao.upsertCachedBooks(
        books.map { b ->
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
      existingContainer.preferencesStore.updateLastHomeDiscoveryAt(System.currentTimeMillis())
    }

    System.gc()
    val memBefore = usedHeapBytes()
    val containerStartNs = System.nanoTime()
    val freshContainer = AppContainer(app)
    val containerMs = (System.nanoTime() - containerStartNs) / 1_000_000.0
    val memAfterContainer = usedHeapBytes()

    assertFalse(freshContainer.isLocalLlmInitialized())

    val composeStartNs = System.nanoTime()
    composeRule.setContent {
      AynoxAppRoot(container = freshContainer)
    }
    composeRule.waitForIdle()
    val firstFrameMs = (System.nanoTime() - composeStartNs) / 1_000_000.0
    val memAfterFirstFrame = usedHeapBytes()

    println(
      "BENCH_STARTUP appContainerMs=%.2f firstFrameMs=%.2f containerHeapKb=%d firstFrameHeapKb=%d"
        .format(
          containerMs,
          firstFrameMs,
          (memAfterContainer - memBefore) / 1024L,
          (memAfterFirstFrame - memAfterContainer) / 1024L,
        ),
    )

    runBlocking { existingContainer.libraryDao.clearCachedBooks() }
  }

  @Test
  fun `benchmark_02_homepage_classification_rebuild_and_scroll`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, false)
    val container = (app as AynoxApplication).container
    val moshi = NetworkModule.createMoshi()
    val bookAdapter = moshi.adapter(BookItem::class.java)
    val books = sampleBooks(180)

    // Measure 10 repeated classification passes over 180 books (simulating 10 progressive waves/rebuilds)
    HomeCategoryClassifier.classifyBook(books.first())
    val classifyStartNs = System.nanoTime()
    repeat(10) {
      for (b in books) {
        HomeCategoryClassifier.classifyBook(b)
      }
    }
    val classify10PassesMs = (System.nanoTime() - classifyStartNs) / 1_000_000.0

    // Measure repeated dedupKey + publishedYearInt property accesses across 180 books (5 passes)
    val propStartNs = System.nanoTime()
    var keyChecksum = 0
    repeat(5) {
      for (b in books) {
        keyChecksum += b.dedupKey.length + (b.publishedYearInt ?: 0)
      }
    }
    val prop5PassesMs = (System.nanoTime() - propStartNs) / 1_000_000.0
    assertTrue(keyChecksum > 0)

    try {
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.libraryDao.upsertCachedBooks(
          books.map { b ->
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
      }

      val vmStartNs = System.nanoTime()
      val vm = HomeViewModel(container, autoDiscoverOnInit = false)
      val deadline = System.currentTimeMillis() + 5_000L
      while (System.currentTimeMillis() < deadline) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(20L, TimeUnit.MILLISECONDS)
        if (vm.uiState.value.sections.first { it.id == HomeCategoryId.MATHEMATICS }.books.isNotEmpty()) break
        Thread.sleep(15L)
      }
      val vmSnapshotMs = (System.nanoTime() - vmStartNs) / 1_000_000.0
      assertEquals(15, vm.uiState.value.sections.size)

      val homeComposeStartNs = System.nanoTime()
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
      val homeFirstFrameMs = (System.nanoTime() - homeComposeStartNs) / 1_000_000.0

      val scrollStartNs = System.nanoTime()
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_physics"))
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_islamic_studies"))
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_recommended_books"))
      composeRule.waitForIdle()
      val scrollMs = (System.nanoTime() - scrollStartNs) / 1_000_000.0

      println(
        "BENCH_HOME classify10x180Ms=%.2f prop5x180Ms=%.2f vmSnapshotMs=%.2f homeFirstFrameMs=%.2f homeScroll15CatsMs=%.2f"
          .format(classify10PassesMs, prop5PassesMs, vmSnapshotMs, homeFirstFrameMs, scrollMs),
      )
    } finally {
      runBlocking { container.libraryDao.clearCachedBooks() }
      setNetworkOnline(app, true)
    }
  }

  @Test
  fun `benchmark_03_search_400_source_routing_and_streaming_merge`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val client = NetworkModule.createOkHttpClient()
    val moshi = NetworkModule.createMoshi()
    val opds = com.example.data.provider.OpdsPremiumProvider(client) { com.example.data.local.OpdsServerConfig() }
    val providers = VerifiedSourceRegistry.createAllProviders(client, moshi, opds)
    assertEquals(414, providers.size)

    val queries =
      listOf(
        SearchQuery("Linear Algebra"),
        SearchQuery("Algèbre 1"),
        SearchQuery("مقدمة ابن خلدون"),
        SearchQuery("Python programming"),
        SearchQuery("Cognitive Psychology"),
        SearchQuery("Quantum Physics"),
        SearchQuery("Hadith Bukhari"),
        SearchQuery("Algerian theses"),
      )

    // Warm up QueryUnderstandingEngine
    VerifiedSourceRegistry.selectRelevantProviders(providers, queries.first())
    val routeStartNs = System.nanoTime()
    repeat(15) {
      for (q in queries) {
        val selected = VerifiedSourceRegistry.selectRelevantProviders(providers, q, defaultMaxSources = 7)
        assertTrue(selected.size in 5..8)
      }
    }
    val route120Ms = (System.nanoTime() - routeStartNs) / 1_000_000.0

    // Progressive search streaming merge/dedup/ranking benchmark with 7 mock providers x 25 books each = 175 books
    val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    try {
      val mockBooks = sampleBooks(175)
      val mockProviders =
        (0 until 7).map { pIdx ->
          val pid = "mock_p_$pIdx"
          val slice = mockBooks.subList(pIdx * 25, (pIdx + 1) * 25).mapIndexed { i, b ->
            b.copy(
              id = "${pid}_$i",
              providerId = pid,
              providerName = "Mock $pIdx",
              title = if (i % 3 == 0) "Algebra Foundations $pIdx-$i" else b.title,
            )
          }
          object : BookProvider {
            override val descriptor =
              ProviderDescriptor(
                id = pid,
                name = "Mock $pIdx",
                tier = ProviderTier.FREE,
                tagline = "Mock",
                supportedLanguages = listOf("en", "fr", "ar"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "",
              )

            override suspend fun search(query: SearchQuery): ProviderSearchResult {
              delay((pIdx + 1) * 8L)
              return ProviderSearchResult(
                providerId = pid,
                providerName = "Mock $pIdx",
                tier = ProviderTier.FREE,
                items = slice,
                hasMore = true,
                status = ProviderStatus(pid, "Mock $pIdx", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", slice.size),
              )
            }
          }
        }
      val repo = BookSearchRepository(mockProviders, db.libraryDao(), moshi)
      val streamStartNs = System.nanoTime()
      val emissions =
        runBlocking {
          repo.searchStream(
            query = SearchQuery("Algebra Foundations"),
            isOnline = true,
            forceRefresh = true,
            searchAllLibraries = false,
            recordRecentSearch = false,
          ).toList()
        }
      val streamMs = (System.nanoTime() - streamStartNs) / 1_000_000.0
      assertTrue(emissions.isNotEmpty())
      assertTrue(emissions.last().books.isNotEmpty())

      println(
        "BENCH_SEARCH route120QueriesMs=%.2f streamMergeRank7x25Ms=%.2f emissions=%d finalResults=%d"
          .format(route120Ms, streamMs, emissions.size, emissions.last().books.size),
      )
    } finally {
      db.close()
    }
  }

  @Test
  fun `benchmark_04_db_epub_and_pdf_memory_lifecycle`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    val dao = db.libraryDao()
    val moshi = NetworkModule.createMoshi()
    val bookAdapter = moshi.adapter(BookItem::class.java)
    val books = sampleBooks(180)
    val entities =
      books.map { b ->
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

    val epubFile = File(app.cacheDir, "bench_sample.epub")
    try {
      val dbStartNs = System.nanoTime()
      runBlocking {
        dao.upsertCachedBooks(entities)
        val allCached = dao.getCachedBooksOnce()
        assertEquals(180, allCached.size)
        val matched = dao.searchCachedBooks("mathematics")
        assertTrue(matched.isNotEmpty())
        dao.upsertSearchCache(SearchCacheEntity("bench_key", "{\"books\":[]}", 1L, Long.MAX_VALUE))
        dao.getSearchCache("bench_key")
      }
      val dbMs = (System.nanoTime() - dbStartNs) / 1_000_000.0

      // Create synthetic multi-chapter EPUB and benchmark parse
      ZipOutputStream(FileOutputStream(epubFile)).use { zos ->
        zos.putNextEntry(ZipEntry("META-INF/container.xml"))
        zos.write(
          """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""
            .toByteArray(),
        )
        zos.closeEntry()

        val manifestItems = (1..12).joinToString("") { """<item id="ch$it" href="ch$it.xhtml" media-type="application/xhtml+xml"/>""" }
        val spineItems = (1..12).joinToString("") { """<itemref idref="ch$it"/>""" }
        zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
        zos.write(
          """<?xml version="1.0" encoding="utf-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Bench EPUB</dc:title><dc:creator>Author</dc:creator><dc:language>en</dc:language></metadata><manifest>$manifestItems</manifest><spine>$spineItems</spine></package>"""
            .toByteArray(),
        )
        zos.closeEntry()

        for (ch in 1..12) {
          zos.putNextEntry(ZipEntry("OEBPS/ch$ch.xhtml"))
          val paras = (1..25).joinToString("") { "<p>Chapter $ch paragraph $it explores algorithms, proofs, and open science.</p>" }
          zos.write("<html><body><h1>Chapter $ch</h1>$paras</body></html>".toByteArray())
          zos.closeEntry()
        }
      }

      val epubStartNs = System.nanoTime()
      val parsed = runBlocking { EpubParser.parse(epubFile) }
      val epubMs = (System.nanoTime() - epubStartNs) / 1_000_000.0
      assertEquals(12, parsed.chapters.size)

      // PDF reader engine render + release lifecycle
      val fakeBackend =
        object : PdfPageBackend {
          override val pageCount: Int = 5
          override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap =
            Bitmap.createBitmap(targetWidthPx.coerceAtLeast(16), (targetWidthPx * 1.4f).toInt().coerceAtLeast(16), Bitmap.Config.RGB_565)
          override fun close() = Unit
        }
      val pdfEngine = PdfReaderEngine(fakeBackend, app)
      val pdfStartNs = System.nanoTime()
      runBlocking {
        pdfEngine.renderPage(0, 1080, zoomScale = 1f)
        pdfEngine.renderPage(1, 1080, zoomScale = 2f)
        pdfEngine.renderPage(2, 1080, zoomScale = 1f)
      }
      val pdfMs = (System.nanoTime() - pdfStartNs) / 1_000_000.0
      assertTrue(pdfEngine.cachedEntryCount <= 2)
      pdfEngine.close()
      assertEquals(0, pdfEngine.cachedEntryCount)

      println("BENCH_STORAGE_READER dbOpsMs=%.2f epub12ChMs=%.2f pdf3RendersMs=%.2f".format(dbMs, epubMs, pdfMs))
    } finally {
      epubFile.delete()
      db.close()
    }
  }
}
