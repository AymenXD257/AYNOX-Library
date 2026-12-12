package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.network.NetworkModule
import com.example.data.local.AccentTheme
import com.example.data.local.AppDatabase
import com.example.data.local.AppFontChoice
import com.example.data.local.AppearanceMode
import com.example.data.local.PreferencesStore
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderThemeMode
import com.example.data.local.WallpaperPreset
import com.example.data.repository.LibraryCollectionsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UiAndFeaturesUpgradeStage1Test {

  @Test
  fun `Room MIGRATION_5_6 preserves existing collections, books, bookmarks, and adds shelf customization columns`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "aynox_v5_to_v6_${System.nanoTime()}.db"
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    val v5Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(5) {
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

                // Populate real v5 user data prior to v6 upgrade
                db.execSQL(
                  "INSERT INTO downloaded_books (bookId, title, authors, language, providerId, providerName, tier, format, localFilePath, coverUrl, fileSizeBytes, downloadedAt, lastReadAt, currentChapterIndex, currentScrollOffset, currentPdfPage, totalChaptersOrPages, progressPercent, isRtl, subjects, isFavorite, isImported, readingStatus, sortOrder) VALUES ('bk_ar_1','مقدمة ابن خلدون','ابن خلدون','ar','hindawi','Hindawi','FREE','EPUB','/tmp/muqaddimah.epub',NULL,8192,1000,5000,4,12,0,20,0.68,1,'History',1,0,'READING_NOW',0)",
                )
                db.execSQL(
                  "INSERT INTO downloaded_books (bookId, title, authors, language, providerId, providerName, tier, format, localFilePath, coverUrl, fileSizeBytes, downloadedAt, lastReadAt, currentChapterIndex, currentScrollOffset, currentPdfPage, totalChaptersOrPages, progressPercent, isRtl, subjects, isFavorite, isImported, readingStatus, sortOrder) VALUES ('bk_en_2','Clean Code','Robert C. Martin','en','open_library','Open Library','FREE','EPUB','/tmp/cleancode.epub',NULL,4096,2000,3000,1,0,0,10,0.2,0,'Programming',0,0,'READING_NOW',1)",
                )
                db.execSQL("INSERT INTO collections (id, name, createdAt) VALUES (10, 'الجامعة', 1000)")
                db.execSQL("INSERT INTO collection_books (collectionId, bookId, addedAt) VALUES (10, 'bk_ar_1', 1100)")
                db.execSQL("INSERT INTO collection_books (collectionId, bookId, addedAt) VALUES (10, 'bk_en_2', 1200)")
                db.execSQL("INSERT INTO bookmarks (bookId, chapterIndex, chapterTitle, scrollOffset, pdfPage, snippet, createdAt) VALUES ('bk_ar_1', 4, 'الفصل الرابع', 12, 0, 'العمران البشري', 1300)")
                db.execSQL("INSERT INTO reading_sessions (bookId, bookTitle, author, startedAt, durationSeconds, pagesOrChaptersRead, format) VALUES ('bk_ar_1', 'مقدمة ابن خلدون', 'ابن خلدون', 4000, 1800, 12, 'EPUB')")
              }

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            },
          )
          .build(),
      )
    v5Helper.writableDatabase.close()
    v5Helper.close()

    val migrated =
      Room.databaseBuilder(context, AppDatabase::class.java, dbName)
        .addMigrations(AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11)
        .allowMainThreadQueries()
        .build()

    val dao = migrated.libraryDao()
    val book1 = dao.getDownloadedBook("bk_ar_1")!!
    assertEquals("مقدمة ابن خلدون", book1.title)
    assertEquals(0.68f, book1.progressPercent, 0.001f)

    val collections = dao.getCollectionsOnce()
    assertEquals(1, collections.size)
    assertEquals("الجامعة", collections.first().name)
    assertEquals("#7C4DFF", collections.first().colorHex)
    assertEquals("DEFAULT", collections.first().coverPresetId)
    assertNull(collections.first().customCoverPath)

    val links = dao.getAllCollectionBooksOnce().filter { it.collectionId == 10L }
    assertEquals(2, links.size)

    // Verify new shelf update & per-shelf Drag & Drop reorder work cleanly
    val repo = LibraryCollectionsRepository(context, dao, NetworkModule.createMoshi())
    repo.updateCollection(10L, "الجامعة والبحوث", "#3B82F6", "UNIVERSITY", null)
    repo.reorderBooksInCollection(10L, listOf("bk_en_2", "bk_ar_1"))

    val updatedCol = dao.getCollectionById(10L)!!
    assertEquals("الجامعة والبحوث", updatedCol.name)
    assertEquals("#3B82F6", updatedCol.colorHex)
    assertEquals("UNIVERSITY", updatedCol.coverPresetId)

    val reordered = dao.getAllCollectionBooksOnce().filter { it.collectionId == 10L }
    assertEquals(listOf("bk_en_2", "bk_ar_1"), reordered.map { it.bookId })
    assertEquals(1, dao.observeBookmarks("bk_ar_1").first().size)
    assertEquals(1, dao.observeReadingSessions().first().size)

    migrated.close()
    dbFile.delete()
  }

  @Test
  fun `PreferencesStore persists personalization bundle and restores defaults cleanly`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = PreferencesStore(context)

    store.savePersonalizationBundle(
      updatedApp =
        store.getCurrentAppPreferences().copy(
          appearanceMode = AppearanceMode.LIGHT,
          accentTheme = AccentTheme.OCEAN_BLUE,
          appFontChoice = AppFontChoice.AMIRI,
          wallpaperPreset = WallpaperPreset.SUNSET_PEAKS,
          customWallpaperPath = "/data/user/0/com.example/files/wallpapers/custom.jpg",
          profileName = "Aymen",
        ),
      updatedReader =
        store.readerSettings.first().copy(
          fontSizeSp = 22f,
          lineHeightMultiplier = 1.85f,
          marginDp = 28f,
          themeMode = ReaderThemeMode.CUSTOM,
          fontChoice = ReaderFontChoice.ARABIC_AMIRI,
          customBgColorHex = "#1E1B2E",
          customTextColorHex = "#FFF6E5",
        ),
    )

    val savedApp = store.appPreferences.first()
    val savedReader = store.readerSettings.first()
    assertEquals(AppearanceMode.LIGHT, savedApp.appearanceMode)
    assertEquals(AccentTheme.OCEAN_BLUE, savedApp.accentTheme)
    assertEquals(AppFontChoice.AMIRI, savedApp.appFontChoice)
    assertEquals(WallpaperPreset.SUNSET_PEAKS, savedApp.wallpaperPreset)
    assertEquals("/data/user/0/com.example/files/wallpapers/custom.jpg", savedApp.customWallpaperPath)
    assertEquals("Aymen", savedApp.profileName)

    assertEquals(22f, savedReader.fontSizeSp, 0.01f)
    assertEquals(1.85f, savedReader.lineHeightMultiplier, 0.01f)
    assertEquals(28f, savedReader.marginDp, 0.01f)
    assertEquals(ReaderThemeMode.CUSTOM, savedReader.themeMode)
    assertEquals(ReaderFontChoice.ARABIC_AMIRI, savedReader.fontChoice)
    assertEquals("#1E1B2E", savedReader.customBgColorHex)
    assertEquals("#FFF6E5", savedReader.customTextColorHex)

    // Restore Defaults preserves profileName while resetting appearance & reader defaults
    store.restoreDefaultAppearanceAndReaderSettings()

    val restoredApp = store.appPreferences.first()
    val restoredReader = store.readerSettings.first()
    assertEquals(AppearanceMode.DARK, restoredApp.appearanceMode)
    assertEquals(AccentTheme.AYNOX_VIOLET, restoredApp.accentTheme)
    assertEquals(AppFontChoice.PLUS_JAKARTA, restoredApp.appFontChoice)
    assertEquals(WallpaperPreset.NONE, restoredApp.wallpaperPreset)
    assertNull(restoredApp.customWallpaperPath)
    assertEquals("Aymen", restoredApp.profileName)

    assertEquals(18f, restoredReader.fontSizeSp, 0.01f)
    assertEquals(ReaderThemeMode.MIDNIGHT, restoredReader.themeMode)
    assertEquals(ReaderFontChoice.SERIF, restoredReader.fontChoice)
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UiAndFeaturesUpgradeStage2Test {

  @get:org.junit.Rule
  val composeRule = androidx.compose.ui.test.junit4.createComposeRule()

  @Test
  fun `LibraryScreen creates quick starter shelves, edits shelf details, reorders books, and preserves books on delete`() = runTest {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val container = AppContainer(app)
    val dao = container.database.libraryDao()
    val baselineCount = dao.getDownloadedBooksOnce().count { it.bookId !in setOf("s2_b1", "s2_b2") }

    // Insert 2 offline books
    dao.upsertDownloadedBook(
      com.example.data.local.DownloadedBookEntity(
        bookId = "s2_b1",
        title = "مقدمة ابن خلدون",
        authors = "ابن خلدون",
        language = "ar",
        providerId = "hindawi",
        providerName = "Hindawi",
        tier = "FREE",
        format = "EPUB",
        localFilePath = "/tmp/s2_b1.epub",
        coverUrl = null,
        fileSizeBytes = 1024L,
        downloadedAt = 1000L,
        isRtl = true,
      ),
    )
    dao.upsertDownloadedBook(
      com.example.data.local.DownloadedBookEntity(
        bookId = "s2_b2",
        title = "Clean Code",
        authors = "Robert C. Martin",
        language = "en",
        providerId = "open_library",
        providerName = "Open Library",
        tier = "FREE",
        format = "EPUB",
        localFilePath = "/tmp/s2_b2.epub",
        coverUrl = null,
        fileSizeBytes = 2048L,
        downloadedAt = 2000L,
      ),
    )

    // Create a custom shelf with 2 books via repository
    val colId = container.collectionsRepository.createCollection(
      name = "الجامعة",
      colorHex = "#3B82F6",
      coverPresetId = "UNIVERSITY",
    )!!
    container.collectionsRepository.addDownloadedBookToCollection(colId, "s2_b1")
    container.collectionsRepository.addDownloadedBookToCollection(colId, "s2_b2")

    val libraryVm = com.example.ui.viewmodel.LibraryViewModel(container)

    composeRule.setContent {
      com.example.ui.theme.AynoxLibraryTheme {
        androidx.compose.runtime.CompositionLocalProvider(
          com.example.core.i18n.LocalAynoxStrings provides com.example.core.i18n.ArabicStrings,
          androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl,
        ) {
          com.example.ui.screens.LibraryScreen(
            viewModel = libraryVm,
            onOpenReader = {},
            onOpenBookDetails = {},
          )
        }
      }
    }

    // Switch to Collections/Shelves tab
    composeRule.onNode(androidx.compose.ui.test.hasTestTag("library_tab_collections"))
      .performScrollTo()
      .performClick()
    composeRule.waitUntil(timeoutMillis = 5000) {
      composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("shelf_card_$colId")).fetchSemanticsNodes().isNotEmpty()
    }

    // Tap quick template for Programming
    composeRule.onNode(androidx.compose.ui.test.hasTestTag("starter_shelf_programming")).performScrollTo().performClick()
    composeRule.waitUntil(timeoutMillis = 5000) {
      libraryVm.collections.value.any { it.coverPresetId == "PROGRAMMING" }
    }

    // Open shelf card and reorder book 2 up
    composeRule.onNode(androidx.compose.ui.test.hasTestTag("shelf_card_$colId")).performClick()
    composeRule.waitUntil(timeoutMillis = 5000) {
      composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("move_up_s2_b2")).fetchSemanticsNodes().isNotEmpty()
    }

    composeRule.onNode(androidx.compose.ui.test.hasTestTag("move_up_s2_b2")).performClick()
    composeRule.waitUntil(timeoutMillis = 3000) {
      val ordered =
        libraryVm.collectionBooks.value
          .filter { it.collectionId == colId }
          .sortedBy { it.sortOrder }
          .map { it.bookId }
      ordered == listOf("s2_b2", "s2_b1")
    }

    // Delete shelf and confirm downloaded books are preserved
    libraryVm.deleteCollection(colId)
    composeRule.waitUntil(timeoutMillis = 3000) {
      libraryVm.collections.value.none { it.id == colId }
    }
    val afterBooks = dao.getDownloadedBooksOnce()
    assertEquals(baselineCount + 2, afterBooks.size)
    assertTrue(afterBooks.any { it.bookId == "s2_b1" })
    assertTrue(afterBooks.any { it.bookId == "s2_b2" })
  }
}

