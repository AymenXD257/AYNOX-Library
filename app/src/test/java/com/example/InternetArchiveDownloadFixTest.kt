package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkFailure
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.provider.ArchiveMetadataResolver
import com.example.data.provider.InternetArchiveProvider
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.reader.EpubParser
import com.example.ui.viewmodel.ReaderViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InternetArchiveDownloadFixTest {

  private lateinit var app: AynoxApplication
  private lateinit var db: AppDatabase
  private lateinit var server: MockWebServer
  private lateinit var client: OkHttpClient
  private val moshi = NetworkModule.createMoshi()
  private lateinit var scope: CoroutineScope

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    db = app.container.database
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    client =
      OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()
    server = MockWebServer()
    server.start()
  }

  @After
  fun tearDown() {
    scope.cancel()
    server.shutdown()
  }

  private fun buildMinimalValidEpub(title: String = "IA Test Book"): ByteArray {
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
            <dc:creator>Public Domain Author</dc:creator>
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
          <head><title>Chapter 1</title></head>
          <body><h1>Chapter 1</h1><p>Verified Internet Archive book content for reader.</p></body>
        </html>
        """.trimIndent().toByteArray(),
      )
      zos.closeEntry()
    }
    return baos.toByteArray()
  }

  @Test
  fun `InternetArchiveProvider extracts ID from URL when book id lacks ia prefix and skips encrypted zero-byte candidates`() =
    runBlocking {
      val base = server.url("/").toString().removeSuffix("/")
      val epubBytes = buildMinimalValidEpub("Non-Prefixed IA Resolve")

      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
              path.startsWith("/metadata/real_archive_id_99/files") ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """
                    {
                      "result": [
                        {"name": "real_archive_id_99_lcp.epub", "format": "LCP Encrypted EPUB", "size": "90000"},
                        {"name": "broken_empty.epub", "format": "EPUB", "size": "0"},
                        {"name": "private_copy.epub", "format": "EPUB", "private": "true", "size": "85000"},
                        {"name": "Actual Folder/Edition #1 & Notes.epub", "format": "EPUB", "source": "derivative", "size": "${epubBytes.size}"}
                      ]
                    }
                    """.trimIndent(),
                  )
              path == "/download/real_archive_id_99/Actual%20Folder/Edition%20%231%20%26%20Notes.epub" ->
                MockResponse()
                  .setResponseCode(200)
                  .setHeader("Content-Type", "application/epub+zip")
                  .setBody(Buffer().write(epubBytes))
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val provider = InternetArchiveProvider(client, moshi, "$base/advancedsearch.php", base)
      val book =
        BookItem(
          id = "custom_cached_book_id",
          providerId = "internet_archive",
          providerName = "Internet Archive",
          tier = ProviderTier.FREE,
          title = "Non-Prefixed IA Resolve",
          authors = listOf("Author"),
          previewUrl = "$base/details/real_archive_id_99",
        )
      val guessed =
        BookDownloadOption(
          format = BookFormat.EPUB,
          url = "$base/download/real_archive_id_99/real_archive_id_99.epub",
          mimeType = "application/epub+zip",
          label = "EPUB",
        )

      val resolved = provider.resolveDownloadOption(book, guessed)
      assertEquals(
        "$base/download/real_archive_id_99/Actual%20Folder/Edition%20%231%20%26%20Notes.epub",
        resolved.url,
      )

      val repo = DownloadRepository(app, client, db.libraryDao(), listOf(provider), scope)
      repo.startDownload(book, guessed)
      val completed =
        withTimeout(5_000) {
          repo.tasks.map { it[book.id]?.status }.first { it is DownloadStatus.Completed || it is DownloadStatus.Failed }
        }
      assertTrue("Expected Completed, got $completed", completed is DownloadStatus.Completed)
      val localFile = File((completed as DownloadStatus.Completed).localPath)
      assertTrue(localFile.exists())
      val parsed = EpubParser.parse(localFile)
      assertTrue("Parsed EPUB should contain chapters", parsed.chapters.isNotEmpty())
    }

  @Test
  fun `DownloadRepository recovers from HTTP 404 on primary archive file via fallback candidate`() =
    runBlocking {
      val base = server.url("/").toString().removeSuffix("/")
      val epubBytes = buildMinimalValidEpub("Fallback Candidate")

      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
              path == "/metadata/fallback_item_01/files" ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """
                    {
                      "result": [
                        {"name": "fallback_item_01.epub", "format": "EPUB", "source": "original", "size": "50000"},
                        {"name": "secondary_working.epub", "format": "EPUB", "source": "derivative", "size": "${epubBytes.size}"}
                      ]
                    }
                    """.trimIndent(),
                  )
              path == "/metadata/fallback_item_01" ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """
                    {
                      "is_dark": false,
                      "metadata": {"identifier": "fallback_item_01"},
                      "files": [
                        {"name": "fallback_item_01.epub", "format": "EPUB", "source": "original", "size": "50000"},
                        {"name": "secondary_working.epub", "format": "EPUB", "source": "derivative", "size": "${epubBytes.size}"}
                      ]
                    }
                    """.trimIndent(),
                  )
              path == "/download/fallback_item_01/fallback_item_01.epub" ->
                MockResponse().setResponseCode(404)
              path == "/download/fallback_item_01/secondary_working.epub" ->
                MockResponse()
                  .setResponseCode(200)
                  .setHeader("Content-Type", "application/epub+zip")
                  .setBody(Buffer().write(epubBytes))
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val provider = InternetArchiveProvider(client, moshi, "$base/advancedsearch.php", base)
      val book =
        BookItem(
          id = "ia_fallback_item_01",
          providerId = "internet_archive",
          providerName = "Internet Archive",
          tier = ProviderTier.FREE,
          title = "Fallback Candidate",
          authors = listOf("Tester"),
        )
      val opt =
        BookDownloadOption(
          format = BookFormat.EPUB,
          url = "$base/download/fallback_item_01/fallback_item_01.epub",
          mimeType = "application/epub+zip",
          label = "EPUB",
        )

      val repo = DownloadRepository(app, client, db.libraryDao(), listOf(provider), scope)
      repo.startDownload(book, opt)
      val result =
        withTimeout(5_000) {
          repo.tasks.map { it[book.id]?.status }.first { it is DownloadStatus.Completed || it is DownloadStatus.Failed }
        }
      assertTrue("Expected recovery from primary 404 to Completed, got $result", result is DownloadStatus.Completed)
    }

  @Test
  fun `ArchiveMetadataResolver distinguishes 404 dark-missing, borrow-only restricted, and 503 temporary errors`() =
    runBlocking {
      val base = server.url("/").toString().removeSuffix("/")
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
              path == "/metadata/dark_missing_item/files" -> MockResponse().setResponseCode(200).setBody("{}")
              path == "/metadata/dark_missing_item" ->
                MockResponse().setResponseCode(200).setBody("""{"is_dark": true, "files": []}""")

              path == "/metadata/restricted_borrow_item/files" ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody("""{"result": [{"name": "restricted_borrow_item_encrypted.pdf", "format": "Protected PDF"}]}""")
              path == "/metadata/restricted_borrow_item" ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """
                    {
                      "is_dark": false,
                      "metadata": {"access-restricted-item": "true", "collection": ["inlibrary"]},
                      "files": [{"name": "restricted_borrow_item_encrypted.pdf", "format": "Protected PDF"}]
                    }
                    """.trimIndent(),
                  )

              path == "/metadata/temp_outage_item/files" -> MockResponse().setResponseCode(503)
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val optPdf = BookDownloadOption(BookFormat.PDF, "$base/download/x/x.pdf", "application/pdf", "PDF")

      val darkErr =
        runCatching {
          ArchiveMetadataResolver.resolveArchiveOption(client, base, "dark_missing_item", optPdf)
        }.exceptionOrNull()
      assertTrue("Dark/missing item should map to HttpStatus(404), was $darkErr", darkErr is NetworkFailure.HttpStatus && darkErr.code == 404)

      val restrictedErr =
        runCatching {
          ArchiveMetadataResolver.resolveArchiveOption(client, base, "restricted_borrow_item", optPdf)
        }.exceptionOrNull()
      assertTrue("Restricted item should map to Unauthorized, was $restrictedErr", restrictedErr is NetworkFailure.Unauthorized)

      val serverErr =
        runCatching {
          ArchiveMetadataResolver.resolveArchiveOption(client, base, "temp_outage_item", optPdf)
        }.exceptionOrNull()
      assertTrue("503 should map to HttpStatus(503), was $serverErr", serverErr is NetworkFailure.HttpStatus && serverErr.code == 503)
    }

  @Test
  fun `real public Internet Archive item resolves metadata, downloads valid book file, and opens in reader`() =
    runBlocking {
      var lastDownloadHttpCode: Int? = null
      var lastDownloadContentType: String? = null
      var lastDownloadFinalUrl: String? = null
      val liveClient =
        NetworkModule.createDownloadOkHttpClient().newBuilder()
          .addInterceptor { chain ->
            val req = chain.request()
            val res = chain.proceed(req)
            if (req.url.encodedPath.contains("/download/") || req.url.host.endsWith(".us.archive.org")) {
              lastDownloadHttpCode = res.code
              lastDownloadContentType = res.header("Content-Type")
              lastDownloadFinalUrl = res.request.url.toString()
            }
            res
          }
          .build()
      val liveProvider = InternetArchiveProvider(liveClient, moshi)

      // Search real public open texts on Internet Archive and select an item with EPUB or PDF
      val searchRes =
        liveProvider.search(
          SearchQuery(
            query = "Alice's Adventures in Wonderland",
            language = LanguageFilter.ENGLISH,
            page = 1,
          ),
        )
      println("REAL_IA_SEARCH_STATUS=${searchRes.status.state} msg=${searchRes.status.message} count=${searchRes.items.size}")
      assertTrue(
        "Live Internet Archive search failed or returned 0 items: ${searchRes.status.state} - ${searchRes.status.message}",
        searchRes.items.isNotEmpty(),
      )

      // Try candidates with EPUB preferred (faster/smaller) or PDF
      var resolvedBook: BookItem? = null
      var resolvedOption: BookDownloadOption? = null
      for (candidateBook in searchRes.items.take(8)) {
        val preferredOpt =
          candidateBook.downloadOptions.firstOrNull { it.format == BookFormat.EPUB }
            ?: candidateBook.downloadOptions.firstOrNull { it.format == BookFormat.PDF }
            ?: continue
        val resolved =
          runCatching { liveProvider.resolveDownloadOption(candidateBook, preferredOpt) }.getOrNull()
            ?: continue
        val size = resolved.fileSizeBytes ?: 0L
        if (size in 1_000L..12_000_000L || size == 0L) {
          resolvedBook = candidateBook
          resolvedOption = resolved
          break
        }
      }

      val book = requireNotNull(resolvedBook) { "No resolvable public Archive.org item found from search results" }
      val option = requireNotNull(resolvedOption)
      val iaId = ArchiveMetadataResolver.extractArchiveIdentifier(option.url)
      val resolvedFilename = option.url.substringAfterLast('/')
      println("REAL_IA_RESOLVED iaId=$iaId bookId=${book.id} title=${book.title} format=${option.format} filename=$resolvedFilename url=${option.url} expectedBytes=${option.fileSizeBytes}")
      assertTrue("Resolved IA URL must target /download/", option.url.contains("/download/"))

      val downloadRepo = DownloadRepository(app, liveClient, db.libraryDao(), listOf(liveProvider), scope)
      downloadRepo.startDownload(book, option)

      val terminalStatus =
        withTimeout(60_000) {
          downloadRepo.tasks
            .map { it[book.id]?.status }
            .first { it is DownloadStatus.Completed || it is DownloadStatus.Failed }
        }
      println("REAL_IA_HTTP code=$lastDownloadHttpCode contentType=$lastDownloadContentType finalUrl=$lastDownloadFinalUrl status=$terminalStatus")
      assertTrue("Real Internet Archive download failed: $terminalStatus", terminalStatus is DownloadStatus.Completed)

      val file = File((terminalStatus as DownloadStatus.Completed).localPath)
      assertTrue("Downloaded file must exist on disk", file.exists())
      assertTrue("Downloaded file must not be empty", file.length() > 128L)

      val headerBytes = ByteArray(16)
      file.inputStream().use { it.read(headerBytes) }
      val headerText = String(headerBytes, Charsets.UTF_8)
      val sig =
        if (headerBytes[0] == 'P'.code.toByte() && headerBytes[1] == 'K'.code.toByte()) "PK (ZIP/EPUB)"
        else headerText.take(8)
      if (option.format == BookFormat.EPUB) {
        assertTrue("Expected PK ZIP/EPUB header", headerBytes[0] == 'P'.code.toByte() && headerBytes[1] == 'K'.code.toByte())
        val parsed = EpubParser.parse(file)
        assertTrue("EPUB opened cleanly with chapters (count=${parsed.chapters.size})", parsed.chapters.isNotEmpty())
        val readerVm = ReaderViewModel(book.id, app.container)
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline && readerVm.uiState.value.isLoading) {
          ShadowLooper.idleMainLooper()
          Thread.sleep(25L)
        }
        assertFalse("ReaderViewModel should finish loading EPUB without error: ${readerVm.uiState.value.errorMessage}", readerVm.uiState.value.errorMessage != null)
        assertTrue("ReaderViewModel loaded document chapters", (readerVm.uiState.value.document?.chapters?.size ?: 0) > 0)
        println("REAL_IA_VERIFIED id=$iaId filename=$resolvedFilename http=$lastDownloadHttpCode contentType=$lastDownloadContentType bytes=${file.length()} sig=$sig readerChapters=${readerVm.uiState.value.document?.chapters?.size}")
      } else {
        assertTrue("Expected %PDF- signature, got ${headerText.take(8)}", headerText.contains("%PDF-"))
        assertTrue("PDF must be registered in Room DAO", db.libraryDao().getDownloadedBook(book.id) != null)
        println("REAL_IA_VERIFIED id=$iaId filename=$resolvedFilename http=$lastDownloadHttpCode contentType=$lastDownloadContentType bytes=${file.length()} sig=$sig readerRegistered=true")
      }
    }
}
