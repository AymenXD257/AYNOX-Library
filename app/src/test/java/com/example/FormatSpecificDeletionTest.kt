package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.filter.IslamicContentFilterConfig
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.DownloadedBookFormatEntity
import com.example.data.repository.DeleteFormatResult
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.data.repository.LibraryCollectionsRepository
import com.example.data.repository.ReaderRepository
import com.example.reader.PdfPageBackend
import com.example.reader.PdfReaderEngine
import com.example.ui.components.PendingRemoveFormatTarget
import com.example.ui.components.RemoveFormatDownloadDialog
import com.example.ui.screens.BookDetailScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.LibraryViewModel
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FormatSpecificDeletionTest {

  @get:Rule val composeRule = createComposeRule()

  private lateinit var app: AynoxApplication
  private lateinit var context: Context
  private lateinit var server: MockWebServer
  private lateinit var scope: CoroutineScope

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    context = app
    server = MockWebServer()
    server.start()
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }

  @After
  fun tearDown() {
    scope.cancel()
    server.shutdown()
  }

  @Test
  fun `scenario 1 to 5 - download PDF and EPUB, delete PDF only, read remaining EPUB, re-download PDF, delete EPUB and preserve catalog`() =
    runBlocking {
      val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
      try {
        val dao = db.libraryDao()
        val client = NetworkModule.createOkHttpClient(5, 5, 5)
        val repo = DownloadRepository(context, client, dao, emptyList(), scope)
        val readerRepo = ReaderRepository(dao)

        val pdfBytes = buildMinimalPdfBytes("Calculus Textbook PDF")
        val epubBytes = buildMinimalEpubBytes("Calculus Textbook EPUB", "Dr. Euler")

        server.dispatcher =
          object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
              val path = request.path.orEmpty()
              return when {
                path.endsWith(".pdf") ->
                  MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/pdf")
                    .setBody(Buffer().write(pdfBytes))
                path.endsWith(".epub") ->
                  MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/epub+zip")
                    .setBody(Buffer().write(epubBytes))
                else -> MockResponse().setResponseCode(404)
              }
            }
          }

        val pdfOpt =
          BookDownloadOption(
            format = BookFormat.PDF,
            url = server.url("/calculus.pdf").toString(),
            mimeType = "application/pdf",
            label = "PDF",
            fileSizeBytes = pdfBytes.size.toLong(),
          )
        val epubOpt =
          BookDownloadOption(
            format = BookFormat.EPUB,
            url = server.url("/calculus.epub").toString(),
            mimeType = "application/epub+zip",
            label = "EPUB",
            fileSizeBytes = epubBytes.size.toLong(),
          )
        val book =
          BookItem(
            id = "fmt_multi_book_1",
            providerId = "open_library",
            providerName = "Open Library",
            tier = ProviderTier.FREE,
            title = "Calculus Foundations",
            authors = listOf("Leonhard Euler"),
            subjects = listOf("Mathematics", "Calculus"),
            downloadOptions = listOf(pdfOpt, epubOpt),
          )

        // Scenario 1: Download same book in PDF AND EPUB
        repo.startDownload(book, pdfOpt)
        val pdfDone = waitForFormatComplete(repo, book.id, "PDF")
        val pdfFile = File((pdfDone.status as DownloadStatus.Completed).localPath)
        assertTrue(pdfFile.exists() && pdfFile.length() > 0L)

        repo.startDownload(book, epubOpt)
        val epubDone = waitForFormatComplete(repo, book.id, "EPUB")
        val epubFile = File((epubDone.status as DownloadStatus.Completed).localPath)
        assertTrue(epubFile.exists() && epubFile.length() > 0L)

        val bothFormats = dao.getDownloadedFormatsForBook(book.id)
        assertEquals(setOf("PDF", "EPUB"), bothFormats.map { it.format }.toSet())

        // Seed user progress & annotations on the book to verify full preservation across deletions
        readerRepo.addBookmark(book.id, 0, "Chapter 1", 0, 1, "Key theorem")
        readerRepo.addHighlight(book.id, 0, 0, 1, "Derivative definition", "amber", "Review")

        // Scenario 2: Delete ONLY PDF -> EPUB stays intact on disk & in Room
        val delPdfRes = repo.deleteDownloadedFormat(book.id, "PDF")
        assertTrue(delPdfRes is DeleteFormatResult.Deleted)
        assertEquals(1, (delPdfRes as DeleteFormatResult.Deleted).remainingFormatsCount)
        assertFalse("PDF file must be removed from storage", pdfFile.exists())
        assertTrue("EPUB file must stay intact", epubFile.exists())

        val afterPdfDelete = dao.getDownloadedFormatsForBook(book.id)
        assertEquals(listOf("EPUB"), afterPdfDelete.map { it.format })
        val promotedRow = dao.getDownloadedBook(book.id)
        assertNotNull(promotedRow)
        assertEquals("EPUB", promotedRow!!.format)
        assertEquals(epubFile.absolutePath, promotedRow.localFilePath)

        // Scenario 3: Open remaining EPUB cleanly via ReaderRepository / ReaderViewModel
        val loadedForReader = readerRepo.getBookForFormat(book.id, "EPUB")
        assertNotNull(loadedForReader)
        assertEquals("EPUB", loadedForReader!!.format)
        assertEquals(epubFile.absolutePath, loadedForReader.localFilePath)

        // Scenario 4: Re-download the deleted PDF cleanly
        repo.startDownload(book, pdfOpt)
        val pdfReDone = waitForFormatComplete(repo, book.id, "PDF")
        val reDownloadedPdfFile = File((pdfReDone.status as DownloadStatus.Completed).localPath)
        assertTrue("Re-downloaded PDF must exist on disk", reDownloadedPdfFile.exists())
        assertEquals(setOf("PDF", "EPUB"), dao.getDownloadedFormatsForBook(book.id).map { it.format }.toSet())

        // Scenario 5: Delete EPUB while PDF remains, then delete last format (PDF) and verify catalog metadata preserved
        val delEpubRes = repo.deleteDownloadedFormat(book.id, "EPUB")
        assertTrue(delEpubRes is DeleteFormatResult.Deleted)
        assertEquals(1, (delEpubRes as DeleteFormatResult.Deleted).remainingFormatsCount)
        assertFalse("EPUB file must be deleted", epubFile.exists())
        assertTrue("PDF file must remain", reDownloadedPdfFile.exists())
        assertEquals("PDF", dao.getDownloadedBook(book.id)?.format)

        val delLastRes = repo.deleteDownloadedFormat(book.id, "PDF")
        assertTrue(delLastRes is DeleteFormatResult.Deleted)
        assertEquals(0, (delLastRes as DeleteFormatResult.Deleted).remainingFormatsCount)
        assertFalse("Last format PDF file must be deleted", reDownloadedPdfFile.exists())
        assertNull("downloaded_books row should be removed when zero formats remain", dao.getDownloadedBook(book.id))

        // Online catalog entry, bookmarks, highlights remain preserved for re-downloading later
        val cached = dao.getCachedBook(book.id)
        assertNotNull("Online catalog metadata must remain in cached_books", cached)
        assertTrue(cached!!.bookJson.contains("calculus.pdf"))
        assertEquals(1, dao.getAllBookmarksOnce().count { it.bookId == book.id })
        assertEquals(1, dao.getAllHighlightsOnce().count { it.bookId == book.id })
      } finally {
        db.close()
      }
    }

  @Test
  fun `scenario 6 - reference-counted deletion keeps shared SHA-256 physical file until last format reference is deleted`() =
    runBlocking {
      val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
      try {
        val dao = db.libraryDao()
        val client = NetworkModule.createOkHttpClient(5, 5, 5)
        val repo = DownloadRepository(context, client, dao, emptyList(), scope)

        val sharedPdfBytes = buildMinimalPdfBytes("Shared SHA256 Edition Content")
        server.dispatcher =
          object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/pdf")
                .setBody(Buffer().write(sharedPdfBytes))
          }

        val opt1 = BookDownloadOption(BookFormat.PDF, server.url("/edition_a.pdf").toString(), "application/pdf", "PDF")
        val opt2 = BookDownloadOption(BookFormat.PDF, server.url("/edition_b.pdf").toString(), "application/pdf", "PDF")
        val bookA = BookItem("shared_book_a", "gutendex", "Gutenberg", ProviderTier.FREE, "Shared Work A", listOf("Author"), downloadOptions = listOf(opt1))
        val bookB = BookItem("shared_book_b", "internet_archive", "Archive.org", ProviderTier.FREE, "Shared Work B", listOf("Author"), downloadOptions = listOf(opt2))

        repo.startDownload(bookA, opt1)
        val doneA = waitForFormatComplete(repo, bookA.id, "PDF")
        val pathA = (doneA.status as DownloadStatus.Completed).localPath

        repo.startDownload(bookB, opt2)
        val doneB = waitForFormatComplete(repo, bookB.id, "PDF")
        val pathB = (doneB.status as DownloadStatus.Completed).localPath

        assertEquals("SHA-256 deduplication should share physical file path", pathA, pathB)
        assertTrue(File(pathA).exists())
        assertEquals(2, dao.countDownloadedFormatsByFilePath(pathA))

        // Delete format from Book A -> physical file MUST stay because Book B still references it
        val resA = repo.deleteDownloadedFormat(bookA.id, "PDF")
        assertTrue(resA is DeleteFormatResult.Deleted)
        assertTrue("Physical file must NOT be deleted while Book B references it", File(pathA).exists())
        assertEquals(1, dao.countDownloadedFormatsByFilePath(pathA))

        // Delete format from Book B -> NOW physical file MUST be deleted (ref count == 0)
        val resB = repo.deleteDownloadedFormat(bookB.id, "PDF")
        assertTrue(resB is DeleteFormatResult.Deleted)
        assertFalse("Physical file must be deleted once last reference is removed", File(pathA).exists())
        assertEquals(0, dao.countDownloadedFormatsByFilePath(pathA))
      } finally {
        db.close()
      }
    }

  @Test
  fun `scenario 7 - blocks format deletion while actively open in ReaderViewModel and allows deletion after closing reader`() =
    runBlocking {
      val container = app.container
      val dao = container.libraryDao
      val repo = container.downloadRepository

      val epubBytes = buildMinimalEpubBytes("Reader Guard Book", "Tester")
      val epubFile = File(context.filesDir, "books/guard_test_book.epub").apply {
        parentFile?.mkdirs()
        writeBytes(epubBytes)
      }
      val pdfBytes = buildMinimalPdfBytes("Reader Guard PDF")
      val pdfFile = File(context.filesDir, "books/guard_test_book.pdf").apply {
        parentFile?.mkdirs()
        writeBytes(pdfBytes)
      }

      val bookId = "reader_guard_book_${System.currentTimeMillis()}"
      try {
        dao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = bookId,
            title = "Reader Guard Title",
            authors = "Tester",
            language = "en",
            providerId = "gutendex",
            providerName = "Gutenberg",
            tier = "FREE",
            format = "EPUB",
            localFilePath = epubFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = epubFile.length(),
            downloadedAt = System.currentTimeMillis(),
          ),
        )
        dao.upsertDownloadedFormat(
          DownloadedBookFormatEntity(
            bookId = bookId,
            format = "EPUB",
            localFilePath = epubFile.absolutePath,
            fileSizeBytes = epubFile.length(),
            downloadedAt = System.currentTimeMillis(),
          ),
        )
        dao.upsertDownloadedFormat(
          DownloadedBookFormatEntity(
            bookId = bookId,
            format = "PDF",
            localFilePath = pdfFile.absolutePath,
            fileSizeBytes = pdfFile.length(),
            downloadedAt = System.currentTimeMillis(),
          ),
        )

        val vmStore = ViewModelStore()
        val fakeBackend =
          object : PdfPageBackend {
            override val pageCount: Int = 1
            override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap =
              Bitmap.createBitmap(targetWidthPx, targetWidthPx, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            override fun close() = Unit
          }
        val factory =
          object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
              ReaderViewModel(
                bookId = bookId,
                container = container,
                pdfEngineFactory = { PdfReaderEngine(fakeBackend, context) },
                preferredFormat = "EPUB",
              ) as T
          }
        val readerVm = ViewModelProvider(vmStore, factory)[ReaderViewModel::class.java]

        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline && readerVm.uiState.value.isLoading) {
          ShadowLooper.idleMainLooper()
          delay(20L)
        }
        assertFalse(readerVm.uiState.value.isLoading)
        assertEquals(BookFormat.EPUB, readerVm.uiState.value.format)

        // Attempt to delete currently open EPUB -> BLOCKED!
        val blocked = repo.deleteDownloadedFormat(bookId, "EPUB")
        assertTrue(blocked is DeleteFormatResult.BlockedInReader)
        assertTrue("Open EPUB file must not be deleted", epubFile.exists())

        // Deleting CLOSED sibling PDF format is ALLOWED even while EPUB is open!
        val delPdfWhileEpubOpen = repo.deleteDownloadedFormat(bookId, "PDF")
        assertTrue(delPdfWhileEpubOpen is DeleteFormatResult.Deleted)
        assertFalse(pdfFile.exists())

        // Close ReaderViewModel via ViewModelStore.clear() -> EPUB can now be deleted cleanly
        vmStore.clear()
        val unblocked = repo.deleteDownloadedFormat(bookId, "EPUB")
        assertTrue(unblocked is DeleteFormatResult.Deleted)
        assertFalse(epubFile.exists())
      } finally {
        runCatching { dao.deleteAllFormatsForBook(bookId) }
        runCatching { dao.deleteDownloadedBook(bookId) }
        runCatching { epubFile.delete() }
        runCatching { pdfFile.delete() }
      }
    }

  @Test
  fun `scenario 8 - storage usage drops immediately and collections, favorites, sessions, and Room consistency remain valid`() =
    runBlocking {
      val container = app.container
      val dao = container.libraryDao
      val collectionsRepo = container.collectionsRepository
      val downloadRepo = container.downloadRepository
      val booksDir = File(context.filesDir, "books").apply { mkdirs() }

      val bookId = "storage_consistency_${System.currentTimeMillis()}"
      val bigPdfFile = File(booksDir, "${bookId}_large.pdf").apply { writeBytes(ByteArray(128 * 1024) { 0x25 }) }
      val smallEpubFile = File(booksDir, "${bookId}_small.epub").apply { writeBytes(buildMinimalEpubBytes("Storage Book", "Author")) }

      try {
        val beforeBytes = collectionsRepo.computeStorageUsage().booksBytes

        val entity =
          DownloadedBookEntity(
            bookId = bookId,
            title = "Storage Consistency Book",
            authors = "Author",
            language = "en",
            providerId = "gutendex",
            providerName = "Gutenberg",
            tier = "FREE",
            format = "PDF",
            localFilePath = bigPdfFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = bigPdfFile.length(),
            downloadedAt = System.currentTimeMillis(),
            isFavorite = true,
          )
        dao.upsertDownloadedBook(entity)
        dao.upsertDownloadedFormat(
          DownloadedBookFormatEntity(
            bookId = bookId,
            format = "PDF",
            localFilePath = bigPdfFile.absolutePath,
            fileSizeBytes = bigPdfFile.length(),
            downloadedAt = System.currentTimeMillis(),
          ),
        )
        dao.upsertDownloadedFormat(
          DownloadedBookFormatEntity(
            bookId = bookId,
            format = "EPUB",
            localFilePath = smallEpubFile.absolutePath,
            fileSizeBytes = smallEpubFile.length(),
            downloadedAt = System.currentTimeMillis(),
          ),
        )

        val colId = collectionsRepo.createCollection("Saved Science")!!
        collectionsRepo.addDownloadedBookToCollection(colId, bookId)
        collectionsRepo.toggleFavorite(BookItem(bookId, "gutendex", "Gutenberg", ProviderTier.FREE, "Storage Consistency Book", listOf("Author")))
        collectionsRepo.logReadingSession(bookId, "Storage Consistency Book", "Author", System.currentTimeMillis() - 5000L, 45, 5, "PDF")

        // Delete PDF format -> verify storage drops by bigPdfFile.length(), EPUB kept, favorite/collection/session intact
        val res = downloadRepo.deleteDownloadedFormat(bookId, "PDF")
        assertTrue(res is DeleteFormatResult.Deleted)
        val afterPdfBytes = collectionsRepo.computeStorageUsage().booksBytes
        assertTrue("Storage must drop by deleted PDF bytes", beforeBytes - afterPdfBytes >= 120 * 1024L)
        assertTrue(dao.isFavorite(bookId))
        assertTrue(dao.getAllCollectionBooksOnce().any { it.collectionId == colId && it.bookId == bookId })
        assertTrue(dao.observeReadingSessions().first().any { it.bookId == bookId })

        // Cleanup collection & remaining format
        downloadRepo.deleteDownloadedFormat(bookId, "EPUB")
        collectionsRepo.deleteCollection(colId)
      } finally {
        runCatching { dao.deleteAllFormatsForBook(bookId) }
        runCatching { dao.deleteDownloadedBook(bookId) }
        runCatching { bigPdfFile.delete() }
        runCatching { smallEpubFile.delete() }
      }
    }

  @Test
  fun `scenario 9a - localized confirmation dialogs in English, Arabic, and French show format, exact file size, and distinct Remove Download CTA`() {
    val target =
      PendingRemoveFormatTarget(
        bookId = "i18n_book",
        bookTitle = "Physics Guide",
        format = "PDF",
        fileSizeBytes = 120L * 1024L,
      )

    // Verify EN, AR, FR string contracts and interactive dialog rendering in Arabic RTL
    assertEquals("Remove Download", EnglishStrings.removeDownloadLabel)
    assertEquals("Delete Book Entirely", EnglishStrings.deleteEntireBookLabel)
    assertEquals("إزالة التنزيل", ArabicStrings.removeDownloadLabel)
    assertEquals("حذف الكتاب بالكامل", ArabicStrings.deleteEntireBookLabel)
    assertEquals("Supprimer le téléchargement", FrenchStrings.removeDownloadLabel)
    assertEquals("Supprimer le livre entier", FrenchStrings.deleteEntireBookLabel)

    var confirmed = false
    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(
          LocalAynoxStrings provides ArabicStrings,
          LocalLayoutDirection provides LayoutDirection.Rtl,
        ) {
          RemoveFormatDownloadDialog(
            target = target,
            onConfirmRemove = { confirmed = true },
            onDismiss = {},
          )
        }
      }
    }

    composeRule.onNodeWithTag("remove_format_dialog").assertIsDisplayed()
    composeRule.onNodeWithText("إزالة تنزيل PDF؟").assertIsDisplayed()
    composeRule.onNodeWithText("120 KB", substring = true).assertIsDisplayed()
    composeRule.onNodeWithTag("confirm_remove_format_btn").performClick()
    assertTrue(confirmed)
  }

  @Test
  fun `scenario 9b - BookDetailScreen shows multiple downloaded formats when downloaded and triggers format-specific delete`() {
    val pdfOpt = BookDownloadOption(BookFormat.PDF, "https://example.org/b.pdf", "application/pdf", "PDF", 2048L)
    val epubOpt = BookDownloadOption(BookFormat.EPUB, "https://example.org/b.epub", "application/epub+zip", "EPUB", 1024L)
    val book =
      BookItem(
        id = "detail_fmt_book",
        providerId = "gutendex",
        providerName = "Gutenberg",
        tier = ProviderTier.FREE,
        title = "Algorithms Handbook",
        authors = listOf("Knuth"),
        downloadOptions = listOf(pdfOpt, epubOpt),
      )
    val downloadedList =
      listOf(
        DownloadedBookFormatEntity("detail_fmt_book", "PDF", "/tmp/a.pdf", 2048L, downloadedAt = 100L),
        DownloadedBookFormatEntity("detail_fmt_book", "EPUB", "/tmp/a.epub", 1024L, downloadedAt = 200L),
      )
    var deletedFormat: String? = null

    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          BookDetailScreen(
            book = book,
            isDownloaded = true,
            isFavorite = false,
            isInQueue = false,
            isInCompare = false,
            matchScore = 90,
            matchReasons = emptyList(),
            similarBooks = emptyList(),
            downloadedIds = setOf(book.id),
            favoriteIds = emptySet(),
            downloadTask = null,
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
            onOpenExternalUrl = {},
            onSelectSubject = {},
            onSearchAuthor = {},
            onOpenSimilarBook = {},
            onToggleSimilarFavorite = {},
            downloadedFormats = downloadedList,
            onDeleteDownloadedFormat = { fmt -> deletedFormat = fmt },
          )
        }
      }
    }

    composeRule.onNodeWithTag("detail_open_format_PDF").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("detail_open_format_EPUB").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("detail_delete_format_PDF").performScrollTo().performClick()
    composeRule.onNodeWithTag("remove_format_dialog").assertIsDisplayed()
    composeRule.onNodeWithTag("confirm_remove_format_btn").performClick()
    assertEquals("PDF", deletedFormat)
  }

  @Test
  fun `scenario 9c - DownloadsScreen and LibraryScreen expose per-format delete flow cleanly`() =
    runBlocking {
      val container = app.container
      val dao = container.libraryDao
      val bookId = "ui_multi_fmt_${System.currentTimeMillis()}"
      val pdfFile = File(context.cacheDir, "${bookId}.pdf").apply { writeBytes(buildMinimalPdfBytes("UI Multi PDF")) }
      val epubFile = File(context.cacheDir, "${bookId}.epub").apply { writeBytes(buildMinimalEpubBytes("UI Multi EPUB", "Author")) }

      try {
        dao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = bookId,
            title = "Multi Format UI Book",
            authors = "UI Author",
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
        dao.upsertDownloadedFormat(
          DownloadedBookFormatEntity(bookId, "PDF", pdfFile.absolutePath, pdfFile.length(), downloadedAt = 100L),
        )
        dao.upsertDownloadedFormat(
          DownloadedBookFormatEntity(bookId, "EPUB", epubFile.absolutePath, epubFile.length(), downloadedAt = 200L),
        )

        val libraryVm = LibraryViewModel(container)

        composeRule.setContent {
          AynoxLibraryTheme {
            CompositionLocalProvider(LocalAynoxStrings provides FrenchStrings) {
              DownloadsScreen(
                viewModel = libraryVm,
                onOpenReader = {},
              )
            }
          }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
          composeRule.onAllNodes(hasTestTag("downloads_delete_format_${bookId}_PDF")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("downloads_delete_format_${bookId}_PDF").performClick()
        composeRule.onNodeWithTag("remove_format_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Supprimer le téléchargement PDF ?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_remove_format_btn").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
          runBlocking { dao.getDownloadedFormat(bookId, "PDF") == null && dao.getDownloadedFormat(bookId, "EPUB") != null }
        }
        assertFalse(pdfFile.exists())
        assertTrue(epubFile.exists())
      } finally {
        runCatching { dao.deleteAllFormatsForBook(bookId) }
        runCatching { dao.deleteDownloadedBook(bookId) }
        runCatching { pdfFile.delete() }
        runCatching { epubFile.delete() }
      }
    }

  @Test
  fun `scenario 9d - LibraryScreen format badges and Manage Downloaded Formats dialog delete single format while preserving other format`() =
    runBlocking {
      val container = app.container
      val dao = container.libraryDao
      val bookId = "lib_ui_fmt_${System.currentTimeMillis()}"
      val pdfFile = File(context.cacheDir, "${bookId}.pdf").apply { writeBytes(buildMinimalPdfBytes("Lib PDF")) }
      val epubFile = File(context.cacheDir, "${bookId}.epub").apply { writeBytes(buildMinimalEpubBytes("Lib EPUB", "Author")) }

      try {
        dao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = bookId,
            title = "Library Formats Test Book",
            authors = "Author",
            language = "en",
            providerId = "gutendex",
            providerName = "Gutenberg",
            tier = "FREE",
            format = "EPUB",
            localFilePath = epubFile.absolutePath,
            coverUrl = null,
            fileSizeBytes = epubFile.length(),
            downloadedAt = System.currentTimeMillis(),
          ),
        )
        dao.upsertDownloadedFormat(
          DownloadedBookFormatEntity(bookId, "PDF", pdfFile.absolutePath, pdfFile.length(), downloadedAt = 100L),
        )
        dao.upsertDownloadedFormat(
          DownloadedBookFormatEntity(bookId, "EPUB", epubFile.absolutePath, epubFile.length(), downloadedAt = 200L),
        )

        val libraryVm = LibraryViewModel(container)

        composeRule.setContent {
          AynoxLibraryTheme {
            CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
              LibraryScreen(
                viewModel = libraryVm,
                onOpenReader = {},
                onOpenBookDetails = {},
              )
            }
          }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
          composeRule.onAllNodes(hasTestTag("book_formats_badge_$bookId")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("book_formats_badge_$bookId").performClick()
        composeRule.onNodeWithTag("manage_formats_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("manage_formats_delete_entire_book_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("library_delete_format_${bookId}_PDF").performScrollTo().performClick()
        composeRule.onNodeWithTag("remove_format_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_remove_format_btn").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
          runBlocking { dao.getDownloadedFormat(bookId, "PDF") == null && dao.getDownloadedFormat(bookId, "EPUB") != null }
        }
        assertFalse(pdfFile.exists())
        assertTrue(epubFile.exists())
      } finally {
        runCatching { dao.deleteAllFormatsForBook(bookId) }
        runCatching { dao.deleteDownloadedBook(bookId) }
        runCatching { pdfFile.delete() }
        runCatching { epubFile.delete() }
      }
    }

  @Test
  fun `Room MIGRATION_10_11 creates downloaded_book_formats and backfills existing downloaded_books cleanly`() {
    val dbName = "mig_10_11_${System.currentTimeMillis()}.db"
    val callback =
      object : SupportSQLiteOpenHelper.Callback(10) {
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
              lastReadAt INTEGER NOT NULL DEFAULT 0,
              currentChapterIndex INTEGER NOT NULL DEFAULT 0,
              currentScrollOffset INTEGER NOT NULL DEFAULT 0,
              currentPdfPage INTEGER NOT NULL DEFAULT 0,
              totalChaptersOrPages INTEGER NOT NULL DEFAULT 1,
              progressPercent REAL NOT NULL DEFAULT 0.0,
              isRtl INTEGER NOT NULL DEFAULT 0,
              subtitle TEXT,
              publisher TEXT,
              isbn TEXT,
              description TEXT,
              subjects TEXT NOT NULL DEFAULT '',
              isFavorite INTEGER NOT NULL DEFAULT 0,
              isImported INTEGER NOT NULL DEFAULT 0,
              fileHash TEXT,
              readingStatus TEXT NOT NULL DEFAULT 'TO_READ',
              sortOrder INTEGER NOT NULL DEFAULT 0,
              hideFromReadingNow INTEGER NOT NULL DEFAULT 0,
              sourceUrl TEXT,
              isDrmProtected INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
          )
          db.execSQL(
            "INSERT INTO downloaded_books (bookId, title, authors, language, providerId, providerName, tier, format, localFilePath, fileSizeBytes, downloadedAt) VALUES ('legacy_b1', 'Legacy Title', 'Author', 'en', 'gutendex', 'Gutenberg', 'FREE', 'pdf', '/tmp/legacy.pdf', 4096, 12345)",
          )
        }

        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
      }
    val helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(callback)
          .build(),
      )
    val db = helper.writableDatabase
    AppDatabase.MIGRATION_10_11.migrate(db)
    db.query("SELECT bookId, format, localFilePath, fileSizeBytes FROM downloaded_book_formats WHERE bookId = 'legacy_b1'").use { cursor ->
      assertTrue(cursor.moveToFirst())
      assertEquals("legacy_b1", cursor.getString(0))
      assertEquals("PDF", cursor.getString(1))
      assertEquals("/tmp/legacy.pdf", cursor.getString(2))
      assertEquals(4096L, cursor.getLong(3))
    }
    db.close()
    helper.close()
    context.deleteDatabase(dbName)
  }

  private suspend fun waitForFormatComplete(
    repo: DownloadRepository,
    bookId: String,
    format: String,
  ) = withTimeout(TimeUnit.SECONDS.toMillis(8)) {
    val key = DownloadRepository.formatTaskKey(bookId, format)
    repo.formatTasks.first { map ->
      val status = map[key]?.status
      if (status is DownloadStatus.Failed) {
        error("Download failed unexpectedly: ${status.message}")
      }
      status is DownloadStatus.Completed
    }[key]!!
  }

  private fun buildMinimalPdfBytes(label: String): ByteArray =
    "%PDF-1.4\n1 0 obj<< /Type /Catalog >>endobj\n% $label\n%%EOF\n".toByteArray(Charsets.UTF_8)

  private fun buildMinimalEpubBytes(title: String, author: String): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zip ->
      zip.putNextEntry(ZipEntry("mimetype"))
      zip.write("application/epub+zip".toByteArray(Charsets.US_ASCII))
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
            <dc:title>$title</dc:title>
            <dc:creator>$author</dc:creator>
            <dc:language>en</dc:language>
          </metadata>
          <manifest>
            <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine>
            <itemref idref="c1"/>
          </spine>
        </package>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zip.closeEntry()

      zip.putNextEntry(ZipEntry("OEBPS/ch1.xhtml"))
      zip.write(
        """
        <html xmlns="http://www.w3.org/1999/xhtml">
          <body>
            <h1>Chapter One</h1>
            <p>Sample content for $title.</p>
          </body>
        </html>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zip.closeEntry()
    }
    return baos.toByteArray()
  }
}
