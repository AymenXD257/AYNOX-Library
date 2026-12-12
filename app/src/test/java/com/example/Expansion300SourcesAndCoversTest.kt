package com.example

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.BookProvider
import com.example.data.provider.ExpansionRestConfig
import com.example.data.provider.ExpansionRestKind
import com.example.data.provider.ExpansionRestProvider
import com.example.data.provider.GoogleBooksProvider
import com.example.data.provider.MediaWikiBookProvider
import com.example.data.provider.MediaWikiSourceConfig
import com.example.data.provider.OaiPmhProvider
import com.example.data.provider.OaiPmhSourceConfig
import com.example.data.provider.OpenLibraryProvider
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import com.example.ui.components.BookCoverThumbnail
import com.example.ui.theme.AynoxLibraryTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Expansion300SourcesAndCoversTest {

  @get:Rule val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(3, TimeUnit.SECONDS)
      .build()

  @Test
  fun `VerifiedSourceRegistry contains 400 unique sources across 12 categories and audits rejected probes`() {
    val providers =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )
    assertEquals(414, VerifiedSourceRegistry.TOTAL_SOURCE_COUNT)
    assertEquals(VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, providers.size)

    val descriptors = providers.map { it.descriptor }
    val ids = descriptors.map { it.id }.toSet()
    val urls = descriptors.map { it.officialUrl.trimEnd('/').lowercase() }.toSet()
    assertEquals("All 414 provider IDs must be unique", VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, ids.size)
    assertEquals("All 414 official URLs must be unique", VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, urls.size)

    val rejectedIds =
      setOf(
        "warwick_wrap_oai",
        "ubc_circle_oai",
        "nist_gov_oai",
        "athabasca_up",
        "uottawa_press",
        "gh_awesome_philosophy",
        "gh_teach_yourself_cs",
        "internet_archive_opds",
        "shareok_oai",
        "gh_linear_algebra_j2kun",
        "gh_think_java2",
        "hadith_cdn_mirror",
        "fadedpage_ca",
      )
    rejectedIds.forEach { rejected ->
      assertFalse("Rejected/broken ID $rejected must not be registered", rejected in ids)
    }
    assertTrue(VerifiedSourceRegistry.droppedSourcesAudit.size >= 25)
    assertTrue(VerifiedSourceRegistry.droppedSourcesAudit.any { "UBC" in it.name })
    assertTrue(VerifiedSourceRegistry.droppedSourcesAudit.any { "gh_awesome_philosophy" in it.url })
    assertTrue(VerifiedSourceRegistry.droppedSourcesAudit.any { "gh_teach_yourself_cs" in it.url })
    assertTrue(VerifiedSourceRegistry.droppedSourcesAudit.any { listOf("Kindle", "Storytel", "Abjjad", "Everand").all { brand -> brand in it.name } })
    assertEquals(1, VerifiedSourceRegistry.rejectedDuplicateRegistrationIds.size)
    assertTrue(VerifiedSourceRegistry.rejectedDuplicateRegistrationIds.single().name.contains("hadith_cdn_mirror"))
    assertTrue("Active hadith_api must remain preserved", "hadith_api" in ids)

    val primaryCounts = LibraryCategory.entries.associateWith { cat -> descriptors.count { it.primaryCategory == cat } }
    val statusCounts = descriptors.groupingBy { it.functionalityStatus }.eachCount()
    val adapterCounts = descriptors.groupingBy { it.adapterType }.eachCount()
    println("COUNTS_300_PRIMARY=${primaryCounts.entries.joinToString { "${it.key.id}:${it.value}" }}")
    println("COUNTS_300_STATUS=${statusCounts.entries.joinToString { "${it.key.name}:${it.value}" }}")
    println("COUNTS_300_ADAPTERS=${adapterCounts.entries.joinToString { "${it.key}:${it.value}" }}")

    LibraryCategory.entries.forEach { category ->
      val primary = primaryCounts[category] ?: 0
      val total = descriptors.count { category in it.categories }
      assertTrue("Category ${category.id} must have >= 5 primary sources (got $primary)", primary >= 5)
      assertTrue("Category ${category.id} must have >= 12 total sources (got $total)", total >= 12)
    }
  }

  @Test
  fun `smart router stays within 5-8 sources for all 300 sources and routes new Canadian Arabic STEM and Philosophy domains`() {
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )

    val queries =
      listOf(
        SearchQuery("commutative algebra", libraryCategoryId = LibraryCategory.MATH_STATS.id),
        SearchQuery("deep learning transformers", libraryCategoryId = LibraryCategory.CS_PROGRAMMING.id),
        SearchQuery("quantum physics", libraryCategoryId = LibraryCategory.SCIENCE_ENGINEERING.id),
        SearchQuery("cognitive psychology"),
        SearchQuery("صحيح البخاري", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id, language = LanguageFilter.ARABIC),
        SearchQuery("مقدمة ابن خلدون"),
        SearchQuery("histoire du droit", libraryCategoryId = LibraryCategory.FRENCH_LIBRARIES.id, language = LanguageFilter.FRENCH),
        SearchQuery("ethics philosophy", libraryCategoryId = LibraryCategory.HISTORY_HUMANITIES.id),
        SearchQuery("université algeria tlemcen", language = LanguageFilter.FRENCH),
      )

    queries.forEach { q ->
      val selected = VerifiedSourceRegistry.selectRelevantProviders(allProviders, q)
      assertTrue(
        "Expected 5..8 sources for '${q.query}', got ${selected.size}: ${selected.map { it.descriptor.id }}",
        selected.size in 5..8,
      )
    }

    val islamicIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("صحيح البخاري", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
      ).map { it.descriptor.id }
    assertTrue(islamicIds.any { it in setOf("hadith_bukhari_json", "hadith_muslim_json", "hadeethenc_api", "turath_classical", "mp3quran_tafsir_json") })
  }

  @Test
  fun `new 300-expansion adapters parse Hadith JSON MP3Quran Quran Simple WP_JSON SEP RSS and extract cover URLs`() {
    runBlocking {
      ExpansionRestProvider.clearSessionCache()
      val server = MockWebServer()
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val p = request.path.orEmpty()
            return when {
              p.startsWith("/hadith_bukhari") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "metadata": {
                      "arabic": {"title": "صحيح البخاري", "author": "الإمام البخاري"},
                      "english": {"title": "Sahih al-Bukhari", "author": "Imam Bukhari"}
                    },
                    "chapters": [{"id": 1, "arabic": "كتاب بدء الوحي", "english": "Revelation"}],
                    "hadiths": [{"chapterId": 1, "arabic": "إنما الأعمال بالنيات"}]
                  }
                  """.trimIndent(),
                )
              p.startsWith("/mp3quran_tafsir") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "tafasir": {
                      "name": "تفسير الطبري",
                      "soar": [{"id": 1, "sura_id": 1, "name": "سورة الفاتحة", "url": "https://www.mp3quran.net/tafsir/1"}]
                    }
                  }
                  """.trimIndent(),
                )
              p.startsWith("/quran_simple") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  [
                    {"id": 1, "name": "الفاتحة", "transliteration": "Al-Fatihah", "type": "meccan", "total_verses": 7, "verses": [{"id": 1, "text": "بسم الله الرحمن الرحيم"}]}
                  ]
                  """.trimIndent(),
                )
              p.startsWith("/wp_posts") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  [
                    {
                      "id": 42,
                      "title": {"rendered": "Epistemology and Philosophy of Science"},
                      "excerpt": {"rendered": "<p>Peer-reviewed philosophy article.</p>"},
                      "link": "https://iep.utm.edu/epist/",
                      "date": "2024-04-12T10:00:00",
                      "_embedded": {
                        "author": [{"name": "Prof. Jane Philosopher"}],
                        "wp:featuredmedia": [{"source_url": "http://iep.utm.edu/wp-content/uploads/epist-cover.jpg"}]
                      }
                    }
                  ]
                  """.trimIndent(),
                )
              p.startsWith("/sep_rss") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                    <channel><item>
                      <title>Aristotle's Metaphysics</title>
                      <description>Stanford Encyclopedia entry on Aristotle.</description>
                      <link>https://plato.stanford.edu/entries/aristotle-metaphysics/</link>
                      <media:thumbnail url="http://plato.stanford.edu/thumbs/aristotle.png" />
                    </item></channel>
                  </rss>
                  """.trimIndent(),
                )
              p.startsWith("/ds7/server/api/discover/search/objects") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "_embedded": {"searchResult": {"_embedded": {"objects": [{
                      "_embedded": {
                        "indexableObject": {
                          "uuid": "cover-ds7-1",
                          "handle": "12345/1",
                          "metadata": {"dc.title": [{"value": "Algebraic Topology Notes"}]},
                          "_links": {"thumbnail": {"href": "http://dspace.example.edu/bitstreams/thumb.jpg"}}
                        }
                      }
                    }]}}}
                  }
                  """.trimIndent(),
                )
              else -> MockResponse().setResponseCode(404)
            }
          }
        }
      server.start()

      try {
        suspend fun runAdapter(id: String, kind: ExpansionRestKind, path: String, query: String): List<BookItem> {
          val provider =
            ExpansionRestProvider(
              client = client,
              config =
                ExpansionRestConfig(
                  descriptor =
                    ProviderDescriptor(
                      id = id,
                      name = id,
                      tier = ProviderTier.FREE,
                      tagline = "Test",
                      supportedLanguages = listOf("ar", "en"),
                      supportsIsbn = false,
                      requiresAuth = false,
                      authNote = "",
                      primaryCategory = LibraryCategory.GENERAL_MULTIDISCIPLINARY,
                    ),
                  kind = kind,
                  endpointUrl = server.url(path).toString(),
                ),
            )
          val res = provider.search(SearchQuery(query))
          assertEquals(ProviderStatusState.ONLINE, res.status.state)
          return res.items
        }

        val hadith = runAdapter("hadith_bukhari_json", ExpansionRestKind.HADITH_JSON_BOOK, "/hadith_bukhari", "الوحي")
        assertTrue(hadith.first().title.contains("البخاري"))

        val mp3 = runAdapter("mp3quran_tafsir_json", ExpansionRestKind.MP3QURAN_TAFSIR, "/mp3quran_tafsir", "الفاتحة")
        assertTrue(mp3.first().title.contains("الفاتحة"))

        val quran = runAdapter("quran_simple_cdn", ExpansionRestKind.QURAN_SIMPLE_JSON, "/quran_simple", "الفاتحة")
        assertTrue(quran.first().title.contains("الفاتحة"))

        val wp = runAdapter("iep_philosophy_wp", ExpansionRestKind.WP_JSON_POSTS, "/wp_posts", "Epistemology")
        assertEquals("https://iep.utm.edu/wp-content/uploads/epist-cover.jpg", wp.first().coverUrl)
        assertEquals("Prof. Jane Philosopher", wp.first().primaryAuthor)

        val sep = runAdapter("sep_stanford_rss", ExpansionRestKind.PMLR_RSS, "/sep_rss", "Aristotle")
        assertEquals("https://plato.stanford.edu/thumbs/aristotle.png", sep.first().coverUrl)

        val ds7 = runAdapter("chlef_ds7", ExpansionRestKind.DSPACE7_SEARCH, "/ds7", "Topology")
        assertEquals("https://dspace.example.edu/bitstreams/thumb.jpg", ds7.first().coverUrl)
      } finally {
        server.shutdown()
        ExpansionRestProvider.clearSessionCache()
      }
    }
  }

  @Test
  fun `CoverUrlHelper and provider cover extractors upgrade http reject placeholders and preserve loopback`() {
    assertEquals(
      "https://books.google.com/books/content?id=123&zoom=1",
      CoverUrlHelper.normalizeCoverUrl("http://books.google.com/books/content?id=123&zoom=1"),
    )
    assertEquals(
      "https://covers.openlibrary.org/b/id/9988-M.jpg?default=false",
      CoverUrlHelper.normalizeCoverUrl("//covers.openlibrary.org/b/id/9988-M.jpg"),
    )
    assertEquals(
      "http://127.0.0.1:8080/cover.png",
      CoverUrlHelper.normalizeCoverUrl("http://127.0.0.1:8080/cover.png"),
    )
    assertEquals(
      "http://localhost:9000/thumb.jpg",
      CoverUrlHelper.normalizeCoverUrl("http://localhost:9000/thumb.jpg"),
    )
    assertNull(CoverUrlHelper.normalizeCoverUrl("https://example.org/images/spacer.gif"))
    assertNull(CoverUrlHelper.normalizeCoverUrl("https://example.org/no-cover.jpg"))
    assertNull(CoverUrlHelper.normalizeCoverUrl("   "))

    runBlocking {
      val server = MockWebServer()
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val p = request.path.orEmpty()
            return when {
              p.startsWith("/ol") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "numFound": 3,
                    "start": 0,
                    "docs": [
                      {"key": "/works/OL1W", "title": "Book With Cover ID", "cover_i": 12345},
                      {"key": "/works/OL2W", "title": "Book With ISBN Only", "isbn": ["9780134685991"]},
                      {"key": "/works/OL3W", "title": "Book With IA Only", "ia": ["effectivejava_test"]}
                    ]
                  }
                  """.trimIndent(),
                )
              p.startsWith("/wiki") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "query": {
                      "pages": {
                        "11": {
                          "pageid": 11,
                          "index": 1,
                          "title": "Introduction to Calculus",
                          "extract": "Open textbook covering limits and derivatives.",
                          "thumbnail": {"source": "http://upload.wikimedia.org/wikipedia/commons/thumb/a/a1/Calc.jpg/320px-Calc.jpg"}
                        }
                      }
                    }
                  }
                  """.trimIndent(),
                )
              p.startsWith("/gb") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "totalItems": 1,
                    "items": [
                      {
                        "id": "gb1",
                        "volumeInfo": {
                          "title": "Clean Code",
                          "imageLinks": {
                            "smallThumbnail": "http://books.google.com/books?id=gb1&zoom=5",
                            "medium": "http://books.google.com/books?id=gb1&zoom=2"
                          }
                        }
                      }
                    ]
                  }
                  """.trimIndent(),
                )
              p.startsWith("/oai") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/" xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <ListRecords>
                      <record>
                        <header><identifier>oai:cover:1</identifier></header>
                        <metadata>
                          <dc:title>Algerian Mathematics Thesis</dc:title>
                          <dc:identifier>http://dspace.univ-alg.dz/thumbnail/cover.jpg</dc:identifier>
                          <dc:identifier>https://dspace.univ-alg.dz/bitstream/thesis.pdf</dc:identifier>
                        </metadata>
                      </record>
                    </ListRecords>
                  </OAI-PMH>
                  """.trimIndent(),
                )
              else -> MockResponse().setResponseCode(404)
            }
          }
        }
      server.start()
      try {
        val ol = OpenLibraryProvider(client, moshi, baseUrl = server.url("/ol").toString())
        val olItems = ol.search(SearchQuery("Java")).items
        assertEquals("https://covers.openlibrary.org/b/id/12345-M.jpg?default=false", olItems[0].coverUrl)
        assertEquals("https://covers.openlibrary.org/b/isbn/9780134685991-M.jpg?default=false", olItems[1].coverUrl)
        assertEquals("https://archive.org/services/img/effectivejava_test", olItems[2].coverUrl)

        val wiki =
          MediaWikiBookProvider(
            client,
            MediaWikiSourceConfig(
              descriptor = ProviderDescriptor("wikibooks_en", "Wikibooks", ProviderTier.FREE, "", listOf("en"), false, false, ""),
              host = "en.wikibooks.org",
              languageCode = "en",
              projectLabel = "Wikibooks",
              baseUrlOverride = server.url("/wiki").toString(),
            ),
          )
        val wikiItems = wiki.search(SearchQuery("Calculus")).items
        assertEquals(
          "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a1/Calc.jpg/320px-Calc.jpg",
          wikiItems.first().coverUrl,
        )

        val gb = GoogleBooksProvider(client, moshi, baseUrl = server.url("/gb").toString())
        val gbItems = gb.search(SearchQuery("Clean Code")).items
        assertEquals("https://books.google.com/books?id=gb1&zoom=2", gbItems.first().coverUrl)

        OaiPmhProvider.clearSessionCache()
        val oai =
          OaiPmhProvider(
            client,
            OaiPmhSourceConfig(
              descriptor = ProviderDescriptor("oai_cov", "OAI", ProviderTier.FREE, "", listOf("en"), false, false, ""),
              endpointUrl = server.url("/oai").toString(),
            ),
          )
        val oaiItems = oai.search(SearchQuery("Mathematics")).items
        assertEquals("https://dspace.univ-alg.dz/thumbnail/cover.jpg", oaiItems.first().coverUrl)
      } finally {
        server.shutdown()
        OaiPmhProvider.clearSessionCache()
      }
    }
  }

  @Test
  fun `streaming duplicate merge upgrades missing cover across provider waves`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    try {
      val fastWithoutCover =
        object : BookProvider {
          override val descriptor =
            ProviderDescriptor("fast_src", "Fast Source", ProviderTier.FREE, "", listOf("en"), false, false, "")

          override suspend fun search(query: SearchQuery): ProviderSearchResult =
            ProviderSearchResult(
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = descriptor.tier,
              items =
                listOf(
                  BookItem(
                    id = "fast_alg_1",
                    providerId = descriptor.id,
                    providerName = descriptor.name,
                    tier = ProviderTier.FREE,
                    title = "Linear Algebra Done Right",
                    authors = listOf("Sheldon Axler"),
                    coverUrl = null,
                  ),
                ),
              status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", 1),
            )
        }
      val slowerWithCover =
        object : BookProvider {
          override val descriptor =
            ProviderDescriptor("cover_src", "Cover Source", ProviderTier.FREE, "", listOf("en"), false, false, "")

          override suspend fun search(query: SearchQuery): ProviderSearchResult {
            delay(40L)
            return ProviderSearchResult(
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = descriptor.tier,
              items =
                listOf(
                  BookItem(
                    id = "cov_alg_1",
                    providerId = descriptor.id,
                    providerName = descriptor.name,
                    tier = ProviderTier.FREE,
                    title = "Linear Algebra Done Right",
                    authors = listOf("Sheldon Axler"),
                    coverUrl = "http://covers.openlibrary.org/b/id/555123-L.jpg",
                  ),
                ),
              status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", 1),
            )
          }
        }
      val repo = BookSearchRepository(listOf(fastWithoutCover, slowerWithCover), db.libraryDao(), moshi)
      val emissions = repo.searchStream(SearchQuery("Linear Algebra Done Right"), forceRefresh = true).toList()
      val finalBook = emissions.last().books.single()
      assertEquals("https://covers.openlibrary.org/b/id/555123-L.jpg?default=false", finalBook.coverUrl)
    } finally {
      db.close()
    }
  }

  @Test
  fun `BookCoverThumbnail renders valid image and shows title fallback for 1x1 pixels and 404 in EN AR FR`() {
    fun pngBytes(w: Int, h: Int): Buffer {
      val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      bmp.eraseColor(AndroidColor.rgb(42, 92, 168))
      val baos = ByteArrayOutputStream()
      bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
      bmp.recycle()
      return Buffer().write(baos.toByteArray())
    }

    val validPng = pngBytes(64, 96)
    val tiny1x1Png = pngBytes(1, 1)

    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val p = request.path.orEmpty()
          return when {
            p.startsWith("/good-cover.png") ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "image/png")
                .setBody(Buffer().write(validPng.clone().readByteArray()))
            p.startsWith("/tiny-pixel.png") ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "image/png")
                .setBody(Buffer().write(tiny1x1Png.clone().readByteArray()))
            else -> MockResponse().setResponseCode(404)
          }
        }
      }
    server.start()

    val app = ApplicationProvider.getApplicationContext<AynoxApplication>()
    Coil.setImageLoader(
      ImageLoader.Builder(app)
        .okHttpClient(client)
        .memoryCache(null)
        .diskCache(null)
        .build(),
    )

    try {
      val goodUrl = server.url("/good-cover.png").toString()
      val tinyUrl = server.url("/tiny-pixel.png").toString()
      val missingUrl = server.url("/missing-cover.png").toString()

      composeRule.setContent {
        AynoxLibraryTheme {
          CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
            BookCoverThumbnail(
              coverUrl = goodUrl,
              title = "Real Cover Book",
              isPremium = false,
              modifier = Modifier.size(90.dp, 130.dp),
            )
            BookCoverThumbnail(
              coverUrl = tinyUrl,
              title = "Tiny Pixel Fallback Book",
              isPremium = false,
              modifier = Modifier.size(90.dp, 130.dp),
            )
            BookCoverThumbnail(
              coverUrl = missingUrl,
              title = "HTTP 404 Fallback Book",
              isPremium = true,
              modifier = Modifier.size(90.dp, 130.dp),
            )
          }
          CompositionLocalProvider(
            LocalAynoxStrings provides ArabicStrings,
            LocalLayoutDirection provides LayoutDirection.Rtl,
          ) {
            BookCoverThumbnail(
              coverUrl = null,
              title = "مقدمة ابن خلدون",
              isPremium = false,
              modifier = Modifier.size(90.dp, 130.dp),
            )
          }
          CompositionLocalProvider(LocalAynoxStrings provides FrenchStrings) {
            BookCoverThumbnail(
              coverUrl = null,
              title = "Algèbre Linéaire L1",
              isPremium = false,
              modifier = Modifier.size(90.dp, 130.dp),
            )
          }
        }
      }

      composeRule.waitUntil(timeoutMillis = 5_000L) {
        ShadowLooper.idleMainLooper()
        composeRule.onAllNodesWithText("Real Cover Book").fetchSemanticsNodes().isEmpty() &&
          composeRule.onAllNodesWithText("Tiny Pixel Fallback Book").fetchSemanticsNodes().isNotEmpty() &&
          composeRule.onAllNodesWithText("HTTP 404 Fallback Book").fetchSemanticsNodes().isNotEmpty()
      }

      composeRule.onNodeWithContentDescription(EnglishStrings.coverImageContentDescFormat.format("Real Cover Book"))
        .assertIsDisplayed()
      composeRule.onNodeWithText("Tiny Pixel Fallback Book").assertIsDisplayed()
      composeRule.onNodeWithText("HTTP 404 Fallback Book").assertIsDisplayed()
      composeRule.onNodeWithText("مقدمة ابن خلدون").assertIsDisplayed()
      composeRule.onNodeWithText("Algèbre Linéaire L1").assertIsDisplayed()
    } finally {
      server.shutdown()
      Coil.setImageLoader(app)
    }
  }
}
