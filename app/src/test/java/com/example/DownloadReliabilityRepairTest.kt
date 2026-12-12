package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.AcademicRestConfig
import com.example.data.provider.AcademicRestKind
import com.example.data.provider.AcademicRestProvider
import com.example.data.provider.ExpandedSourceCatalog
import com.example.data.provider.ExpansionJsonParsers
import com.example.data.provider.ExpansionRestConfig
import com.example.data.provider.ExpansionRestKind
import com.example.data.provider.ExpansionRestProvider
import com.example.data.provider.InternetArchiveProvider
import com.example.data.provider.MediaWikiBookProvider
import com.example.data.provider.MediaWikiSourceConfig
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.OpenAlexBooksProvider
import com.example.data.provider.OpenLibraryProvider
import com.example.data.provider.RestCatalogKind
import com.example.data.provider.RestCatalogProvider
import com.example.data.provider.RestCatalogSourceConfig
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadReliabilityRepairTest {

  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(3, TimeUnit.SECONDS)
      .build()

  @Test
  fun `DescribedBookProvider forwards resolveDownloadOption to OpenLibraryProvider and InternetArchiveProvider`() = runBlocking {
    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val p = request.path.orEmpty()
          return when {
            p == "/metadata/sample_ol_id/files" ->
              MockResponse().setResponseCode(200).setBody(
                """{"result":[{"name":"real_book_edition.pdf","format":"Text PDF","size":"123456"}]}""",
              )
            p == "/metadata/sample_ia_id/files" ->
              MockResponse().setResponseCode(200).setBody(
                """{"result":[{"name":"scanned_volume.epub","format":"EPUB","size":"654321"}]}""",
              )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }
    server.start()
    try {
      val baseUrl = server.url("").toString().trimEnd('/')
      val wrappedOl =
        ExpandedSourceCatalog.enrichCoreProvider(
          delegate = OpenLibraryProvider(client, moshi, archiveBaseUrl = baseUrl),
          primaryCategory = LibraryCategory.GENERAL_MULTIDISCIPLINARY,
          categories = setOf(LibraryCategory.GENERAL_MULTIDISCIPLINARY),
          supportedFormats = listOf(BookFormat.EPUB, BookFormat.PDF),
          accessType = SourceAccessType.FREE,
          functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
          officialUrl = "https://openlibrary.org",
          adapterType = "OpenLibraryProvider",
        )
      val olOption =
        BookDownloadOption(
          format = BookFormat.PDF,
          url = "$baseUrl/download/sample_ol_id/sample_ol_id.pdf",
          mimeType = "application/pdf",
          label = "PDF",
        )
      val olBook =
        BookItem(
          id = "ol_sample",
          providerId = "open_library",
          providerName = "Open Library",
          tier = ProviderTier.FREE,
          title = "Sample OL Book",
          authors = listOf("Author"),
          downloadOptions = listOf(olOption),
        )
      val resolvedOl = wrappedOl.resolveDownloadOption(olBook, olOption)
      assertTrue(
        "Expected DescribedBookProvider to forward OpenLibrary resolveDownloadOption, got ${resolvedOl.url}",
        resolvedOl.url.endsWith("/download/sample_ol_id/real_book_edition.pdf"),
      )

      val wrappedIa =
        ExpandedSourceCatalog.enrichCoreProvider(
          delegate = InternetArchiveProvider(client, moshi, baseHostUrl = baseUrl),
          primaryCategory = LibraryCategory.GENERAL_MULTIDISCIPLINARY,
          categories = setOf(LibraryCategory.GENERAL_MULTIDISCIPLINARY),
          supportedFormats = listOf(BookFormat.EPUB, BookFormat.PDF),
          accessType = SourceAccessType.PUBLIC_DOMAIN,
          functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
          officialUrl = "https://archive.org",
          adapterType = "InternetArchiveProvider",
        )
      val iaOption =
        BookDownloadOption(
          format = BookFormat.EPUB,
          url = "$baseUrl/download/sample_ia_id/sample_ia_id.epub",
          mimeType = "application/epub+zip",
          label = "EPUB",
        )
      val iaBook =
        BookItem(
          id = "ia_sample_ia_id",
          providerId = "internet_archive",
          providerName = "Internet Archive",
          tier = ProviderTier.FREE,
          title = "Sample IA Book",
          authors = listOf("Author"),
          downloadOptions = listOf(iaOption),
        )
      val resolvedIa = wrappedIa.resolveDownloadOption(iaBook, iaOption)
      assertTrue(
        "Expected DescribedBookProvider to forward InternetArchive resolveDownloadOption, got ${resolvedIa.url}",
        resolvedIa.url.endsWith("/download/sample_ia_id/scanned_volume.epub"),
      )
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `parseOersiSearch accepts genuine book formats and rejects video audio zip office xml and image`() {
    val descriptor =
      ProviderDescriptor(
        id = "oersi_oer",
        name = "OERSI",
        tier = ProviderTier.FREE,
        tagline = "OER",
        supportedLanguages = listOf("en"),
        supportsIsbn = false,
        requiresAuth = false,
        authNote = "",
        primaryCategory = LibraryCategory.OPEN_TEXTBOOKS,
      )
    val raw =
      """
      {
        "hits": {
          "hits": [
            {
              "_source": {
                "id": "https://oersi.org/resources/mixed1",
                "name": "Mixed Encoding Formats Resource",
                "inLanguage": ["en"],
                "encoding": [
                  {"contentUrl": "https://cdn.example.edu/lecture.mp4", "encodingFormat": "video/mp4"},
                  {"contentUrl": "https://cdn.example.edu/audio.mp3", "encodingFormat": "audio/mpeg"},
                  {"contentUrl": "https://cdn.example.edu/archive.zip", "encodingFormat": "application/zip"},
                  {"contentUrl": "https://cdn.example.edu/notes.docx", "encodingFormat": "application/vnd.openxmlformats-officedocument.wordprocessingml.document"},
                  {"contentUrl": "https://cdn.example.edu/meta.xml", "encodingFormat": "application/xml"},
                  {"contentUrl": "https://cdn.example.edu/diagram.png", "encodingFormat": "image/png"},
                  {"contentUrl": "https://cdn.example.edu/textbook.pdf", "encodingFormat": "application/pdf"},
                  {"contentUrl": "https://cdn.example.edu/textbook.epub", "encodingFormat": "application/epub+zip"},
                  {"contentUrl": "https://cdn.example.edu/notes.txt", "encodingFormat": "text/plain"},
                  {"contentUrl": "https://cdn.example.edu/book/index.html", "encodingFormat": "text/html"}
                ]
              }
            }
          ]
        }
      }
      """.trimIndent()
    val parsed = ExpansionJsonParsers.parseOersiSearch(raw, descriptor)
    val item = parsed.single()
    val formats = item.downloadOptions.map { it.format }
    assertEquals(listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.TXT, BookFormat.HTML), formats)
    assertFalse(item.downloadOptions.any { it.url.endsWith(".mp4") || it.url.endsWith(".docx") || it.url.endsWith(".xml") || it.url.endsWith(".zip") })
  }

  @Test
  fun `MediaWikiBookProvider Commons search accepts verified PDFs and rejects DJVU files`() = runBlocking {
    val server = MockWebServer()
    server.enqueue(
      MockResponse().setResponseCode(200).setBody(
        """
        {
          "query": {
            "pages": {
              "10": {
                "title": "File:Scanned_Book.djvu",
                "imageinfo": [{"url": "https://upload.wikimedia.org/commons/1/10/Scanned_Book.djvu", "mime": "image/vnd.djvu", "size": 500000}]
              },
              "11": {
                "title": "File:Mislabeled_Djvu.pdf",
                "imageinfo": [{"url": "https://upload.wikimedia.org/commons/2/11/Mislabeled_Djvu.pdf", "mime": "image/vnd.djvu", "size": 400000}]
              },
              "12": {
                "title": "File:Real_Math_Book.pdf",
                "imageinfo": [{"url": "https://upload.wikimedia.org/commons/3/12/Real_Math_Book.pdf", "mime": "application/pdf", "size": 920000}]
              },
              "13": {
                "title": "File:Fallback_Mime_Pdf.pdf",
                "imageinfo": [{"url": "https://upload.wikimedia.org/commons/4/13/Fallback_Mime_Pdf.pdf", "mime": "", "size": 310000}]
              }
            }
          }
        }
        """.trimIndent(),
      ),
    )
    server.start()
    try {
      val provider =
        MediaWikiBookProvider(
          client = client,
          config =
            MediaWikiSourceConfig(
              descriptor =
                ProviderDescriptor(
                  id = "commons_pdfs",
                  name = "Wikimedia Commons",
                  tier = ProviderTier.FREE,
                  tagline = "Commons PDFs",
                  supportedLanguages = listOf("en"),
                  supportsIsbn = false,
                  requiresAuth = false,
                  authNote = "",
                  primaryCategory = LibraryCategory.GENERAL_MULTIDISCIPLINARY,
                ),
              host = "commons.wikimedia.org",
              languageCode = "en",
              projectLabel = "Wikimedia Commons",
              isCommonsPdfSearch = true,
              baseUrlOverride = server.url("/w/api.php").toString(),
            ),
        )
      val res = provider.search(SearchQuery("math"))
      assertEquals(2, res.items.size)
      assertTrue(res.items.all { it.downloadOptions.single().format == BookFormat.PDF })
      assertFalse(res.items.any { it.downloadOptions.single().url.contains("djvu", ignoreCase = true) })
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `QuranEnc parses epub_url pdf_url and pdf_pure_url cleanly`() = runBlocking {
    AcademicRestProvider.clearSessionCache()
    val server = MockWebServer()
    server.enqueue(
      MockResponse().setResponseCode(200).setBody(
        """
        {
          "translations": [
            {
              "key": "french_rashid",
              "title": "Traduction du Coran (Quran)",
              "language_iso_code": "fr",
              "description": "Edition francaise",
              "epub_url": "https://quranenc.com/files/french_rashid.epub",
              "pdf_url": "https://quranenc.com/files/french_rashid.pdf",
              "pdf_pure_url": "https://quranenc.com/files/french_rashid_pure.pdf"
            },
            {
              "key": "english_slug_only",
              "title": "English Quran Translation No Direct Files",
              "language_iso_code": "en",
              "file": "english_slug_only.json"
            }
          ]
        }
        """.trimIndent(),
      ),
    )
    server.start()
    try {
      val provider =
        AcademicRestProvider(
          client = client,
          config =
            AcademicRestConfig(
              descriptor =
                ProviderDescriptor(
                  id = "quranenc_api",
                  name = "QuranEnc",
                  tier = ProviderTier.FREE,
                  tagline = "Quran",
                  supportedLanguages = listOf("fr", "en"),
                  supportsIsbn = false,
                  requiresAuth = false,
                  authNote = "",
                  primaryCategory = LibraryCategory.ISLAMIC_HERITAGE,
                ),
              kind = AcademicRestKind.QURANENC,
              endpointUrl = server.url("/translations/list/").toString(),
            ),
        )
      val res = provider.search(SearchQuery("Quran"))
      val french = res.items.first { it.id == "quranenc_french_rashid" }
      assertEquals(listOf(BookFormat.EPUB, BookFormat.PDF), french.downloadOptions.map { it.format })
      assertEquals("https://quranenc.com/files/french_rashid.epub", french.downloadOptions[0].url)
      assertEquals("https://quranenc.com/files/french_rashid.pdf", french.downloadOptions[1].url)

      val slugOnly = res.items.first { it.id == "quranenc_english_slug_only" }
      assertTrue(slugOnly.downloadOptions.isEmpty())
      assertFalse(slugOnly.hasDownloadableFile)
    } finally {
      server.shutdown()
      AcademicRestProvider.clearSessionCache()
    }
  }

  @Test
  fun `OSF resolveDownloadOption accepts PDF magic bytes and rejects docx HTML and XML payloads`() = runBlocking {
    val server = MockWebServer()
    val pdfBytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".toByteArray()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          when (request.path) {
            "/valid_pdf" ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/pdf")
                .setBody(Buffer().write(pdfBytes))
            "/office_docx" ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                .setHeader("Content-Disposition", "attachment; filename=\"paper.docx\"")
                .setBody(Buffer().write(byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4, 0, 0)))
            "/html_trap" ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html")
                .setBody("<!DOCTYPE html><html><body>Preprint landing page</body></html>")
            else -> MockResponse().setResponseCode(404)
          }
      }
    server.start()
    try {
      val descriptor =
        ProviderDescriptor(
          id = "psyarxiv_osf",
          name = "PsyArXiv",
          tier = ProviderTier.FREE,
          tagline = "OSF",
          supportedLanguages = listOf("en"),
          supportsIsbn = false,
          requiresAuth = false,
          authNote = "",
          primaryCategory = LibraryCategory.ACADEMIC_RESEARCH,
        )
      val provider =
        ExpansionRestProvider(
          client = client,
          config =
            ExpansionRestConfig(
              descriptor = descriptor,
              kind = ExpansionRestKind.OSF_COMMUNITY,
              endpointUrl = server.url("/search").toString(),
            ),
        )
      val dummyBook = BookItem("b1", descriptor.id, descriptor.name, ProviderTier.FREE, "Paper", listOf("Auth"))

      val ok = provider.resolveDownloadOption(dummyBook, BookDownloadOption(BookFormat.PDF, server.url("/valid_pdf").toString(), "application/pdf", "PDF"))
      assertEquals(server.url("/valid_pdf").toString(), ok.url)

      val docxRejected =
        runCatching {
          provider.resolveDownloadOption(dummyBook, BookDownloadOption(BookFormat.PDF, server.url("/office_docx").toString(), "application/pdf", "PDF"))
        }.isFailure
      assertTrue("OSF .docx download must be rejected before saving as PDF", docxRejected)

      val htmlRejected =
        runCatching {
          provider.resolveDownloadOption(dummyBook, BookDownloadOption(BookFormat.PDF, server.url("/html_trap").toString(), "application/pdf", "PDF"))
        }.isFailure
      assertTrue("OSF HTML landing page must be rejected", htmlRejected)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `DownloadRepository recovers from HTTP 206 PHP fatal error via non-Range retry and validates payloads`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val epubBytes = makeValidEpubBytes()

    val server = MockWebServer()
    val sawRangeHeaders = mutableListOf<String?>()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val path = request.path.orEmpty()
          if (path == "/ebooksgratuits_206_php.epub") {
            val range = request.getHeader("Range")
            sawRangeHeaders += range
            return if (range != null) {
              MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Type", "application/epub+zip")
                .setBody("<br />\n<b>Fatal error</b>: Uncaught ValueError in stream_wrapper.php:42")
            } else {
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/epub+zip")
                .setBody(Buffer().write(epubBytes))
            }
          }
          if (path == "/docx_disguised_epub.epub") {
            return MockResponse()
              .setResponseCode(200)
              .setHeader("Content-Type", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
              .setHeader("Content-Disposition", "attachment; filename=\"thesis.docx\"")
              .setBody(Buffer().write(makeFakeDocxBytes()))
          }
          return MockResponse().setResponseCode(404)
        }
      }
    server.start()

    try {
      val repo = DownloadRepository(context, client, db.libraryDao(), emptyList(), scope)
      val booksDir = File(context.filesDir, "books").apply { mkdirs() }
      val epubBook =
        BookItem(
          id = "eg_206_test",
          providerId = "ebooksgratuits_opds",
          providerName = "Ebooks Libres & Gratuits (FR)",
          tier = ProviderTier.FREE,
          title = "Germinal Resume Recovery",
          authors = listOf("Émile Zola"),
          previewUrl = "https://www.ebooksgratuits.com",
        )
      val safeName = DownloadRepository.sanitizeFilename("${epubBook.id}_${epubBook.title}", "epub")
      val prePart = File(booksDir, "$safeName.part")
      prePart.writeBytes(ByteArray(256) { 0x41 })

      repo.startDownload(
        book = epubBook,
        option = BookDownloadOption(BookFormat.EPUB, server.url("/ebooksgratuits_206_php.epub").toString(), "application/epub+zip", "EPUB"),
        isResume = true,
      )
      val status = awaitTerminalStatus(repo, epubBook.id, "EPUB")
      assertTrue("Expected Completed after 206 PHP fatal retry, got $status", status is DownloadStatus.Completed)
      assertEquals("Should first try Range, then retry cleanly without Range", listOf("bytes=256-", null), sawRangeHeaders)

      val docxBook =
        BookItem(
          id = "docx_trap_test",
          providerId = "psyarxiv_osf",
          providerName = "PsyArXiv",
          tier = ProviderTier.FREE,
          title = "Docx Trap",
          authors = listOf("Auth"),
          previewUrl = "https://osf.io/preprints/psyarxiv/123",
        )
      repo.startDownload(
        book = docxBook,
        option = BookDownloadOption(BookFormat.EPUB, server.url("/docx_disguised_epub.epub").toString(), "application/epub+zip", "EPUB"),
        isResume = false,
      )
      val docxStatus = awaitTerminalStatus(repo, docxBook.id, "EPUB")
      assertTrue("Expected Failed for Office docx payload, got $docxStatus", docxStatus is DownloadStatus.Failed)
    } finally {
      server.shutdown()
      scope.cancel()
      db.close()
    }
  }

  @Test
  fun `validateDownloadedFile validates real signatures and rejects MP4 DJVU Office DOCX WAF HTML XML and JSON`() {
    val tmpDir = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "val_test_${System.nanoTime()}").apply { mkdirs() }
    try {
      // Valid PDF, EPUB, HTML, TXT succeed
      val goodPdf = File(tmpDir, "ok.pdf").apply { writeBytes("%PDF-1.6\n%....body".toByteArray()) }
      DownloadRepository.validateDownloadedFile(goodPdf, BookFormat.PDF)

      val goodEpub = File(tmpDir, "ok.epub").apply { writeBytes(makeValidEpubBytes()) }
      DownloadRepository.validateDownloadedFile(goodEpub, BookFormat.EPUB)

      val goodHtml = File(tmpDir, "ok.html").apply { writeText("<!DOCTYPE html><html><body><article><p>Readable book text.</p></article></body></html>") }
      DownloadRepository.validateDownloadedFile(goodHtml, BookFormat.HTML)

      val goodTxt = File(tmpDir, "ok.txt").apply { writeText("Chapter I\nOnce upon a time in mathematics.") }
      DownloadRepository.validateDownloadedFile(goodTxt, BookFormat.TXT)

      // Reject MP4 as PDF
      val mp4 = File(tmpDir, "vid.pdf").apply { writeBytes(byteArrayOf(0, 0, 0, 24, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0, 0, 0, 0)) }
      assertTrue(runCatching { DownloadRepository.validateDownloadedFile(mp4, BookFormat.PDF) }.isFailure)

      // Reject DJVU as PDF
      val djvu = File(tmpDir, "scan.pdf").apply { writeBytes("AT&TFORM\u0000\u0001\u0002\u0003DJVM".toByteArray(Charsets.ISO_8859_1)) }
      assertTrue(runCatching { DownloadRepository.validateDownloadedFile(djvu, BookFormat.PDF) }.isFailure)

      // Reject DOCX zip as EPUB
      val docx = File(tmpDir, "word.epub").apply { writeBytes(makeFakeDocxBytes()) }
      assertTrue(runCatching { DownloadRepository.validateDownloadedFile(docx, BookFormat.EPUB) }.isFailure)

      // Reject Cloudflare/login/XML/JSON as HTML
      val cloudflareHtml = File(tmpDir, "cf.html").apply { writeText("<!DOCTYPE html><html><title>Attention Required! | Cloudflare</title><body>Just a moment...</body></html>") }
      assertTrue(runCatching { DownloadRepository.validateDownloadedFile(cloudflareHtml, BookFormat.HTML) }.isFailure)

      val xmlAsHtml = File(tmpDir, "oai.html").apply { writeText("<?xml version=\"1.0\"?><OAI-PMH><ListRecords/></OAI-PMH>") }
      assertTrue(runCatching { DownloadRepository.validateDownloadedFile(xmlAsHtml, BookFormat.HTML) }.isFailure)

      val jsonAsTxt = File(tmpDir, "err.txt").apply { writeText("""{"error":"rate_limit_exceeded","message":"Try again"}""") }
      assertTrue(runCatching { DownloadRepository.validateDownloadedFile(jsonAsTxt, BookFormat.TXT) }.isFailure)
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun `OpenAlexBooksProvider prefers repository PDFs and excludes WAF publisher hosts and bioRxiv medRxiv emit preview only`() = runBlocking {
    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val p = request.path.orEmpty()
          return when {
            p.startsWith("/openalex") ->
              MockResponse().setResponseCode(200).setBody(
                """
                {
                  "meta": {"count": 2, "page": 1, "per_page": 20},
                  "results": [
                    {
                      "id": "https://openalex.org/W1",
                      "title": "Repository First Monograph",
                      "publication_year": 2024,
                      "language": "en",
                      "authorships": [{"author": {"display_name": "Ada Author"}}],
                      "best_oa_location": {"is_oa": true, "pdf_url": "https://dl.acm.org/doi/pdf/10.1145/12345", "landing_page_url": "https://dl.acm.org/doi/10.1145/12345", "source": {"type": "journal"}},
                      "locations": [
                        {"is_oa": true, "pdf_url": "https://dl.acm.org/doi/pdf/10.1145/12345", "source": {"type": "journal"}},
                        {"is_oa": true, "pdf_url": "https://arxiv.org/pdf/2401.00001.pdf", "landing_page_url": "https://arxiv.org/abs/2401.00001", "source": {"type": "repository", "display_name": "arXiv"}}
                      ]
                    },
                    {
                      "id": "https://openalex.org/W2",
                      "title": "WAF Publisher Only Book",
                      "publication_year": 2023,
                      "language": "en",
                      "best_oa_location": {"is_oa": true, "pdf_url": "https://onlinelibrary.wiley.com/doi/pdf/10.1002/xyz", "landing_page_url": "https://onlinelibrary.wiley.com/doi/10.1002/xyz", "source": {"type": "journal"}},
                      "locations": []
                    }
                  ]
                }
                """.trimIndent(),
              )
            p.startsWith("/biorxiv") ->
              MockResponse().setResponseCode(200).setBody(
                """{"collection":[{"doi":"10.1101/2025.01.01.123456","version":"2","title":"Genomic Preprint Study","authors":"Doe J; Smith A","category":"genomics","abstract":"Biology study.","date":"2025-01-01"}]}""",
              )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }
    server.start()
    try {
      val openAlex = OpenAlexBooksProvider(client, moshi, baseUrl = server.url("/openalex").toString())
      val oaRes = openAlex.search(SearchQuery("Monograph"))
      val repoFirst = oaRes.items.first { it.title == "Repository First Monograph" }
      assertEquals("https://arxiv.org/pdf/2401.00001.pdf", repoFirst.downloadOptions.single().url)

      val wafOnly = oaRes.items.first { it.title == "WAF Publisher Only Book" }
      assertTrue("Blocked WAF publisher PDF must be excluded from downloadOptions", wafOnly.downloadOptions.isEmpty())
      assertEquals("https://onlinelibrary.wiley.com/doi/10.1002/xyz", wafOnly.previewUrl)

      val bioRxiv =
        RestCatalogProvider(
          client = client,
          config =
            RestCatalogSourceConfig(
              descriptor =
                ProviderDescriptor(
                  id = "biorxiv_test",
                  name = "bioRxiv",
                  tier = ProviderTier.FREE,
                  tagline = "bioRxiv",
                  supportedLanguages = listOf("en"),
                  supportsIsbn = false,
                  requiresAuth = false,
                  authNote = "",
                  primaryCategory = LibraryCategory.SCIENCE_ENGINEERING,
                  supportedFormats = listOf(BookFormat.HTML),
                  functionalityStatus = SourceFunctionalityStatus.SEARCH_ONLY,
                ),
              kind = RestCatalogKind.BIORXIV,
              endpointUrl = server.url("/biorxiv").toString(),
            ),
        )
      val bioRes = bioRxiv.search(SearchQuery("Genomic"))
      val preprint = bioRes.items.single()
      assertTrue("bioRxiv must not emit Cloudflare-blocked .full.pdf downloadOption", preprint.downloadOptions.isEmpty())
      assertFalse(preprint.hasDownloadableFile)
      assertEquals("https://www.biorxiv.org/content/10.1101/2025.01.01.123456v2", preprint.previewUrl)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `400-source registry integrity status alignment and UI BookItem gating hold`() {
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )
    assertEquals(414, allProviders.size)
    val byId = allProviders.associateBy { it.descriptor.id }

    // 21 Wikisource sources offer EPUB + HTML and are FULLY_FUNCTIONAL
    val wikisources = allProviders.filter { it.descriptor.id.startsWith("wikisource_") }
    assertEquals(21, wikisources.size)
    wikisources.forEach {
      assertTrue("${it.descriptor.id} must declare EPUB", BookFormat.EPUB in it.descriptor.supportedFormats)
      assertEquals(SourceFunctionalityStatus.FULLY_FUNCTIONAL, it.descriptor.functionalityStatus)
    }

    // 19 Wikibooks / Wikiversity sources are SEARCH_ONLY with HTML
    val wikiTextOnly = allProviders.filter { it.descriptor.id.startsWith("wikibooks_") || it.descriptor.id.startsWith("wikiversity_") }
    assertEquals(19, wikiTextOnly.size)
    wikiTextOnly.forEach {
      assertEquals(listOf(BookFormat.HTML), it.descriptor.supportedFormats)
      assertEquals(SourceFunctionalityStatus.SEARCH_ONLY, it.descriptor.functionalityStatus)
    }

    // Confirmed status alignments
    assertEquals(SourceFunctionalityStatus.FULLY_FUNCTIONAL, byId["quranenc_api"]?.descriptor?.functionalityStatus)
    assertEquals(SourceFunctionalityStatus.FULLY_FUNCTIONAL, byId["ugent_biblio_oai"]?.descriptor?.functionalityStatus)
    assertEquals(SourceFunctionalityStatus.SEARCH_ONLY, byId["biorxiv"]?.descriptor?.functionalityStatus)
    assertEquals(SourceFunctionalityStatus.SEARCH_ONLY, byId["medrxiv"]?.descriptor?.functionalityStatus)
    assertEquals(SourceFunctionalityStatus.SEARCH_ONLY, byId["kiwix_opds"]?.descriptor?.functionalityStatus)
    assertEquals(SourceFunctionalityStatus.SEARCH_ONLY, byId["mit_ocw"]?.descriptor?.functionalityStatus)
    assertEquals(SourceFunctionalityStatus.SEARCH_ONLY, byId["standard_ebooks_gh"]?.descriptor?.functionalityStatus)
    assertEquals(SourceFunctionalityStatus.SEARCH_ONLY, byId["openiti_corpus"]?.descriptor?.functionalityStatus)

    assertEquals(SourceFunctionalityStatus.FULLY_FUNCTIONAL, byId["numdam_oai"]?.descriptor?.functionalityStatus)
    assertTrue(BookFormat.PDF in byId["numdam_oai"]?.descriptor?.supportedFormats.orEmpty())

    val unavailableIds = setOf("epfl_oai", "mit_press_rss")
    unavailableIds.forEach { id ->
      assertEquals("$id must be UNAVAILABLE", SourceFunctionalityStatus.UNAVAILABLE, byId[id]?.descriptor?.functionalityStatus)
    }
    val mathRouted =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("équations différentielles", libraryCategoryId = LibraryCategory.MATH_STATS.id),
      ).map { it.descriptor.id }
    assertFalse("UNAVAILABLE epfl_oai should be deprioritized when working math sources exist", "epfl_oai" in mathRouted)
    assertTrue("bibmath_net or numdam_oai should be routed for French math query", "bibmath_net" in mathRouted || "numdam_oai" in mathRouted)

    // UI gating property: preview-only BookItem has hasDownloadableFile == false
    val previewOnly = BookItem("p1", "biorxiv", "bioRxiv", ProviderTier.FREE, "Study", listOf("Auth"), previewUrl = "https://www.biorxiv.org/content/10.1101/1v1")
    assertFalse(previewOnly.hasDownloadableFile)
  }

  private suspend fun awaitTerminalStatus(repo: DownloadRepository, bookId: String, format: String): DownloadStatus? {
    val key = DownloadRepository.formatTaskKey(bookId, format)
    repeat(80) {
      val st = repo.formatTasks.value[key]?.status
      if (st is DownloadStatus.Completed || st is DownloadStatus.Failed || st is DownloadStatus.Cancelled) {
        return st
      }
      delay(40L)
    }
    return repo.formatTasks.value[key]?.status
  }

  private fun makeValidEpubBytes(): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      zos.putNextEntry(ZipEntry("mimetype"))
      zos.write("application/epub+zip".toByteArray())
      zos.closeEntry()
      zos.putNextEntry(ZipEntry("META-INF/container.xml"))
      zos.write("<container version=\"1.0\"/>".toByteArray())
      zos.closeEntry()
      zos.putNextEntry(ZipEntry("OEBPS/ch1.xhtml"))
      zos.write("<html><body><p>Hello</p></body></html>".toByteArray())
      zos.closeEntry()
    }
    return baos.toByteArray()
  }

  private fun makeFakeDocxBytes(): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      zos.putNextEntry(ZipEntry("[Content_Types].xml"))
      zos.write("<Types/>".toByteArray())
      zos.closeEntry()
      zos.putNextEntry(ZipEntry("word/document.xml"))
      zos.write("<w:document/>".toByteArray())
      zos.closeEntry()
    }
    return baos.toByteArray()
  }
}
