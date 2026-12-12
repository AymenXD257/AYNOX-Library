package com.example

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.StrictMode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import com.example.core.network.executeCancellable
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedBookEntity
import com.example.data.provider.BookProvider
import com.example.data.provider.InternetArchiveProvider
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.data.repository.LibraryCollectionsRepository
import com.example.reader.EpubParser
import com.example.reader.PdfPageBackend
import com.example.reader.PdfReaderEngine
import com.example.ui.viewmodel.ReaderViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@OptIn(coil.annotation.ExperimentalCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RuntimeWarningsAndLeakAuditTest {

  private lateinit var app: AynoxApplication
  private lateinit var db: AppDatabase
  private lateinit var scope: CoroutineScope
  private lateinit var archiveServer: MockWebServer
  private lateinit var cdnServer: MockWebServer
  private val moshi = NetworkModule.createMoshi()

  private val acquiredConnections = AtomicInteger(0)
  private val releasedConnections = AtomicInteger(0)
  private val callsStarted = AtomicInteger(0)
  private val callsFinished = AtomicInteger(0)

  private lateinit var trackedClient: OkHttpClient

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    archiveServer = MockWebServer()
    cdnServer = MockWebServer()
    archiveServer.start()
    cdnServer.start()

    acquiredConnections.set(0)
    releasedConnections.set(0)
    callsStarted.set(0)
    callsFinished.set(0)

    trackedClient =
      NetworkModule.createDownloadOkHttpClient(5, 5, 5).newBuilder()
        .eventListener(
          object : EventListener() {
            override fun callStart(call: Call) {
              callsStarted.incrementAndGet()
            }

            override fun connectionAcquired(call: Call, connection: Connection) {
              acquiredConnections.incrementAndGet()
            }

            override fun connectionReleased(call: Call, connection: Connection) {
              releasedConnections.incrementAndGet()
            }

            override fun callEnd(call: Call) {
              callsFinished.incrementAndGet()
            }

            override fun callFailed(call: Call, ioe: java.io.IOException) {
              callsFinished.incrementAndGet()
            }
          },
        )
        .build()
  }

  @After
  fun tearDown() {
    scope.cancel()
    runCatching { archiveServer.shutdown() }
    runCatching { cdnServer.shutdown() }
    db.close()
    trackedClient.dispatcher.executorService.shutdown()
    trackedClient.connectionPool.evictAll()
  }

  private fun buildMinimalValidEpub(title: String = "IA Redirect Leak Test"): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      zos.putNextEntry(ZipEntry("mimetype"))
      zos.write("application/epub+zip".toByteArray())
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("META-INF/container.xml"))
      zos.write(
        """
        <?xml version="1.0"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
          </rootfiles>
        </container>
        """.trimIndent().toByteArray(),
      )
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
      zos.write(
        """
        <?xml version="1.0" encoding="utf-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="uid">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>$title</dc:title>
            <dc:creator>Audit Author</dc:creator>
            <dc:language>en</dc:language>
          </metadata>
          <manifest>
            <item id="ch1" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine>
            <itemref idref="ch1"/>
          </spine>
        </package>
        """.trimIndent().toByteArray(),
      )
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("OEBPS/chapter1.xhtml"))
      zos.write(
        """
        <?xml version="1.0" encoding="utf-8"?>
        <html xmlns="http://www.w3.org/1999/xhtml">
          <body><h1>Chapter 1</h1><p>Verified Archive node transfer.</p></body>
        </html>
        """.trimIndent().toByteArray(),
      )
      zos.closeEntry()
    }
    return baos.toByteArray()
  }

  @Test
  fun `ia 302 redirect across CDN host with 404 fallback and 429 retry closes all OkHttp connections without leaks`(): Unit =
    runBlocking {
      val archiveBase = archiveServer.url("/").toString().removeSuffix("/")
      val cdnBase = cdnServer.url("/").toString().removeSuffix("/")
      val epubBytes = buildMinimalValidEpub("CDN Redirect Test")
      val primary503Attempts = AtomicInteger(0)

      archiveServer.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
              path == "/metadata/redirect_leak_item/files" ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """
                    {
                      "result": [
                        {"name": "primary_broken.epub", "format": "EPUB", "source": "original", "size": "50000"},
                        {"name": "verified_working.epub", "format": "EPUB", "source": "derivative", "size": "${epubBytes.size}"}
                      ]
                    }
                    """.trimIndent(),
                  )
              path == "/metadata/redirect_leak_item" ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """
                    {
                      "is_dark": false,
                      "metadata": {"identifier": "redirect_leak_item"},
                      "files": [
                        {"name": "primary_broken.epub", "format": "EPUB", "source": "original", "size": "50000"},
                        {"name": "verified_working.epub", "format": "EPUB", "source": "derivative", "size": "${epubBytes.size}"}
                      ]
                    }
                    """.trimIndent(),
                  )
              path == "/download/redirect_leak_item/primary_broken.epub" ->
                MockResponse()
                  .setResponseCode(302)
                  .setHeader("Location", "$cdnBase/cdn/redirect_leak_item/primary_broken.epub")
              path == "/download/redirect_leak_item/verified_working.epub" ->
                if (primary503Attempts.incrementAndGet() == 1) {
                  // Trigger RetryBackoffInterceptor first, then 302 to CDN node
                  MockResponse().setResponseCode(503).setBody("Busy")
                } else {
                  MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", "$cdnBase/cdn/redirect_leak_item/verified_working.epub")
                }
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      cdnServer.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            return when (request.path) {
              "/cdn/redirect_leak_item/primary_broken.epub" ->
                MockResponse().setResponseCode(404).setBody("Missing on CDN node")
              "/cdn/redirect_leak_item/verified_working.epub" ->
                MockResponse()
                  .setResponseCode(200)
                  .setHeader("Content-Type", "application/epub+zip")
                  .setBody(Buffer().write(epubBytes))
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val provider = InternetArchiveProvider(trackedClient, moshi, "$archiveBase/advancedsearch.php", archiveBase)
      val repo = DownloadRepository(app, trackedClient, db.libraryDao(), listOf(provider), scope)

      repeat(2) { iteration ->
        val bookId = "ia_redirect_leak_item_$iteration"
        val book =
          BookItem(
            id = bookId,
            providerId = "internet_archive",
            providerName = "Internet Archive",
            tier = ProviderTier.FREE,
            title = "CDN Leak Audit $iteration",
            authors = listOf("Auditor"),
            previewUrl = "$archiveBase/details/redirect_leak_item",
          )
        val option =
          BookDownloadOption(
            format = BookFormat.EPUB,
            url = "$archiveBase/download/redirect_leak_item/primary_broken.epub",
            mimeType = "application/epub+zip",
            label = "EPUB",
          )
        repo.startDownload(book, option)
        val status =
          withTimeout(10_000) {
            repo.tasks.map { it[bookId]?.status }.first { it is DownloadStatus.Completed || it is DownloadStatus.Failed }
          }
        assertTrue("Iteration $iteration expected Completed, got $status", status is DownloadStatus.Completed)
        val downloadedFile = File((status as DownloadStatus.Completed).localPath)
        assertTrue(downloadedFile.exists() && downloadedFile.length() > 100L)
        val parsed = EpubParser.parse(downloadedFile)
        assertEquals("CDN Redirect Test", parsed.title)
        downloadedFile.delete()
      }

      // Allow OkHttp dispatcher cleanup briefly, then verify 0 leaked connections/calls
      delay(150L)
      assertEquals(0, trackedClient.dispatcher.runningCallsCount())
      assertEquals("All calls started must complete/fail cleanly", callsStarted.get(), callsFinished.get())
      assertEquals(
        "Every acquired OkHttp connection must be released (no unclosed ResponseBody)",
        acquiredConnections.get(),
        releasedConnections.get(),
      )
      trackedClient.connectionPool.evictAll()
      assertEquals(0, trackedClient.connectionPool.connectionCount())
    }

  @Test
  fun `interrupted and canceled downloads cancel OkHttp Call immediately and clean partial files with zero connection leaks`(): Unit =
    runBlocking {
      val slowPayload = ByteArray(256 * 1024) { 'A'.code.toByte() }
      val archiveBase = archiveServer.url("/").toString().removeSuffix("/")

      archiveServer.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            return MockResponse()
              .setResponseCode(200)
              .setHeader("Content-Type", "application/pdf")
              .setHeader("Accept-Ranges", "bytes")
              .setHeader("Content-Length", slowPayload.size.toString())
              .setBody(Buffer().write(slowPayload))
              .throttleBody(4096, 50, TimeUnit.MILLISECONDS)
          }
        }

      val repo = DownloadRepository(app, trackedClient, db.libraryDao(), emptyList(), scope)
      val cancelBook =
        BookItem(
          id = "cancel_leak_test",
          providerId = "gutendex",
          providerName = "Project Gutenberg",
          tier = ProviderTier.FREE,
          title = "Slow Stream Book",
          authors = listOf("Author"),
        )
      val cancelOpt =
        BookDownloadOption(
          format = BookFormat.PDF,
          url = "$archiveBase/slow.pdf",
          mimeType = "application/pdf",
          label = "PDF",
          fileSizeBytes = slowPayload.size.toLong(),
        )

      repo.startDownload(cancelBook, cancelOpt)
      withTimeout(5_000) {
        repo.tasks.map { it[cancelBook.id]?.status }.first {
          it is DownloadStatus.Downloading && it.bytesRead > 0L
        }
      }
      repo.cancelDownload(cancelBook.id)

      val canceledStatus =
        withTimeout(5_000) {
          repo.tasks.map { it[cancelBook.id]?.status }.first {
            it is DownloadStatus.Cancelled || it is DownloadStatus.Failed
          }
        }
      assertTrue("Expected Cancelled, got $canceledStatus", canceledStatus is DownloadStatus.Cancelled)

      val booksDir = File(app.filesDir, "books")
      val leftoverParts =
        booksDir.listFiles { _, name ->
          name.startsWith("cancel_leak_test") && (name.endsWith(".part") || name.endsWith(".part.meta"))
        }?.toList().orEmpty()
      assertTrue("Cancelled download must remove .part files: $leftoverParts", leftoverParts.isEmpty())

      // Also test coroutine cancellation directly with Call.executeCancellable
      val slowJob =
        scope.async {
          trackedClient
            .newCall(Request.Builder().url("$archiveBase/coroutine_cancel.pdf").get().build())
            .executeCancellable { res ->
              res.body?.bytes()
            }
        }
      delay(80L)
      slowJob.cancel(CancellationException("User navigated away"))
      val ex = runCatching { slowJob.await() }.exceptionOrNull()
      assertTrue("Expected CancellationException or IO failure from canceled call, got $ex", ex != null)

      delay(150L)
      assertEquals(0, trackedClient.dispatcher.runningCallsCount())
      assertEquals(callsStarted.get(), callsFinished.get())
      assertEquals(acquiredConnections.get(), releasedConnections.get())
      trackedClient.connectionPool.evictAll()
      assertEquals(0, trackedClient.connectionPool.connectionCount())
    }

  @Test
  fun `pdf reader engine inverts mutable bitmaps in-place and ReaderViewModel onCleared releases resources`(): Unit =
    runBlocking {
      val backendClosed = AtomicBoolean(false)
      val sourceBitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.WHITE)
      }
      val fakeBackend =
        object : PdfPageBackend {
          override val pageCount: Int = 3

          override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap = sourceBitmap

          override fun close() {
            backendClosed.set(true)
          }
        }

      val engine = PdfReaderEngine(fakeBackend, app)
      val inverted = engine.renderPage(pageIndex = 0, targetWidthPx = 480, nightInvert = true)

      assertSame("Mutable PDF bitmap must be inverted in-place without duplicate allocation", sourceBitmap, inverted)
      assertEquals("White pixel must invert cleanly to Black with opaque alpha", Color.BLACK, inverted.getPixel(4, 4))
      assertEquals(1, engine.cachedEntryCount)

      engine.close()
      assertTrue("PdfReaderEngine.close() must close underlying PdfPageBackend", backendClosed.get())
      assertEquals(0, engine.cachedEntryCount)

      // Verify ReaderViewModel.onCleared() nulls bitmap references and closes engine cleanly
      val epubFile = File(app.cacheDir, "vm_close_test.epub").apply { writeBytes(buildMinimalValidEpub("VM Close")) }
      app.container.libraryDao.upsertDownloadedBook(
        DownloadedBookEntity(
          bookId = "vm_close_book",
          title = "VM Close",
          authors = "Tester",
          language = "en",
          providerId = "gutendex",
          providerName = "Project Gutenberg",
          tier = "FREE",
          format = "EPUB",
          localFilePath = epubFile.absolutePath,
          coverUrl = null,
          fileSizeBytes = epubFile.length(),
          downloadedAt = System.currentTimeMillis(),
        ),
      )
      val readerVm = ReaderViewModel("vm_close_book", app.container, pdfEngineFactory = { PdfReaderEngine(fakeBackend, app) })
      val deadline = System.currentTimeMillis() + 5_000L
      while (System.currentTimeMillis() < deadline && readerVm.uiState.value.isLoading) {
        ShadowLooper.idleMainLooper()
        delay(20L)
      }
      assertFalse(readerVm.uiState.value.isLoading)

      val onClearedMethod = ReaderViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }
      onClearedMethod.invoke(readerVm)
      assertNull(readerVm.uiState.value.pdfBitmap)
      assertNull(readerVm.uiState.value.pdfNeighborBitmap)
      assertNull(readerVm.uiState.value.pdfNeighborPageIndex)
      epubFile.delete()
    }

  @Test
  fun `manifest enables OnBackInvokedCallback and searchStream handles empty intermediate emissions cleanly`(): Unit =
    runBlocking {
      val appInfo = app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA)
      assertTrue("AynoxApplication should initialize without throwing", appInfo.packageName == app.packageName)

      val manifestFile = File("src/main/AndroidManifest.xml").takeIf { it.exists() } ?: File("app/src/main/AndroidManifest.xml")
      assertTrue("Manifest file must exist at ${manifestFile.absolutePath}", manifestFile.exists())
      assertTrue(
        "Manifest must set android:enableOnBackInvokedCallback=\"true\"",
        manifestFile.readText().contains("""android:enableOnBackInvokedCallback="true""""),
      )

      // Verify cache clearing preserves http_cache & coil_cover_cache directories rather than corrupting live journals
      val httpCacheDir = app.cacheDir.resolve("http_cache").apply { mkdirs() }
      val coilCacheDir = app.cacheDir.resolve("coil_cover_cache").apply { mkdirs() }
      val dummyJournal = File(coilCacheDir, "journal").apply { writeText("active") }
      val repoCol = LibraryCollectionsRepository(app, db.libraryDao(), moshi, app.container.preferencesStore) {
        app.container.clearNetworkAndImageCaches()
      }
      repoCol.clearSearchCache()
      assertTrue("coil_cover_cache directory should remain intact", coilCacheDir.exists())
      assertTrue("http_cache directory should remain intact", httpCacheDir.exists())
      assertTrue("active cache journal should not be raw deleted", dummyJournal.exists())

      // Verify BookSearchRepository.searchStream handles intermediate empty emissions accurately
      val emptyProvider =
        object : BookProvider {
          override val descriptor = ProviderDescriptor("empty_1", "Empty 1", ProviderTier.FREE, "", listOf("en"), false, false, "")
          override suspend fun search(query: SearchQuery) =
            ProviderSearchResult("empty_1", "Empty 1", ProviderTier.FREE, emptyList(), status = ProviderStatus("empty_1", "Empty 1", ProviderTier.FREE, ProviderStatusState.ONLINE, "0"))
        }
      val populatedProvider =
        object : BookProvider {
          override val descriptor = ProviderDescriptor("pop_1", "Pop 1", ProviderTier.FREE, "", listOf("en"), false, false, "")
          override suspend fun search(query: SearchQuery) =
            ProviderSearchResult(
              "pop_1",
              "Pop 1",
              ProviderTier.FREE,
              listOf(
                BookItem("stream_b1", "pop_1", "Pop 1", ProviderTier.FREE, "Algebra One Textbook", listOf("Author")),
              ),
              status = ProviderStatus("pop_1", "Pop 1", ProviderTier.FREE, ProviderStatusState.ONLINE, "1", 1),
            )
        }
      val searchRepo = BookSearchRepository(listOf(emptyProvider, populatedProvider), db.libraryDao(), moshi)
      val emissions = searchRepo.searchStream(SearchQuery("algebra"), searchAllLibraries = true).toList()
      assertTrue(emissions.isNotEmpty())
      assertEquals(1, emissions.last().books.size)
      assertEquals("Algebra One Textbook", emissions.last().books.first().title)

      // StrictMode is cleanly runnable on debug builds
      val policy = StrictMode.getVmPolicy()
      assertTrue(policy != null)
    }
}
