package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.Dspace7BitstreamResolver
import com.example.data.provider.ExpansionRestConfig
import com.example.data.provider.ExpansionRestKind
import com.example.data.provider.ExpansionRestProvider
import com.example.data.provider.OpdsPremiumProvider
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
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UstoDspaceDownloadTest {

  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(4, TimeUnit.SECONDS)
      .readTimeout(4, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()

  @Test
  fun `univ_usto_ds7 descriptor is FULLY_FUNCTIONAL while other DSpace 7 sources remain unchanged`() {
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )
    assertEquals(VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, allProviders.size)

    val byId = allProviders.associateBy { it.descriptor.id }
    val usto = byId["univ_usto_ds7"]
    assertNotNull(usto)
    assertEquals(SourceFunctionalityStatus.FULLY_FUNCTIONAL, usto?.descriptor?.functionalityStatus)
    assertTrue(BookFormat.PDF in usto?.descriptor?.supportedFormats.orEmpty())
    assertTrue(BookFormat.EPUB in usto?.descriptor?.supportedFormats.orEmpty())
    assertTrue(BookFormat.TXT in usto?.descriptor?.supportedFormats.orEmpty())
    assertTrue(BookFormat.HTML in usto?.descriptor?.supportedFormats.orEmpty())

    // Unrelated DSpace 7 sources must remain untouched
    listOf("boumerdes_dz_oai", "setif1_dz_oai", "esi_algiers_ds7", "toubkal_imist_oai").forEach { otherId ->
      assertEquals(
        "$otherId should remain SEARCH_ONLY",
        SourceFunctionalityStatus.SEARCH_ONLY,
        byId[otherId]?.descriptor?.functionalityStatus,
      )
    }
  }

  @Test
  fun `USTO REST traversal resolves item to ORIGINAL bitstreams excludes LICENSE and THUMBNAIL and downloads via redirect into DownloadRepository`() =
    runBlocking {
      val server = MockWebServer()
      val storageHost = MockWebServer()
      val pdfBytes = ("%PDF-1.5\n%\u00b5\u00b5\u00b5\u00b5\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n" + "0".repeat(512)).toByteArray()
      val epubBytes = makeValidEpubBytes()

      storageHost.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            return when (request.path) {
              "/cdn/LPLBPM_DB.pdf" -> {
                val range = request.getHeader("Range")
                if (range == "bytes=0-2047") {
                  val slice = pdfBytes.copyOf(minOf(2048, pdfBytes.size))
                  MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Type", "application/pdf;charset=UTF-8")
                    .setHeader("Content-Disposition", """inline;filename="LPLBPM_DB.pdf"""")
                    .setHeader("Content-Range", "bytes 0-${slice.size - 1}/${pdfBytes.size}")
                    .setHeader("Accept-Ranges", "bytes")
                    .setBody(Buffer().write(slice))
                } else {
                  MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/pdf;charset=UTF-8")
                    .setHeader("Content-Disposition", """inline;filename="LPLBPM_DB.pdf"""")
                    .setHeader("Content-Length", pdfBytes.size)
                    .setHeader("Accept-Ranges", "bytes")
                    .setBody(Buffer().write(pdfBytes))
                }
              }
              "/cdn/monograph.epub" ->
                MockResponse()
                  .setResponseCode(200)
                  .setHeader("Content-Type", "application/epub+zip")
                  .setHeader("Content-Disposition", """attachment; filename="monograph.epub"""")
                  .setHeader("Content-Length", epubBytes.size)
                  .setBody(Buffer().write(epubBytes))
              else -> MockResponse().setResponseCode(404)
            }
          }
        }
      storageHost.start()

      val externalPdfUrl = storageHost.url("/cdn/LPLBPM_DB.pdf").toString()
      val externalEpubUrl = storageHost.url("/cdn/monograph.epub").toString()

      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            val base = server.url("").toString().trimEnd('/')
            return when {
              path.startsWith("/server/api/discover/search/objects") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "_embedded": {
                      "searchResult": {
                        "_embedded": {
                          "objects": [
                            {
                              "_embedded": {
                                "indexableObject": {
                                  "uuid": "item-public-1",
                                  "handle": "123456789/556",
                                  "metadata": {
                                    "dc.title": [{"value": "Physique des Matériaux USTO"}],
                                    "dc.contributor.author": [{"value": "Dr. A. Benali"}],
                                    "dc.language.iso": [{"value": "fr"}]
                                  },
                                  "_links": {
                                    "bundles": {"href": "$base/server/api/core/items/item-public-1/bundles"},
                                    "accessStatus": {"href": "$base/server/api/core/items/item-public-1/accessStatus"}
                                  }
                                }
                              }
                            },
                            {
                              "_embedded": {
                                "indexableObject": {
                                  "uuid": "item-embargo-2",
                                  "handle": "123456789/777",
                                  "metadata": {
                                    "dc.title": [{"value": "Embargoed Thesis"}]
                                  },
                                  "_embedded": {
                                    "accessStatus": {"status": "embargo", "type": "accessStatus"},
                                    "bundles": {
                                      "_embedded": {
                                        "bundles": [
                                          {
                                            "name": "ORIGINAL",
                                            "_embedded": {
                                              "bitstreams": {
                                                "_embedded": {
                                                  "bitstreams": [
                                                    {
                                                      "name": "secret.pdf",
                                                      "sizeBytes": 100000,
                                                      "_embedded": {"format": {"mimetype": "application/pdf", "internal": false}},
                                                      "_links": {"content": {"href": "$base/server/api/core/bitstreams/secret/content"}}
                                                    }
                                                  ]
                                                }
                                              }
                                            }
                                          }
                                        ]
                                      }
                                    }
                                  }
                                }
                              }
                            },
                            {
                              "_embedded": {
                                "indexableObject": {
                                  "uuid": "item-metadata-only-3",
                                  "handle": "123456789/888",
                                  "metadata": {
                                    "dc.title": [{"value": "Metadata Only Record"}]
                                  },
                                  "_embedded": {
                                    "bundles": {
                                      "_embedded": {
                                        "bundles": [
                                          {
                                            "name": "LICENSE",
                                            "_embedded": {
                                              "bitstreams": {
                                                "_embedded": {
                                                  "bitstreams": [
                                                    {
                                                      "name": "license.txt",
                                                      "sizeBytes": 392,
                                                      "_embedded": {"format": {"mimetype": "text/plain", "internal": true}},
                                                      "_links": {"content": {"href": "$base/server/api/core/bitstreams/lic3/content"}}
                                                    }
                                                  ]
                                                }
                                              }
                                            }
                                          }
                                        ]
                                      }
                                    }
                                  }
                                }
                              }
                            }
                          ]
                        }
                      }
                    }
                  }
                  """.trimIndent(),
                )

              path == "/server/api/core/items/item-public-1/accessStatus" ->
                MockResponse().setResponseCode(200).setBody("""{"status":"open.access","type":"accessStatus"}""")

              path == "/server/api/core/items/item-public-1/bundles" ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "_embedded": {
                      "bundles": [
                        {
                          "uuid": "b-thumb",
                          "name": "THUMBNAIL",
                          "_links": {"bitstreams": {"href": "$base/server/api/core/bundles/b-thumb/bitstreams"}}
                        },
                        {
                          "uuid": "b-lic",
                          "name": "LICENSE",
                          "_links": {"bitstreams": {"href": "$base/server/api/core/bundles/b-lic/bitstreams"}}
                        },
                        {
                          "uuid": "b-orig",
                          "name": "ORIGINAL",
                          "_links": {"bitstreams": {"href": "$base/server/api/core/bundles/b-orig/bitstreams"}}
                        }
                      ]
                    }
                  }
                  """.trimIndent(),
                )

              path == "/server/api/core/bundles/b-orig/bitstreams" ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "_embedded": {
                      "bitstreams": [
                        {
                          "name": "appendix_slides.docx",
                          "sizeBytes": 42000,
                          "bundleName": "ORIGINAL",
                          "_links": {
                            "content": {"href": "$base/server/api/core/bitstreams/bs-docx/content"},
                            "format": {"href": "$base/server/api/core/bitstreams/bs-docx/format"}
                          }
                        },
                        {
                          "name": "page_garde.pdf",
                          "sizeBytes": 50000,
                          "bundleName": "ORIGINAL",
                          "_links": {
                            "content": {"href": "$base/server/api/core/bitstreams/bs-cover/content"},
                            "format": {"href": "$base/server/api/core/bitstreams/bs-cover/format"}
                          }
                        },
                        {
                          "name": "LPLBPM_DB.pdf",
                          "sizeBytes": ${pdfBytes.size},
                          "bundleName": "ORIGINAL",
                          "_links": {
                            "content": {"href": "$base/server/api/core/bitstreams/bs-main/content"},
                            "format": {"href": "$base/server/api/core/bitstreams/bs-main/format"}
                          }
                        },
                        {
                          "name": "monograph.epub",
                          "sizeBytes": ${epubBytes.size},
                          "bundleName": "ORIGINAL",
                          "_links": {
                            "content": {"href": "$base/server/api/core/bitstreams/bs-epub/content"},
                            "format": {"href": "$base/server/api/core/bitstreams/bs-epub/format"}
                          }
                        },
                        {
                          "name": "errata.txt",
                          "sizeBytes": 256,
                          "bundleName": "ORIGINAL",
                          "_links": {
                            "content": {"href": "$base/server/api/core/bitstreams/bs-txt/content"},
                            "format": {"href": "$base/server/api/core/bitstreams/bs-txt/format"}
                          }
                        }
                      ]
                    }
                  }
                  """.trimIndent(),
                )

              path == "/server/api/core/bitstreams/bs-docx/format" ->
                MockResponse().setResponseCode(200).setBody(
                  """{"shortDescription":"Microsoft Word XML","mimetype":"application/vnd.openxmlformats-officedocument.wordprocessingml.document","extensions":["docx"],"internal":false}""",
                )
              path == "/server/api/core/bitstreams/bs-cover/format" ||
                path == "/server/api/core/bitstreams/bs-main/format" ->
                MockResponse().setResponseCode(200).setBody(
                  """{"shortDescription":"Adobe PDF","mimetype":"application/pdf","extensions":["pdf"],"internal":false}""",
                )
              path == "/server/api/core/bitstreams/bs-epub/format" ->
                MockResponse().setResponseCode(200).setBody(
                  """{"shortDescription":"EPUB","mimetype":"application/epub+zip","extensions":["epub"],"internal":false}""",
                )
              path == "/server/api/core/bitstreams/bs-txt/format" ->
                MockResponse().setResponseCode(200).setBody(
                  """{"shortDescription":"Plain Text","mimetype":"text/plain","extensions":["txt"],"internal":false}""",
                )

              path == "/server/api/core/bitstreams/bs-main/content" ->
                MockResponse().setResponseCode(302).setHeader("Location", externalPdfUrl)

              path == "/server/api/core/bitstreams/bs-epub/content" ->
                MockResponse().setResponseCode(302).setHeader("Location", externalEpubUrl)

              else -> MockResponse().setResponseCode(404)
            }
          }
        }
      server.start()

      val baseUrl = server.url("").toString().trimEnd('/')
      val ustoProvider =
        ExpansionRestProvider(
          client = client,
          config =
            ExpansionRestConfig(
              descriptor =
                ProviderDescriptor(
                  id = "univ_usto_ds7",
                  name = "USTO-MB Oran • DSpace Repository (DZ)",
                  tier = ProviderTier.FREE,
                  tagline = "USTO Engineering",
                  supportedLanguages = listOf("fr", "ar", "en"),
                  supportsIsbn = false,
                  requiresAuth = false,
                  authNote = "DSpace 7",
                  primaryCategory = LibraryCategory.SCIENCE_ENGINEERING,
                  categories = setOf(LibraryCategory.SCIENCE_ENGINEERING),
                  supportedFormats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.TXT, BookFormat.HTML),
                  accessType = SourceAccessType.OPEN_ACCESS,
                  functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                  officialUrl = baseUrl,
                ),
              kind = ExpansionRestKind.DSPACE7_SEARCH,
              endpointUrl = baseUrl,
              defaultSubject = "USTO Engineering",
              defaultLanguage = "fr",
              resolveDspace7Bitstreams = true,
            ),
        )

      val app = ApplicationProvider.getApplicationContext<Application>()
      val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
      val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
      try {
        val searchRes = ustoProvider.search(SearchQuery("physique"))
        assertEquals(3, searchRes.items.size)

        val publicBook = searchRes.items[0]
        val embargoBook = searchRes.items[1]
        val metadataOnlyBook = searchRes.items[2]

        // 1. Public item resolves multiple supported formats and main PDF first, rejecting .docx / LICENSE / THUMBNAIL
        assertTrue(publicBook.hasDownloadableFile)
        assertEquals("$baseUrl/handle/123456789/556", publicBook.previewUrl)
        assertFalse(publicBook.downloadOptions.any { it.url == publicBook.previewUrl })
        assertFalse(publicBook.downloadOptions.any { "docx" in it.label.lowercase() })
        assertEquals(listOf(BookFormat.EPUB, BookFormat.PDF, BookFormat.PDF, BookFormat.TXT), publicBook.downloadOptions.map { it.format })

        val pdfOptions = publicBook.downloadOptions.filter { it.format == BookFormat.PDF }
        assertEquals("LPLBPM_DB.pdf (PDF)", pdfOptions[0].label)
        assertEquals("application/pdf", pdfOptions[0].mimeType)
        assertEquals(pdfBytes.size.toLong(), pdfOptions[0].fileSizeBytes)
        assertEquals("$baseUrl/server/api/core/bitstreams/bs-main/content", pdfOptions[0].url)
        assertEquals("page_garde.pdf (PDF)", pdfOptions[1].label)

        // 2. Embargoed and metadata-only items have NO downloadOptions and keep landing previewUrl
        assertFalse(embargoBook.hasDownloadableFile)
        assertTrue(embargoBook.downloadOptions.isEmpty())
        assertEquals("$baseUrl/handle/123456789/777", embargoBook.previewUrl)

        assertFalse(metadataOnlyBook.hasDownloadableFile)
        assertTrue(metadataOnlyBook.downloadOptions.isEmpty())
        assertEquals("$baseUrl/handle/123456789/888", metadataOnlyBook.previewUrl)

        // 3. DownloadRepository calls provider.resolveDownloadOption, follows 302 redirect to external host, validates %PDF- and persists in Room
        val repo = DownloadRepository(app, client, db.libraryDao(), listOf(ustoProvider), scope)
        repo.startDownload(publicBook, pdfOptions[0])
        val terminal = awaitTerminalStatus(repo, publicBook.id, "PDF")
        assertTrue("Expected Completed PDF download, got $terminal", terminal is DownloadStatus.Completed)
        val localFile = File((terminal as DownloadStatus.Completed).localPath)
        assertTrue(localFile.exists())
        val savedHead = localFile.inputStream().use { inp -> ByteArray(8).also { inp.read(it) } }
        assertTrue(String(savedHead).startsWith("%PDF-1.5"))

        val storedEntity = db.libraryDao().getDownloadedFormat(publicBook.id, "PDF")
        assertNotNull(storedEntity)
        assertEquals(DownloadRepository.normalizeUrl(externalPdfUrl), storedEntity?.sourceUrl)
      } finally {
        scope.cancel()
        db.close()
        server.shutdown()
        storageHost.shutdown()
      }
    }

  @Test
  fun `USTO download validation rejects login HTML Angular SPA shells 403 forbidden and accepts genuine HTML or TXT`() =
    runBlocking {
      val server = MockWebServer()
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            return when (request.path) {
              "/server/api/core/bitstreams/spa-trap/content" ->
                MockResponse()
                  .setResponseCode(200)
                  .setHeader("Content-Type", "text/html; charset=utf-8")
                  .setBody("<!doctype html><html><body><ds-app>Loading DSpace...</ds-app></body></html>")
              "/server/api/core/bitstreams/login-trap/content" ->
                MockResponse()
                  .setResponseCode(302)
                  .setHeader("Location", "/login")
              "/login" ->
                MockResponse()
                  .setResponseCode(200)
                  .setHeader("Content-Type", "text/html")
                  .setBody("<html><head><title>Sign In</title></head><body><form><input type=\"password\"/></form></body></html>")
              "/server/api/core/bitstreams/restricted/content" ->
                MockResponse().setResponseCode(403)
              "/server/api/core/bitstreams/real-book/content" ->
                MockResponse()
                  .setResponseCode(200)
                  .setHeader("Content-Type", "text/html; charset=utf-8")
                  .setHeader("Content-Disposition", """inline;filename="chapter1.html"""")
                  .setBody("<!DOCTYPE html><html><body><article><h1>Thermodynamique</h1><p>Introduction au cours de physique.</p></article></body></html>")
              "/server/api/core/bitstreams/notes/content" ->
                MockResponse()
                  .setResponseCode(200)
                  .setHeader("Content-Type", "text/plain; charset=utf-8")
                  .setHeader("Content-Disposition", """attachment;filename="notes.txt"""")
                  .setBody("Chapter 1: Mechanics and Optics at USTO-MB Oran.")
              else -> MockResponse().setResponseCode(404)
            }
          }
        }
      server.start()
      val baseUrl = server.url("").toString().trimEnd('/')
      try {
        val dummyBook =
          com.example.core.model.BookItem(
            id = "usto_test_1",
            providerId = "univ_usto_ds7",
            providerName = "USTO-MB",
            tier = ProviderTier.FREE,
            title = "Test",
            authors = listOf("Author"),
          )

        // Reject Angular SPA shell disguised as HTML book
        try {
          Dspace7BitstreamResolver.resolveDownloadOption(
            client = client,
            baseHostUrl = baseUrl,
            providerName = "USTO-MB",
            book = dummyBook,
            option = BookDownloadOption(BookFormat.HTML, "$baseUrl/server/api/core/bitstreams/spa-trap/content", "text/html", "HTML"),
          )
          fail("Expected DSpace Angular SPA shell to be rejected")
        } catch (_: IllegalStateException) {
        }

        // Reject redirect to /login page
        try {
          Dspace7BitstreamResolver.resolveDownloadOption(
            client = client,
            baseHostUrl = baseUrl,
            providerName = "USTO-MB",
            book = dummyBook,
            option = BookDownloadOption(BookFormat.PDF, "$baseUrl/server/api/core/bitstreams/login-trap/content", "application/pdf", "PDF"),
          )
          fail("Expected login redirect to be rejected")
        } catch (_: IllegalStateException) {
        }

        // Reject HTTP 403
        try {
          Dspace7BitstreamResolver.resolveDownloadOption(
            client = client,
            baseHostUrl = baseUrl,
            providerName = "USTO-MB",
            book = dummyBook,
            option = BookDownloadOption(BookFormat.PDF, "$baseUrl/server/api/core/bitstreams/restricted/content", "application/pdf", "PDF"),
          )
          fail("Expected HTTP 403 to fail")
        } catch (_: Throwable) {
        }

        // Accept genuine readable HTML
        val resolvedHtml =
          Dspace7BitstreamResolver.resolveDownloadOption(
            client = client,
            baseHostUrl = baseUrl,
            providerName = "USTO-MB",
            book = dummyBook,
            option = BookDownloadOption(BookFormat.HTML, "$baseUrl/server/api/core/bitstreams/real-book/content", "text/html", "HTML"),
          )
        assertEquals("chapter1.html (HTML)", resolvedHtml.label)
        assertEquals("text/html", resolvedHtml.mimeType)

        // Accept genuine TXT
        val resolvedTxt =
          Dspace7BitstreamResolver.resolveDownloadOption(
            client = client,
            baseHostUrl = baseUrl,
            providerName = "USTO-MB",
            book = dummyBook,
            option = BookDownloadOption(BookFormat.TXT, "$baseUrl/server/api/core/bitstreams/notes/content", "text/plain", "TXT"),
          )
        assertEquals("notes.txt (TXT)", resolvedTxt.label)
        assertEquals("text/plain", resolvedTxt.mimeType)
      } finally {
        server.shutdown()
      }
    }

  private suspend fun awaitTerminalStatus(repo: DownloadRepository, bookId: String, format: String): DownloadStatus? {
    val key = DownloadRepository.formatTaskKey(bookId, format)
    repeat(400) {
      val st = repo.formatTasks.value[key]?.status
      if (st is DownloadStatus.Completed || st is DownloadStatus.Failed || st is DownloadStatus.Cancelled) {
        return st
      }
      delay(50L)
    }
    return repo.formatTasks.value[key]?.status
  }

  @Test
  fun `live USTO DSpace 7 search resolves real ORIGINAL PDF bitstream and downloads valid PDF via DownloadRepository`() =
    runBlocking {
      val networkClient = NetworkModule.createOkHttpClient()
      val downloadClient = NetworkModule.createDownloadOkHttpClient()
      val ustoProvider =
        VerifiedSourceRegistry.createAllProviders(
          client = networkClient,
          moshi = moshi,
          opdsPremiumProvider = OpdsPremiumProvider(networkClient) { OpdsServerConfig() },
        ).first { it.descriptor.id == "univ_usto_ds7" }

      val searchResult =
        runCatching { ustoProvider.search(SearchQuery("physics")) }.getOrNull()
      org.junit.Assume.assumeTrue(
        "Live USTO server unreachable in offline environment",
        searchResult != null && searchResult.items.any { it.hasDownloadableFile },
      )

      val targetBook = searchResult!!.items.first { it.hasDownloadableFile }
      val targetOpt = targetBook.downloadOptions.first { it.format == BookFormat.PDF }
      val targetPreview = targetBook.previewUrl.orEmpty()
      assertTrue(targetPreview.contains("/handle/") || targetPreview.contains("/items/"))
      assertTrue(targetOpt.url.contains("/bitstreams/") && targetOpt.url.contains("/content"))

      val resolvedOpt = ustoProvider.resolveDownloadOption(targetBook, targetOpt)

      val app = ApplicationProvider.getApplicationContext<Application>()
      val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
      val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
      try {
        val repo = DownloadRepository(app, downloadClient, db.libraryDao(), listOf(ustoProvider), scope)
        repo.startDownload(targetBook, targetOpt)
        val terminal = awaitTerminalStatus(repo, targetBook.id, targetOpt.format.name)
        assertTrue("Expected live USTO Completed download, got $terminal", terminal is DownloadStatus.Completed)

        val localFile = File((terminal as DownloadStatus.Completed).localPath)
        assertTrue(localFile.exists() && localFile.length() > 1024L)
        val headBytes = localFile.inputStream().use { inp -> ByteArray(16).also { inp.read(it) } }
        val signature = String(headBytes, Charsets.ISO_8859_1).takeWhile { it.code >= 32 }
        assertTrue("Expected %PDF- signature, got $signature", signature.startsWith("%PDF-"))

        println("LIVE_USTO_BOOK_TITLE=${targetBook.title}")
        println("LIVE_USTO_PREVIEW_URL=${targetBook.previewUrl}")
        println("LIVE_USTO_DOWNLOAD_URL=${resolvedOpt.url}")
        println("LIVE_USTO_LABEL=${resolvedOpt.label}")
        println("LIVE_USTO_MIME=${resolvedOpt.mimeType}")
        println("LIVE_USTO_SIZE_BYTES=${localFile.length()}")
        println("LIVE_USTO_SIGNATURE=$signature")
      } finally {
        scope.cancel()
        db.close()
      }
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
      zos.write("<html><body><p>Hello USTO</p></body></html>".toByteArray())
      zos.closeEntry()
    }
    return baos.toByteArray()
  }
}
