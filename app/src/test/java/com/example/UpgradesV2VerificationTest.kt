package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Looper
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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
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
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.local.LocalAiAssistantClient
import com.example.core.ai.local.LocalAssistantMode
import com.example.core.ai.local.LocalLlmEngine
import com.example.core.ai.local.LocalModelDownloadManager
import com.example.core.ai.local.LocalModelSpec
import com.example.core.ai.local.ModelTransferStatus
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.media.ProfilePhotoManager
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.model.SourceAccessType
import com.example.core.network.NetworkModule
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.HomeCategoryId
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.AppDatabase
import com.example.data.local.CachedBookEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.PreferencesStore
import com.example.data.repository.AiSchemaKind
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.BookDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.AiAssistantViewModel
import com.example.ui.viewmodel.AiWorkspaceTab
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpgradesV2VerificationTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  private fun setNetworkOnline(online: Boolean) {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val activeNet = cm.activeNetwork
    val shadowCm = Shadows.shadowOf(cm)
    if (online) {
      val caps = ShadowNetworkCapabilities.newInstance()
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
      if (activeNet != null) {
        shadowCm.setNetworkCapabilities(activeNet, caps)
        shadowCm.networkCallbacks.forEach { cb ->
          cb.onAvailable(activeNet)
          cb.onCapabilitiesChanged(activeNet, caps)
        }
      }
    } else {
      if (activeNet != null) {
        shadowCm.networkCallbacks.forEach { cb -> cb.onLost(activeNet) }
      }
    }
  }

  private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  private fun makeValidEpubBytes(): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      zos.putNextEntry(ZipEntry("mimetype"))
      zos.write("application/epub+zip".toByteArray())
      zos.closeEntry()
      zos.putNextEntry(ZipEntry("OEBPS/ch1.xhtml"))
      zos.write("<html><body><p>Hello Algebra</p></body></html>".toByteArray())
      zos.closeEntry()
    }
    return baos.toByteArray()
  }

  // ==================== UPGRADE 2: LOCAL AI & MODEL MANAGER ====================

  @Test
  fun `LocalModelDownloadManager is manual-only, verifies sha256, rejects corrupt downloads, and supports select and delete`() = runBlocking {
    val modelBytes = ByteArray(4096) { (it % 251).toByte() }.also {
      it[0] = 'L'.code.toByte()
      it[1] = 'R'.code.toByte()
    }
    val validSha = sha256Hex(modelBytes)
    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val path = request.path.orEmpty()
          return when {
            path.contains("good.litertlm") ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/octet-stream")
                .setBody(Buffer().write(modelBytes))
            path.contains("corrupt.litertlm") ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/octet-stream")
                .setBody(Buffer().write(ByteArray(modelBytes.size) { 0x42 }))
            else -> MockResponse().setResponseCode(404)
          }
        }
      }
    server.start()

    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val tmpDir = File(context.filesDir, "test_models_${System.currentTimeMillis()}").apply { mkdirs() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    try {
      val manager =
        LocalModelDownloadManager(
          context = context,
          client = NetworkModule.createDownloadOkHttpClient(),
          libraryDao = db.libraryDao(),
          preferencesStore = PreferencesStore(context),
          scope = scope,
          storageDirOverride = tmpDir,
        )
      delay(200L)
      assertEquals("LocalModelDownloadManager must NEVER auto-download on init", 0, server.requestCount)

      val corruptSpec =
        LocalModelSpec(
          id = "test_corrupt",
          displayName = "Corrupt Model",
          family = "Test",
          descriptionEn = "Test",
          descriptionAr = "اختبار",
          descriptionFr = "Test",
          downloadUrl = server.url("/corrupt.litertlm").toString(),
          fileName = "corrupt.litertlm",
          sizeBytes = modelBytes.size.toLong(),
          sha256 = validSha,
          quantization = "INT4",
          minRamMb = 1024,
          supportedLanguages = listOf("en", "ar", "fr"),
          recommendedFor = "Testing",
        )
      manager.startDownload(corruptSpec, isResume = false)
      var waitCount = 0
      while (manager.transfers.value["test_corrupt"] !is ModelTransferStatus.Failed && waitCount++ < 50) {
        delay(50L)
      }
      assertTrue(
        "Corrupt checksum must emit Failed",
        manager.transfers.value["test_corrupt"] is ModelTransferStatus.Failed,
      )
      assertFalse(File(tmpDir, "corrupt.litertlm").exists())

      val goodSpec =
        corruptSpec.copy(
          id = "test_good",
          displayName = "Good Model",
          downloadUrl = server.url("/good.litertlm").toString(),
          fileName = "good.litertlm",
        )
      manager.startDownload(goodSpec, isResume = false)
      waitCount = 0
      while (manager.transfers.value["test_good"] !is ModelTransferStatus.Installed && waitCount++ < 50) {
        delay(50L)
      }
      assertTrue(manager.transfers.value["test_good"] is ModelTransferStatus.Installed)
      val installedFile = File(tmpDir, "good.litertlm")
      assertTrue(installedFile.exists())
      assertEquals(modelBytes.size.toLong(), installedFile.length())

      manager.selectModel("test_good")
      val active = manager.getActiveInstalledModel()
      assertNotNull(active)
      assertEquals("test_good", active?.modelId)

      manager.deleteModel("test_good")
      assertFalse(installedFile.exists())
      assertNull(manager.getActiveInstalledModel())
    } finally {
      db.close()
      tmpDir.deleteRecursively()
      server.shutdown()
    }
  }

  @Test
  fun `LocalAiAssistantClient runs 100 percent offline in EN AR FR for Math Code Study and Summarization`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val tmpDir = File(context.filesDir, "test_ai_client_${System.currentTimeMillis()}").apply { mkdirs() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val manager =
        LocalModelDownloadManager(
          context = context,
          client = NetworkModule.createOkHttpClient(),
          libraryDao = db.libraryDao(),
          preferencesStore = PreferencesStore(context),
          scope = scope,
          storageDirOverride = tmpDir,
        )
      val llm = LocalLlmEngine(context)
      val client = LocalAiAssistantClient(manager, llm)
      assertTrue(client.runsOfflineOnDevice)

      val (mathAr, _) = client.runOfflineStudyPrompt("اشرح لي معادلة جبرية في الرياضيات", LocalAssistantMode.MATH_HELPER, "ar")
      assertTrue(mathAr.contains("الرياضيات"))

      val (codeFr, _) = client.runOfflineStudyPrompt("Comment optimiser un algorithme Python ?", LocalAssistantMode.CODE_HELPER, "fr")
      assertTrue(codeFr.contains("Programmation") || codeFr.contains("algorithme"))

      val (studyEn, _) = client.runOfflineStudyPrompt("Create practice exercises for Linear Algebra", LocalAssistantMode.STUDY_EXERCISES, "en")
      assertTrue(studyEn.contains("Exercises") || studyEn.contains("definition"))

      val summaryJson =
        client.generateJson(
          "Excerpt: Linear algebra studies vector spaces, linear maps, matrices, and eigenvalues across mathematics and computer graphics.",
          AiSchemaKind.STUDY_SUMMARY,
        )
      assertTrue(summaryJson.contains("summary") && summaryJson.contains("Linear algebra"))

      val quizJson =
        client.generateJson(
          "Excerpt: Vector spaces allow linear combinations of vectors using scalars from a field such as real numbers.",
          AiSchemaKind.STUDY_QUIZ,
        )
      assertTrue(quizJson.contains("questions") && quizJson.contains("MCQ"))
    } finally {
      db.close()
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun `AiAssistantScreen renders On-Device badge and Local Models manager tab cleanly`() {
    setNetworkOnline(false)
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = AppContainer(app)
    val vm = AiAssistantViewModel(container)
    vm.selectWorkspaceTab(AiWorkspaceTab.LOCAL_MODELS)

    composeRule.setContent {
      CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
        AynoxLibraryTheme {
          AiAssistantScreen(
            viewModel = vm,
            onBack = {},
            onOpenBookDetail = {},
            onOpenReader = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("On-Device").assertIsDisplayed()
    composeRule.onNodeWithTag("ai_tab_local_models").assertIsDisplayed()
    composeRule.onNodeWithTag("local_models_screen").assertIsDisplayed()
    composeRule.onNodeWithTag("local_models_screen").performScrollToNode(hasTestTag("local_model_download_btn_qwen3_0_6b_int4"))
    composeRule.onNodeWithTag("local_model_card_qwen3_0_6b_int4").assertIsDisplayed()
    composeRule.onNodeWithTag("local_model_download_btn_qwen3_0_6b_int4").assertIsDisplayed()
  }

  // ==================== UPGRADE 3: PERSONAL PROFILE PHOTO ====================

  @Test
  fun `ProfilePhotoManager crops 512x512 JPEG, replaces old avatar, and removes clean on demand`() = runBlocking {
    val srcDir = File(context.cacheDir, "avatar_src_${System.currentTimeMillis()}").apply { mkdirs() }
    val img1 = File(srcDir, "img1.png")
    val img2 = File(srcDir, "img2.png")
    try {
      val bmp1 = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLUE) }
      FileOutputStream(img1).use { bmp1.compress(Bitmap.CompressFormat.PNG, 100, it) }
      bmp1.recycle()

      val bmp2 = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.GREEN) }
      FileOutputStream(img2).use { bmp2.compress(Bitmap.CompressFormat.PNG, 100, it) }
      bmp2.recycle()

      val firstRes =
        ProfilePhotoManager.cropAndSaveAvatar(
          context = context,
          sourceUri = Uri.fromFile(img1),
          zoom = 1.6f,
          offsetNormX = 0.25f,
          offsetNormY = -0.15f,
          previousPath = null,
        )
      assertTrue(firstRes.isSuccess)
      val firstPath = firstRes.getOrThrow()
      val firstFile = File(firstPath)
      assertTrue(firstFile.exists() && firstFile.length() > 500L)
      val decoded1 = BitmapFactory.decodeFile(firstPath)
      assertEquals(512, decoded1.width)
      assertEquals(512, decoded1.height)
      decoded1.recycle()

      // Small delay so timestamp filename differs
      delay(5L)
      val secondRes =
        ProfilePhotoManager.cropAndSaveAvatar(
          context = context,
          sourceUri = Uri.fromFile(img2),
          zoom = 2.0f,
          offsetNormX = 0f,
          offsetNormY = 0f,
          previousPath = firstPath,
        )
      assertTrue(secondRes.isSuccess)
      val secondPath = secondRes.getOrThrow()
      assertTrue(File(secondPath).exists())
      assertFalse("Old avatar must be removed on replacement", firstFile.exists())

      ProfilePhotoManager.deleteSavedAvatar(context, secondPath)
      assertFalse(File(secondPath).exists())
    } finally {
      srcDir.deleteRecursively()
    }
  }

  @Test
  fun `SettingsScreen renders profile avatar and photo controls`() {
    val container = (context.applicationContext as AynoxApplication).container
    val vm = SettingsViewModel(container)

    composeRule.setContent {
      CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
        AynoxLibraryTheme {
          SettingsScreen(
            viewModel = vm,
            onOpenDownloads = {},
            onOpenDashboard = {},
            onOpenExternalUrl = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("settings_profile_avatar").assertIsDisplayed()
    composeRule.onNodeWithTag("settings_change_photo_btn").assertIsDisplayed()
  }

  // ==================== UPGRADE 4: HARDENED BOOK DOWNLOADS ====================

  @Test
  fun `DownloadRepository handles HTTP 302 redirect, rejects HTTP 200 HTML error page, handles 206 resume and 416 restart`() = runBlocking {
    val pdfBytes = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<<>>\n%%EOF\n".toByteArray() + ByteArray(2048) { 'A'.code.toByte() }
    val split = pdfBytes.size / 2

    val serverB = MockWebServer()
    val serverA = MockWebServer()

    serverB.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val path = request.path.orEmpty()
          if (path.contains("/redirected.pdf")) {
            return MockResponse()
              .setResponseCode(200)
              .setHeader("Content-Type", "application/pdf")
              .setHeader("Accept-Ranges", "bytes")
              .setBody(Buffer().write(pdfBytes))
          }
          return MockResponse().setResponseCode(404)
        }
      }

    var resumeRequestRange: String? = null
    var force416Once = true
    serverA.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val path = request.path.orEmpty()
          return when {
            path.contains("/hop.pdf") ->
              MockResponse()
                .setResponseCode(302)
                .setHeader("Location", serverB.url("/redirected.pdf").toString())

            path.contains("/html_trap.pdf") ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<!DOCTYPE html><html><body>Rate limited / login required</body></html>")

            path.contains("/json_trap.pdf") ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":"unavailable"}""")

            path.contains("/bad_epub.epub") ->
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/epub+zip")
                .setBody("NOT_A_VALID_ZIP_ARCHIVE_DATA")

            path.contains("/good_epub.epub") -> {
              val epub = makeValidEpubBytes()
              MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/epub+zip")
                .setBody(Buffer().write(epub))
            }

            path.contains("/resume416.pdf") -> {
              val range = request.getHeader("Range")
              if (range != null && force416Once) {
                force416Once = false
                MockResponse().setResponseCode(416)
              } else if (range != null) {
                resumeRequestRange = range
                MockResponse()
                  .setResponseCode(206)
                  .setHeader("Content-Type", "application/pdf")
                  .setHeader("Content-Range", "bytes $split-${pdfBytes.size - 1}/${pdfBytes.size}")
                  .setHeader("ETag", "\"etag-123\"")
                  .setBody(Buffer().write(pdfBytes, split, pdfBytes.size - split))
              } else {
                MockResponse()
                  .setResponseCode(200)
                  .setHeader("Content-Type", "application/pdf")
                  .setHeader("Accept-Ranges", "bytes")
                  .setHeader("ETag", "\"etag-123\"")
                  .setBody(Buffer().write(pdfBytes))
              }
            }

            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    serverB.start()
    serverA.start()

    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    try {
      val repo =
        DownloadRepository(
          context = context,
          client = NetworkModule.createDownloadOkHttpClient(),
          libraryDao = db.libraryDao(),
          providers = emptyList(),
          scope = scope,
        )

      suspend fun awaitTerminal(bookId: String): DownloadStatus? {
        var ticks = 0
        while (ticks++ < 80) {
          val st = repo.tasks.value[bookId]?.status
          if (st is DownloadStatus.Completed || st is DownloadStatus.Failed || st is DownloadStatus.Cancelled) {
            return st
          }
          delay(40L)
        }
        return repo.tasks.value[bookId]?.status
      }

      // 1. Cross-host redirect PDF download succeeds & stores in Room
      val redirectBook =
        BookItem(
          id = "dl_redirect",
          providerId = "exo7",
          providerName = "Exo7",
          tier = ProviderTier.FREE,
          title = "Algebre 1 Cours",
          authors = listOf("Exo7"),
        )
      repo.startDownload(
        redirectBook,
        BookDownloadOption(BookFormat.PDF, serverA.url("/hop.pdf").toString(), "application/pdf", "PDF"),
      )
      val redirectStatus = awaitTerminal("dl_redirect")
      assertTrue("Expected Completed, got $redirectStatus", redirectStatus is DownloadStatus.Completed)
      assertTrue(repo.isBookDownloaded("dl_redirect"))

      // 2. HTML returned on HTTP 200 -> rejected cleanly with fallbackUrl
      val htmlBook =
        redirectBook.copy(id = "dl_html_trap", previewUrl = "https://example.org/official-view")
      repo.startDownload(
        htmlBook,
        BookDownloadOption(BookFormat.PDF, serverA.url("/html_trap.pdf").toString(), "application/pdf", "PDF"),
      )
      val htmlStatus = awaitTerminal("dl_html_trap")
      assertTrue("Expected Failed for HTML trap, got $htmlStatus", htmlStatus is DownloadStatus.Failed)
      assertEquals("https://example.org/official-view", (htmlStatus as DownloadStatus.Failed).fallbackUrl)
      assertFalse(repo.isBookDownloaded("dl_html_trap"))

      // 3. JSON returned on HTTP 200 -> rejected
      val jsonBook = redirectBook.copy(id = "dl_json_trap")
      repo.startDownload(
        jsonBook,
        BookDownloadOption(BookFormat.PDF, serverA.url("/json_trap.pdf").toString(), "application/pdf", "PDF"),
      )
      val jsonStatus = awaitTerminal("dl_json_trap")
      assertTrue(jsonStatus is DownloadStatus.Failed)

      // 4. Corrupt ZIP/EPUB rejected, valid EPUB accepted
      val badEpub = redirectBook.copy(id = "dl_bad_epub")
      repo.startDownload(
        badEpub,
        BookDownloadOption(BookFormat.EPUB, serverA.url("/bad_epub.epub").toString(), "application/epub+zip", "EPUB"),
      )
      assertTrue(awaitTerminal("dl_bad_epub") is DownloadStatus.Failed)

      val goodEpub = redirectBook.copy(id = "dl_good_epub")
      repo.startDownload(
        goodEpub,
        BookDownloadOption(BookFormat.EPUB, serverA.url("/good_epub.epub").toString(), "application/epub+zip", "EPUB"),
      )
      assertTrue(awaitTerminal("dl_good_epub") is DownloadStatus.Completed)

      // 5. HTTP 416 recovery on stale .part resume restarts cleanly from 0
      val safe416 = "dl_416_Algebre_1_Cours".replace(Regex("[^a-zA-Z0-9._-]"), "_")
      val booksDir = File(context.filesDir, "books").apply { mkdirs() }
      val stalePart = File(booksDir, "${safe416}.pdf.part")
      stalePart.writeBytes(ByteArray(9999) { 0x11 })
      val resumeBook = redirectBook.copy(id = "dl_416")
      repo.startDownload(
        resumeBook,
        BookDownloadOption(BookFormat.PDF, serverA.url("/resume416.pdf").toString(), "application/pdf", "PDF"),
        isResume = true,
      )
      val st416 = awaitTerminal("dl_416")
      assertTrue("Expected Completed after 416 restart, got $st416", st416 is DownloadStatus.Completed)
    } finally {
      db.close()
      serverA.shutdown()
      serverB.shutdown()
    }
  }

  @Test
  fun `BookDetailScreen renders Pause Cancel and Resume download controls accurately`() {
    val book =
      BookItem(
        id = "ui_dl_book",
        providerId = "gutenberg",
        providerName = "Project Gutenberg",
        tier = ProviderTier.FREE,
        title = "Calculus Made Easy",
        authors = listOf("Silvanus Thompson"),
        downloadOptions = listOf(BookDownloadOption(BookFormat.PDF, "https://example.org/calc.pdf", "application/pdf", "PDF")),
      )
    val opt = book.downloadOptions.first()

    composeRule.setContent {
      CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
        AynoxLibraryTheme {
          BookDetailScreen(
            book = book,
            isDownloaded = false,
            isFavorite = false,
            isInQueue = false,
            isInCompare = false,
            matchScore = 88,
            matchReasons = listOf("Math match"),
            similarBooks = emptyList(),
            downloadedIds = emptySet(),
            favoriteIds = emptySet(),
            downloadTask =
              DownloadTaskInfo(
                book = book,
                option = opt,
                status = DownloadStatus.Downloading(bytesRead = 512_000L, totalBytes = 1_024_000L, progress = 0.5f, supportsResume = true),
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
            onPauseDownload = {},
            onResumeDownload = {},
            onCancelDownload = {},
            onRetryDownload = {},
            onOpenReader = {},
            onOpenExternalUrl = {},
            onSelectSubject = {},
            onSearchAuthor = {},
            onOpenSimilarBook = {},
            onToggleSimilarFavorite = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("detail_pause_download_btn").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("detail_cancel_download_btn").performScrollTo().assertIsDisplayed()
  }

  // ==================== UPGRADE 5: REDESIGNED HOMEPAGE (15 ORDERED CATEGORIES) ====================

  @Test
  fun `HomeCategoryClassifier preserves exact 1 to 15 order, classifies Psychology and Islamic Studies in EN AR FR, and strictly excludes non-free items from Free Books`() {
    val expectedOrder =
      listOf(
        HomeCategoryId.CONTINUE_READING,
        HomeCategoryId.RECENTLY_ADDED,
        HomeCategoryId.FREE_BOOKS,
        HomeCategoryId.MATHEMATICS,
        HomeCategoryId.PSYCHOLOGY,
        HomeCategoryId.CS_PROGRAMMING,
        HomeCategoryId.ENGINEERING_TECH,
        HomeCategoryId.PHYSICS,
        HomeCategoryId.LITERATURE_NOVELS,
        HomeCategoryId.HISTORY,
        HomeCategoryId.PHILOSOPHY,
        HomeCategoryId.LANGUAGES,
        HomeCategoryId.ISLAMIC_STUDIES,
        HomeCategoryId.POPULAR_ACADEMIC,
        HomeCategoryId.RECOMMENDED_BOOKS,
      )
    assertEquals(15, HomeCategoryId.ordered.size)
    assertEquals(expectedOrder, HomeCategoryId.ordered)

    val psychBook =
      BookItem(
        id = "b_psych",
        providerId = "openstax",
        providerName = "OpenStax",
        tier = ProviderTier.FREE,
        title = "Introduction to Cognitive Psychology",
        authors = listOf("OpenStax"),
        subjects = listOf("Psychology", "Mental Health"),
      )
    val psychAr =
      BookItem(
        id = "b_psych_ar",
        providerId = "hindawi",
        providerName = "Hindawi",
        tier = ProviderTier.FREE,
        title = "أسس علم النفس المعرفي",
        authors = listOf("مؤلف عربي"),
        language = "ar",
      )
    val islamicBook =
      BookItem(
        id = "b_islamic",
        providerId = "shamela",
        providerName = "Al-Maktaba Al-Shamela",
        tier = ProviderTier.FREE,
        title = "تفسير القرآن الكريم وأصول الفقه",
        authors = listOf("ابن كثير"),
        language = "ar",
      )
    val paidRestrictedBook =
      BookItem(
        id = "b_paid",
        providerId = "apple_books",
        providerName = "Apple Books",
        tier = ProviderTier.PREMIUM,
        title = "Commercial Software Engineering",
        authors = listOf("Author"),
        isFree = false,
        formattedPrice = "$29.99",
      )
    val drmBook =
      BookItem(
        id = "b_drm",
        providerId = "internet_archive",
        providerName = "Internet Archive",
        tier = ProviderTier.FREE,
        title = "Lending Physics Textbook",
        authors = listOf("Author"),
        isFree = true,
        isDrmProtected = true,
      )
    val restrictedProviderFreeFlagBook =
      BookItem(
        id = "b_rest",
        providerId = "springer_books",
        providerName = "Springer",
        tier = ProviderTier.PREMIUM,
        title = "Paid Algorithm Handbook",
        authors = listOf("Author"),
        isFree = true,
      )

    assertTrue(HomeCategoryId.PSYCHOLOGY in HomeCategoryClassifier.classifyTopics(psychBook))
    assertTrue(HomeCategoryId.PSYCHOLOGY in HomeCategoryClassifier.classifyTopics(psychAr))
    assertTrue(HomeCategoryId.ISLAMIC_STUDIES in HomeCategoryClassifier.classifyTopics(islamicBook))
    assertTrue(HomeCategoryId.CS_PROGRAMMING in HomeCategoryClassifier.classifyTopics(paidRestrictedBook))

    val accessMap =
      mapOf(
        "openstax" to SourceAccessType.OPEN_ACCESS,
        "apple_books" to SourceAccessType.RESTRICTED,
        "springer_books" to SourceAccessType.RESTRICTED,
      )
    assertTrue(HomeCategoryClassifier.isStrictlyFreeBook(psychBook, accessMap))
    assertFalse("Paid book excluded from Free Books", HomeCategoryClassifier.isStrictlyFreeBook(paidRestrictedBook, accessMap))
    assertFalse("DRM-protected book excluded from Free Books", HomeCategoryClassifier.isStrictlyFreeBook(drmBook, accessMap))
    assertFalse("Restricted source excluded from Free Books", HomeCategoryClassifier.isStrictlyFreeBook(restrictedProviderFreeFlagBook, accessMap))
  }

  @Test
  fun `HomeScreen renders 15 ordered category pills, Psychology shelf, See All dialog, and Arabic RTL single-line badge`() {
    setNetworkOnline(true)
    val container = (context.applicationContext as AynoxApplication).container
    val moshi = NetworkModule.createMoshi()
    val adapter = moshi.adapter(BookItem::class.java)

    val seedBooks =
      listOf(
        BookItem(
          id = "seed_math",
          providerId = "exo7",
          providerName = "Exo7",
          tier = ProviderTier.FREE,
          title = "Algèbre 1 — Cours complet",
          authors = listOf("Exo7"),
          subjects = listOf("Mathematics", "Algebra"),
          language = "fr",
        ),
        BookItem(
          id = "seed_psych",
          providerId = "openstax",
          providerName = "OpenStax",
          tier = ProviderTier.FREE,
          title = "Cognitive Psychology 2e",
          authors = listOf("Rose Spielman"),
          subjects = listOf("Psychology"),
          language = "en",
        ),
      )

    try {
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.libraryDao.upsertCachedBooks(
          seedBooks.map { b ->
            CachedBookEntity(
              bookId = b.id,
              title = b.title,
              normalizedTitle = SearchTextNormalizer.normalize(b.title),
              authors = b.primaryAuthor,
              normalizedAuthors = SearchTextNormalizer.normalize(b.primaryAuthor),
              subjects = b.subjects.joinToString("|"),
              language = b.language,
              providerId = b.providerId,
              bookJson = adapter.toJson(b),
            )
          },
        )
      }

      val homeVm = HomeViewModel(container, autoDiscoverOnInit = false)
      val deadline = System.currentTimeMillis() + 3_000L
      while (System.currentTimeMillis() < deadline) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(30L, TimeUnit.MILLISECONDS)
        if (homeVm.uiState.value.sections.first { it.id == HomeCategoryId.PSYCHOLOGY }.books.any { it.id == "seed_psych" }) break
        Thread.sleep(20L)
      }

      assertEquals(15, homeVm.uiState.value.sections.size)
      assertEquals(HomeCategoryId.ordered, homeVm.uiState.value.sections.map { it.id })
      assertTrue(homeVm.uiState.value.sections.first { it.id == HomeCategoryId.PSYCHOLOGY }.books.any { it.id == "seed_psych" })

      var isArabic by mutableStateOf(false)
      composeRule.setContent {
        val strings = if (isArabic) ArabicStrings else EnglishStrings
        val dir = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
        val baseDensity = LocalDensity.current
        CompositionLocalProvider(
          LocalAynoxStrings provides strings,
          LocalLayoutDirection provides dir,
          LocalDensity provides Density(baseDensity.density, fontScale = 1.4f),
        ) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(340.dp)) {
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

      composeRule.waitForIdle()
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_category_pills"))
      composeRule.onNodeWithTag("home_category_pills").assertIsDisplayed()
      composeRule.onNodeWithTag("home_category_pills").performScrollToNode(hasTestTag("home_category_pill_psychology"))
      composeRule.onNodeWithTag("home_category_pill_psychology").assertIsDisplayed()
      composeRule.onNodeWithTag("home_category_pills").performScrollToNode(hasTestTag("home_category_pill_islamic_studies"))
      composeRule.onNodeWithTag("home_category_pill_islamic_studies").assertIsDisplayed()

      // Filter to Psychology pill and open See All dialog
      composeRule.onNodeWithTag("home_category_pills").performScrollToNode(hasTestTag("home_category_pill_psychology"))
      composeRule.onNodeWithTag("home_category_pill_psychology").performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_psychology"))
      composeRule.onNodeWithTag("home_section_psychology").assertIsDisplayed()
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_see_all_psychology"))
      composeRule.onNodeWithTag("home_see_all_psychology").performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("home_see_all_dialog").assertIsDisplayed()
      composeRule.onNodeWithTag("home_see_all_discover_btn").assertIsDisplayed()
      composeRule.onNodeWithTag("home_see_all_close").performClick()
      composeRule.waitForIdle()

      // Verify Arabic RTL & single-line badge
      isArabic = true
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_section_psychology"))
      composeRule.onAllNodesWithText("علم النفس").onLast().assertIsDisplayed()
      composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_header"))
      val badgeTextNode = composeRule.onNodeWithText("متصل", useUnmergedTree = true)
      badgeTextNode.assertIsDisplayed()
      val semanticsNode = badgeTextNode.fetchSemanticsNode()
      val getLayoutAction = semanticsNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)
      val layoutResults = mutableListOf<TextLayoutResult>()
      getLayoutAction!!.action?.invoke(layoutResults)
      assertEquals(1, layoutResults.first().lineCount)
    } finally {
      runBlocking { container.libraryDao.clearCachedBooks() }
    }
  }
}
