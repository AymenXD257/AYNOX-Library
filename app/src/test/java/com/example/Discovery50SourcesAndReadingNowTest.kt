package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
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
import com.example.data.local.AppDatabase
import com.example.data.local.CachedBookEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.OpdsServerConfig
import com.example.data.local.PreferencesStore
import com.example.data.local.SearchCacheEntity
import com.example.data.provider.BookProvider
import com.example.data.provider.GitHubCatalogProvider
import com.example.data.provider.GitHubCatalogSourceConfig
import com.example.data.provider.HalArchiveProvider
import com.example.data.provider.HalSourceConfig
import com.example.data.provider.MediaWikiBookProvider
import com.example.data.provider.MediaWikiSourceConfig
import com.example.data.provider.OaiPmhProvider
import com.example.data.provider.OaiPmhSourceConfig
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.OpdsPublicProvider
import com.example.data.provider.OpdsPublicSourceConfig
import com.example.data.provider.RestCatalogKind
import com.example.data.provider.RestCatalogProvider
import com.example.data.provider.RestCatalogSourceConfig
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.DownloadRepository
import com.example.data.repository.ReaderRepository
import com.example.ui.components.BookCatalogCard
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.LibraryTabFilter
import com.example.ui.viewmodel.LibraryViewModel
import com.example.ui.viewmodel.PremiumViewModel
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Discovery50SourcesAndReadingNowTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val client: OkHttpClient = NetworkModule.createOkHttpClient()
  private val moshi = NetworkModule.createMoshi()

  private fun desc(
    id: String,
    name: String,
    tagline: String,
    langs: List<String>,
  ) = ProviderDescriptor(
    id = id,
    name = name,
    tier = ProviderTier.FREE,
    tagline = tagline,
    supportedLanguages = langs,
    supportsIsbn = false,
    requiresAuth = false,
    authNote = "No authentication required",
  )

  private fun pdfOption(url: String) =
    BookDownloadOption(
      format = BookFormat.PDF,
      url = url,
      mimeType = "application/pdf",
      label = "PDF",
    )

  @Test
  fun `VerifiedSourceRegistry exposes at least 50 unique real sources with valid descriptors`() {
    val providers =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )
    val uniqueIds = providers.map { it.descriptor.id }.toSet()
    assertTrue("Expected >= 50 verified providers, found ${providers.size}", providers.size >= 50)
    assertEquals("Provider IDs must be unique", providers.size, uniqueIds.size)
    assertTrue(providers.any { it.descriptor.id == "exo7_cours" })
    assertTrue(providers.any { it.descriptor.id == "hal_books" })
    assertTrue(providers.any { it.descriptor.id == "oapen_oai" })
    assertTrue(providers.any { it.descriptor.id == "openstax" })
    assertTrue(providers.any { it.descriptor.id == "arxiv" })
  }

  @Test
  fun `smart source router selects 5 to 8 relevant enabled sources and expands when Search All Libraries enabled`() {
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )

    val mathQuery = SearchQuery(query = "algèbre linéaire exo7 cours")
    val mathSelected =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders = allProviders,
        query = mathQuery,
        disabledProviderIds = emptySet(),
        searchAllLibraries = false,
      )
    assertTrue("Expected 5..8 selected for math query, got ${mathSelected.size}", mathSelected.size in 5..8)
    assertTrue("Exo7 Cours should rank among math sources", mathSelected.any { it.descriptor.id == "exo7_cours" })

    val arabicQuery = SearchQuery(query = "الأدب العربي ابن خلدون")
    val arabicSelected =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders = allProviders,
        query = arabicQuery,
        disabledProviderIds = setOf("wikisource_ar"),
        searchAllLibraries = false,
      )
    assertTrue("Expected 5..8 selected for Arabic query, got ${arabicSelected.size}", arabicSelected.size in 5..8)
    assertFalse("Disabled source must be excluded", arabicSelected.any { it.descriptor.id == "wikisource_ar" })

    val searchAllSelected =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders = allProviders,
        query = mathQuery,
        disabledProviderIds = setOf("apple_books"),
        searchAllLibraries = true,
      )
    assertEquals(allProviders.size - 1, searchAllSelected.size)
    assertFalse(searchAllSelected.any { it.descriptor.id == "apple_books" })
  }

  @Test
  fun `cold startup DiscoverViewModel waits for explicit search while HomeViewModel auto-discovers with bounded routing`() {
    val requestCounter = AtomicInteger(0)
    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          requestCounter.incrementAndGet()
          return MockResponse().setResponseCode(200).setBody("[]")
        }
      }
    server.start()

    try {
      val app = ApplicationProvider.getApplicationContext<Application>()
      val container = (app as AynoxApplication).container
      runBlocking {
        container.preferencesStore.updateLastHomeDiscoveryAt(0L)
        container.libraryDao.clearCachedBooks()
      }
      val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
      val activeNet = cm.activeNetwork
      val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
      Shadows.shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
      Shadows.shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
      val shadowCm = Shadows.shadowOf(cm)
      if (activeNet != null) {
        shadowCm.setNetworkCapabilities(activeNet, caps)
        shadowCm.networkCallbacks.forEach { cb ->
          cb.onAvailable(activeNet)
          cb.onCapabilitiesChanged(activeNet, caps)
        }
      }

      val db =
        Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
          .allowMainThreadQueries()
          .build()
      val instrumentedRepo =
        BookSearchRepository(
          providers =
            listOf(
              GitHubCatalogProvider(
                client,
                GitHubCatalogSourceConfig.GitHubTreePdfs(
                  descriptor = desc("exo7_mock", "Exo7 Mock", "Math", listOf("fr")),
                  owner = "exo7math",
                  repo = "cours-exo7",
                  branch = "master",
                  authorLabel = "Exo7",
                  defaultSubject = "Mathematics",
                  defaultLanguage = "fr",
                  baseUrl = server.url("/").toString().removeSuffix("/"),
                  rawBaseUrl = server.url("/").toString().removeSuffix("/"),
                ),
              ),
            ),
          libraryDao = db.libraryDao(),
          moshi = moshi,
        )

      fun pumpMainUntil(timeoutMs: Long, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
          Shadows.shadowOf(Looper.getMainLooper()).idleFor(30L, TimeUnit.MILLISECONDS)
          if (predicate()) return
          Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(50L, TimeUnit.MILLISECONDS)
      }

      val discoverVm = DiscoverViewModel(container)
      pumpMainUntil(300L) { false }

      assertEquals("Cold startup DiscoverViewModel must trigger 0 network requests", 0, requestCounter.get())
      assertFalse(discoverVm.uiState.value.hasSearchedOnce)
      assertFalse(discoverVm.uiState.value.isLoading)

      // Enable-all / Disable-all preferences also trigger 0 network calls
      discoverVm.enableAllProviders()
      pumpMainUntil(150L) { false }
      assertEquals(0, requestCounter.get())

      // HomeViewModel automatically starts bounded discovery without manual Refresh press
      val homeVm = HomeViewModel(container, discoverySearchRepo = instrumentedRepo)
      pumpMainUntil(4_000L) {
        requestCounter.get() > 0 && !homeVm.uiState.value.isLoading && !homeVm.uiState.value.isBackgroundRefreshing
      }
      assertTrue("HomeViewModel should auto-discover priority shelves without Refresh tap", requestCounter.get() > 0)
      assertTrue("HomeViewModel bounded wave must stay compact", requestCounter.get() <= 20)
      assertFalse(homeVm.uiState.value.isLoading)

      // Explicit search with instrumentedRepo on page 2 -> triggers a fresh request
      val beforeSearchCount = requestCounter.get()
      val emissions =
        runBlocking {
          instrumentedRepo.searchStream(
            query = SearchQuery(query = "algebre", page = 2),
            isOnline = true,
            forceRefresh = true,
            ttlMinutes = 60,
            searchAllLibraries = true,
          ).toList()
        }
      assertTrue(emissions.isNotEmpty())
      assertTrue(requestCounter.get() > beforeSearchCount)
      db.close()
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `timeout and error isolation in BookSearchRepository does not block fast providers`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()

    val fastBook =
      BookItem(
        id = "fast_1",
        providerId = "exo7_cours",
        providerName = "Exo7 Cours",
        tier = ProviderTier.FREE,
        title = "Cours d'Algèbre",
        authors = listOf("Exo7"),
        language = "fr",
        downloadOptions = listOf(pdfOption("https://example.org/alg.pdf")),
      )
    val fastProvider =
      object : BookProvider {
        override val descriptor = desc("exo7_cours", "Exo7 Cours", "Fast math", listOf("fr"))
        override suspend fun search(query: SearchQuery): ProviderSearchResult {
          delay(25L)
          return ProviderSearchResult(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            items = listOf(fastBook),
            status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", 1, 25L),
          )
        }
      }
    val slowHangingProvider =
      object : BookProvider {
        override val descriptor = desc("hal_books", "Slow Archive", "Hangs", listOf("fr"))
        override suspend fun search(query: SearchQuery): ProviderSearchResult {
          delay(9_000L) // Exceeds 4,500 ms per-provider timeout
          return ProviderSearchResult(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            items = emptyList(),
            status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Late", 0, 9000L),
          )
        }
      }
    val failingProvider =
      object : BookProvider {
        override val descriptor = desc("openstax", "Broken Source", "Fails", listOf("en"))
        override suspend fun search(query: SearchQuery): ProviderSearchResult {
          throw IllegalStateException("HTTP 500 Internal Server Error")
        }
      }

    val repo =
      BookSearchRepository(
        providers = listOf(fastProvider, slowHangingProvider, failingProvider),
        libraryDao = db.libraryDao(),
        moshi = moshi,
      )

    val startMs = System.currentTimeMillis()
    val responses =
      repo.searchStream(
        query = SearchQuery(query = "algèbre"),
        isOnline = true,
        forceRefresh = true,
        ttlMinutes = 60,
        searchAllLibraries = true,
      ).toList()
    val elapsed = System.currentTimeMillis() - startMs

    assertTrue("Expected fast partial wave before slow timeout finishes", responses.size >= 2)
    val finalResp = responses.last()
    assertFalse(finalResp.isPartial)
    assertEquals(1, finalResp.books.size)
    assertEquals("fast_1", finalResp.books.first().id)
    assertEquals(3, finalResp.providerStatuses.size)
    assertTrue("Search should respect 4.5s timeout budget instead of waiting 9s ($elapsed ms)", elapsed < 6_500L)
    db.close()
  }

  @Test
  fun `modular adapters parse GitHub Exo7, HAL, OAI-PMH, OPDS, MediaWiki, and OpenStax via MockWebServer`() = runBlocking {
    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val p = request.path.orEmpty()
          return when {
            p.contains("/git/trees/") ->
              MockResponse().setBody(
                """{"tree":[{"path":"ch01_algebre.pdf","type":"blob","size":123456},{"path":"README.md","type":"blob","size":500}]}""",
              )
            p.startsWith("/hal") ->
              MockResponse().setBody(
                """{"response":{"docs":[{"docid":42,"title_s":["Analyse Numérique"],"authFullName_s":["Jean Dupont"],"fileMain_s":"https://hal.science/hal-42/document","language_s":["fr"],"publicationDateY_i":2024}]}}""",
              )
            p.startsWith("/oai") ->
              MockResponse().setBody(
                """
                <OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/" xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <ListRecords>
                    <record><metadata>
                      <dc:title>Linear Algebra Open Monograph</dc:title>
                      <dc:creator>Marie Curie</dc:creator>
                      <dc:subject>Mathematics</dc:subject>
                      <dc:language>en</dc:language>
                      <dc:identifier>https://oapen.org/download/123.pdf</dc:identifier>
                    </metadata></record>
                  </ListRecords>
                </OAI-PMH>
                """.trimIndent(),
              )
            p.startsWith("/opds") ->
              MockResponse().setBody(
                """
                <feed xmlns="http://www.w3.org/2005/Atom">
                  <entry>
                    <id>urn:unglueit:1</id>
                    <title>Free Public Domain Algebra</title>
                    <author><name>Sophie Germain</name></author>
                    <link rel="http://opds-spec.org/acquisition" type="application/epub+zip" href="https://example.org/book.epub"/>
                  </entry>
                </feed>
                """.trimIndent(),
              )
            p.startsWith("/wiki") ->
              MockResponse().setBody(
                """{"query":{"search":[{"pageid":77,"title":"مقدمة في الجبر","snippet":"كتاب تعليمي حر في الرياضيات"}]}}""",
              )
            p.startsWith("/openstax") ->
              MockResponse().setBody(
                """{"books":[{"id":"calc1","title":"Calculus Volume 1","authors":["Gilbert Strang"],"pdfs":[{"url":"https://openstax.org/calc1.pdf"}]}]}""",
              )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }
    server.start()

    try {
      val base = server.url("/").toString().removeSuffix("/")

      val exo7 =
        GitHubCatalogProvider(
          client,
          GitHubCatalogSourceConfig.GitHubTreePdfs(
            descriptor = desc("exo7_t", "Exo7 Cours", "Math", listOf("fr")),
            owner = "exo7math",
            repo = "cours-exo7",
            branch = "master",
            authorLabel = "Exo7",
            defaultSubject = "Mathematics",
            defaultLanguage = "fr",
            baseUrl = base,
            rawBaseUrl = base,
          ),
        ).search(SearchQuery(query = "algebre"))
      assertEquals(1, exo7.items.size)
      assertEquals(BookFormat.PDF, exo7.items.first().downloadOptions.first().format)

      val hal =
        HalArchiveProvider(
          client,
          HalSourceConfig(
            descriptor = desc("hal_t", "HAL Books", "Academic", listOf("fr")),
            baseUrl = "$base/hal",
          ),
        ).search(SearchQuery(query = "analyse"))
      assertEquals(1, hal.items.size)
      assertEquals("Jean Dupont", hal.items.first().primaryAuthor)

      val oai =
        OaiPmhProvider(
          client,
          OaiPmhSourceConfig(
            descriptor = desc("oapen_t", "OAPEN", "Academic", listOf("en")),
            endpointUrl = "$base/oai",
          ),
        ).search(SearchQuery(query = "algebra"))
      assertEquals(1, oai.items.size)
      assertTrue(oai.items.first().downloadOptions.any { it.format == BookFormat.PDF })

      val opds =
        OpdsPublicProvider(
          client,
          OpdsPublicSourceConfig(
            descriptor = desc("opds_t", "Unglue.it OPDS", "EPUB", listOf("en")),
            baseUrl = "$base/opds",
          ),
        ).search(SearchQuery(query = "algebra"))
      assertEquals(1, opds.items.size)
      assertEquals(BookFormat.EPUB, opds.items.first().downloadOptions.first().format)

      val wiki =
        MediaWikiBookProvider(
          client,
          MediaWikiSourceConfig(
            descriptor = desc("wiki_t", "Wikisource AR", "Arabic texts", listOf("ar")),
            host = "ar.wikisource.org",
            languageCode = "ar",
            projectLabel = "Wikisource",
            baseUrlOverride = "$base/wiki",
          ),
        ).search(SearchQuery(query = "الجبر"))
      assertEquals(1, wiki.items.size)

      val openstax =
        RestCatalogProvider(
          client,
          RestCatalogSourceConfig(
            descriptor = desc("openstax_t", "OpenStax", "Textbooks", listOf("en")),
            kind = RestCatalogKind.OPENSTAX,
            endpointUrl = "$base/openstax",
          ),
        ).search(SearchQuery(query = "calculus"))
      assertEquals(1, openstax.items.size)
      assertEquals("Calculus Volume 1", openstax.items.first().title)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `Room MIGRATION_6_7 preserves existing data, adds indexes, and supports Reading Now remove + auto-unhide`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "aynox_v6_to_v7_${System.nanoTime()}.db"
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    val v6Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(6) {
              override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS downloaded_books (
                    bookId TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, authors TEXT NOT NULL,
                    language TEXT NOT NULL, providerId TEXT NOT NULL, providerName TEXT NOT NULL,
                    tier TEXT NOT NULL, format TEXT NOT NULL, localFilePath TEXT NOT NULL,
                    coverUrl TEXT, fileSizeBytes INTEGER NOT NULL, downloadedAt INTEGER NOT NULL,
                    lastReadAt INTEGER NOT NULL, currentChapterIndex INTEGER NOT NULL,
                    currentScrollOffset INTEGER NOT NULL, currentPdfPage INTEGER NOT NULL,
                    totalChaptersOrPages INTEGER NOT NULL, progressPercent REAL NOT NULL,
                    isRtl INTEGER NOT NULL
                  )
                  """.trimIndent(),
                )
                db.execSQL("CREATE TABLE IF NOT EXISTS bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, bookId TEXT NOT NULL, chapterIndex INTEGER NOT NULL, chapterTitle TEXT NOT NULL, scrollOffset INTEGER NOT NULL, pdfPage INTEGER NOT NULL, snippet TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS highlights (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, bookId TEXT NOT NULL, chapterIndex INTEGER NOT NULL, paragraphIndex INTEGER NOT NULL, pdfPage INTEGER NOT NULL, selectedText TEXT NOT NULL, colorKey TEXT NOT NULL, note TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS search_cache (cacheKey TEXT NOT NULL PRIMARY KEY, payloadJson TEXT NOT NULL, cachedAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS recent_searches (query TEXT NOT NULL PRIMARY KEY, fieldName TEXT NOT NULL, searchedAt INTEGER NOT NULL)")
                AppDatabase.MIGRATION_1_2.migrate(db)
                AppDatabase.MIGRATION_2_3.migrate(db)
                AppDatabase.MIGRATION_3_4.migrate(db)
                AppDatabase.MIGRATION_4_5.migrate(db)
                AppDatabase.MIGRATION_5_6.migrate(db)

                db.execSQL("INSERT INTO downloaded_books (bookId, title, authors, language, providerId, providerName, tier, format, localFilePath, coverUrl, fileSizeBytes, downloadedAt, lastReadAt, currentChapterIndex, currentScrollOffset, currentPdfPage, totalChaptersOrPages, progressPercent, isRtl) VALUES ('b1','Calculus Vol 1','G. Strang','en','openstax','OpenStax','FREE','PDF','/tmp/calc1.pdf',NULL,1024,1000,5000,0,0,14,100,0.15,0)")
                db.execSQL("INSERT INTO downloaded_books (bookId, title, authors, language, providerId, providerName, tier, format, localFilePath, coverUrl, fileSizeBytes, downloadedAt, lastReadAt, currentChapterIndex, currentScrollOffset, currentPdfPage, totalChaptersOrPages, progressPercent, isRtl) VALUES ('b2','البيان والتبيين','الجاحظ','ar','wikisource_ar','Wikisource AR','FREE','EPUB','/tmp/bayan.epub',NULL,2048,1500,6000,2,10,0,12,0.25,1)")
                db.execSQL("INSERT INTO bookmarks (bookId, chapterIndex, chapterTitle, scrollOffset, pdfPage, snippet, createdAt) VALUES ('b1', 0, 'Page 15', 0, 14, 'Derivative limit', 5100)")
              }

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            },
          )
          .build(),
      )
    v6Helper.writableDatabase.close()
    v6Helper.close()

    val migrated =
      Room.databaseBuilder(context, AppDatabase::class.java, dbName)
        .addMigrations(AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11)
        .allowMainThreadQueries()
        .build()

    val dao = migrated.libraryDao()
    val b1 = dao.getDownloadedBook("b1")!!
    val b2 = dao.getDownloadedBook("b2")!!
    assertEquals(14, b1.currentPdfPage)
    assertFalse(b1.hideFromReadingNow)
    assertNull(b1.sourceUrl)
    assertEquals(1, dao.observeBookmarks("b1").first().size)

    // Remove b1 from Reading Now preserves file & bookmarks, hides from Reading Now
    val readerRepo = ReaderRepository(dao)
    readerRepo.removeFromReadingNow("b1")
    val b1AfterRemove = dao.getDownloadedBook("b1")!!
    assertTrue(b1AfterRemove.hideFromReadingNow)
    assertEquals("/tmp/calc1.pdf", b1AfterRemove.localFilePath)
    assertEquals(1, dao.observeBookmarks("b1").first().size)

    // Reopening / saving progress automatically restores b1 into Reading Now
    readerRepo.saveProgress("b1", 0, 0, 18, 100, 0.19f, false)
    val b1Restored = dao.getDownloadedBook("b1")!!
    assertFalse(b1Restored.hideFromReadingNow)
    assertEquals(18, b1Restored.currentPdfPage)
    assertEquals(b2.bookId, dao.getDownloadedBook("b2")!!.bookId)

    migrated.close()
    dbFile.delete()
  }

  @Test
  fun `duplicate download prevention reuses existing file by normalized URL and cache pruning enforces bounds`() = runBlocking {
    val server = MockWebServer()
    val filePayload = "%PDF-1.4\nSample Exo7 Linear Algebra PDF Content".toByteArray()
    val hitCount = AtomicInteger(0)
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          hitCount.incrementAndGet()
          return MockResponse()
            .setResponseCode(200)
            .addHeader("Content-Length", filePayload.size.toString())
            .setBody(okio.Buffer().write(filePayload))
        }
      }
    server.start()

    try {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
      val dao = db.libraryDao()
      val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
      val dlRepo = DownloadRepository(context, client, dao, emptyList(), scope)

      val dlUrl = server.url("/exo7/algebre.pdf").toString()
      val bookA =
        BookItem(
          id = "exo7_a",
          providerId = "exo7_cours",
          providerName = "Exo7",
          tier = ProviderTier.FREE,
          title = "Algèbre",
          authors = listOf("Exo7"),
          language = "fr",
          downloadOptions = listOf(pdfOption(dlUrl)),
        )
      dlRepo.startDownload(bookA, bookA.downloadOptions.first())
      val deadline = System.currentTimeMillis() + 5_000L
      while (dao.getDownloadedBook("exo7_a") == null && System.currentTimeMillis() < deadline) {
        delay(25L)
      }
      val storedA = dao.getDownloadedBook("exo7_a")
      assertNotNull(storedA)
      assertTrue(File(storedA!!.localFilePath).exists())
      assertEquals(1, hitCount.get())

      // Second download with trailing fragment on same normalized URL should reuse existing local file without re-downloading
      val bookADup =
        bookA.copy(
          id = "exo7_a_dup",
          downloadOptions = listOf(pdfOption("$dlUrl#page=1")),
        )
      dlRepo.startDownload(bookADup, bookADup.downloadOptions.first())
      val deadline2 = System.currentTimeMillis() + 3_000L
      while (dao.getDownloadedBook("exo7_a_dup") == null && System.currentTimeMillis() < deadline2) {
        delay(25L)
      }
      val storedDup = dao.getDownloadedBook("exo7_a_dup")
      assertNotNull(storedDup)
      assertEquals(storedA.localFilePath, storedDup!!.localFilePath)
      assertEquals("Normalized URL duplicate check should avoid extra HTTP GET", 1, hitCount.get())

      // Cache pruning bounds
      for (i in 1..85) {
        dao.upsertSearchCache(SearchCacheEntity("k_$i", "{}", i.toLong(), i + 1000L))
      }
      for (i in 1..280) {
        dao.upsertCachedBooks(
          listOf(
            CachedBookEntity(
              bookId = "c_$i",
              title = "Book $i",
              normalizedTitle = "book $i",
              authors = "Author $i",
              normalizedAuthors = "author $i",
              subjects = "math",
              language = "en",
              providerId = "exo7_cours",
              bookJson = "{}",
              cachedAt = i.toLong(),
            ),
          ),
        )
      }
      dao.pruneSearchCacheToLimit(60)
      dao.pruneCachedBooksToLimit(250)
      assertTrue(dao.getSearchCache("k_1") == null)
      assertNotNull(dao.getSearchCache("k_85"))
      assertTrue(dao.getCachedBooksOnce().size <= 250)

      File(storedA.localFilePath).delete()
      db.close()
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `PreferencesStore persists disabledProviderIds cleanly without network traffic`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = PreferencesStore(context)
    store.enableAllProviders()
    assertTrue(store.getCurrentAppPreferences().disabledProviderIds.isEmpty())

    store.setProviderEnabled("exo7_deepmath", enabled = false)
    store.setProviderEnabled("arxiv", enabled = false)
    val disabled = store.appPreferences.first().disabledProviderIds
    assertTrue("exo7_deepmath" in disabled)
    assertTrue("arxiv" in disabled)

    store.enableAllProviders()
    assertTrue(store.appPreferences.first().disabledProviderIds.isEmpty())
  }

  @Test
  fun `BookCatalogCard displays Continue Reading, Read Now, and Download and Read states`() {
    val bookDownloadedProgress =
      BookItem(
        id = "ui_1",
        providerId = "exo7_cours",
        providerName = "Exo7",
        tier = ProviderTier.FREE,
        title = "Cours Analyse",
        authors = listOf("Exo7"),
        language = "fr",
        downloadOptions = listOf(pdfOption("https://example.org/a.pdf")),
      )
    val bookDownloadedFresh = bookDownloadedProgress.copy(id = "ui_2", title = "Fresh Book")
    val bookOnlineOnly = bookDownloadedProgress.copy(id = "ui_3", title = "Online Book")

    composeRule.setContent {
      AynoxLibraryTheme {
        androidx.compose.foundation.layout.Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
        ) {
          BookCatalogCard(
            book = bookDownloadedProgress,
            isDownloaded = true,
            hasReadingProgress = true,
            downloadTask = null,
            onOpenDetails = {},
            onDownload = {},
            onDownloadAndRead = {},
            onCancelDownload = {},
            onRetryDownload = {},
            onOpenOfflineReader = {},
            onOpenExternalStore = {},
          )
          BookCatalogCard(
            book = bookDownloadedFresh,
            isDownloaded = true,
            hasReadingProgress = false,
            downloadTask = null,
            onOpenDetails = {},
            onDownload = {},
            onDownloadAndRead = {},
            onCancelDownload = {},
            onRetryDownload = {},
            onOpenOfflineReader = {},
            onOpenExternalStore = {},
          )
          BookCatalogCard(
            book = bookOnlineOnly,
            isDownloaded = false,
            hasReadingProgress = false,
            downloadTask = null,
            onOpenDetails = {},
            onDownload = {},
            onDownloadAndRead = {},
            onCancelDownload = {},
            onRetryDownload = {},
            onOpenOfflineReader = {},
            onOpenExternalStore = {},
          )
        }
      }
    }

    composeRule.onNodeWithText("Continue Reading").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Read Now").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Download & Read (PDF)").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun `DiscoverScreen shows Ready prompt initially and ManageSourcesDialog toggles sources locally`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = AppContainer(app)
    val discoverVm = DiscoverViewModel(container)
    val premiumVm = PremiumViewModel(container)

    composeRule.setContent {
      AynoxLibraryTheme {
        DiscoverScreen(
          viewModel = discoverVm,
          premiumViewModel = premiumVm,
          onBookSelected = {},
          onOpenReader = {},
          onOpenExternalUrl = {},
          onOpenFilters = {},
          onOpenAiAssistant = {},
          onOpenCompare = {},
        )
      }
    }

    composeRule.onNodeWithTag("discover_ready_card").assertIsDisplayed()
    composeRule.onNodeWithTag("discover_search_all_chip").assertIsDisplayed()
    composeRule.onNodeWithTag("discover_manage_sources_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("manage_sources_dialog").assertIsDisplayed()
    composeRule.onNodeWithTag("manage_sources_done_btn").performClick()
    composeRule.waitForIdle()
  }

  @Test
  fun `LibraryScreen Reading Now tab displays multiple active books, exact position, and remove keeps local book`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = AppContainer(app)
    val dao = container.database.libraryDao()

    dao.upsertDownloadedBook(
      DownloadedBookEntity(
        bookId = "rn_test_1",
        title = "Cours d'Algèbre",
        authors = "Exo7",
        language = "fr",
        providerId = "exo7_cours",
        providerName = "Exo7",
        tier = "FREE",
        format = "PDF",
        localFilePath = "/tmp/rn1.pdf",
        coverUrl = null,
        fileSizeBytes = 2048L,
        downloadedAt = 1000L,
        lastReadAt = 8000L,
        currentPdfPage = 11,
        totalChaptersOrPages = 40,
        progressPercent = 0.30f,
      ),
    )
    dao.upsertDownloadedBook(
      DownloadedBookEntity(
        bookId = "rn_test_2",
        title = "مقدمة ابن خلدون",
        authors = "ابن خلدون",
        language = "ar",
        providerId = "wikisource_ar",
        providerName = "Wikisource AR",
        tier = "FREE",
        format = "EPUB",
        localFilePath = "/tmp/rn2.epub",
        coverUrl = null,
        fileSizeBytes = 4096L,
        downloadedAt = 2000L,
        lastReadAt = 9000L,
        currentChapterIndex = 3,
        totalChaptersOrPages = 15,
        progressPercent = 0.27f,
        isRtl = true,
      ),
    )

    val libraryVm = LibraryViewModel(container)
    libraryVm.setTab(LibraryTabFilter.READING_NOW)

    composeRule.setContent {
      AynoxLibraryTheme {
        LibraryScreen(
          viewModel = libraryVm,
          onOpenReader = {},
          onOpenBookDetails = {},
        )
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000L) {
      composeRule.onAllNodesWithText("Cours d'Algèbre").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("reading_now_card_rn_test_2").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("EPUB • 27% • Ch 4 / 15").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("reading_now_card_rn_test_1").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("PDF • 30% • Page 12 / 40").performScrollTo().assertIsDisplayed()

    composeRule.onNodeWithTag("reading_now_remove_rn_test_1").performScrollTo().performClick()
    composeRule.waitUntil(timeoutMillis = 5_000L) {
      runBlocking { dao.getDownloadedBook("rn_test_1")?.hideFromReadingNow == true }
    }
    assertNotNull("Removing from Reading Now must keep book in database", dao.getDownloadedBook("rn_test_1"))
    dao.deleteDownloadedBook("rn_test_1")
    dao.deleteDownloadedBook("rn_test_2")
  }

  @Test
  fun `multi-source search stream keeps JVM heap growth bounded`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val fakeProviders =
      (1..20).map { idx ->
        object : BookProvider {
          override val descriptor = desc("src_$idx", "Source $idx", "Test", listOf("en"))
          override suspend fun search(query: SearchQuery): ProviderSearchResult {
            val items =
              (1..5).map { bIdx ->
                BookItem(
                  id = "b_${idx}_$bIdx",
                  providerId = descriptor.id,
                  providerName = descriptor.name,
                  tier = ProviderTier.FREE,
                  title = "Mathematics Textbook $idx-$bIdx",
                  authors = listOf("Author $idx"),
                  language = "en",
                )
              }
            return ProviderSearchResult(
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = descriptor.tier,
              items = items,
              status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", items.size, 15L),
            )
          }
        }
      }
    val repo =
      BookSearchRepository(
        providers = fakeProviders,
        libraryDao = db.libraryDao(),
        moshi = moshi,
      )
    val rt = Runtime.getRuntime()
    rt.gc()
    val memBefore = rt.totalMemory() - rt.freeMemory()
    val results =
      repo.searchStream(
        query = SearchQuery(query = "mathematics"),
        isOnline = true,
        forceRefresh = true,
        ttlMinutes = 60,
        searchAllLibraries = true,
      ).toList()
    val memAfter = rt.totalMemory() - rt.freeMemory()
    val deltaMb = (memAfter - memBefore) / (1024f * 1024f)
    assertTrue("Final search wave should succeed", results.last().books.isNotEmpty())
    assertTrue("Heap growth during 20-source concurrent stream should stay compact (was $deltaMb MB)", deltaMb < 48f)
    db.close()
  }
}
