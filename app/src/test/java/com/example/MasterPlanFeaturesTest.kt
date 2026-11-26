package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.AiErrorKind
import com.example.core.ai.AiUsageManager
import com.example.core.ai.BookRagEngine
import com.example.core.network.NetworkModule
import com.example.core.translation.LanguagePackStatus
import com.example.core.translation.MlKitTranslationManager
import com.example.core.translation.MlKitTranslatorBackend
import com.example.core.translation.TranslationOutcome
import com.example.data.local.AppDatabase
import com.example.data.repository.AiAssistantClient
import com.example.data.repository.AiAssistantRepository
import com.example.data.repository.AiSchemaKind
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.QuizDifficulty
import com.example.data.repository.SummaryDepth
import com.example.reader.ParsedBookDocument
import com.example.reader.ReaderChapter
import com.example.reader.ReaderParagraph
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MasterPlanFeaturesTest {

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private val moshi = NetworkModule.createMoshi()

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `BookRagEngine indexes structured EPUB chapters with null pdfPageNumber and ranks TF-IDF chunks`() {
    val doc =
      ParsedBookDocument(
        title = "Foundations of Optics",
        author = "Ibn al-Haytham",
        language = "en",
        isRtl = false,
        chapters =
          listOf(
            ReaderChapter(
              index = 0,
              title = "Chapter 1: Light Propagation",
              paragraphs =
                listOf(
                  ReaderParagraph(0, "Ancient theories treated sight as rays emitted from the eye."),
                  ReaderParagraph(1, "Camera obscura experiments prove light travels in straight lines."),
                ),
            ),
            ReaderChapter(
              index = 1,
              title = "Chapter 2: Refraction and Lenses",
              paragraphs =
                listOf(
                  ReaderParagraph(0, "When light enters water or glass, refraction bends the ray path."),
                  ReaderParagraph(1, "Spherical lenses concentrate parallel beams to a focal point."),
                ),
            ),
          ),
      )

    val chunks = BookRagEngine.indexParsedDocument("optics_1", doc, maxChunkChars = 500)
    assertEquals(2, chunks.size)
    assertNull(chunks[0].pdfPageNumber)
    assertEquals(0, chunks[0].chapterIndex)
    assertEquals(0, chunks[0].paragraphStartIndex)

    val top = BookRagEngine.retrieveRelevantChunks("how does refraction bend light in glass", chunks, topK = 1)
    assertEquals(1, top.size)
    assertEquals(1, top.first().chapterIndex)
    assertTrue(top.first().text.contains("refraction", ignoreCase = true))
  }

  @Test
  fun `BookRagEngine detects missing or scanned PDFs cleanly`() = runTest {
    val missingFile = File(context.cacheDir, "does_not_exist_123.pdf")
    val missingResult = BookRagEngine.extractPdfChunks(context, "missing_pdf", missingFile)
    assertTrue(missingResult.isScannedOrEmpty)
    assertTrue(missingResult.chunks.isEmpty())

    // Create a blank 1-page image-only/empty PDF
    PDFBoxResourceLoader.init(context)
    val blankPdf = File(context.cacheDir, "blank_scanned_${System.currentTimeMillis()}.pdf")
    PDDocument().use { pdf ->
      pdf.addPage(PDPage())
      pdf.save(blankPdf)
    }
    val blankResult = BookRagEngine.extractPdfChunks(context, "blank_pdf", blankPdf)
    assertEquals(1, blankResult.pageCount)
    assertTrue(blankResult.isScannedOrEmpty)
    blankPdf.delete()
  }

  @Test
  fun `BookRagEngine extracts 1-based physical PDF pages and single page text`() = runTest {
    PDFBoxResourceLoader.init(context)
    val pdfFile = File(context.cacheDir, "sample_optics_${System.currentTimeMillis()}.pdf")
    PDDocument().use { pdf ->
      val page1 = PDPage()
      pdf.addPage(page1)
      PDPageContentStream(pdf, page1).use { stream ->
        stream.beginText()
        stream.setFont(PDType1Font.HELVETICA, 12f)
        stream.newLineAtOffset(50f, 700f)
        stream.showText("Page one explains historical telescopes and early star catalogs.")
        stream.endText()
      }

      val page2 = PDPage()
      pdf.addPage(page2)
      PDPageContentStream(pdf, page2).use { stream ->
        stream.beginText()
        stream.setFont(PDType1Font.HELVETICA, 12f)
        stream.newLineAtOffset(50f, 700f)
        stream.showText("Page two explores quantum electrodynamics and photon scattering.")
        stream.endText()
      }
      pdf.save(pdfFile)
    }

    val extracted = BookRagEngine.extractPdfChunks(context, "pdf_1", pdfFile)
    assertFalse(extracted.isScannedOrEmpty)
    assertEquals(2, extracted.pageCount)
    assertEquals(2, extracted.chunks.size)
    assertEquals(1, extracted.chunks[0].pdfPageNumber)
    assertEquals(2, extracted.chunks[1].pdfPageNumber)

    val page2Text = BookRagEngine.extractSinglePdfPageText(context, pdfFile, oneBasedPage = 2)
    assertTrue(page2Text.contains("quantum electrodynamics", ignoreCase = true))
    pdfFile.delete()
  }

  @Test
  fun `AiUsageManager enforces daily budget, caches responses with TTL, and classifies errors`() = runTest {
    val manager = AiUsageManager(db.libraryDao(), dailyRequestLimit = 2)

    assertTrue(manager.canMakeRequest())
    manager.recordUsage(promptChars = 200, responseChars = 400)
    assertEquals(1, manager.getTodaySnapshot().requestsUsed)
    assertTrue(manager.canMakeRequest())

    manager.recordUsage(promptChars = 100, responseChars = 100)
    assertFalse(manager.canMakeRequest())
    assertTrue(manager.getTodaySnapshot().isQuotaReached)

    val key = manager.buildCacheKey("summary", "book_1", "SHORT")
    manager.putCachedPayload(key, "summary", """{"summary":"Cached"}""", ttlMillis = 60_000L)
    assertEquals("""{"summary":"Cached"}""", manager.getCachedPayload(key))

    val expiredKey = manager.buildCacheKey("summary", "book_expired", "SHORT")
    manager.putCachedPayload(expiredKey, "summary", """{"summary":"Old"}""", ttlMillis = -10L)
    assertNull(manager.getCachedPayload(expiredKey))

    assertEquals(AiErrorKind.OFFLINE, manager.classifyError(UnknownHostException("no dns")).kind)
    assertEquals(AiErrorKind.NETWORK_TIMEOUT, manager.classifyError(SocketTimeoutException("timed out")).kind)
    assertEquals(AiErrorKind.QUOTA_EXCEEDED, manager.classifyError(RuntimeException("HTTP 429 RESOURCE_EXHAUSTED")).kind)
    assertEquals(AiErrorKind.APP_CHECK_OR_AUTH, manager.classifyError(RuntimeException("403 App Check token rejected")).kind)
    assertEquals(
      AiErrorKind.BILLING_OR_TIER_UNAVAILABLE,
      manager.classifyError(RuntimeException("The Gemini API free tier is not available for this project. To use the Gemini API, please set up billing.")).kind,
    )
  }

  @Test
  fun `AiAssistantRepository extracts topic keywords and falls back cleanly on free-tier billing restriction`() = runTest {
    var queriedTerm = ""
    val provider =
      object : com.example.data.provider.BookProvider {
        override val descriptor =
          com.example.core.model.ProviderDescriptor(
            "open_library",
            "Open Library",
            com.example.core.model.ProviderTier.FREE,
            "",
            listOf("en"),
            false,
            false,
            "",
          )

        override suspend fun search(query: com.example.core.model.SearchQuery): com.example.core.model.ProviderSearchResult {
          queriedTerm = query.query
          val items =
            if (query.query.contains("computer science", ignoreCase = true)) {
              listOf(
                com.example.core.model.BookItem(
                  id = "cs_1",
                  providerId = "open_library",
                  providerName = "Open Library",
                  tier = com.example.core.model.ProviderTier.FREE,
                  title = "Structure and Interpretation of Computer Programs",
                  authors = listOf("Harold Abelson"),
                ),
              )
            } else {
              emptyList()
            }
          return com.example.core.model.ProviderSearchResult(
            providerId = "open_library",
            providerName = "Open Library",
            tier = com.example.core.model.ProviderTier.FREE,
            items = items,
            status = com.example.core.model.ProviderStatus("open_library", "Open Library", com.example.core.model.ProviderTier.FREE, com.example.core.model.ProviderStatusState.ONLINE, "OK", items.size),
          )
        }
      }

    val failingClient =
      object : AiAssistantClient {
        override suspend fun generateStructuredGuidance(prompt: String): String =
          throw IllegalStateException("The Gemini API free tier is not available for this project.")

        override fun streamSummary(prompt: String): Flow<String> = flowOf("")
      }

    val searchRepo = BookSearchRepository(listOf(provider), db.libraryDao(), moshi)
    val repo = AiAssistantRepository(failingClient, searchRepo, moshi, db.libraryDao())
    val turn =
      repo.askAssistant(
        userPrompt = "Build a beginner-to-advanced Computer Science reading path",
        context = com.example.data.repository.AiUserContext(),
        isOnline = true,
      )

    assertTrue(turn.usedFallback)
    assertTrue("Expected extracted topic keywords, got '$queriedTerm'", queriedTerm.equals("Computer Science", ignoreCase = true))
    assertEquals(1, turn.verifiedBooks.size)
    assertNotNull(turn.errorNote)
    assertTrue(turn.errorNote!!.contains("free tier is unavailable", ignoreCase = true))
    assertFalse("Should not duplicate errorNote in replyText", turn.replyText.contains("free tier is unavailable", ignoreCase = true))
  }

  @Test
  fun `AiAssistantRepository caches billing unavailability and returns local citations in Ask Your Book fallback`() = runTest {
    var apiCalls = 0
    val failingClient =
      object : AiAssistantClient {
        override suspend fun generateStructuredGuidance(prompt: String): String {
          apiCalls++
          throw IllegalStateException("The Gemini API free tier is not available for this project.")
        }

        override fun streamSummary(prompt: String): Flow<String> = flowOf("")

        override suspend fun generateJson(prompt: String, schemaKind: AiSchemaKind): String {
          apiCalls++
          throw IllegalStateException("The Gemini API free tier is not available for this project.")
        }
      }

    val searchRepo = BookSearchRepository(emptyList(), db.libraryDao(), moshi)
    val repo = AiAssistantRepository(failingClient, searchRepo, moshi, db.libraryDao())
    val doc =
      com.example.reader.ParsedBookDocument(
        title = "Optics",
        author = "Ibn al-Haytham",
        language = "en",
        isRtl = false,
        chapters =
          listOf(
            com.example.reader.ReaderChapter(
              index = 0,
              title = "Chapter 1",
              paragraphs = listOf(com.example.reader.ReaderParagraph(0, "Light travels in straight lines through homogeneous media.")),
            ),
          ),
      )
    val chunks = BookRagEngine.indexParsedDocument("b_tier", doc)

    // First call hits AI once, catches billing restriction, and returns local citations
    val first = repo.askYourBook("b_tier", "Optics", "light", chunks, isOnline = true)
    assertEquals(1, apiCalls)
    assertEquals(AiErrorKind.BILLING_OR_TIER_UNAVAILABLE, first.diagnosticError?.kind)
    assertEquals(1, first.citations.size)

    // Second call short-circuits without hitting the blocked AI backend again
    val second = repo.askYourBook("b_tier", "Optics", "media", chunks, isOnline = true)
    assertEquals(1, apiCalls)
    assertEquals(AiErrorKind.BILLING_OR_TIER_UNAVAILABLE, second.diagnosticError?.kind)
    assertEquals(1, second.citations.size)

    // Summary also short-circuits cleanly with the classified message
    val summaryRes = repo.generateStudySummary("b_tier", "Optics", 0, "Chapter 1", "Light travels in straight lines.", SummaryDepth.SHORT, isOnline = true)
    assertTrue(summaryRes.isFailure)
    assertEquals(1, apiCalls)
  }

  @Test
  fun `AiAssistantRepository RAG Ask Book persists messages, grounds citations, and handles offline fallback`() = runTest {
    var apiCalls = 0
    val fakeClient =
      object : AiAssistantClient {
        override suspend fun generateStructuredGuidance(prompt: String): String = "{}"
        override fun streamSummary(prompt: String): Flow<String> = flowOf("")
        override suspend fun generateJson(prompt: String, schemaKind: AiSchemaKind): String {
          apiCalls++
          return """
            {
              "answer": "Light travels in straight lines as shown by camera obscura trials.",
              "citedChunks": [
                {"chunkIndex": 0, "quote": "Camera obscura experiments prove light travels in straight lines."}
              ]
            }
          """.trimIndent()
        }
      }

    val searchRepo = BookSearchRepository(emptyList(), db.libraryDao(), moshi)
    val repo = AiAssistantRepository(fakeClient, searchRepo, moshi, db.libraryDao())

    val doc =
      ParsedBookDocument(
        title = "Book of Optics",
        author = "Ibn al-Haytham",
        language = "en",
        isRtl = false,
        chapters =
          listOf(
            ReaderChapter(
              index = 0,
              title = "Chapter 1",
              paragraphs = listOf(ReaderParagraph(0, "Camera obscura experiments prove light travels in straight lines.")),
            ),
          ),
      )
    val chunks = BookRagEngine.indexParsedDocument("b_rag", doc)

    val result = repo.askYourBook("b_rag", "Book of Optics", "How does light travel?", chunks, isOnline = true)
    assertTrue(result.answer.contains("straight lines"))
    assertEquals(1, result.citations.size)
    assertEquals(0, result.citations.first().chapterIndex)
    assertEquals(1, apiCalls)

    // Repeat same question -> served from Room AI cache without incrementing apiCalls
    val cachedResult = repo.askYourBook("b_rag", "Book of Optics", "How does light travel?", chunks, isOnline = true)
    assertTrue(cachedResult.fromCache)
    assertEquals(1, apiCalls)

    // Offline follow-up still returns grounded local chunk citations
    val offlineResult = repo.askYourBook("b_rag", "Book of Optics", "camera obscura", chunks, isOnline = false)
    assertEquals(AiErrorKind.OFFLINE, offlineResult.diagnosticError?.kind)
    assertEquals(1, offlineResult.citations.size)

    val savedHistory = repo.observeBookChatMessages("b_rag").first()
    assertEquals(6, savedHistory.size) // 3 user + 3 assistant messages
  }

  @Test
  fun `Study Studio summaries, quizzes, quiz scores, flashcards, and SM-2 scheduling work offline`() = runTest {
    val fakeClient =
      object : AiAssistantClient {
        override suspend fun generateStructuredGuidance(prompt: String): String = "{}"
        override fun streamSummary(prompt: String): Flow<String> = flowOf("")
        override suspend fun generateJson(prompt: String, schemaKind: AiSchemaKind): String =
          when (schemaKind) {
            AiSchemaKind.STUDY_SUMMARY ->
              """{"summary":"Compounding daily 1% habits drives remarkable long-term progress.","keyTakeaways":["Systems beat goals","Small gains compound"]}"""
            AiSchemaKind.STUDY_QUIZ ->
              """{"title":"Habits Quiz","questions":[{"prompt":"What matters more than goals?","type":"MCQ","options":["Systems","Luck"],"correctAnswer":"Systems","explanation":"Consistent systems compound."}]}"""
            AiSchemaKind.FLASHCARDS ->
              """{"cards":[{"front":"What is the cue?","back":"A trigger that initiates a behavior cycle.","chapterRef":"Chapter 3"}]}"""
            else -> "{}"
          }
      }

    val searchRepo = BookSearchRepository(emptyList(), db.libraryDao(), moshi)
    val repo = AiAssistantRepository(fakeClient, searchRepo, moshi, db.libraryDao())

    val summary =
      repo.generateStudySummary(
        bookId = "b_study",
        bookTitle = "Habit Systems",
        chapterIndex = 0,
        chapterTitle = "Chapter 1",
        sourceText = "Small habits compound over years when supported by reliable daily systems.",
        depth = SummaryDepth.SHORT,
        isOnline = true,
      ).getOrThrow()
    assertEquals("SHORT", summary.depthLevel)
    assertEquals(2, repo.decodeTakeaways(summary.keyTakeawaysJson).size)

    val quiz =
      repo.generateQuiz(
        bookId = "b_study",
        bookTitle = "Habit Systems",
        sourceText = "Systems produce reliable compounding results over isolated goals.",
        difficulty = QuizDifficulty.MEDIUM,
        questionCount = 3,
        isOnline = true,
      ).getOrThrow()
    assertEquals(1, quiz.totalQuestions)
    repo.recordQuizAttempt(quiz, score = 1)
    val storedQuiz = repo.observeAllQuizzes().first().single()
    assertEquals(1, storedQuiz.bestScore)
    assertEquals(1, storedQuiz.attempts)

    val cards =
      repo.generateFlashcards(
        bookId = "b_study",
        bookTitle = "Habit Systems",
        chapterRef = "Chapter 3",
        sourceText = "Cue, craving, response, and reward form every habit loop.",
        cardCount = 4,
        isOnline = true,
      ).getOrThrow()
    assertEquals(1, cards.size)
    val card0 = cards.first()

    // SM-2 Known (q=5) progression: 0 -> 1 rep (1d), then 1 -> 2 reps (6d)
    val afterFirstKnown = repo.reviewFlashcard(card0, quality = 5, nowMs = 1_000_000L)
    assertEquals(1, afterFirstKnown.repetitions)
    assertEquals(1, afterFirstKnown.intervalDays)

    val afterSecondKnown = repo.reviewFlashcard(afterFirstKnown, quality = 5, nowMs = 2_000_000L)
    assertEquals(2, afterSecondKnown.repetitions)
    assertEquals(6, afterSecondKnown.intervalDays)

    // SM-2 Difficult (q=1) resets repetitions to 0 and interval to 1 day
    val afterLapse = repo.reviewFlashcard(afterSecondKnown, quality = 1, nowMs = 3_000_000L)
    assertEquals(0, afterLapse.repetitions)
    assertEquals(1, afterLapse.intervalDays)
    assertEquals("LEARNING", afterLapse.masteryState)
  }

  @Test
  fun `MlKitTranslationManager handles missing offline packs and preserves multi-paragraph Arabic RTL`() = runTest {
    val installed = linkedSetOf("en")
    val fakeBackend =
      object : MlKitTranslatorBackend {
        override suspend fun getDownloadedLanguageCodes(): Set<String> = installed.toSet()
        override suspend fun downloadModel(langCode: String, requireWifi: Boolean) {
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
        ): String =
          when {
            text.contains("First") -> "الفقرة الأولى المترجمة"
            text.contains("Second") -> "الفقرة الثانية المترجمة"
            else -> "نص مترجم"
          }
      }

    val manager = MlKitTranslationManager(fakeBackend)

    // Missing 'ar' pack while offline -> returns MissingLanguagePack cleanly
    val missingOutcome =
      manager.translateText(
        text = "First paragraph.\n\nSecond paragraph.",
        sourceLangCode = "en",
        targetLangCode = "ar",
        isOnline = false,
      )
    assertTrue(missingOutcome is TranslationOutcome.MissingLanguagePack)
    assertEquals(listOf("ar"), (missingOutcome as TranslationOutcome.MissingLanguagePack).missingLangCodes)

    // Download pack, then translate offline preserving multi-paragraph RTL boundaries
    assertTrue(manager.downloadLanguagePack("ar").isSuccess)
    val arPack = manager.packStates.value.first { it.option.code == "ar" }
    assertEquals(LanguagePackStatus.DOWNLOADED, arPack.status)

    val successOutcome =
      manager.translateText(
        text = "First paragraph.\n\nSecond paragraph.",
        sourceLangCode = "en",
        targetLangCode = "ar",
        isOnline = false,
      )
    assertTrue(successOutcome is TranslationOutcome.Success)
    val ok = successOutcome as TranslationOutcome.Success
    assertTrue(ok.targetIsRtl)
    assertEquals("الفقرة الأولى المترجمة\n\nالفقرة الثانية المترجمة", ok.translatedText)

    // Delete pack resets status
    assertTrue(manager.deleteLanguagePack("ar").isSuccess)
    val removedPack = manager.packStates.value.first { it.option.code == "ar" }
    assertEquals(LanguagePackStatus.NOT_DOWNLOADED, removedPack.status)
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MasterPlanUiRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `AYNOX AI Study Studio tabs and Profile Offline Languages route render properly`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_ai").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("ai_assistant_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_tab_ask_book").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_tab_discovery").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_tab_study_studio").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("study_tab_summaries").assertIsDisplayed()
    composeTestRule.onNodeWithTag("study_tab_quizzes").assertIsDisplayed()
    composeTestRule.onNodeWithTag("study_tab_flashcards").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_settings").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("settings_open_translation_languages_btn"))
    composeTestRule.onNodeWithTag("settings_open_translation_languages_btn").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("translation_languages_screen").assertIsDisplayed()
  }
}
