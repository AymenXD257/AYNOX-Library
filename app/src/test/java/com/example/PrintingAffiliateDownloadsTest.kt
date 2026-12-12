package com.example

import android.content.Context
import android.print.PageRange
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderSettings
import com.example.data.provider.ArchiveMetadataResolver
import com.example.data.provider.BookProvider
import com.example.data.provider.GitHubCatalogProvider
import com.example.data.provider.GitHubCatalogSourceConfig
import com.example.data.provider.InternetArchiveProvider
import com.example.data.provider.OpenLibraryProvider
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import com.example.reader.BookPrintManager
import com.example.reader.ParsedBookDocument
import com.example.reader.PrintLaunchResult
import com.example.reader.PrintableBookRequest
import com.example.reader.ReaderChapter
import com.example.reader.ReaderParagraph
import com.example.ui.screens.BookDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.HomeViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrintingAffiliateDownloadsTest {

  @get:Rule val composeRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var server: MockWebServer
  private lateinit var scope: CoroutineScope
  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(5, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    server = MockWebServer()
    server.start()
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }

  @After
  fun tearDown() {
    scope.cancel()
    server.shutdown()
    db.close()
  }

  // 1. UI Spelling & Localization (EN / AR / FR)

  @Test
  fun `localization fixes onnile typo and provides Arabic and French Online labels`() {
    assertEquals("Online", EnglishStrings.online)
    assertEquals("متصل", ArabicStrings.online)
    assertEquals("En ligne", FrenchStrings.online)

    assertEquals("عبر الإنترنت فقط", ArabicStrings.onlineOnly)
    assertEquals("En ligne uniquement", FrenchStrings.onlineOnly)
    assertEquals("جاهز دون إنترنت", ArabicStrings.offlineReady)
    assertEquals("Prêt hors ligne", FrenchStrings.offlineReady)
    assertEquals("فتح المصدر الرسمي", ArabicStrings.openOfficialSource)
    assertEquals("Ouvrir la source officielle", FrenchStrings.openOfficialSource)

    // Verify zero "onnile" occurrences anywhere in English, Arabic, French string tables
    listOf(EnglishStrings, ArabicStrings, FrenchStrings).forEach { table ->
      val combined =
        listOf(
          table.online,
          table.onlineOnly,
          table.availableOnline,
          table.availableOffline,
          table.offlineReady,
          table.printBook,
          table.savePrintablePdf,
          table.openOfficialSource,
        ).joinToString(" ")
      assertFalse("Found typo 'onnile' in $combined", combined.contains("onnile", ignoreCase = true))
    }
  }

  // 2. Reliable Downloads & Provider Metadata Resolution

  @Test
  fun `ArchiveMetadataResolver encodes nested path segments without mangling slashes`() {
    val encoded = ArchiveMetadataResolver.encodePathSegments("Math Courses/Algebra 101 & Calculus.pdf")
    assertEquals("Math%20Courses/Algebra%20101%20%26%20Calculus.pdf", encoded)
  }

  @Test
  fun `OpenLibraryProvider resolves exact Archive metadata filename instead of guessing iaId`() = runTest {
    val base = server.url("/").toString().removeSuffix("/")
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          when {
            request.path?.startsWith("/metadata/plato_republic_01/files") == true ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "result": [
                      {"name": "Folder One/Plato The Republic.pdf", "format": "Text PDF"},
                      {"name": "Plato The Republic.epub", "format": "EPUB"}
                    ]
                  }
                  """.trimIndent(),
                )
            else -> MockResponse().setResponseCode(404)
          }
      }

    val provider =
      OpenLibraryProvider(
        client = client,
        moshi = moshi,
        baseUrl = "$base/search.json",
        archiveBaseUrl = base,
      )

    val dummyBook =
      BookItem(
        id = "ol_plato",
        providerId = "open_library",
        providerName = "Open Library",
        tier = ProviderTier.FREE,
        title = "The Republic",
        authors = listOf("Plato"),
        previewUrl = "$base/details/plato_republic_01",
      )
    val guessedOption =
      BookDownloadOption(
        format = BookFormat.PDF,
        url = "$base/download/plato_republic_01/plato_republic_01.pdf",
        mimeType = "application/pdf",
        label = "PDF",
      )

    val resolved = provider.resolveDownloadOption(dummyBook, guessedOption)
    assertEquals(
      "$base/download/plato_republic_01/Folder%20One/Plato%20The%20Republic.pdf",
      resolved.url,
    )
  }

  @Test
  fun `InternetArchiveProvider fails cleanly when metadata excludes requested format`() = runBlocking {
    val base = server.url("/").toString().removeSuffix("/")
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          when {
            request.path?.startsWith("/metadata/ia_epub_only/files") == true ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "result": [
                      {"name": "book.epub", "format": "EPUB"}
                    ]
                  }
                  """.trimIndent(),
                )
            else -> MockResponse().setResponseCode(404)
          }
      }

    val provider =
      InternetArchiveProvider(
        client = client,
        moshi = moshi,
        searchUrl = "$base/advancedsearch.php",
        baseHostUrl = base,
      )
    val book =
      BookItem(
        id = "ia_ia_epub_only",
        providerId = "internet_archive",
        providerName = "Internet Archive",
        tier = ProviderTier.FREE,
        title = "EPUB Only Work",
        authors = listOf("Unknown Author"),
        previewUrl = "https://archive.org/details/ia_epub_only",
      )
    val opt =
      BookDownloadOption(
        format = BookFormat.PDF,
        url = "$base/download/ia_epub_only/ia_epub_only.pdf",
        mimeType = "application/pdf",
        label = "PDF",
      )

    val downloadRepo = DownloadRepository(context, client, db.libraryDao(), listOf(provider), scope)
    downloadRepo.startDownload(book, opt)

    val lastStatus =
      withTimeout(5_000) {
        downloadRepo.tasks.map { it[book.id]?.status }.first { it is DownloadStatus.Failed }
      } as DownloadStatus.Failed
    assertEquals("https://archive.org/details/ia_epub_only", lastStatus.fallbackUrl)
  }

  @Test
  fun `DownloadRepository rejects HTML error pages with fallbackUrl and accepts BOM-prefixed PDFs`() = runBlocking {
    val base = server.url("/").toString().removeSuffix("/")
    val pdfBytesWithBom =
      byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
        "%PDF-1.5\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF\n"
          .padEnd(2500, ' ')
          .toByteArray()

    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          when (request.path) {
            "/html-masquerade.pdf" ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<!doctype html><html><body>Login or Embargoed</body></html>")
            "/valid-bom.pdf" ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/pdf")
                .setBody(Buffer().write(pdfBytesWithBom))
            else -> MockResponse().setResponseCode(404)
          }
      }

    val downloadRepo = DownloadRepository(context, client, db.libraryDao(), emptyList(), scope)

    val badBook =
      BookItem(
        id = "bad_html_book",
        providerId = "theses_fr",
        providerName = "theses.fr",
        tier = ProviderTier.FREE,
        title = "Embargoed Thesis",
        authors = listOf("Researcher"),
        previewUrl = "https://theses.fr/12345",
      )
    downloadRepo.startDownload(
      badBook,
      BookDownloadOption(BookFormat.PDF, "$base/html-masquerade.pdf", "application/pdf", "PDF"),
    )

    val badStatus =
      withTimeout(5_000) {
        downloadRepo.tasks.map { it[badBook.id]?.status }.first { it is DownloadStatus.Failed }
      } as DownloadStatus.Failed
    assertEquals("https://theses.fr/12345", badStatus.fallbackUrl)

    val goodBook =
      BookItem(
        id = "good_bom_pdf",
        providerId = "exo7",
        providerName = "Exo7",
        tier = ProviderTier.FREE,
        title = "Analyse 1",
        authors = listOf("Exo7"),
        previewUrl = "$base/valid-bom.pdf",
      )
    downloadRepo.startDownload(
      goodBook,
      BookDownloadOption(BookFormat.PDF, "$base/valid-bom.pdf", "application/pdf", "PDF"),
    )

    val goodStatus =
      withTimeout(5_000) {
        downloadRepo.tasks.map { it[goodBook.id]?.status }.first {
          it is DownloadStatus.Completed || it is DownloadStatus.Failed
        }
      }
    assertTrue("Expected Completed, got $goodStatus", goodStatus is DownloadStatus.Completed)
    assertNotNull(db.libraryDao().getDownloadedBook("good_bom_pdf"))
  }

  @Test
  fun `GitHubCatalogProvider encodes spaces cleanly in raw PDF URLs`() = runTest {
    val base = server.url("/").toString().removeSuffix("/")
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
          if (request.path?.contains("/git/trees/") == true) {
            MockResponse()
              .setResponseCode(200)
              .setBody(
                """
                {
                  "tree": [
                    {"path": "Cours Algebre/Exo7 Algebre 1.pdf", "type": "blob", "size": 52000}
                  ]
                }
                """.trimIndent(),
              )
          } else {
            MockResponse().setResponseCode(404)
          }
      }

    val provider =
      GitHubCatalogProvider(
        client = client,
        config =
          GitHubCatalogSourceConfig.GitHubTreePdfs(
            descriptor =
              ProviderDescriptor(
                id = "exo7_math",
                name = "Exo7 Mathematics",
                tier = ProviderTier.FREE,
                tagline = "French mathematics courses",
                supportedLanguages = listOf("fr"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "Public GitHub repository",
              ),
            owner = "exo7math",
            repo = "cours-exo7",
            branch = "master",
            authorLabel = "Exo7",
            defaultSubject = "Mathematics",
            defaultLanguage = "fr",
            baseUrl = base,
            rawBaseUrl = "$base/raw",
          ),
      )

    val result = provider.search(SearchQuery("algebre"))
    assertEquals(1, result.items.size)
    val url = result.items.first().downloadOptions.first().url
    assertEquals("$base/raw/exo7math/cours-exo7/master/Cours%20Algebre/Exo7%20Algebre%201.pdf", url)
  }

  // 3. Native Android Printing (English LTR + Arabic RTL + DRM Enforcement)

  @Test
  fun `BookPrintManager generates valid multi-page printable PDF for English and Arabic RTL books`() {
    val longEnglishParagraphs =
      (1..28).map { i ->
        ReaderParagraph(
          index = i - 1,
          text = "Paragraph $i demonstrates paginated printable PDF rendering with custom font size, margins, running headers, and footer pagination numbers across clean multi-page breaks.",
        )
      }
    val englishDoc =
      ParsedBookDocument(
        title = "Printable Algorithms Compendium",
        author = "AYNOX Press",
        language = "en",
        isRtl = false,
        chapters =
          listOf(
            ReaderChapter(index = 0, title = "Chapter 1: Foundations", paragraphs = longEnglishParagraphs, isRtl = false),
            ReaderChapter(index = 1, title = "Chapter 2: Graphs", paragraphs = longEnglishParagraphs.take(10), isRtl = false),
          ),
      )

    val enStream = ByteArrayOutputStream()
    val enResult =
      BookPrintManager.generatePrintablePdfToStream(
        context = context,
        document = englishDoc,
        settings = ReaderSettings(fontChoice = ReaderFontChoice.SERIF, fontSizeSp = 19f, lineHeightMultiplier = 1.6f, marginDp = 24f),
        output = enStream,
      )
    assertTrue("English PDF failed: ${enResult.exceptionOrNull()?.stackTraceToString()}", enResult.isSuccess)
    assertTrue("Expected multi-page output, got ${enResult.getOrNull()}", (enResult.getOrNull() ?: 0) >= 3)
    val enBytes = enStream.toByteArray()
    assertTrue("Expected %PDF- header, got ${enBytes.take(12)}", enBytes.size >= 5 && enBytes.copyOfRange(0, 5).toString(Charsets.US_ASCII) == "%PDF-")

    // Arabic RTL test with bundled Amiri/Cairo font
    val arabicDoc =
      ParsedBookDocument(
        title = "مقدمة في الخوارزميات العربية",
        author = "ابن الهيثم",
        language = "ar",
        isRtl = true,
        chapters =
          listOf(
            ReaderChapter(
              index = 0,
              title = "الفصل الأول: البداية",
              isRtl = true,
              paragraphs =
                (1..12).map { idx ->
                  ReaderParagraph(
                    index = idx - 1,
                    text = "الفقرة رقم $idx: يتم عرض النص العربي من اليمين إلى اليسار مع دعم كامل لتنسيق الطباعة والهوامش وتباعد الأسطر.",
                  )
                },
            ),
          ),
      )
    val arStream = ByteArrayOutputStream()
    val arResult =
      BookPrintManager.generatePrintablePdfToStream(
        context = context,
        document = arabicDoc,
        settings = ReaderSettings(fontChoice = ReaderFontChoice.ARABIC_AMIRI, forceRtl = true, fontSizeSp = 18f),
        output = arStream,
      )
    assertTrue("Arabic PDF failed: ${arResult.exceptionOrNull()?.stackTraceToString()}", arResult.isSuccess)
    assertTrue((arResult.getOrNull() ?: 0) >= 1)
    val arBytes = arStream.toByteArray()
    assertTrue(arBytes.size >= 5 && arBytes.copyOfRange(0, 5).toString(Charsets.US_ASCII) == "%PDF-")
  }

  @Test
  fun `BookPrintManager supports cancellation and enforces DRM print protection`() = runTest {
    val doc =
      ParsedBookDocument(
        title = "Cancelable Book",
        author = "Author",
        language = "en",
        isRtl = false,
        chapters =
          listOf(
            ReaderChapter(
              index = 0,
              title = "Ch 1",
              paragraphs = listOf(ReaderParagraph(0, "Content")),
            ),
          ),
      )
    val cancelStream = ByteArrayOutputStream()
    val cancelledRes =
      BookPrintManager.generatePrintablePdfToStream(
        context = context,
        document = doc,
        settings = ReaderSettings(),
        output = cancelStream,
        targetPages = arrayOf(PageRange.ALL_PAGES),
        isCancelled = { true },
      )
    assertTrue(cancelledRes.isFailure)

    val dummyFile = File(context.cacheDir, "drm_locked.pdf").apply { writeText("%PDF-1.4\n%%EOF") }
    val drmReq =
      PrintableBookRequest(
        bookId = "drm_1",
        title = "Locked Commercial Edition",
        authors = "Publisher",
        format = BookFormat.PDF,
        localFile = dummyFile,
        isDrmProtected = true,
        isRtl = false,
      )
    val printRes = BookPrintManager.launchSystemPrint(context, drmReq, ReaderSettings())
    assertEquals(PrintLaunchResult.DrmBlocked, printRes)

    val destFile = File(context.cacheDir, "drm_export_should_fail.pdf")
    val exportRes =
      BookPrintManager.exportPrintablePdfToUri(
        context = context,
        request = drmReq,
        settings = ReaderSettings(),
        destUri = android.net.Uri.fromFile(destFile),
      )
    assertTrue(exportRes.isFailure)
    assertTrue(exportRes.exceptionOrNull() is SecurityException)
  }

  // 4. Room MIGRATION_7_8 + MIGRATION_8_9 Preservation & Cleanup

  @Test
  fun `Room MIGRATION_7_8_9 preserves existing books, shelves, highlights, removes affiliate tables, and creates local_ai_models`() = runTest {
    val dbName = "aynox_v7_to_v9_${System.nanoTime()}.db"
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    val v7Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(7) {
              override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS downloaded_books (
                    bookId TEXT NOT NULL PRIMARY KEY,
                    title TEXT NOT NULL,
                    authors TEXT NOT NULL,
                    language TEXT NOT NULL,
                    providerId TEXT NOT NULL,
                    providerName TEXT NOT NULL,
                    tier TEXT NOT NULL,
                    format TEXT NOT NULL,
                    localFilePath TEXT NOT NULL,
                    coverUrl TEXT,
                    fileSizeBytes INTEGER NOT NULL,
                    downloadedAt INTEGER NOT NULL,
                    lastReadAt INTEGER NOT NULL,
                    currentChapterIndex INTEGER NOT NULL,
                    currentScrollOffset INTEGER NOT NULL,
                    currentPdfPage INTEGER NOT NULL,
                    totalChaptersOrPages INTEGER NOT NULL,
                    progressPercent REAL NOT NULL,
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
                AppDatabase.MIGRATION_6_7.migrate(db)

                db.execSQL(
                  "INSERT INTO downloaded_books (bookId, title, authors, language, providerId, providerName, tier, format, localFilePath, coverUrl, fileSizeBytes, downloadedAt, lastReadAt, currentChapterIndex, currentScrollOffset, currentPdfPage, totalChaptersOrPages, progressPercent, isRtl, subjects, isFavorite, isImported, readingStatus, sortOrder, hideFromReadingNow, sourceUrl) VALUES ('bk_keep_1','Preserved Classics','Ibn Khaldun','ar','hindawi','Hindawi','FREE','EPUB','/tmp/classics.epub',NULL,9000,1000,2000,3,5,0,15,0.55,1,'History',1,0,'READING_NOW',0,0,'https://hindawi.org/1')",
                )
                db.execSQL("INSERT INTO collections (id, name, createdAt, colorHex, coverPresetId, customCoverPath, sortOrder) VALUES (42, 'Philosophy', 1000, '#7C4DFF', 'DEFAULT', NULL, 0)")
                db.execSQL("INSERT INTO collection_books (collectionId, bookId, addedAt, sortOrder) VALUES (42, 'bk_keep_1', 1200, 0)")
                db.execSQL("INSERT INTO highlights (bookId, chapterIndex, paragraphIndex, pdfPage, selectedText, colorKey, note, createdAt) VALUES ('bk_keep_1', 3, 2, 0, 'Important passage', 'AMBER', 'Review later', 1500)")
                db.execSQL("INSERT INTO cached_translations (cacheKey, bookId, sourceLangCode, targetLangCode, sourceText, translatedText, targetIsRtl, byteSize, createdAt) VALUES ('k1','bk_keep_1','en','ar','History','التاريخ',1,14,1600)")
              }

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            },
          )
          .build(),
      )
    v7Helper.writableDatabase.close()
    v7Helper.close()

    val migrated =
      Room.databaseBuilder(context, AppDatabase::class.java, dbName)
        .addMigrations(AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11)
        .allowMainThreadQueries()
        .build()

    val dao = migrated.libraryDao()
    val preservedBook = dao.getDownloadedBook("bk_keep_1")!!
    assertEquals("Preserved Classics", preservedBook.title)
    assertFalse(preservedBook.isDrmProtected)
    assertEquals(1, dao.getCollectionsOnce().size)
    assertEquals(1, dao.getAllCollectionBooksOnce().size)
    assertEquals(1, dao.observeHighlights("bk_keep_1").first().size)
    assertNotNull(dao.getCachedTranslation("k1"))
    assertTrue(dao.getLocalAiModelsOnce().isEmpty())

    migrated.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('referral_clicks','commission_records')").use { cursor ->
      assertEquals(0, cursor.count)
    }

    migrated.close()
    dbFile.delete()
  }

  @Test
  fun `BookDetailScreen shows direct official store and fallback links without partner middleman UI`() {
    val book =
      BookItem(
        id = "com_book_1",
        providerId = "apple_books",
        providerName = "Apple Books",
        tier = ProviderTier.PREMIUM,
        title = "The Pragmatic Programmer",
        authors = listOf("David Thomas", "Andrew Hunt"),
        formattedPrice = "$39.99",
        currency = "USD",
        buyUrl = "https://books.apple.com/book/id1001",
        previewUrl = "https://books.apple.com/preview/id1001",
      )
    var openedUrl: String? = null

    composeRule.setContent {
      AynoxLibraryTheme {
        BookDetailScreen(
          book = book,
          isDownloaded = false,
          isFavorite = false,
          isInQueue = false,
          isInCompare = false,
          matchScore = 90,
          matchReasons = listOf("Match"),
          similarBooks = emptyList(),
          downloadedIds = emptySet(),
          favoriteIds = emptySet(),
          downloadTask =
            DownloadTaskInfo(
              book = book,
              option = BookDownloadOption(BookFormat.PDF, "https://books.apple.com/fail.pdf", "application/pdf", "PDF"),
              status = DownloadStatus.Failed("HTML page returned instead of PDF", book.previewUrl),
            ),
          collections = emptyList(),
          collectionIdsForBook = emptySet(),
          onBack = {},
          onToggleFavorite = {},
          onToggleQueue = {},
          onToggleCompare = {},
          onOpenCompare = {},
          onToggleBookInCollection = { _, _ -> },
          onCreateCollection = {},
          onShare = {},
          onDownload = {},
          onCancelDownload = {},
          onRetryDownload = {},
          onOpenReader = {},
          onOpenExternalUrl = { openedUrl = it },
          onSelectSubject = {},
          onSearchAuthor = {},
          onOpenSimilarBook = {},
          onToggleSimilarFavorite = {},
        )
      }
    }

    composeRule.onNodeWithTag("detail_fallback_source_btn").performScrollTo().assertIsDisplayed().performClick()
    assertEquals("https://books.apple.com/preview/id1001", openedUrl)

    composeRule.onNodeWithTag("detail_official_store_btn").performScrollTo().assertIsDisplayed().performClick()
    assertEquals("https://books.apple.com/book/id1001", openedUrl)

    composeRule.onNodeWithTag("partner_offer_card").assertDoesNotExist()
    composeRule.onNodeWithTag("buy_from_partner_btn").assertDoesNotExist()
  }

  @Test
  fun `HomeScreen online status badge stays on a single line across narrow width, 1_5x fontScale, and EN-AR-FR`() {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
    val activeNet = cm.activeNetwork
    val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
    org.robolectric.Shadows.shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    org.robolectric.Shadows.shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    val shadowCm = org.robolectric.Shadows.shadowOf(cm)
    if (activeNet != null) {
      shadowCm.setNetworkCapabilities(activeNet, caps)
      shadowCm.networkCallbacks.forEach { cb ->
        cb.onAvailable(activeNet)
        cb.onCapabilitiesChanged(activeNet, caps)
      }
    }

    val container = (context.applicationContext as AynoxApplication).container
    val homeVm = HomeViewModel(container)

    val cases =
      listOf(
        Triple(EnglishStrings, LayoutDirection.Ltr, "Online"),
        Triple(ArabicStrings, LayoutDirection.Rtl, "متصل"),
        Triple(FrenchStrings, LayoutDirection.Ltr, "En ligne"),
      )
    var activeCase by mutableStateOf(cases.first())

    composeRule.setContent {
      val (strings, dir, _) = activeCase
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(
        LocalAynoxStrings provides strings,
        LocalLayoutDirection provides dir,
        LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f),
      ) {
        AynoxLibraryTheme {
          Box(modifier = Modifier.width(320.dp)) {
            HomeScreen(
              viewModel = homeVm,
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

    cases.forEach { case ->
      activeCase = case
      composeRule.waitForIdle()
      val (_, _, expectedLabel) = case
      val badgeNode = composeRule.onNodeWithTag("home_online_status_badge")
      badgeNode.assertIsDisplayed()
      val badgeTextNode = composeRule.onNodeWithText(expectedLabel, useUnmergedTree = true)
      badgeTextNode.assertIsDisplayed()
      val semanticsNode = badgeTextNode.fetchSemanticsNode()
      val getLayoutAction = semanticsNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)
      assertNotNull("Expected GetTextLayoutResult semantics action for $expectedLabel", getLayoutAction)
      val layoutResults = mutableListOf<TextLayoutResult>()
      getLayoutAction!!.action?.invoke(layoutResults)
      assertTrue("Expected text layout result for $expectedLabel", layoutResults.isNotEmpty())
      assertEquals("Status badge '$expectedLabel' must fit on 1 line", 1, layoutResults.first().lineCount)
    }
  }
}
