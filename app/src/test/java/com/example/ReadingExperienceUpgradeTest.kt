package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.os.Looper
import com.example.reader.PdfPageBackend
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.BookFormat
import com.example.core.translation.MlKitTranslationManager
import com.example.core.translation.MlKitTranslatorBackend
import com.example.core.translation.TranslationOutcome
import com.example.data.local.AppDatabase
import com.example.data.local.BookmarkEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.PageTurnStyle
import com.example.data.local.PreferencesStore
import com.example.data.local.ReadingDirectionMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.TranslationVisibilityMode
import com.example.data.repository.ReaderRepository
import com.example.reader.BookPaginationHelper
import com.example.reader.EpubParser
import com.example.reader.PdfReaderEngine
import com.example.reader.ReaderPageSlice
import com.example.reader.ReaderParagraph
import com.example.ui.components.PageCurlPhysics
import com.example.ui.components.PageCurlReaderBox
import com.example.ui.components.ReaderTranslationOverlayPanel
import com.example.ui.components.buildCurlGeometry
import com.example.ui.viewmodel.PendingTranslationScope
import com.example.ui.viewmodel.ReaderOverlayTranslationState
import com.example.ui.viewmodel.ReaderViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class PageCurlAndPaginationUnitTest {

  @Test
  fun `PageCurlPhysics resolves LTR and RTL drags and edge taps accurately`() {
    // LTR: dragging left (-dx) goes to next page (+1); dragging right (+dx) goes previous (-1)
    assertEquals(1, PageCurlPhysics.resolveDragPageDelta(-60f, isRtl = false))
    assertEquals(-1, PageCurlPhysics.resolveDragPageDelta(60f, isRtl = false))
    // LTR edge taps: right edge -> next (+1), left edge -> previous (-1)
    assertEquals(1, PageCurlPhysics.resolveEdgeTapDelta(isLeftEdge = false, isRtl = false))
    assertEquals(-1, PageCurlPhysics.resolveEdgeTapDelta(isLeftEdge = true, isRtl = false))

    // Arabic RTL: dragging right (+dx) advances to next page (+1); dragging left (-dx) goes back (-1)
    assertEquals(1, PageCurlPhysics.resolveDragPageDelta(60f, isRtl = true))
    assertEquals(-1, PageCurlPhysics.resolveDragPageDelta(-60f, isRtl = true))
    // RTL edge taps: left edge -> next (+1), right edge -> previous (-1)
    assertEquals(1, PageCurlPhysics.resolveEdgeTapDelta(isLeftEdge = true, isRtl = true))
    assertEquals(-1, PageCurlPhysics.resolveEdgeTapDelta(isLeftEdge = false, isRtl = true))
  }

  @Test
  fun `PageCurlPhysics progress, commit threshold, and shadow alpha cover flick and drag curves`() {
    val pMid = PageCurlPhysics.computeProgress(360f, widthPx = 1000f)
    assertEquals(0.5f, pMid, 0.02f)
    assertTrue(PageCurlPhysics.computeShadowAlpha(pMid) > 0.35f)
    assertTrue(PageCurlPhysics.shouldCommitTurn(progress = 0.3f, directionalVelocityPxPerSec = 0f))
    assertTrue(PageCurlPhysics.shouldCommitTurn(progress = 0.08f, directionalVelocityPxPerSec = 650f))
    assertFalse(PageCurlPhysics.shouldCommitTurn(progress = 0.1f, directionalVelocityPxPerSec = 100f))
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadingExperienceUpgradeRobolectricTest {

  @Test
  fun `buildCurlGeometry computes valid LTR and RTL fold creases and clip sides`() {
    val ltrForward = buildCurlGeometry(1080f, 1920f, 0.35f, 0.8f, isRtl = false, isForwardTurn = true)
    assertTrue(ltrForward.clipKeepLeftSide)
    assertTrue(ltrForward.creaseStart.x in 400f..900f)

    val rtlForward = buildCurlGeometry(1080f, 1920f, 0.35f, 0.8f, isRtl = true, isForwardTurn = true)
    assertFalse(rtlForward.clipKeepLeftSide)
    assertTrue(rtlForward.creaseStart.x in 150f..650f)
  }

  @Test
  fun `PreferencesStore persists Phase 1 page turn style and Phase 2 translation display and visibility modes`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = PreferencesStore(context)

    store.updateReaderSettings {
      it.copy(
        pageTurnStyle = PageTurnStyle.CURL,
        readingDirectionMode = ReadingDirectionMode.RTL,
        translationDisplayMode = TranslationDisplayMode.BILINGUAL,
        translationVisibilityMode = TranslationVisibilityMode.TRANSLATED_ONLY,
      )
    }

    val loaded = store.readerSettings.first()
    assertEquals(PageTurnStyle.CURL, loaded.pageTurnStyle)
    assertEquals(ReadingDirectionMode.RTL, loaded.readingDirectionMode)
    assertTrue(loaded.forceRtl)
    assertTrue(loaded.isPagedMode)
    assertEquals(TranslationDisplayMode.BILINGUAL, loaded.translationDisplayMode)
    assertEquals(TranslationVisibilityMode.TRANSLATED_ONLY, loaded.translationVisibilityMode)
  }

  @Test
  fun `EPUB pagination restores exact anchor paragraph after simulated rotation and font size change`() = runTest {
    val epubFile = File.createTempFile("anchor_test_", ".epub")
    try {
      epubFile.writeBytes(buildMultiChapterEpubBytes(isArabic = false))
      val doc = EpubParser.parse(epubFile)
      val portraitSlices =
        BookPaginationHelper.paginate(
          document = doc,
          fontSizeSp = 18f,
          lineHeightMultiplier = 1.5f,
          marginDp = 16f,
          viewportWidthDp = 360f,
          viewportHeightDp = 580f,
        )
      assertTrue(portraitSlices.size >= 4)

      val midSlice = portraitSlices[portraitSlices.size / 2]
      val anchorChapter = midSlice.chapterIndex
      val anchorParagraph = midSlice.paragraphs.first().index

      // Rotate to wide landscape and enlarge font
      val landscapeLargerSlices =
        BookPaginationHelper.paginate(
          document = doc,
          fontSizeSp = 24f,
          lineHeightMultiplier = 1.6f,
          marginDp = 20f,
          viewportWidthDp = 760f,
          viewportHeightDp = 360f,
        )
      val restoredPage =
        BookPaginationHelper.findGlobalPageForLocation(
          slices = landscapeLargerSlices,
          chapterIndex = anchorChapter,
          paragraphIndex = anchorParagraph,
        )
      val restoredSlice = landscapeLargerSlices[restoredPage]
      assertEquals(anchorChapter, restoredSlice.chapterIndex)
      assertTrue(restoredSlice.paragraphs.any { it.index == anchorParagraph })
    } finally {
      epubFile.delete()
    }
  }

  @Test
  fun `PdfReaderEngine enforces bounded 2-bitmap cache, width cap, and active page pruning`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fakeBackend =
      object : PdfPageBackend {
        override val pageCount: Int = 4
        override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap =
          Bitmap.createBitmap(targetWidthPx, (targetWidthPx * 1.4f).toInt(), Bitmap.Config.ARGB_8888)
        override fun close() = Unit
      }

    val engine = PdfReaderEngine(fakeBackend, context)
    try {
      assertEquals(4, engine.pageCount)
      assertTrue(engine.maxSafeRenderWidthPx(4000) <= 1180)

      engine.renderPage(0, targetWidthPx = 900)
      engine.getCachedOrRenderNeighbor(1, targetWidthPx = 900)
      assertEquals(2, engine.cachedEntryCount)

      // Render page 2 and neighbor 3: strict 2-entry ceiling must hold
      engine.renderPage(2, targetWidthPx = 900)
      assertTrue(engine.cachedEntryCount <= 2)
      engine.getCachedOrRenderNeighbor(3, targetWidthPx = 900)
      assertTrue(engine.cachedEntryCount <= 2)

      // Pruning after curl settles leaves only the active page bitmap
      engine.pruneCacheToActivePage(activePage = 3, nightInvert = false)
      assertEquals(1, engine.cachedEntryCount)
    } finally {
      engine.close()
    }
  }

  @Test
  fun `MlKitTranslationManager never auto-downloads even when online and only downloads user-approved languages`() = runTest {
    val installed = linkedSetOf("en")
    val downloadCalls = mutableListOf<String>()
    val segmentCalls = AtomicInteger(0)

    val fakeBackend =
      object : MlKitTranslatorBackend {
        override suspend fun getDownloadedLanguageCodes(): Set<String> = installed.toSet()

        override suspend fun downloadModel(langCode: String, requireWifi: Boolean) {
          downloadCalls += langCode
          installed += langCode
        }

        override suspend fun deleteModel(langCode: String) {
          installed -= langCode
        }

        override suspend fun translateSegment(
          text: String,
          sourceLangCode: String,
          targetLangCode: String,
          downloadIfNeeded: Boolean,
        ): String {
          assertFalse("downloadIfNeeded must always remain false", downloadIfNeeded)
          segmentCalls.incrementAndGet()
          return "Traduction: $text"
        }
      }

    val manager = MlKitTranslationManager(fakeBackend)

    // Even with isOnline = true, missing 'fr' pack must NOT auto-download
    val outcome =
      manager.translateText(
        text = "Reading unlocks new perspectives.",
        sourceLangCode = "en",
        targetLangCode = "fr",
        isOnline = true,
      )
    assertTrue(outcome is TranslationOutcome.MissingLanguagePack)
    val missing = outcome as TranslationOutcome.MissingLanguagePack
    assertEquals(listOf("fr"), missing.missingLangCodes)
    assertEquals(30, missing.estimatedTotalMb)
    assertFalse(missing.requiresOnlineToDownload)
    assertTrue("No automatic model download allowed", downloadCalls.isEmpty())
    assertEquals(0, segmentCalls.get())

    // Explicit user approval downloads ONLY 'fr'
    assertTrue(manager.downloadLanguagePair(missing.missingLangCodes).isSuccess)
    assertEquals(listOf("fr"), downloadCalls)

    // Now translation succeeds offline without network
    val translated =
      manager.translateText(
        text = "Reading unlocks new perspectives.",
        sourceLangCode = "en",
        targetLangCode = "fr",
        isOnline = false,
      )
    assertTrue(translated is TranslationOutcome.Success)
    assertEquals("Traduction: Reading unlocks new perspectives.", (translated as TranslationOutcome.Success).translatedText)
  }

  @Test
  fun `Room v4 to v5 migration preserves books, bookmarks, highlights and adds cached_translations`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "aynox_v4_to_v5_${System.nanoTime()}.db"
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    val v4Helper =
      androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
        androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(4) {
              override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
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
                db.execSQL(
                  "INSERT INTO downloaded_books (bookId, title, authors, language, providerId, providerName, tier, format, localFilePath, coverUrl, fileSizeBytes, downloadedAt, lastReadAt, currentChapterIndex, currentScrollOffset, currentPdfPage, totalChaptersOrPages, progressPercent, isRtl, subjects, isFavorite, isImported, readingStatus, sortOrder) VALUES ('bk_4','Safe Book','Author Safe','en','gutendex','Project Gutenberg','FREE','EPUB','/tmp/safe.epub',NULL,4096,1000,2000,2,3,0,12,0.45,0,'',1,0,'READING_NOW',0)",
                )
                db.execSQL("INSERT INTO bookmarks (bookId, chapterIndex, chapterTitle, scrollOffset, pdfPage, snippet, createdAt) VALUES ('bk_4',2,'Chapter 3',3,0,'Preserved bookmark',1000)")
                db.execSQL("INSERT INTO highlights (bookId, chapterIndex, paragraphIndex, pdfPage, selectedText, colorKey, note, createdAt) VALUES ('bk_4',2,3,0,'Preserved highlight','amber','Key note',1000)")
              }

              override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            },
          )
          .build(),
      )
    v4Helper.writableDatabase.close()
    v4Helper.close()

    val db =
      Room.databaseBuilder(context, AppDatabase::class.java, dbName)
        .addMigrations(AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11)
        .allowMainThreadQueries()
        .build()

    val book = db.libraryDao().getDownloadedBook("bk_4")!!
    assertEquals("Safe Book", book.title)
    assertEquals(3, book.currentScrollOffset)
    assertEquals(BookmarkEntity::class, db.libraryDao().observeBookmarks("bk_4").first().first()::class)
    assertEquals("Preserved highlight", db.libraryDao().observeHighlights("bk_4").first().first().selectedText)

    // Verify new cached_translations table works + clears cleanly
    val repo = ReaderRepository(db.libraryDao())
    repo.saveCachedTranslation(
      bookId = "bk_4",
      sourceText = "Knowledge is light.",
      outcome =
        TranslationOutcome.Success(
          translatedText = "العلم نور.",
          sourceLangCode = "en",
          targetLangCode = "ar",
          targetIsRtl = true,
        ),
    )
    assertEquals(1, repo.observeTranslationCacheCount().first())
    assertTrue(repo.observeTranslationCacheBytes().first() > 0L)
    assertEquals("العلم نور.", repo.getCachedTranslation("Knowledge is light.", "en", "ar")?.translatedText)

    repo.clearAllTranslationCache()
    assertEquals(0, repo.observeTranslationCacheCount().first())

    db.close()
    dbFile.delete()
  }

  @Test
  fun `ReaderViewModel translates EPUB page offline from cache and translates selectable PDF page`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    PDFBoxResourceLoader.init(context)
    val container = (context.applicationContext as AynoxApplication).container

    // 1. Test EPUB current-page translation from offline cache + Inline paragraph map population
    val epubFile = File.createTempFile("reader_vm_epub_", ".epub")
    val epubBookId = "vm_epub_test_${System.nanoTime()}"
    try {
      epubFile.writeBytes(buildMultiChapterEpubBytes(isArabic = false))
      container.libraryDao.upsertDownloadedBook(
        DownloadedBookEntity(
          bookId = epubBookId,
          title = "EPUB Test Book",
          authors = "Test Author",
          language = "en",
          providerId = "local",
          providerName = "Local",
          tier = "FREE",
          format = BookFormat.EPUB.name,
          localFilePath = epubFile.absolutePath,
          coverUrl = null,
          fileSizeBytes = epubFile.length(),
          downloadedAt = System.currentTimeMillis(),
          totalChaptersOrPages = 2,
        ),
      )
      container.readerRepository.saveCachedTranslation(
        bookId = epubBookId,
        sourceText = "First visible paragraph.",
        outcome =
          TranslationOutcome.Success(
            translatedText = "الفقرة الأولى المرئية.",
            sourceLangCode = "en",
            targetLangCode = "ar",
            targetIsRtl = true,
          ),
      )
      val epubVm = ReaderViewModel(bookId = epubBookId, container = container)
      var waited = 0
      while (epubVm.uiState.value.isLoading && waited < 60) {
        shadowOf(Looper.getMainLooper()).idle()
        withContext(Dispatchers.Default) { delay(25) }
        waited++
      }
      val slice =
        ReaderPageSlice(
          globalPageIndex = 0,
          chapterIndex = 0,
          chapterTitle = "Chapter 1",
          isFirstPageOfChapter = true,
          pageInChapter = 1,
          totalPagesInChapter = 1,
          isRtl = false,
          paragraphs = listOf(ReaderParagraph(index = 0, text = "First visible paragraph.")),
        )
      epubVm.translateCurrentEpubPage(slice, targetLangOverride = "ar")
      waited = 0
      while (!epubVm.paragraphTranslations.value.containsKey(0 to 0) && waited < 60) {
        shadowOf(Looper.getMainLooper()).idle()
        withContext(Dispatchers.Default) { delay(25) }
        waited++
      }
      val paraResult = epubVm.paragraphTranslations.value[0 to 0]
      assertNotNull(paraResult)
      assertTrue(paraResult!!.fromCache)
      assertEquals("الفقرة الأولى المرئية.", paraResult.translatedText)
    } finally {
      container.libraryDao.deleteDownloadedBook(epubBookId)
      container.readerRepository.clearBookTranslationCache(epubBookId)
      epubFile.delete()
    }

    // 2. Test PDF current-page selectable text extraction & cached offline translation
    val pdfFile = File.createTempFile("reader_vm_pdf_", ".pdf")
    val bookId = "vm_pdf_test_${System.nanoTime()}"
    try {
      createSelectablePdf(pdfFile, listOf("Knowledge illuminates every mind across generations."))
      container.libraryDao.upsertDownloadedBook(
        DownloadedBookEntity(
          bookId = bookId,
          title = "PDF Test Book",
          authors = "Test Author",
          language = "en",
          providerId = "local",
          providerName = "Local",
          tier = "FREE",
          format = BookFormat.PDF.name,
          localFilePath = pdfFile.absolutePath,
          coverUrl = null,
          fileSizeBytes = pdfFile.length(),
          downloadedAt = System.currentTimeMillis(),
          totalChaptersOrPages = 1,
        ),
      )

      container.readerRepository.saveCachedTranslation(
        bookId = bookId,
        sourceText = "Knowledge illuminates every mind across generations.",
        outcome =
          TranslationOutcome.Success(
            translatedText = "المعرفة تنير كل عقل عبر الأجيال.",
            sourceLangCode = "en",
            targetLangCode = "ar",
            targetIsRtl = true,
          ),
      )
      container.preferencesStore.updateAppPreferences { it.copy(translationTargetLangCode = "ar") }

      val fakePdfBackend =
        object : PdfPageBackend {
          override val pageCount: Int = 1
          override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap =
            Bitmap.createBitmap(targetWidthPx, targetWidthPx, Bitmap.Config.ARGB_8888)
          override fun close() = Unit
        }
      val vm =
        ReaderViewModel(
          bookId = bookId,
          container = container,
          pdfEngineFactory = { PdfReaderEngine(fakePdfBackend, context) },
        )
      var waitedPdf = 0
      while (vm.uiState.value.isLoading && waitedPdf < 60) {
        shadowOf(Looper.getMainLooper()).idle()
        withContext(Dispatchers.Default) { delay(25) }
        waitedPdf++
      }
      assertFalse(vm.uiState.value.isLoading)
      assertEquals(1, vm.uiState.value.pdfPageCount)

      vm.translateCurrentPdfPage(targetLangOverride = "ar")
      waitedPdf = 0
      while (vm.overlayTranslation.value.isLoading && waitedPdf < 60) {
        shadowOf(Looper.getMainLooper()).idle()
        withContext(Dispatchers.Default) { delay(25) }
        waitedPdf++
      }
      shadowOf(Looper.getMainLooper()).idle()

      val overlay = vm.overlayTranslation.value
      assertTrue(overlay.isVisible)
      assertTrue(overlay.outcome is TranslationOutcome.Success)
      val ok = overlay.outcome as TranslationOutcome.Success
      assertTrue(ok.fromCache)
      assertTrue(ok.targetIsRtl)
      assertEquals("المعرفة تنير كل عقل عبر الأجيال.", ok.translatedText)
    } finally {
      container.libraryDao.deleteDownloadedBook(bookId)
      container.readerRepository.clearBookTranslationCache(bookId)
      pdfFile.delete()
    }
  }

  private fun createSelectablePdf(file: File, pageTexts: List<String>) {
    PDDocument().use { document ->
      for (text in pageTexts) {
        val page = PDPage()
        document.addPage(page)
        PDPageContentStream(document, page).use { stream ->
          stream.beginText()
          stream.setFont(PDType1Font.HELVETICA, 14f)
          stream.newLineAtOffset(50f, 700f)
          stream.showText(text)
          stream.endText()
        }
      }
      document.save(file)
    }
  }

  private fun buildMultiChapterEpubBytes(isArabic: Boolean): ByteArray {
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
            <dc:title>${if (isArabic) "كتاب عربي" else "Rotation Test Book"}</dc:title>
            <dc:creator>AYNOX Test</dc:creator>
            <dc:language>${if (isArabic) "ar" else "en"}</dc:language>
          </metadata>
          <manifest>
            <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
            <item id="c2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine>
            <itemref idref="c1"/>
            <itemref idref="c2"/>
          </spine>
        </package>
        """.trimIndent().toByteArray(Charsets.UTF_8),
      )
      zip.closeEntry()

      val ch1Body =
        (1..18).joinToString("\n") { idx ->
          "<p>Chapter one paragraph number $idx has substantial reading content to test layout stability across rotation and font scaling.</p>"
        }
      val ch2Body =
        (1..18).joinToString("\n") { idx ->
          "<p>Chapter two paragraph number $idx continues the narrative and validates cross-chapter anchor resolution accurately.</p>"
        }

      zip.putNextEntry(ZipEntry("OEBPS/ch1.xhtml"))
      zip.write("<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>Chapter 1</title></head><body><h1>Chapter 1</h1>$ch1Body</body></html>".toByteArray(Charsets.UTF_8))
      zip.closeEntry()

      zip.putNextEntry(ZipEntry("OEBPS/ch2.xhtml"))
      zip.write("<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>Chapter 2</title></head><body><h1>Chapter 2</h1>$ch2Body</body></html>".toByteArray(Charsets.UTF_8))
      zip.closeEntry()
    }
    return baos.toByteArray()
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadingExperienceUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `PageCurlReaderBox handles LTR and RTL edge taps without blocking center paragraph click`() {
    var page by mutableIntStateOf(1)
    var rtl by mutableStateOf(false)
    var centerClicks by mutableIntStateOf(0)

    composeTestRule.setContent {
      MaterialTheme {
        PageCurlReaderBox(
          pageCount = 4,
          currentPage = page,
          isRtl = rtl,
          curlEnabled = false,
          gesturesEnabled = true,
          paperColor = Color(0xFFFCF9F2),
          isDarkTheme = false,
          onPageChanged = { page = it },
        ) { p ->
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
              text = "Page $p Body",
              modifier = Modifier.testTag("center_para").clickable { centerClicks++ },
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("center_para").performClick()
    assertEquals(1, centerClicks)

    // LTR: tap right edge -> page 2
    composeTestRule.onNodeWithTag("reader_tap_zone_right").performClick()
    composeTestRule.waitForIdle()
    assertEquals(2, page)

    // Switch to Arabic RTL: tap left edge -> Next page (3)!
    rtl = true
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("reader_tap_zone_left").performClick()
    composeTestRule.waitForIdle()
    assertEquals(3, page)
  }

  @Test
  fun `ReaderTranslationOverlayPanel supports visibility modes and explicit pack download approval`() {
    var vis by mutableStateOf(TranslationVisibilityMode.DUAL)
    var overlayState by
      mutableStateOf(
        ReaderOverlayTranslationState(
          isVisible = true,
          title = "Passage Translation (EN → AR)",
          originalText = "Original sample line",
          outcome =
            TranslationOutcome.Success(
              translatedText = "السطر المترجم",
              sourceLangCode = "en",
              targetLangCode = "ar",
              targetIsRtl = true,
              fromCache = true,
            ),
        ),
      )
    var approvedLangs by mutableStateOf<List<String>>(emptyList())

    composeTestRule.setContent {
      MaterialTheme {
        Box(modifier = Modifier.width(600.dp)) {
          ReaderTranslationOverlayPanel(
            state = overlayState,
            displayMode = TranslationDisplayMode.BILINGUAL,
            visibilityMode = vis,
            onVisibilityModeChange = { vis = it },
            onApproveDownloadPacks = { approvedLangs = it },
            onOpenTranslationLanguages = {},
            onCopyTranslated = {},
            onDismiss = { overlayState = overlayState.copy(isVisible = false) },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("reader_translation_overlay").assertIsDisplayed()
    composeTestRule.onNodeWithText("Loaded from offline cache").assertIsDisplayed()
    composeTestRule.onNodeWithText("Original sample line").assertIsDisplayed()
    composeTestRule.onNodeWithText("السطر المترجم").assertIsDisplayed()

    // Toggle to Translated Only -> original hides
    composeTestRule.onNodeWithTag("overlay_vis_translated_only").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Original sample line").assertDoesNotExist()
    composeTestRule.onNodeWithText("السطر المترجم").assertIsDisplayed()

    // Verify MissingLanguagePack renders exact storage size + explicit consent button
    overlayState =
      ReaderOverlayTranslationState(
        isVisible = true,
        title = "Page Translation",
        originalText = "Bonjour",
        pendingScope = PendingTranslationScope.CURRENT_EPUB_PAGE,
        outcome =
          TranslationOutcome.MissingLanguagePack(
            missingLangCodes = listOf("fr"),
            message = "Offline language pack required: French (~30 MB).",
            estimatedTotalMb = 30,
            requiresOnlineToDownload = false,
          ),
      )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("overlay_approve_download_btn").assertIsDisplayed().assertTextContains("30 MB", substring = true)
    composeTestRule.onNodeWithTag("overlay_approve_download_btn").performClick()
    assertEquals(listOf("fr"), approvedLangs)
  }
}
