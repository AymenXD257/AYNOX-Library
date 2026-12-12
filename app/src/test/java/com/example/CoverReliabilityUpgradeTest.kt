package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FavoriteBookEntity
import com.example.data.local.OpdsServerConfig
import com.example.data.local.ReadingQueueEntity
import com.example.data.provider.AcademicRestConfig
import com.example.data.provider.AcademicRestKind
import com.example.data.provider.AcademicRestProvider
import com.example.data.provider.AppleBooksProvider
import com.example.data.provider.ExpansionRestConfig
import com.example.data.provider.ExpansionRestKind
import com.example.data.provider.ExpansionRestProvider
import com.example.data.provider.OpdsAtomParser
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.ui.screens.LibraryScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.LibraryViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class CoverReliabilityUpgradeTest {

  @get:Rule val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()
  private val bookAdapter = moshi.adapter(BookItem::class.java)

  private fun pngBytes(w: Int, h: Int): ByteArray {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.rgb(34, 102, 178))
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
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
      shadowCm.networkCallbacks.forEach { cb -> cb.onLost(activeNet) }
    }
  }

  private fun waitForConditionMain(
    timeoutMs: Long = 5_000L,
    description: String = "condition",
    predicate: () -> Boolean,
  ) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
      if (predicate()) return
      Thread.sleep(20L)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(40L, TimeUnit.MILLISECONDS)
    assertTrue("Timed out after ${timeoutMs}ms waiting for $description", predicate())
  }

  private fun createMinimalEpubWithCover(dest: File, coverImageBytes: ByteArray): File {
    dest.parentFile?.mkdirs()
    ZipOutputStream(FileOutputStream(dest)).use { zos ->
      zos.putNextEntry(ZipEntry("mimetype"))
      zos.write("application/epub+zip".toByteArray(Charsets.US_ASCII))
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("META-INF/container.xml"))
      zos.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
          </rootfiles>
        </container>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
      zos.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>Extracted Cover Book</dc:title>
            <dc:creator>Author One</dc:creator>
            <dc:language>en</dc:language>
          </metadata>
          <manifest>
            <item id="cover-img" href="images/cover.png" media-type="image/png" properties="cover-image"/>
            <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine>
            <itemref idref="ch1"/>
          </spine>
        </package>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("OEBPS/images/cover.png"))
      zos.write(coverImageBytes)
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("OEBPS/ch1.xhtml"))
      zos.write("<html><body><h1>Chapter 1</h1><p>Content</p></body></html>".toByteArray(Charsets.UTF_8))
      zos.closeEntry()
    }
    return dest
  }

  @Test
  fun `CoverUrlHelper resolves relative URLs encodes Unicode and spaces preserves query params and handles SVG and loopback`() {
    assertNull(CoverUrlHelper.normalizeCoverUrl(null))
    assertNull(CoverUrlHelper.normalizeCoverUrl("   "))
    assertNull(CoverUrlHelper.normalizeCoverUrl("javascript:alert(1)"))
    assertNull(CoverUrlHelper.normalizeCoverUrl("data:image/gif;base64,R0lGODlh"))
    assertNull(CoverUrlHelper.normalizeCoverUrl("https://example.org/images/spacer.gif"))
    assertNull(CoverUrlHelper.normalizeCoverUrl("/images/no-cover.jpg", baseUrl = "https://repo.example.edu/items"))

    // Relative resolution against provider baseUrl
    assertEquals(
      "https://repo.example.edu/server/api/core/bitstreams/thumb.jpg",
      CoverUrlHelper.normalizeCoverUrl("/server/api/core/bitstreams/thumb.jpg", baseUrl = "https://repo.example.edu/server/api/discover"),
    )
    assertEquals(
      "https://repo.example.edu/catalog/covers/book.png",
      CoverUrlHelper.normalizeCoverUrl("covers/book.png", baseUrl = "https://repo.example.edu/catalog/feed.xml"),
    )

    // Spaces and Unicode encoded safely without double-encoding %20 or breaking query params
    assertEquals(
      "https://example.org/covers/%D9%83%D8%AA%D8%A7%D8%A8%201.jpg?lang=ar&v=2&tag=a%20b",
      CoverUrlHelper.normalizeCoverUrl("http://example.org/covers/كتاب 1.jpg?lang=ar&v=2&tag=a%20b"),
    )
    assertEquals(
      "https://books.google.com/books/content?id=123&zoom=1",
      CoverUrlHelper.normalizeCoverUrl("http://books.google.com/books/content?id=123&zoom=1"),
    )

    // Loopback preserved as HTTP
    assertEquals("http://127.0.0.1:8080/cover.png", CoverUrlHelper.normalizeCoverUrl("http://127.0.0.1:8080/cover.png"))
    assertEquals("http://localhost:9000/cover.jpg", CoverUrlHelper.normalizeCoverUrl("http://localhost:9000/cover.jpg"))
    assertEquals("http://10.0.2.2:5000/thumb.webp", CoverUrlHelper.normalizeCoverUrl("http://10.0.2.2:5000/thumb.webp"))

    // SVG ranked lower than raster cover, and query-parameter SVG recognized
    assertTrue(CoverUrlHelper.isSvgUrl("https://example.org/badge.svg?v=123"))
    assertEquals(
      "https://covers.openlibrary.org/b/id/77-L.jpg?default=false",
      CoverUrlHelper.selectBestCoverUrl(
        listOf(
          null,
          "https://example.org/images/spacer.gif",
          "https://example.org/badge.svg?v=1",
          "http://covers.openlibrary.org/b/id/77-L.jpg",
        ),
      ),
    )

    // Coil ImageLoader with SvgDecoder.Factory() decodes valid SVG cleanly
    val svgBytes =
      """<svg xmlns="http://www.w3.org/2000/svg" width="80" height="120" viewBox="0 0 80 120"><rect width="80" height="120" fill="#2A5CA8"/></svg>"""
    val server = MockWebServer()
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "image/svg+xml")
        .setBody(svgBytes),
    )
    server.start()
    val context = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val loader =
      ImageLoader.Builder(context)
        .components { add(SvgDecoder.Factory()) }
        .okHttpClient(NetworkModule.createImageOkHttpClient())
        .build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val resultRef = AtomicReference<coil.request.ImageResult?>(null)
    try {
      scope.launch {
        val res =
          loader.execute(
            ImageRequest.Builder(context)
              .data(server.url("/cover.svg?v=1").toString())
              .size(80, 120)
              .build(),
          )
        resultRef.set(res)
      }
      waitForConditionMain(timeoutMs = 8_000L, description = "Coil SvgDecoder result") {
        resultRef.get() != null
      }
      val result = resultRef.get()
      assertTrue("Expected Coil SvgDecoder to decode SVG image, got $result", result is SuccessResult)
      assertTrue((result as SuccessResult).drawable.intrinsicWidth > 0)
    } finally {
      scope.cancel()
      loader.shutdown()
      server.shutdown()
    }
  }

  @Test
  fun `OPDS DSpace7 BCcampus IslamHouse and AppleBooks extract and rank cover metadata without fabricating`(): Unit = runBlocking {
    val server = MockWebServer()
    val recordedPaths = mutableListOf<String>()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val p = request.path.orEmpty()
          recordedPaths += p
          return when {
            p.startsWith("/ds7/server/api/discover/search/objects") ->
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
                                "uuid": "u1",
                                "handle": "1234/56",
                                "metadata": {"dc.title": [{"value": "Algebra Notes"}]},
                                "_links": {"thumbnail": {"href": "/server/api/core/bitstreams/rel-thumb.jpg"}}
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
            p.startsWith("/wp") ->
              MockResponse().setResponseCode(200).setBody(
                """
                [
                  {
                    "id": 91,
                    "title": {"rendered": "Open Calculus"},
                    "excerpt": {"rendered": "<p>Textbook</p>"},
                    "link": "https://open.bccampus.ca/open-calculus",
                    "date": "2024-02-01",
                    "_embedded": {
                      "author": [{"name": "Dr. Calculus"}],
                      "wp:featuredmedia": [{"source_url": "http://open.bccampus.ca/wp-content/uploads/calc-cover.jpg"}]
                    }
                  }
                ]
                """.trimIndent(),
              )
            p.startsWith("/islamhouse") ->
              MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [
                    {
                      "id": 10,
                      "title": "الرحيق المختوم",
                      "description": "سيرة نبوية",
                      "image": "/uploads/raheeq-cover.jpg",
                      "attachments": [{"url": "https://d1.islamhouse.com/data/ar/raheeq.pdf", "extension_type": "pdf"}]
                    },
                    {
                      "id": 11,
                      "title": "رسالة بدون غلاف",
                      "description": "كتاب نصي",
                      "attachments": []
                    }
                  ]
                }
                """.trimIndent(),
              )
            p.startsWith("/apple") ->
              MockResponse().setResponseCode(200).setBody(
                """
                {
                  "resultCount": 1,
                  "results": [
                    {
                      "trackId": 777,
                      "trackName": "Swift Design",
                      "artistName": "Apple Author",
                      "price": 0.0,
                      "formattedPrice": "Free",
                      "artworkUrl60": "http://is1-ssl.mzstatic.com/image/thumb/60x60bb.jpg"
                    }
                  ]
                }
                """.trimIndent(),
              )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }
    server.start()

    try {
      val client = NetworkModule.createOkHttpClient()

      // OPDS Atom: skips placeholder & SVG when valid raster cover exists; ranks full image over thumbnail
      val atomXml =
        """
        <feed xmlns="http://www.w3.org/2005/Atom">
          <entry>
            <id>opds-1</id>
            <title>OPDS Ranked Cover</title>
            <link rel="http://opds-spec.org/image/thumbnail" type="image/jpeg" href="/thumbs/small.jpg"/>
            <link rel="http://opds-spec.org/image" type="image/png" href="http://example.org/images/spacer.gif"/>
            <link rel="http://opds-spec.org/image" type="image/svg+xml" href="/covers/badge.svg"/>
            <link rel="http://opds-spec.org/image" type="image/jpeg" href="http://covers.openlibrary.org/b/id/888-L.jpg"/>
          </entry>
        </feed>
        """.trimIndent()
      val atomBooks =
        OpdsAtomParser.parseAtomFeed(
          xml = atomXml,
          feedBaseUrl = "https://catalog.example.org/opds/feed.xml",
          providerId = "opds_test",
          providerName = "OPDS Test",
          tier = ProviderTier.FREE,
        )
      assertEquals(1, atomBooks.size)
      assertEquals("https://covers.openlibrary.org/b/id/888-L.jpg?default=false", atomBooks.first().coverUrl)

      // OPDS Premium provider also uses selectBestCoverUrl
      val opdsPrem = OpdsPremiumProvider(client) { OpdsServerConfig() }
      val premBooks = opdsPrem.parseAtomFeed(atomXml, "https://catalog.example.org/opds/feed.xml", "My OPDS")
      assertEquals("https://covers.openlibrary.org/b/id/888-L.jpg?default=false", premBooks.first().coverUrl)

      // Readium OPDS JSON ranks larger width image over SVG
      val readiumJson =
        """
        {
          "publications": [
            {
              "metadata": {"title": "Readium Title", "identifier": "r-1"},
              "images": [
                {"href": "/img/small-badge.svg", "width": 100},
                {"href": "/img/full-cover.jpg", "width": 600}
              ]
            }
          ]
        }
        """.trimIndent()
      val readiumBooks =
        OpdsAtomParser.parseReadiumOpdsJson(readiumJson, "https://readium.example.org/feed.json", "r_id", "Readium")
      assertEquals("https://readium.example.org/img/full-cover.jpg", readiumBooks.first().coverUrl)

      // DSpace 7 requests embed=thumbnail and resolves relative thumbnail against baseHostUrl
      val ds7 =
        ExpansionRestProvider(
          client,
          ExpansionRestConfig(
            descriptor = ProviderDescriptor("ds7_test", "DSpace 7", ProviderTier.FREE, "", listOf("en"), false, false, ""),
            kind = ExpansionRestKind.DSPACE7_SEARCH,
            endpointUrl = server.url("/ds7").toString().trimEnd('/'),
          ),
        )
      val ds7Items = ds7.search(SearchQuery("Algebra")).items
      assertTrue(recordedPaths.any { it.contains("embed=thumbnail") })
      assertEquals(
        server.url("/server/api/core/bitstreams/rel-thumb.jpg").toString(),
        ds7Items.first().coverUrl,
      )

      // BCcampus WP requests _embed=1 and extracts wp:featuredmedia source_url
      val bcc =
        AcademicRestProvider(
          client,
          AcademicRestConfig(
            descriptor = ProviderDescriptor("bccampus_open", "BCcampus", ProviderTier.FREE, "", listOf("en"), false, false, ""),
            kind = AcademicRestKind.BCCAMPUS_OPEN,
            endpointUrl = server.url("/wp").toString(),
          ),
        )
      val bccItems = bcc.search(SearchQuery("Calculus")).items
      assertTrue(recordedPaths.any { it.contains("_embed=1") })
      assertEquals("https://open.bccampus.ca/wp-content/uploads/calc-cover.jpg", bccItems.first().coverUrl)
      assertEquals("Dr. Calculus", bccItems.first().primaryAuthor)

      // IslamHouse extracts real image metadata and leaves null when absent (never fabricated)
      val ih =
        AcademicRestProvider(
          client,
          AcademicRestConfig(
            descriptor = ProviderDescriptor("islamhouse", "IslamHouse", ProviderTier.FREE, "", listOf("ar"), false, false, ""),
            kind = AcademicRestKind.ISLAMHOUSE,
            endpointUrl = server.url("/islamhouse").toString(),
          ),
        )
      val ihItems = ih.search(SearchQuery("Islamic")).items
      val withImage = ihItems.first { it.id.endsWith("_10") }
      val withoutImage = ihItems.first { it.id.endsWith("_11") }
      assertEquals("https://islamhouse.com/uploads/raheeq-cover.jpg", withImage.coverUrl)
      assertNull(withoutImage.coverUrl)

      // Apple Books upgrades 60x60bb -> 300x300bb and HTTPS
      val apple = AppleBooksProvider(client, moshi, baseUrl = server.url("/apple").toString())
      val appleItems = apple.search(SearchQuery("Swift")).items
      assertEquals("https://is1-ssl.mzstatic.com/image/thumb/300x300bb.jpg", appleItems.first().coverUrl)
    } finally {
      server.shutdown()
      ExpansionRestProvider.clearSessionCache()
      AcademicRestProvider.clearSessionCache()
    }
  }

  @Test
  fun `BookSearchRepository normalizes single-result covers before caching and HomeViewModel upgrades pool covers`(): Unit = runBlocking {
    val context = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    try {
      val provider =
        object : com.example.data.provider.BookProvider {
          override val descriptor =
            ProviderDescriptor("single_src", "Single Source", ProviderTier.FREE, "", listOf("en"), false, false, "")

          override suspend fun search(query: SearchQuery): com.example.core.model.ProviderSearchResult =
            com.example.core.model.ProviderSearchResult(
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = descriptor.tier,
              items =
                listOf(
                  BookItem(
                    id = "single_1",
                    providerId = descriptor.id,
                    providerName = descriptor.name,
                    tier = ProviderTier.FREE,
                    title = "Single Result Good Cover",
                    authors = listOf("Author A"),
                    coverUrl = "http://covers.openlibrary.org/b/id/4242-L.jpg",
                  ),
                  BookItem(
                    id = "single_2",
                    providerId = descriptor.id,
                    providerName = descriptor.name,
                    tier = ProviderTier.FREE,
                    title = "Single Result Placeholder Cover",
                    authors = listOf("Author B"),
                    coverUrl = "https://example.org/images/spacer.gif",
                  ),
                ),
              status = com.example.core.model.ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, com.example.core.model.ProviderStatusState.ONLINE, "OK", 2),
            )
        }

      val repo = BookSearchRepository(listOf(provider), db.libraryDao(), moshi)
      val finalResp = repo.searchStream(SearchQuery("Single Result"), forceRefresh = true).toList().last()
      val firstBook = finalResp.books.first { it.id == "single_1" }
      val secondBook = finalResp.books.first { it.id == "single_2" }
      assertEquals("https://covers.openlibrary.org/b/id/4242-L.jpg?default=false", firstBook.coverUrl)
      assertNull(secondBook.coverUrl)

      // Verify Room cached_books also persisted the normalized cover (not raw http:// or placeholder)
      val cached1 = bookAdapter.fromJson(db.libraryDao().getCachedBook("single_1")!!.bookJson)!!
      val cached2 = bookAdapter.fromJson(db.libraryDao().getCachedBook("single_2")!!.bookJson)!!
      assertEquals("https://covers.openlibrary.org/b/id/4242-L.jpg?default=false", cached1.coverUrl)
      assertNull(cached2.coverUrl)

      // HomeViewModel merges local downloaded book (null cover) with cached better cover -> selects better cover!
      setNetworkOnline(context, false)
      val localFile = File(context.filesDir, "books/test_local_upgrade.txt").apply {
        parentFile?.mkdirs()
        writeText("Body text")
      }
      val container = context.container
      container.libraryDao.clearCachedBooks()
      container.preferencesStore.resetPersonalizationPreferences()
      container.libraryDao.upsertDownloadedBook(
        DownloadedBookEntity(
          bookId = "shared_book_dl",
          title = "Foundations of Physics",
          authors = "Richard Feynman",
          language = "en",
          providerId = "openlibrary",
          providerName = "Open Library",
          tier = "FREE",
          format = "TXT",
          localFilePath = localFile.absolutePath,
          coverUrl = null,
          fileSizeBytes = localFile.length(),
          downloadedAt = System.currentTimeMillis(),
        ),
      )
      val richerFavorite =
        BookItem(
          id = "shared_book_fav",
          providerId = "openlibrary",
          providerName = "Open Library",
          tier = ProviderTier.FREE,
          title = "Foundations of Physics",
          authors = listOf("Richard Feynman"),
          subjects = listOf("Physics"),
          coverUrl = "https://covers.openlibrary.org/b/id/9001-L.jpg?default=false",
          isFree = true,
        )
      container.libraryDao.upsertFavorite(
        FavoriteBookEntity(
          bookId = richerFavorite.id,
          title = richerFavorite.title,
          authors = richerFavorite.primaryAuthor,
          language = "en",
          providerId = richerFavorite.providerId,
          providerName = richerFavorite.providerName,
          tier = "FREE",
          coverUrl = richerFavorite.coverUrl,
          isFree = true,
          bookJson = bookAdapter.toJson(richerFavorite),
        ),
      )

      try {
        val vm =
          HomeViewModel(
            container = container,
            discoverySearchRepo = repo,
            autoDiscoverOnInit = false,
          )

        waitForConditionMain(description = "HomeViewModel local snapshot cover upgrade") {
          !vm.uiState.value.isLoading &&
            vm.uiState.value.recentlyAddedBooks.any {
              it.title == "Foundations of Physics" &&
                it.coverUrl == "https://covers.openlibrary.org/b/id/9001-L.jpg?default=false"
            }
        }
      } finally {
        container.libraryDao.deleteDownloadedBook("shared_book_dl")
        container.libraryDao.deleteFavorite("shared_book_fav")
        container.libraryDao.clearCachedBooks()
        container.preferencesStore.resetPersonalizationPreferences()
        setNetworkOnline(context, true)
        localFile.delete()
      }
    } finally {
      db.close()
    }
  }

  @Test
  fun `DownloadRepository extracts EPUB cover when remote cover missing and preserves local cover across formats`(): Unit = runBlocking {
    val context = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val server = MockWebServer()

    val epubTmp = File(context.cacheDir, "test_cover_source.epub")
    createMinimalEpubWithCover(epubTmp, pngBytes(64, 96))
    val epubBytes = epubTmp.readBytes()
    val txtBytes = "Plain text fallback edition of the book.".toByteArray(Charsets.UTF_8)

    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          when {
            request.path.orEmpty().endsWith(".epub") ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/epub+zip")
                .setBody(Buffer().write(epubBytes))
            request.path.orEmpty().endsWith(".txt") ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/plain")
                .setBody(Buffer().write(txtBytes))
            else -> MockResponse().setResponseCode(404)
          }
      }
    server.start()

    try {
      val client = NetworkModule.createDownloadOkHttpClient()
      val dlRepo = DownloadRepository(context, client, db.libraryDao(), emptyList(), scope)
      val bookNoRemoteCover =
        BookItem(
          id = "dl_cov_1",
          providerId = "test_src",
          providerName = "Test Src",
          tier = ProviderTier.FREE,
          title = "EPUB Cover Extraction",
          authors = listOf("Author X"),
          coverUrl = null,
          isFree = true,
        )

      val epubOpt = BookDownloadOption(BookFormat.EPUB, server.url("/book.epub").toString(), "application/epub+zip", "EPUB")
      dlRepo.startDownload(bookNoRemoteCover, epubOpt)

      waitForConditionMain(timeoutMs = 8_000L, description = "EPUB download completion") {
        dlRepo.formatTasks.value[DownloadRepository.formatTaskKey("dl_cov_1", "EPUB")]?.status is DownloadStatus.Completed
      }

      val afterEpub = db.libraryDao().getDownloadedBook("dl_cov_1")
      assertNotNull(afterEpub)
      val extractedCover = afterEpub!!.coverUrl
      assertNotNull("Expected EPUB cover extraction to populate coverUrl", extractedCover)
      assertTrue("Expected file:// cover URI, got $extractedCover", extractedCover!!.startsWith("file:"))
      val extractedFile = File(android.net.Uri.parse(extractedCover).path.orEmpty())
      assertTrue(extractedFile.exists() && extractedFile.length() > 0L)

      // Downloading second format (TXT) without cover MUST preserve the existing local file:// cover
      val txtOpt = BookDownloadOption(BookFormat.TXT, server.url("/book.txt").toString(), "text/plain", "TXT")
      dlRepo.startDownload(bookNoRemoteCover.copy(coverUrl = null), txtOpt)

      waitForConditionMain(timeoutMs = 8_000L, description = "TXT second-format download completion") {
        dlRepo.formatTasks.value[DownloadRepository.formatTaskKey("dl_cov_1", "TXT")]?.status is DownloadStatus.Completed
      }

      val afterTxt = db.libraryDao().getDownloadedBook("dl_cov_1")!!
      assertEquals(extractedCover, afterTxt.coverUrl)

      // Conversely: if first format (TXT) had NO cover, downloading EPUB second MUST backfill the extracted local cover!
      val bookTxtFirst = bookNoRemoteCover.copy(id = "dl_cov_2", title = "Backfill Second Format")
      dlRepo.startDownload(bookTxtFirst, txtOpt)
      waitForConditionMain(timeoutMs = 8_000L, description = "first TXT download") {
        dlRepo.formatTasks.value[DownloadRepository.formatTaskKey("dl_cov_2", "TXT")]?.status is DownloadStatus.Completed
      }
      assertNull(db.libraryDao().getDownloadedBook("dl_cov_2")!!.coverUrl)

      dlRepo.startDownload(bookTxtFirst, epubOpt)
      waitForConditionMain(timeoutMs = 8_000L, description = "second EPUB download backfill") {
        dlRepo.formatTasks.value[DownloadRepository.formatTaskKey("dl_cov_2", "EPUB")]?.status is DownloadStatus.Completed
      }
      val afterBackfill = db.libraryDao().getDownloadedBook("dl_cov_2")!!
      assertNotNull("Second EPUB download should backfill missing cover", afterBackfill.coverUrl)
      assertTrue(afterBackfill.coverUrl!!.startsWith("file:"))

      // Cleanup generated files
      dlRepo.deleteDownloadedBook(afterEpub)
      dlRepo.deleteDownloadedBook(afterBackfill)
    } finally {
      scope.cancel()
      server.shutdown()
      epubTmp.delete()
      db.close()
    }
  }

  @Test
  fun `image OkHttpClient retries transient 429 and 503 once does not retry 404 and strips OPDS auth on cross-host redirect`(): Unit = runBlocking {
    val authServer = MockWebServer()
    val thirdPartyCdn = MockWebServer()

    val count429 = AtomicInteger(0)
    val count503 = AtomicInteger(0)
    val count404 = AtomicInteger(0)
    val authSeenOnConfiguredHost = mutableListOf<String?>()
    val authSeenOnCdn = mutableListOf<String?>()

    thirdPartyCdn.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          authSeenOnCdn += request.getHeader("Authorization")
          return MockResponse().setResponseCode(200).setBody("ok-cdn")
        }
      }
    thirdPartyCdn.start()

    authServer.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val p = request.path.orEmpty()
          authSeenOnConfiguredHost += request.getHeader("Authorization")
          return when {
            p == "/retry-429" ->
              if (count429.incrementAndGet() == 1) MockResponse().setResponseCode(429)
              else MockResponse().setResponseCode(200).setBody("ok-429")
            p == "/retry-503" ->
              if (count503.incrementAndGet() == 1) MockResponse().setResponseCode(503)
              else MockResponse().setResponseCode(200).setBody("ok-503")
            p == "/perm-404" -> {
              count404.incrementAndGet()
              MockResponse().setResponseCode(404)
            }
            p == "/redirect-to-cdn" ->
              MockResponse()
                .setResponseCode(302)
                .setHeader("Location", thirdPartyCdn.url("/public-cover.jpg").toString())
            else -> MockResponse().setResponseCode(200).setBody("ok")
          }
        }
      }
    authServer.start()

    try {
      val opdsConfig =
        OpdsServerConfig(
          isEnabled = true,
          serverName = "Local Calibre",
          catalogUrl = authServer.url("/opds").toString(),
          username = "alice",
          password = "secret",
        )
      val imgClient = NetworkModule.createImageOkHttpClient(opdsConfigProvider = { opdsConfig })

      // 429 retried once -> succeeds
      imgClient.newCall(Request.Builder().url(authServer.url("/retry-429")).build()).execute().use { res ->
        assertEquals(200, res.code)
      }
      assertEquals(2, count429.get())

      // 503 retried once -> succeeds
      imgClient.newCall(Request.Builder().url(authServer.url("/retry-503")).build()).execute().use { res ->
        assertEquals(200, res.code)
      }
      assertEquals(2, count503.get())

      // 404 is NOT retried
      imgClient.newCall(Request.Builder().url(authServer.url("/perm-404")).build()).execute().use { res ->
        assertEquals(404, res.code)
      }
      assertEquals(1, count404.get())

      // Auth sent ONLY to configured OPDS host, and stripped on cross-host redirect to CDN
      imgClient.newCall(Request.Builder().url(authServer.url("/redirect-to-cdn")).build()).execute().use { res ->
        assertEquals(200, res.code)
      }
      assertTrue(authSeenOnConfiguredHost.all { it != null && it.startsWith("Basic ") })
      assertEquals(1, authSeenOnCdn.size)
      assertNull("Cross-host redirect MUST strip Authorization header", authSeenOnCdn.first())

      // Direct request to unrelated CDN host MUST NOT attach OPDS Authorization
      imgClient.newCall(Request.Builder().url(thirdPartyCdn.url("/direct.jpg")).build()).execute().use { res ->
        assertEquals(200, res.code)
      }
      assertNull("Unrelated host MUST NOT receive OPDS Authorization", authSeenOnCdn.last())
    } finally {
      authServer.shutdown()
      thirdPartyCdn.shutdown()
    }
  }

  @Test
  fun `Library Queue and Favorites fall back to decoded bookJson coverUrl cleanly`() {
    val context = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val container = context.container
    val server = MockWebServer()
    val validCoverBytes = pngBytes(64, 96)

    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          when (request.path.orEmpty()) {
            "/queue-cover.png", "/fav-cover.png" ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "image/png")
                .setBody(Buffer().write(validCoverBytes))
            else -> MockResponse().setResponseCode(404)
          }
      }
    server.start()

    Coil.setImageLoader(
      ImageLoader.Builder(context)
        .okHttpClient(NetworkModule.createImageOkHttpClient())
        .memoryCache(null)
        .diskCache(null)
        .build(),
    )

    try {
      val queueBook =
        BookItem(
          id = "q_json_cov",
          providerId = "ol",
          providerName = "Open Library",
          tier = ProviderTier.FREE,
          title = "Queue Json Cover Title",
          authors = listOf("Queue Author"),
          coverUrl = server.url("/queue-cover.png").toString(),
          isFree = true,
        )
      val favBook =
        BookItem(
          id = "fav_json_cov",
          providerId = "ol",
          providerName = "Open Library",
          tier = ProviderTier.FREE,
          title = "Favorite Json Cover Title",
          authors = listOf("Fav Author"),
          coverUrl = server.url("/fav-cover.png").toString(),
          isFree = true,
        )

      runBlocking {
        // Entity column coverUrl is intentionally null while bookJson holds the real cover URL
        container.libraryDao.upsertReadingQueue(
          ReadingQueueEntity(
            bookId = queueBook.id,
            title = queueBook.title,
            authors = queueBook.primaryAuthor,
            providerName = queueBook.providerName,
            coverUrl = null,
            tier = "FREE",
            bookJson = bookAdapter.toJson(queueBook),
          ),
        )
        container.libraryDao.upsertFavorite(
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
          ),
        )
      }

      val qEntity = runBlocking { container.collectionsRepository.readingQueue.first() }.first { it.bookId == "q_json_cov" }
      val favEntity = runBlocking { container.collectionsRepository.favorites.first() }.first { it.bookId == "fav_json_cov" }
      val decodedQ = container.collectionsRepository.decodeQueueBook(qEntity)
      val decodedFav = container.collectionsRepository.decodeFavoriteBook(favEntity)
      assertEquals(queueBook.coverUrl, decodedQ.coverUrl)
      assertEquals(favBook.coverUrl, decodedFav.coverUrl)

      val libVm = LibraryViewModel(container)

      composeRule.setContent {
        AynoxLibraryTheme {
          CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
            LibraryScreen(
              viewModel = libVm,
              onOpenReader = {},
              onOpenBookDetails = {},
            )
          }
        }
      }

      val favCoverDesc = EnglishStrings.coverImageContentDescFormat.format("Favorite Json Cover Title")
      composeRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
          composeRule.onAllNodesWithContentDescription(favCoverDesc).fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.onNodeWithContentDescription(favCoverDesc).assertIsDisplayed()

      // Switch to Reading Queue tab and verify queue image loads from bookJson fallback
      composeRule.onNodeWithTag("library_tab_queue").performClick()
      val qCoverDesc = EnglishStrings.coverImageContentDescFormat.format("Queue Json Cover Title")
      composeRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeRule.onAllNodesWithTag("cover_image_loaded", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
          composeRule.onAllNodesWithContentDescription(qCoverDesc).fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.onNodeWithContentDescription(qCoverDesc).assertIsDisplayed()
    } finally {
      runBlocking {
        container.libraryDao.removeFromReadingQueue("q_json_cov")
        container.libraryDao.deleteFavorite("fav_json_cov")
      }
      server.shutdown()
      Coil.setImageLoader(context)
    }
  }
}
