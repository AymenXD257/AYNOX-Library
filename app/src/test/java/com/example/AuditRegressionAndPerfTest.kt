package com.example

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.local.LocalConversationRequest
import com.example.core.ai.local.LocalInferenceRuntimeState
import com.example.core.ai.local.LocalLlmBackendFactory
import com.example.core.ai.local.LocalLlmChunk
import com.example.core.ai.local.LocalLlmConversationHandle
import com.example.core.ai.local.LocalLlmEngine
import com.example.core.ai.local.LocalLlmEngineHandle
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.ReaderSettings
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.reader.BookPrintManager
import com.example.reader.EpubParser
import com.example.reader.ParsedBookDocument
import com.example.reader.PlainTextParser
import com.example.reader.ReaderChapter
import com.example.reader.ReaderParagraph
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditRegressionAndPerfTest {

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  @Test
  fun `NetworkModule isSafeHttpUrl allows only http and https with valid hosts`() {
    assertTrue(NetworkModule.isSafeHttpUrl("https://www.gutenberg.org/ebooks/1342"))
    assertTrue(NetworkModule.isSafeHttpUrl("  http://localhost:8080/book.epub  "))
    assertFalse(NetworkModule.isSafeHttpUrl(""))
    assertFalse(NetworkModule.isSafeHttpUrl("   "))
    assertFalse(NetworkModule.isSafeHttpUrl("javascript:alert(1)"))
    assertFalse(NetworkModule.isSafeHttpUrl("file:///etc/passwd"))
    assertFalse(NetworkModule.isSafeHttpUrl("content://media/external/images/1"))
    assertFalse(NetworkModule.isSafeHttpUrl("intent://scan/#Intent;end"))
    assertFalse(NetworkModule.isSafeHttpUrl("ftp://example.org/book.pdf"))
  }

  @Test
  fun `DownloadRepository deleteDownloadedBook preserves shared file while referenced and deletes once last row is removed`() = runTest {
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val dao = db.libraryDao()
    val repo =
      DownloadRepository(
        context = context,
        client = NetworkModule.createOkHttpClient(),
        libraryDao = dao,
        providers = emptyList(),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
      )

    val tmpDir = File(context.filesDir, "shared_del_test_${System.currentTimeMillis()}").apply { mkdirs() }
    val sharedBookFile = File(tmpDir, "shared_book.epub").apply { writeText("PK\u0003\u0004dummy-epub-data") }
    val sharedCoverFile = File(tmpDir, "shared_cover.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
    val sharedCoverUri = Uri.fromFile(sharedCoverFile).toString()

    try {
      val bookA =
        DownloadedBookEntity(
          bookId = "providerA:1",
          title = "Shared Classic A",
          authors = "Author",
          language = "en",
          providerId = "providerA",
          providerName = "Source A",
          tier = "FREE",
          format = "EPUB",
          localFilePath = sharedBookFile.absolutePath,
          coverUrl = sharedCoverUri,
          fileSizeBytes = sharedBookFile.length(),
          downloadedAt = 1000L,
        )
      val bookB =
        bookA.copy(
          bookId = "providerB:1",
          title = "Shared Classic B",
          providerId = "providerB",
          providerName = "Source B",
        )
      dao.upsertDownloadedBook(bookA)
      dao.upsertDownloadedBook(bookB)

      // Deleting Book A MUST NOT destroy Book B's shared file or shared local cover!
      repo.deleteDownloadedBook(bookA)
      assertEquals(1, dao.countDownloadedBooksByFilePath(sharedBookFile.absolutePath))
      assertTrue("Shared book file must survive while second row references it", sharedBookFile.exists())
      assertTrue("Shared cover file must survive while second row references it", sharedCoverFile.exists())

      // Deleting Book B removes the final reference -> both files cleaned up cleanly
      repo.deleteDownloadedBook(bookB)
      assertEquals(0, dao.countDownloadedBooksByFilePath(sharedBookFile.absolutePath))
      assertFalse("Shared book file should be deleted when zero rows remain", sharedBookFile.exists())
      assertFalse("Shared cover file should be deleted when zero rows remain", sharedCoverFile.exists())
    } finally {
      db.close()
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun `DownloadRepository blocks unsafe download URLs and prunes stale temp files safely`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val repo =
      DownloadRepository(
        context = context,
        client = NetworkModule.createOkHttpClient(),
        libraryDao = db.libraryDao(),
        providers = emptyList(),
        scope = scope,
      )
    val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    val oldPart = File(booksDir, "stale_orphan_${System.currentTimeMillis()}.epub.part").apply {
      writeBytes(byteArrayOf(1, 2, 3))
      setLastModified(System.currentTimeMillis() - 10L * 24L * 60L * 60L * 1000L)
    }
    val oldMeta = File(booksDir, "${oldPart.name}.meta").apply {
      writeText("etag=\"123\"")
      setLastModified(System.currentTimeMillis() - 10L * 24L * 60L * 60L * 1000L)
    }
    val freshPart = File(booksDir, "fresh_orphan_${System.currentTimeMillis()}.epub.part").apply {
      writeBytes(byteArrayOf(4, 5, 6))
      setLastModified(System.currentTimeMillis())
    }

    try {
      val book =
        BookItem(
          id = "unsafe_test_1",
          providerId = "gutendex",
          providerName = "Gutenberg",
          tier = ProviderTier.FREE,
          title = "Unsafe URL Test",
          authors = listOf("Tester"),
        )
      repo.startDownload(
        book = book,
        option = BookDownloadOption(BookFormat.EPUB, "file:///etc/passwd", "application/epub+zip", "EPUB"),
      )
      val deadline = System.currentTimeMillis() + 3_000L
      while (System.currentTimeMillis() < deadline && repo.tasks.value[book.id]?.status !is DownloadStatus.Failed) {
        delay(25L)
      }
      val status = repo.tasks.value[book.id]?.status
      assertTrue("Expected Failed status for file:// scheme, was $status", status is DownloadStatus.Failed)

      val removed = repo.pruneStaleTempFiles(maxAgeMs = 7L * 24L * 60L * 60L * 1000L)
      assertTrue("Expected >= 2 stale temp files removed, got $removed", removed >= 2)
      assertFalse(oldPart.exists())
      assertFalse(oldMeta.exists())
      assertTrue("Fresh temp file must be preserved", freshPart.exists())
    } finally {
      freshPart.delete()
      oldPart.delete()
      oldMeta.delete()
      db.close()
    }
  }

  @Test
  fun `AppDatabase migration 1 to 10 preserves records and creates study, AI, and translation indexes`() = runTest {
    val dbName = "migration_v10_test_${System.currentTimeMillis()}.db"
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
    rawDb.execSQL("INSERT INTO downloaded_books VALUES ('legacy_10','Migrated Book','Author','en','gutendex','Gutenberg','FREE','EPUB','/tmp/mig.epub',NULL,1024,100,200,0,0,0,5,0.2,0)")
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

    try {
      assertNotNull(migrated.libraryDao().getDownloadedBook("legacy_10"))
      val sqlDb = migrated.openHelper.writableDatabase
      val indexNames = mutableSetOf<String>()
      sqlDb.query("SELECT name FROM sqlite_master WHERE type = 'index'").use { c ->
        while (c.moveToNext()) {
          indexNames += c.getString(0)
        }
      }
      val expectedIndexes =
        listOf(
          "index_study_summaries_bookId",
          "index_study_quizzes_bookId",
          "index_study_flashcards_bookId",
          "index_study_flashcards_nextReviewAt",
          "index_ai_book_messages_bookId_createdAt",
          "index_cached_translations_bookId",
        )
      expectedIndexes.forEach { expected ->
        assertTrue("Missing v10 index $expected in $indexNames", expected in indexNames)
      }
    } finally {
      migrated.close()
      sqliteFile.delete()
    }
  }

  @Test
  fun `PlainTextParser streams bilingual EN and Arabic RTL files cleanly without OOM`() = runBlocking {
    val file = File(context.cacheDir, "stream_test_${System.currentTimeMillis()}.txt")
    val longSingleBlock = "Z".repeat(3000)
    file.writeText(
      "CHAPTER 1\r\nFirst paragraph line 1.\r\nFirst paragraph line 2.\r\n\r\nالفصل الأول\r\nمقدمة عربية واضحة.\r\n\r\n$longSingleBlock\r\n",
      Charsets.UTF_8,
    )
    try {
      val parsed = PlainTextParser.parse(file, isHtml = false, fallbackTitle = "Stream Book")
      assertTrue(parsed.isRtl)
      val allParagraphs = parsed.chapters.flatMap { it.paragraphs }
      assertTrue(allParagraphs.any { it.text.contains("CHAPTER 1") && it.isHeading })
      assertTrue(allParagraphs.any { it.text.contains("الفصل الأول") && it.isHeading })
      assertTrue(allParagraphs.any { it.text.contains("مقدمة عربية") })
      assertEquals(3000, allParagraphs.sumOf { p -> p.text.count { ch -> ch == 'Z' } })
    } finally {
      file.delete()
    }
  }

  @Test
  fun `EpubParser handles literal percent signs in spine href paths safely`() = runBlocking {
    val epubFile = File(context.cacheDir, "percent_href_${System.currentTimeMillis()}.epub")
    ZipOutputStream(epubFile.outputStream()).use { zos ->
      zos.putNextEntry(ZipEntry("META-INF/container.xml"))
      zos.write(
        """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""
          .toByteArray(),
      )
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
      zos.write(
        """
        <?xml version="1.0" encoding="utf-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>Percent Test Book</dc:title>
            <dc:creator>Audit Author</dc:creator>
            <dc:language>en</dc:language>
          </metadata>
          <manifest>
            <item id="c1" href="Chapter%100.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine>
            <itemref idref="c1"/>
          </spine>
        </package>
        """.trimIndent().toByteArray(),
      )
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("OEBPS/Chapter%100.xhtml"))
      zos.write(
        """<html xmlns="http://www.w3.org/1999/xhtml"><body><h1>Chapter One</h1><p>Percent filename survived cleanly.</p></body></html>"""
          .toByteArray(),
      )
      zos.closeEntry()
    }

    try {
      val doc = EpubParser.parse(epubFile)
      assertEquals("Percent Test Book", doc.title)
      assertTrue(doc.chapters.first().paragraphs.any { it.text.contains("Percent filename survived cleanly") })
    } finally {
      epubFile.delete()
    }
  }

  @Test
  fun `BookPrintManager generates valid justified PDF on API 28 without LineBreaker NoClassDefFoundError`() {
    val doc =
      ParsedBookDocument(
        title = "Bilingual Audit Print",
        author = "Tester",
        language = "ar",
        isRtl = true,
        chapters =
          listOf(
            ReaderChapter(
              index = 0,
              title = "الفصل الأول",
              paragraphs =
                listOf(
                  ReaderParagraph(0, "الفصل الأول", isHeading = true, headingLevel = 1),
                  ReaderParagraph(1, "بسم الله الرحمن الرحيم نص عربي للاختبار مع محاذاة كاملة."),
                  ReaderParagraph(2, "English paragraph with full justification enabled on API 28."),
                ),
              isRtl = true,
            ),
          ),
      )
    val prevSdk = android.os.Build.VERSION.SDK_INT
    try {
      org.robolectric.util.ReflectionHelpers.setStaticField(
        android.os.Build.VERSION::class.java,
        "SDK_INT",
        android.os.Build.VERSION_CODES.P,
      )
      val outApi28 = ByteArrayOutputStream()
      val resultApi28 =
        BookPrintManager.generatePrintablePdfToStream(
          context = context,
          document = doc,
          settings = ReaderSettings(textAlignJustify = true),
          output = outApi28,
        )
      assertTrue("Expected API 28 justified print PDF to succeed: ${resultApi28.exceptionOrNull()}", resultApi28.isSuccess)
      val bytes28 = outApi28.toByteArray()
      assertTrue(bytes28.size > 100)
      assertTrue(String(bytes28, 0, minOf(16, bytes28.size)).startsWith("%PDF-"))
    } finally {
      org.robolectric.util.ReflectionHelpers.setStaticField(
        android.os.Build.VERSION::class.java,
        "SDK_INT",
        prevSdk,
      )
    }

    val outModern = ByteArrayOutputStream()
    val resultModern =
      BookPrintManager.generatePrintablePdfToStream(
        context = context,
        document = doc,
        settings = ReaderSettings(textAlignJustify = true),
        output = outModern,
      )
    assertTrue("Expected modern justified print PDF to succeed: ${resultModern.exceptionOrNull()}", resultModern.isSuccess)
    val bytesModern = outModern.toByteArray()
    assertTrue(bytesModern.size > 100)
    assertTrue(String(bytesModern, 0, minOf(16, bytesModern.size)).startsWith("%PDF-"))
  }

  @Test
  fun `LocalLlmEngine unloadIfIdle closes idle engine and skips when RUNNING`() = runBlocking {
    val tmpDir = File(context.cacheDir, "llm_unload_${System.currentTimeMillis()}").apply { mkdirs() }
    val modelFile = File(tmpDir, "Qwen3-0.6B_idle.litertlm").apply { writeBytes(ByteArray(1024) { 1 }) }
    val engineClosed = AtomicBoolean(false)
    val convClosed = AtomicBoolean(false)

    val fakeFactory =
      object : LocalLlmBackendFactory {
        override fun createEngine(modelPath: String, maxNumTokens: Int, cacheDir: String): LocalLlmEngineHandle =
          object : LocalLlmEngineHandle {
            override fun initialize() = Unit

            override fun createConversation(request: LocalConversationRequest): LocalLlmConversationHandle =
              object : LocalLlmConversationHandle {
                override fun isAlive(): Boolean = true
                override fun cancelProcess() = Unit
                override fun sendMessageStream(userMessage: String): Flow<LocalLlmChunk> =
                  flow {
                    delay(120L)
                    emit(LocalLlmChunk(text = "Done"))
                  }
                override fun close() {
                  convClosed.set(true)
                }
              }

            override fun close() {
              engineClosed.set(true)
            }
          }
      }

    val engine = LocalLlmEngine(context, fakeFactory)
    try {
      // 1. Prepare model -> READY -> unloadIfIdle() MUST unload cleanly
      assertTrue(engine.prepareModel("qwen3_0_6b_int4", "Qwen3", modelFile.absolutePath, 1024).isSuccess)
      assertEquals(LocalInferenceRuntimeState.READY, engine.status.value.state)
      engine.unloadIfIdle()
      assertTrue("unloadIfIdle must close active engine when READY", engineClosed.get())
      assertEquals(LocalInferenceRuntimeState.NO_MODEL_SELECTED, engine.status.value.state)

      // 2. Active RUNNING generation must NOT be closed by unloadIfIdle()
      engineClosed.set(false)
      val job =
        launch {
          engine.streamCompletion(
            modelId = "qwen3_0_6b_int4",
            modelName = "Qwen3",
            modelPath = modelFile.absolutePath,
            minRamMb = 1024,
            systemInstruction = "Sys",
            userPrompt = "Hi",
          ).toList()
        }
      delay(30L)
      engine.unloadIfIdle()
      assertFalse("unloadIfIdle must NOT kill RUNNING inference", engineClosed.get())
      job.join()
    } finally {
      engine.close()
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun `PERF_AUDIT cold AppContainer init and APK size check`() {
    val startNs = System.nanoTime()
    val app = context.applicationContext as Application
    val freshContainer = AppContainer(app)
    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
    println("PERF_AUDIT AppContainer cold init: ${elapsedMs}ms")
    assertFalse("LocalLlmEngine must stay lazy on cold AppContainer init", freshContainer.isLocalLlmInitialized())

    val beforeApk = File("/app/applet/.build-outputs/app-debug.apk").takeIf { it.exists() }
      ?: File("../.build-outputs/app-debug.apk").takeIf { it.exists() }
    val currentApk = File("build/outputs/apk/debug/app-debug.apk").takeIf { it.exists() }
      ?: File("app/build/outputs/apk/debug/app-debug.apk").takeIf { it.exists() }
    println("APK_SIZE before=${beforeApk?.length() ?: -1L} bytes, current=${currentApk?.length() ?: -1L} bytes")
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
  }
}
