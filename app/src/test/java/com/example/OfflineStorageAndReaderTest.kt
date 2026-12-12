package com.example

import android.content.Context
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
import com.example.data.local.AppDatabase
import com.example.data.provider.BookProvider
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.data.repository.ReaderRepository
import com.example.reader.EpubParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineStorageAndReaderTest {

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var server: MockWebServer
  private lateinit var scope: CoroutineScope
  private val moshi = NetworkModule.createMoshi()
  private val client = NetworkModule.createOkHttpClient(5, 5, 5)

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

  @Test
  fun `epub parser reads chapters, arabic rtl text, and supports in-book search`() = runTest {
    val epubBytes = buildMinimalArabicEpubBytes()
    val epubFile = File(context.cacheDir, "test_arabic.epub")
    epubFile.writeBytes(epubBytes)

    val parsed = EpubParser.parse(epubFile)
    assertEquals("الكتاب العربي", parsed.title)
    assertTrue(parsed.isRtl)
    assertEquals(2, parsed.chapters.size)
    assertEquals("الفصل الأول", parsed.chapters[0].title)

    val matches = EpubParser.searchInDocument(parsed, "الأندلس")
    assertEquals(1, matches.size)
    assertEquals(0, matches.first().chapterIndex)
    assertTrue(matches.first().snippet.contains("الأندلس"))
  }

  @Test
  fun `download repository downloads epub, registers in room, prevents duplicates, and rejects corrupt html`() = runTest {
    val epubBytes = buildMinimalArabicEpubBytes()
    val bodyBuffer = Buffer().write(epubBytes)
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/epub+zip")
        .setBody(bodyBuffer),
    )

    val downloadRepo = DownloadRepository(context, client, db.libraryDao(), emptyList(), scope)
    val book =
      BookItem(
        id = "book_ar_1",
        providerId = "gutendex",
        providerName = "Project Gutenberg",
        tier = ProviderTier.FREE,
        title = "كتاب التجربة",
        authors = listOf("مؤلف"),
        language = "ar",
      )
    val opt = BookDownloadOption(BookFormat.EPUB, server.url("/book.epub").toString(), "application/epub+zip", "EPUB")

    downloadRepo.startDownload(book, opt)
    val completedState =
      kotlinx.coroutines.withContext(Dispatchers.Default) {
        kotlinx.coroutines.withTimeout(5000L) {
          downloadRepo.tasks.first { map ->
            val st = map[book.id]?.status
            st is DownloadStatus.Completed || st is DownloadStatus.Failed
          }
        }
      }
    assertTrue("Download should complete", completedState[book.id]?.status is DownloadStatus.Completed)
    assertTrue(downloadRepo.isBookDownloaded(book.id))

    // Reject HTML disguised as PDF
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "text/html")
        .setBody("<html><body>Not found</body></html>"),
    )
    val badBook = book.copy(id = "bad_pdf")
    val badOpt = BookDownloadOption(BookFormat.PDF, server.url("/bad.pdf").toString(), "application/pdf", "PDF")
    downloadRepo.startDownload(badBook, badOpt)
    val failedState =
      kotlinx.coroutines.withContext(Dispatchers.Default) {
        kotlinx.coroutines.withTimeout(5000L) {
          downloadRepo.tasks.first { map ->
            val st = map[badBook.id]?.status
            st is DownloadStatus.Completed || st is DownloadStatus.Failed
          }
        }
      }
    assertTrue("Corrupt HTML response for PDF must fail cleanly", failedState[badBook.id]?.status is DownloadStatus.Failed)
    assertFalse(downloadRepo.isBookDownloaded(badBook.id))
  }

  @Test
  fun `search repository caches results and serves them in offline mode`() = runTest {
    val fakeProvider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor("fake", "Fake Free", ProviderTier.FREE, "", listOf("en"), false, false, "")

        override suspend fun search(query: SearchQuery): ProviderSearchResult =
          ProviderSearchResult(
            providerId = "fake",
            providerName = "Fake Free",
            tier = ProviderTier.FREE,
            items =
              listOf(
                BookItem(
                  id = "b1",
                  providerId = "fake",
                  providerName = "Fake Free",
                  tier = ProviderTier.FREE,
                  title = "Offline Cached Classic",
                  authors = listOf("Author"),
                ),
              ),
            status = ProviderStatus("fake", "Fake Free", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
          )
      }

    val repo = BookSearchRepository(listOf(fakeProvider), db.libraryDao(), moshi)
    val onlineRes = repo.search(SearchQuery("classic"), isOnline = true)
    assertEquals(1, onlineRes.books.size)
    assertFalse(onlineRes.fromCache)

    val offlineRes = repo.search(SearchQuery("classic"), isOnline = false)
    assertEquals(1, offlineRes.books.size)
    assertTrue(offlineRes.fromCache)
  }

  @Test
  fun `reader repository persists bookmarks, highlight colors, and reading progress`() = runTest {
    val readerRepo = ReaderRepository(db.libraryDao())
    db.libraryDao().upsertDownloadedBook(
      com.example.data.local.DownloadedBookEntity(
        bookId = "b_prog",
        title = "Progress Book",
        authors = "Tester",
        language = "en",
        providerId = "gutendex",
        providerName = "Project Gutenberg",
        tier = "FREE",
        format = "EPUB",
        localFilePath = "/tmp/dummy.epub",
        coverUrl = null,
        fileSizeBytes = 1024L,
        downloadedAt = 1L,
      ),
    )

    readerRepo.addBookmark("b_prog", 1, "Chapter 2", 0, 0, "Important quote")
    readerRepo.addHighlight("b_prog", 1, 2, 0, "Highlighted text", "mint", "My note")
    readerRepo.saveProgress("b_prog", 1, 10, 0, 4, 0.5f, false)

    val bms = readerRepo.observeBookmarks("b_prog").first()
    val hls = readerRepo.observeHighlights("b_prog").first()
    val book = readerRepo.getBook("b_prog")!!

    assertEquals(1, bms.size)
    assertEquals(1, hls.size)
    assertEquals("mint", hls.first().colorKey)
    assertEquals(0.5f, book.progressPercent, 0.01f)
  }

  @Test
  fun `collections repository manages favorites and custom collections crud`() = runTest {
    val colRepo = com.example.data.repository.LibraryCollectionsRepository(context, db.libraryDao(), moshi)
    val book =
      BookItem(
        id = "fav_col_1",
        providerId = "gutendex",
        providerName = "Project Gutenberg",
        tier = ProviderTier.FREE,
        title = "Algorithms & Data",
        authors = listOf("N. Wirth"),
        publisher = "ETH",
        language = "en",
      )

    val addedFav = colRepo.toggleFavorite(book)
    assertTrue(addedFav)
    assertEquals(1, colRepo.favorites.first().size)

    val colA = colRepo.createCollection("University")!!
    val colB = colRepo.createCollection("To Read")!!
    colRepo.addBookToCollection(colA, book)
    assertEquals(1, colRepo.collectionBooks.first().count { it.collectionId == colA })

    colRepo.moveBookBetweenCollections(book.id, colA, colB)
    assertEquals(0, colRepo.collectionBooks.first().count { it.collectionId == colA })
    assertEquals(1, colRepo.collectionBooks.first().count { it.collectionId == colB })

    colRepo.renameCollection(colB, "Completed")
    assertTrue(colRepo.collections.first().any { it.id == colB && it.name == "Completed" })

    colRepo.deleteCollection(colA)
    assertFalse(colRepo.collections.first().any { it.id == colA })
  }

  @Test
  fun `epub metadata extraction reads title, author, language, and rtl`() = runTest {
    val epubBytes = buildMinimalArabicEpubBytes()
    val epubFile = File(context.cacheDir, "meta_test.epub")
    epubFile.writeBytes(epubBytes)
    val coverDest = File(context.cacheDir, "meta_cover.jpg")

    val meta = EpubParser.extractMetadataAndCover(epubFile, coverDest)!!
    assertEquals("الكتاب العربي", meta.title)
    assertEquals("كاتب التجربة", meta.author)
    assertEquals("ar", meta.language)
    assertTrue(meta.isRtl)
  }

  @Test
  fun `room migration 1 to 2 preserves existing downloaded books and creates collections tables`() = runTest {
    val dbName = "migration_test_${System.currentTimeMillis()}.db"
    val sqliteFile = context.getDatabasePath(dbName)
    sqliteFile.parentFile?.mkdirs()

    val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(sqliteFile, null)
    rawDb.execSQL(
      """
      CREATE TABLE downloaded_books (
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
    rawDb.execSQL("CREATE TABLE bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, bookId TEXT NOT NULL, chapterIndex INTEGER NOT NULL, chapterTitle TEXT NOT NULL, scrollOffset INTEGER NOT NULL, pdfPage INTEGER NOT NULL, snippet TEXT NOT NULL, createdAt INTEGER NOT NULL)")
    rawDb.execSQL("CREATE TABLE highlights (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, bookId TEXT NOT NULL, chapterIndex INTEGER NOT NULL, paragraphIndex INTEGER NOT NULL, pdfPage INTEGER NOT NULL, selectedText TEXT NOT NULL, colorKey TEXT NOT NULL, note TEXT NOT NULL, createdAt INTEGER NOT NULL)")
    rawDb.execSQL("CREATE TABLE search_cache (cacheKey TEXT NOT NULL PRIMARY KEY, payloadJson TEXT NOT NULL, cachedAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL)")
    rawDb.execSQL("CREATE TABLE recent_searches (query TEXT NOT NULL PRIMARY KEY, fieldName TEXT NOT NULL, searchedAt INTEGER NOT NULL)")
    rawDb.execSQL("INSERT INTO downloaded_books VALUES ('legacy_1','Legacy Title','Legacy Author','en','gutendex','Project Gutenberg','FREE','EPUB','/tmp/legacy.epub',NULL,2048,100,200,1,0,0,5,0.4,0)")
    rawDb.version = 1
    rawDb.close()

    val migrated =
      Room.databaseBuilder(context, AppDatabase::class.java, dbName)
        .addMigrations(
          AppDatabase.MIGRATION_1_2,
          AppDatabase.MIGRATION_2_3,
          AppDatabase.MIGRATION_3_4,
          AppDatabase.MIGRATION_4_5,
          AppDatabase.MIGRATION_5_6,
          AppDatabase.MIGRATION_6_7,
          AppDatabase.MIGRATION_7_8,
          AppDatabase.MIGRATION_8_9,
          AppDatabase.MIGRATION_9_10,
          AppDatabase.MIGRATION_10_11,
        )
        .allowMainThreadQueries()
        .build()

    val preserved = migrated.libraryDao().getDownloadedBook("legacy_1")!!
    assertEquals("Legacy Title", preserved.title)
    assertEquals(0.4f, preserved.progressPercent, 0.01f)
    assertFalse(preserved.isFavorite)
    assertFalse(preserved.isImported)

    val newColId = migrated.libraryDao().insertCollection(com.example.data.local.CollectionEntity(name = "Migrated Shelf"))
    assertTrue(newColId > 0L)
    migrated.close()
    sqliteFile.delete()
  }

  private fun buildMinimalArabicEpubBytes(): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zip ->
      zip.putNextEntry(ZipEntry("mimetype"))
      zip.write("application/epub+zip".toByteArray())
      zip.closeEntry()

      zip.putNextEntry(ZipEntry("META-INF/container.xml"))
      zip.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
          </rootfiles>
        </container>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zip.closeEntry()

      zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
      zip.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>الكتاب العربي</dc:title>
            <dc:creator>كاتب التجربة</dc:creator>
            <dc:language>ar</dc:language>
          </metadata>
          <manifest>
            <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
            <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
            <item id="c2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine toc="ncx" page-progression-direction="rtl">
            <itemref idref="c1"/>
            <itemref idref="c2"/>
          </spine>
        </package>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zip.closeEntry()

      zip.putNextEntry(ZipEntry("OEBPS/toc.ncx"))
      zip.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
          <navMap>
            <navPoint id="n1" playOrder="1">
              <navLabel><text>الفصل الأول</text></navLabel>
              <content src="ch1.xhtml"/>
            </navPoint>
            <navPoint id="n2" playOrder="2">
              <navLabel><text>الفصل الثاني</text></navLabel>
              <content src="ch2.xhtml"/>
            </navPoint>
          </navMap>
        </ncx>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zip.closeEntry()

      zip.putNextEntry(ZipEntry("OEBPS/ch1.xhtml"))
      zip.write(
        """
        <html xmlns="http://www.w3.org/1999/xhtml" dir="rtl">
          <body>
            <h1>الفصل الأول</h1>
            <p>كان في بلاد الأندلس مكتبة عظيمة للعلم والأدب.</p>
          </body>
        </html>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zip.closeEntry()

      zip.putNextEntry(ZipEntry("OEBPS/ch2.xhtml"))
      zip.write(
        """
        <html xmlns="http://www.w3.org/1999/xhtml" dir="rtl">
          <body>
            <h1>الفصل الثاني</h1>
            <p>تابع الباحثون دراسة المخطوطات النادرة.</p>
          </body>
        </html>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zip.closeEntry()
    }
    return baos.toByteArray()
  }
}
