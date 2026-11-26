package com.example.data.repository

import android.util.Log
import com.example.core.ai.AiDiagnosticError
import com.example.core.ai.AiErrorKind
import com.example.core.ai.AiUsageManager
import com.example.core.ai.AiUsageSnapshot
import com.example.core.ai.BookChunk
import com.example.core.ai.BookCitation
import com.example.core.ai.BookRagEngine
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.PriceFilter
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkModule
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.AiBookMessageEntity
import com.example.data.local.FlashcardEntity
import com.example.data.local.LibraryDao
import com.example.data.local.StudyQuizEntity
import com.example.data.local.StudySummaryEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withTimeout

private const val TAG = "AynoxAiRepo"

@JsonClass(generateAdapter = true)
internal data class AiReadingPathStepJson(
  val stage: String = "",
  val stepTitle: String = "",
  val searchKeyword: String = "",
  val rationale: String = "",
)

@JsonClass(generateAdapter = true)
internal data class AiGuidanceJsonPayload(
  val assistantSummary: String = "",
  val searchQueries: List<String> = emptyList(),
  val readingPathSteps: List<AiReadingPathStepJson> = emptyList(),
)

@JsonClass(generateAdapter = true)
internal data class AskBookCitationRefJson(
  val chunkIndex: Int = 0,
  val quote: String = "",
)

@JsonClass(generateAdapter = true)
internal data class AskBookJsonPayload(
  val answer: String = "",
  val citedChunks: List<AskBookCitationRefJson> = emptyList(),
)

@JsonClass(generateAdapter = true)
internal data class StudySummaryJsonPayload(
  val summary: String = "",
  val keyTakeaways: List<String> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class QuizQuestion(
  val prompt: String = "",
  val type: String = "MCQ",
  val options: List<String> = emptyList(),
  val correctAnswer: String = "",
  val explanation: String = "",
)

@JsonClass(generateAdapter = true)
internal data class StudyQuizJsonPayload(
  val title: String = "",
  val questions: List<QuizQuestion> = emptyList(),
)

@JsonClass(generateAdapter = true)
internal data class FlashcardItemJson(
  val front: String = "",
  val back: String = "",
  val chapterRef: String = "",
)

@JsonClass(generateAdapter = true)
internal data class FlashcardDeckJsonPayload(
  val cards: List<FlashcardItemJson> = emptyList(),
)

enum class SummaryDepth(val label: String, val targetDescription: String) {
  VERY_SHORT("Very Short", "3 crisp bullet points in 70-100 words"),
  SHORT("Short", "Concise summary with 4-6 bullet takeaways in ~180 words"),
  DETAILED("Detailed", "Thorough structured synthesis with 6-8 takeaways in ~350 words"),
  BEGINNER("Beginner-Friendly", "Plain-language explanation with clear analogies and zero jargon"),
}

enum class QuizDifficulty(val label: String) {
  EASY("Easy"),
  MEDIUM("Medium"),
  HARD("Hard"),
}

enum class PassageAiMode(val label: String) {
  EXPLAIN_SIMPLY("Explain Simply"),
  DEFINE_TERMS("Define Key Terms"),
}

data class AiUserContext(
  val readingLevel: String = "Intermediate",
  val preferredLanguage: LanguageFilter = LanguageFilter.ALL,
  val favoriteCategories: List<String> = emptyList(),
  val readingGoal: String = "Deepen knowledge",
  val dailyMinutes: Int = 20,
  val preferredFormat: String = "Any",
  val freeOnly: Boolean = false,
  val recentBookTitles: List<String> = emptyList(),
)

data class AiReadingPathStep(
  val stage: String,
  val title: String,
  val rationale: String,
  val verifiedBook: BookItem?,
  val searchKeyword: String,
)

data class AiAssistantTurnResult(
  val replyText: String,
  val verifiedBooks: List<BookItem>,
  val readingPathSteps: List<AiReadingPathStep> = emptyList(),
  val usedFallback: Boolean = false,
  val errorNote: String? = null,
)

data class AskBookResult(
  val answer: String,
  val citations: List<BookCitation>,
  val diagnosticError: AiDiagnosticError? = null,
  val fromCache: Boolean = false,
)

interface AiAssistantClient {
  val runsOfflineOnDevice: Boolean
    get() = false

  suspend fun generateStructuredGuidance(prompt: String): String
  fun streamSummary(prompt: String): Flow<String>
  suspend fun generateJson(prompt: String, schemaKind: AiSchemaKind = AiSchemaKind.GENERIC_LITE): String =
    generateStructuredGuidance(prompt)

  suspend fun generateQuickText(prompt: String): String =
    generateStructuredGuidance(prompt)
}

enum class AiSchemaKind {
  ASK_BOOK,
  STUDY_SUMMARY,
  STUDY_QUIZ,
  FLASHCARDS,
  GENERIC_LITE,
}

class FirebaseAiAssistantClient : AiAssistantClient {
  private val planSchema =
    Schema.obj(
      properties =
        mapOf(
          "assistantSummary" to
            Schema.string(
              description =
                "Concise, helpful coaching message tailored to the user's goal, reading level, and language without inventing fake URLs or prices.",
            ),
          "searchQueries" to
            Schema.array(
              items = Schema.string(),
              description = "2 to 4 real book-topic, author, or classic title search keywords to look up in AYNOX catalogs.",
            ),
          "readingPathSteps" to
            Schema.array(
              items =
                Schema.obj(
                  properties =
                    mapOf(
                      "stage" to Schema.string(description = "Beginner, Intermediate, or Advanced"),
                      "stepTitle" to Schema.string(description = "Step topic name"),
                      "searchKeyword" to Schema.string(description = "Search query for real catalog lookup"),
                      "rationale" to Schema.string(description = "Why this step helps the reader"),
                    ),
                ),
              description = "Optional structured learning/reading roadmap steps.",
            ),
        ),
      optionalProperties = listOf("readingPathSteps"),
    )

  private val askBookSchema =
    Schema.obj(
      properties =
        mapOf(
          "answer" to Schema.string(description = "Grounded answer based strictly on the supplied numbered excerpts."),
          "citedChunks" to
            Schema.array(
              items =
                Schema.obj(
                  properties =
                    mapOf(
                      "chunkIndex" to Schema.integer(description = "Exact 0-based excerpt index used to support the answer."),
                      "quote" to Schema.string(description = "Short verbatim quote (10-25 words) from that excerpt."),
                    ),
                ),
              description = "Citations mapping strictly to the supplied excerpt indices.",
            ),
        ),
    )

  private val summarySchema =
    Schema.obj(
      properties =
        mapOf(
          "summary" to Schema.string(description = "Cohesive summary faithful to the supplied book text."),
          "keyTakeaways" to Schema.array(items = Schema.string(), description = "Bullet takeaways from the text."),
        ),
    )

  private val quizSchema =
    Schema.obj(
      properties =
        mapOf(
          "title" to Schema.string(description = "Quiz title"),
          "questions" to
            Schema.array(
              items =
                Schema.obj(
                  properties =
                    mapOf(
                      "prompt" to Schema.string(description = "Question prompt"),
                      "type" to Schema.enumeration(listOf("MCQ", "TRUE_FALSE", "SHORT_ANSWER")),
                      "options" to Schema.array(items = Schema.string(), description = "Answer choices for MCQ or True/False; empty for SHORT_ANSWER"),
                      "correctAnswer" to Schema.string(description = "Exact correct option or concise ideal answer"),
                      "explanation" to Schema.string(description = "Clear explanation grounded in the book text"),
                    ),
                ),
            ),
        ),
    )

  private val flashcardsSchema =
    Schema.obj(
      properties =
        mapOf(
          "cards" to
            Schema.array(
              items =
                Schema.obj(
                  properties =
                    mapOf(
                      "front" to Schema.string(description = "Concise concept prompt or question"),
                      "back" to Schema.string(description = "Accurate answer grounded in the book text"),
                      "chapterRef" to Schema.string(description = "Chapter or page reference label"),
                    ),
                ),
            ),
        ),
    )

  private val structuredModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.8-flash",
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = planSchema
        },
    )
  }

  private val structuredLiteModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.5-flash-lite",
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = planSchema
        },
    )
  }

  private val ragJsonModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.8-flash",
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = askBookSchema
        },
    )
  }

  private val ragLiteJsonModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.5-flash-lite",
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = askBookSchema
        },
    )
  }

  private val summaryJsonModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.8-flash",
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = summarySchema
        },
    )
  }

  private val summaryLiteJsonModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.5-flash-lite",
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = summarySchema
        },
    )
  }

  private val quizJsonModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.8-flash",
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = quizSchema
        },
    )
  }

  private val quizLiteJsonModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.5-flash-lite",
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = quizSchema
        },
    )
  }

  private val flashcardJsonModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.5-flash-lite",
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = flashcardsSchema
        },
    )
  }

  private val liteTextModel by lazy {
    Firebase.ai.generativeModel(modelName = "gemini-3.5-flash-lite")
  }

  private val summaryModel by lazy {
    Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
  }

  private fun shouldRetryWithLiteModel(t: Throwable): Boolean {
    val lower = t.message.orEmpty().lowercase()
    val isProjectBillingBlock = "free tier" in lower || "billing" in lower || "project-unavailable" in lower
    if (isProjectBillingBlock) return false
    return "404" in lower || "not found" in lower || "429" in lower || "resource_exhausted" in lower || "503" in lower || "overloaded" in lower
  }

  override suspend fun generateStructuredGuidance(prompt: String): String =
    withTimeout(60_000L) {
      val response =
        try {
          structuredModel.generateContent(prompt)
        } catch (c: CancellationException) {
          throw c
        } catch (t: Throwable) {
          if (shouldRetryWithLiteModel(t)) {
            Log.w(TAG, "Primary model unavailable (${t.message}); retrying with gemini-3.5-flash-lite")
            structuredLiteModel.generateContent(prompt)
          } else {
            throw t
          }
        }
      response.text ?: throw IllegalStateException("AI model returned an empty response.")
    }

  override suspend fun generateJson(prompt: String, schemaKind: AiSchemaKind): String =
    withTimeout(55_000L) {
      val (primaryModel, liteFallback) =
        when (schemaKind) {
          AiSchemaKind.ASK_BOOK -> ragJsonModel to ragLiteJsonModel
          AiSchemaKind.STUDY_SUMMARY -> summaryJsonModel to summaryLiteJsonModel
          AiSchemaKind.STUDY_QUIZ -> quizJsonModel to quizLiteJsonModel
          AiSchemaKind.FLASHCARDS -> flashcardJsonModel to null
          AiSchemaKind.GENERIC_LITE -> flashcardJsonModel to null
        }
      val response =
        try {
          primaryModel.generateContent(prompt)
        } catch (c: CancellationException) {
          throw c
        } catch (t: Throwable) {
          if (liteFallback != null && shouldRetryWithLiteModel(t)) {
            Log.w(TAG, "Primary JSON model unavailable (${t.message}); retrying with gemini-3.5-flash-lite")
            liteFallback.generateContent(prompt)
          } else {
            throw t
          }
        }
      response.text ?: throw IllegalStateException("AI model returned an empty JSON response.")
    }

  override suspend fun generateQuickText(prompt: String): String =
    withTimeout(45_000L) {
      val response = liteTextModel.generateContent(prompt)
      response.text ?: throw IllegalStateException("AI model returned an empty response.")
    }

  override fun streamSummary(prompt: String): Flow<String> =
    flow {
      withTimeout(60_000L) {
        val acc = StringBuilder()
        try {
          summaryModel.generateContentStream(prompt).collect { chunk ->
            val txt = chunk.text.orEmpty()
            if (txt.isNotEmpty()) {
              acc.append(txt)
              emit(acc.toString())
            }
          }
        } catch (c: CancellationException) {
          throw c
        } catch (t: Throwable) {
          if (acc.isEmpty() && shouldRetryWithLiteModel(t)) {
            liteTextModel.generateContentStream(prompt).collect { chunk ->
              val txt = chunk.text.orEmpty()
              if (txt.isNotEmpty()) {
                acc.append(txt)
                emit(acc.toString())
              }
            }
          } else {
            throw t
          }
        }
      }
    }
}

class AiAssistantRepository(
  private val aiClient: AiAssistantClient,
  private val searchRepository: BookSearchRepository,
  private val moshi: Moshi = NetworkModule.createMoshi(),
  private val libraryDao: LibraryDao? = null,
  val usageManager: AiUsageManager = AiUsageManager(libraryDao),
) {
  private val guidanceAdapter by lazy { moshi.adapter(AiGuidanceJsonPayload::class.java) }
  private val askBookAdapter by lazy { moshi.adapter(AskBookJsonPayload::class.java) }
  private val summaryAdapter by lazy { moshi.adapter(StudySummaryJsonPayload::class.java) }
  private val quizAdapter by lazy { moshi.adapter(StudyQuizJsonPayload::class.java) }
  private val flashcardDeckAdapter by lazy { moshi.adapter(FlashcardDeckJsonPayload::class.java) }
  private val stringListAdapter by lazy {
    moshi.adapter<List<String>>(Types.newParameterizedType(List::class.java, String::class.java))
  }
  private val quizQuestionsAdapter by lazy {
    moshi.adapter<List<QuizQuestion>>(Types.newParameterizedType(List::class.java, QuizQuestion::class.java))
  }
  private val citationListAdapter by lazy {
    moshi.adapter<List<BookCitation>>(Types.newParameterizedType(List::class.java, BookCitation::class.java))
  }

  @Volatile
  private var projectAiUnavailableError: AiDiagnosticError? = null

  fun classifyError(t: Throwable): AiDiagnosticError = usageManager.classifyError(t)

  private fun recordAndLogFallback(
    operation: String,
    t: Throwable,
  ): AiDiagnosticError {
    val diag = usageManager.classifyError(t)
    if (diag.kind == AiErrorKind.BILLING_OR_TIER_UNAVAILABLE) {
      projectAiUnavailableError = diag
    }
    runCatching {
      Log.w(TAG, "$operation using fallback (${diag.kind}): ${t.message.orEmpty()}")
    }
    return diag
  }

  private fun buildLocalCitations(topChunks: List<BookChunk>): List<BookCitation> =
    topChunks.take(3).mapIndexed { idx, chunk ->
      BookCitation(
        chunkIndex = idx,
        chapterIndex = chunk.chapterIndex,
        chapterTitle = chunk.chapterTitle,
        paragraphIndex = chunk.paragraphStartIndex,
        pdfPageNumber = chunk.pdfPageNumber,
        quote = chunk.text.lineSequence().firstOrNull().orEmpty().take(160),
      )
    }

  fun observeTodayUsage(): Flow<AiUsageSnapshot> = usageManager.observeTodayUsage()

  fun observeBookChatMessages(bookId: String): Flow<List<AiBookMessageEntity>> =
    libraryDao?.observeBookChatMessages(bookId) ?: flowOf(emptyList())

  fun observeAllSummaries(): Flow<List<StudySummaryEntity>> =
    libraryDao?.observeAllStudySummaries() ?: flowOf(emptyList())

  fun observeAllQuizzes(): Flow<List<StudyQuizEntity>> =
    libraryDao?.observeAllStudyQuizzes() ?: flowOf(emptyList())

  fun observeAllFlashcards(): Flow<List<FlashcardEntity>> =
    libraryDao?.observeAllFlashcards() ?: flowOf(emptyList())

  suspend fun clearBookChat(bookId: String) {
    libraryDao?.clearBookChatMessages(bookId)
  }

  fun decodeCitations(citationsJson: String): List<BookCitation> =
    runCatching { citationListAdapter.fromJson(citationsJson) }.getOrNull().orEmpty()

  fun decodeTakeaways(json: String): List<String> =
    runCatching { stringListAdapter.fromJson(json) }.getOrNull().orEmpty()

  fun decodeQuizQuestions(json: String): List<QuizQuestion> =
    runCatching { quizQuestionsAdapter.fromJson(json) }.getOrNull().orEmpty()

  suspend fun askAssistant(
    userPrompt: String,
    context: AiUserContext,
    isOnline: Boolean,
  ): AiAssistantTurnResult {
    val cleanPrompt = userPrompt.trim()
    if (cleanPrompt.isEmpty()) {
      return AiAssistantTurnResult(
        replyText = "Ask for personalized book picks, a beginner-to-advanced reading path, similar books, or a study plan.",
        verifiedBooks = emptyList(),
      )
    }

    val isLocalOnDevice = aiClient.runsOfflineOnDevice
    if (!isOnline && !isLocalOnDevice) {
      val offlineBooks = lookupVerifiedBooks(listOf(cleanPrompt), context, isOnline = false)
      return AiAssistantTurnResult(
        replyText =
          if (offlineBooks.isNotEmpty()) {
            "Offline Mode: showing matching verified books from your cached AYNOX catalog."
          } else {
            "Offline Mode: download a local model or cached books to query AYNOX offline."
          },
        verifiedBooks = offlineBooks,
        usedFallback = true,
        errorNote = "Device is offline — showing verified cached catalog matches.",
      )
    }

    val cacheKey =
      usageManager.buildCacheKey(
        if (isLocalOnDevice) "local_discovery" else "discovery",
        cleanPrompt,
        context.readingLevel,
        context.preferredLanguage.name,
        context.freeOnly.toString(),
      )
    val cachedJson = if (isLocalOnDevice) null else usageManager.getCachedPayload(cacheKey)

    if (!isLocalOnDevice && cachedJson == null && projectAiUnavailableError != null) {
      val fallbackBooks = lookupVerifiedBooks(extractFallbackQueries(cleanPrompt), context, isOnline = isOnline)
      return AiAssistantTurnResult(
        replyText =
          if (fallbackBooks.isNotEmpty()) "Showing ${fallbackBooks.size} verified catalog matches directly for your topic."
          else "No matching titles were returned for that query. Try a shorter book title, author, or subject.",
        verifiedBooks = fallbackBooks,
        usedFallback = true,
        errorNote = projectAiUnavailableError?.userMessage,
      )
    }

    if (!isLocalOnDevice && cachedJson == null && !usageManager.canMakeRequest()) {
      val fallbackBooks = lookupVerifiedBooks(listOf(cleanPrompt), context, isOnline = isOnline)
      return AiAssistantTurnResult(
        replyText = "Daily AI request budget (${usageManager.dailyRequestLimit}/day) reached. Showing direct verified catalog matches instead.",
        verifiedBooks = fallbackBooks,
        usedFallback = true,
        errorNote = "Daily free-tier AI limit reached; catalog search still works normally.",
      )
    }

    val fullPrompt =
      buildString {
        appendLine("You are AYNOX AI, an on-device digital library reading & study advisor inside AYNOX-Library.")
        appendLine("CRITICAL RULES:")
        appendLine("1. Never fabricate ISBNs, prices, download URLs, or claim a book is free unless verified.")
        appendLine("2. Propose concrete real book titles, authors, or subject keywords in `searchQueries` so the app searches real catalogs.")
        appendLine("3. Respond in the same language as the user's question (Arabic, French, or English).")
        appendLine("User Context:")
        appendLine("- Level: ${context.readingLevel} | Lang: ${context.preferredLanguage.label} | Goal: ${context.readingGoal} | FreeOnly: ${context.freeOnly}")
        if (context.recentBookTitles.isNotEmpty()) {
          appendLine("- Recent Books: ${context.recentBookTitles.take(4).joinToString(", ")}")
        }
        appendLine("User Request: $cleanPrompt")
      }

    return try {
      val jsonText =
        if (cachedJson != null) {
          cachedJson
        } else {
          val generated = aiClient.generateStructuredGuidance(fullPrompt)
          if (!isLocalOnDevice) {
            usageManager.recordUsage(fullPrompt.length, generated.length)
            usageManager.putCachedPayload(cacheKey, "discovery", generated)
          }
          generated
        }
      val payload = guidanceAdapter.fromJson(jsonText) ?: AiGuidanceJsonPayload()
      val summary = payload.assistantSummary.trim()
      val queries =
        payload.searchQueries
          .map { it.trim() }
          .filter { it.isNotBlank() }
          .ifEmpty { listOf(cleanPrompt) }
          .distinct()
          .take(4)

      val parsedSteps = payload.readingPathSteps
      val stepKeywords = parsedSteps.map { it.searchKeyword.trim() }.filter { it.isNotBlank() }
      val allLookupQueries = (queries + stepKeywords).distinct().take(5)
      val verifiedByQuery = lookupVerifiedMap(allLookupQueries, context, isOnline = isOnline)

      val verifiedBooks =
        verifiedByQuery.values
          .flatten()
          .distinctBy { it.dedupKey }
          .take(10)

      val groundedSteps =
        parsedSteps.mapIndexed { idx, step ->
          val kw = step.searchKeyword.trim()
          val matchedBook = verifiedByQuery[kw]?.firstOrNull()
            ?: verifiedBooks.firstOrNull {
              SearchTextNormalizer.containsNormalized(it.title + " " + it.subjects.joinToString(" "), kw)
            }
          AiReadingPathStep(
            stage = step.stage.ifBlank { "Step ${idx + 1}" },
            title = step.stepTitle.ifBlank { kw },
            rationale = step.rationale,
            verifiedBook = matchedBook,
            searchKeyword = kw,
          )
        }

      AiAssistantTurnResult(
        replyText =
          summary.ifBlank {
            "Here are verified catalog books matching your request."
          },
        verifiedBooks = verifiedBooks,
        readingPathSteps = groundedSteps,
        usedFallback = false,
      )
    } catch (c: CancellationException) {
      throw c
    } catch (t: TimeoutCancellationException) {
      val diag = recordAndLogFallback("askAssistantTimeout", t)
      val fallbackBooks = lookupVerifiedBooks(extractFallbackQueries(cleanPrompt), context, isOnline = true)
      AiAssistantTurnResult(
        replyText =
          if (fallbackBooks.isNotEmpty()) "Showing ${fallbackBooks.size} verified catalog matches directly for your topic."
          else "No matching titles were returned for that query. Try a shorter book title, author, or subject.",
        verifiedBooks = fallbackBooks,
        usedFallback = true,
        errorNote = diag.userMessage,
      )
    } catch (t: Throwable) {
      val diag = recordAndLogFallback("askAssistant", t)
      val fallbackBooks = lookupVerifiedBooks(extractFallbackQueries(cleanPrompt), context, isOnline = true)
      AiAssistantTurnResult(
        replyText =
          if (fallbackBooks.isNotEmpty()) "Showing ${fallbackBooks.size} verified catalog matches directly for your topic."
          else "No matching titles were returned for that query. Try a shorter book title, author, or subject.",
        verifiedBooks = fallbackBooks,
        usedFallback = true,
        errorNote = diag.userMessage,
      )
    }
  }

  private fun extractFallbackQueries(prompt: String): List<String> {
    val stopWords =
      setOf(
        "build", "a", "an", "the", "beginner", "to", "advanced", "reading", "path",
        "recommend", "suggest", "create", "minute", "daily", "plan", "accessible",
        "books", "book", "on", "about", "for", "with", "and", "of", "in", "classic",
        "what", "are", "best", "good", "help", "me", "find", "please", "some",
      )
    val tokens =
      prompt
        .split(Regex("[\\s\\p{Punct}]+"))
        .map { it.trim() }
        .filter { token ->
          token.length >= 2 &&
            token.lowercase() !in stopWords &&
            !token.all { it.isDigit() }
        }
    val distilled = tokens.take(4).joinToString(" ").trim()
    return buildList {
      if (distilled.isNotBlank()) add(distilled)
      if (prompt.split(Regex("\\s+")).size <= 4 && prompt !in this) add(prompt)
      if (isEmpty()) add(prompt)
    }
  }

  suspend fun askYourBook(
    bookId: String,
    bookTitle: String,
    question: String,
    chunks: List<BookChunk>,
    isOnline: Boolean,
  ): AskBookResult {
    val cleanQuestion = question.trim()
    if (cleanQuestion.isEmpty()) {
      return AskBookResult(
        answer = "Ask a question about this book to receive an answer with exact chapter or page citations.",
        citations = emptyList(),
      )
    }

    libraryDao?.insertBookChatMessage(
      AiBookMessageEntity(bookId = bookId, isUser = true, message = cleanQuestion),
    )

    if (chunks.isEmpty()) {
      val msg = "No readable text could be extracted from \"$bookTitle\" (it may be a scanned image PDF)."
      libraryDao?.insertBookChatMessage(AiBookMessageEntity(bookId = bookId, isUser = false, message = msg))
      return AskBookResult(
        answer = msg,
        citations = emptyList(),
        diagnosticError = AiDiagnosticError(AiErrorKind.INVALID_RESPONSE, msg, retryable = false),
      )
    }

    val isLocalOnDevice = aiClient.runsOfflineOnDevice
    val topChunks =
      BookRagEngine.retrieveRelevantChunks(
        query = cleanQuestion,
        chunks = chunks,
        topK = if (isLocalOnDevice) 3 else 5,
        maxTotalChars = if (isLocalOnDevice) 1500 else 4000,
      )
    if (!isOnline && !isLocalOnDevice) {
      val fallbackCitations = buildLocalCitations(topChunks)
      val offlineAnswer =
        "Offline Mode: showing the closest matching passages inside \"$bookTitle\" — tap any citation pill to jump directly there."
      libraryDao?.insertBookChatMessage(
        AiBookMessageEntity(
          bookId = bookId,
          isUser = false,
          message = offlineAnswer,
          citationsJson = citationListAdapter.toJson(fallbackCitations),
        ),
      )
      return AskBookResult(
        answer = offlineAnswer,
        citations = fallbackCitations,
        diagnosticError = AiDiagnosticError(AiErrorKind.OFFLINE, "Offline Mode: showing local passage matches.", retryable = true),
      )
    }

    val cacheKey = usageManager.buildCacheKey("ask_book", bookId, cleanQuestion, topChunks.joinToString(",") { it.chunkId })
    val cachedJson = if (isLocalOnDevice) null else usageManager.getCachedPayload(cacheKey)

    if (!isLocalOnDevice && cachedJson == null && projectAiUnavailableError != null) {
      val diag = projectAiUnavailableError!!
      val fallbackCitations = buildLocalCitations(topChunks)
      val fallbackAnswer =
        if (fallbackCitations.isNotEmpty()) {
          "Showing the closest matching passages inside \"$bookTitle\" — tap any citation pill to jump directly there."
        } else {
          diag.userMessage
        }
      libraryDao?.insertBookChatMessage(
        AiBookMessageEntity(
          bookId = bookId,
          isUser = false,
          message = fallbackAnswer,
          citationsJson = citationListAdapter.toJson(fallbackCitations),
        ),
      )
      return AskBookResult(answer = fallbackAnswer, citations = fallbackCitations, diagnosticError = diag)
    }

    if (!isLocalOnDevice && cachedJson == null && !usageManager.canMakeRequest()) {
      val err =
        AiDiagnosticError(
          AiErrorKind.QUOTA_EXCEEDED,
          "Daily AI request budget (${usageManager.dailyRequestLimit}/day) reached. Local book search and reader stay fully available.",
          retryable = false,
        )
      libraryDao?.insertBookChatMessage(AiBookMessageEntity(bookId = bookId, isUser = false, message = err.userMessage))
      return AskBookResult(answer = err.userMessage, citations = emptyList(), diagnosticError = err)
    }

    val prompt =
      buildString {
        appendLine("You are AYNOX AI helping the user understand \"$bookTitle\" using the retrieved excerpts below.")
        appendLine("RULES:")
        appendLine("- Answer clearly in the same language as the user's question (Arabic, French, or English).")
        appendLine("- Ground factual claims about the book in the numbered excerpts and cite valid 0-based `chunkIndex` values.")
        appendLine("- If the exact detail is not covered by these excerpts, summarize what these passages discuss and clearly explain what specific part of the book was not retrieved.")
        topChunks.forEachIndexed { idx, chunk ->
          val loc = if (chunk.pdfPageNumber != null) "PDF Page ${chunk.pdfPageNumber}" else chunk.chapterTitle
          appendLine("[$idx] ($loc): ${chunk.text}")
        }
        appendLine("User Question: $cleanQuestion")
      }

    return try {
      val rawJson =
        if (cachedJson != null) {
          cachedJson
        } else {
          val generated = aiClient.generateJson(prompt, AiSchemaKind.ASK_BOOK)
          if (!isLocalOnDevice) {
            usageManager.recordUsage(prompt.length, generated.length)
            usageManager.putCachedPayload(cacheKey, "ask_book", generated)
          }
          generated
        }
      val parsed = askBookAdapter.fromJson(rawJson) ?: AskBookJsonPayload()
      val groundedCitations =
        parsed.citedChunks
          .mapNotNull { ref ->
            val chunk = topChunks.getOrNull(ref.chunkIndex) ?: return@mapNotNull null
            BookCitation(
              chunkIndex = ref.chunkIndex,
              chapterIndex = chunk.chapterIndex,
              chapterTitle = chunk.chapterTitle,
              paragraphIndex = chunk.paragraphStartIndex,
              pdfPageNumber = chunk.pdfPageNumber,
              quote = ref.quote.trim().ifBlank { chunk.text.take(120) },
            )
          }
          .distinctBy { "${it.chapterIndex}_${it.paragraphIndex}_${it.pdfPageNumber}" }
          .ifEmpty {
            listOfNotNull(
              topChunks.firstOrNull()?.let { c ->
                BookCitation(
                  chunkIndex = 0,
                  chapterIndex = c.chapterIndex,
                  chapterTitle = c.chapterTitle,
                  paragraphIndex = c.paragraphStartIndex,
                  pdfPageNumber = c.pdfPageNumber,
                  quote = c.text.take(120),
                )
              },
            )
          }

      val finalAnswer = parsed.answer.trim().ifBlank { "I found relevant passages in \"$bookTitle\"." }
      libraryDao?.insertBookChatMessage(
        AiBookMessageEntity(
          bookId = bookId,
          isUser = false,
          message = finalAnswer,
          citationsJson = citationListAdapter.toJson(groundedCitations),
        ),
      )
      AskBookResult(answer = finalAnswer, citations = groundedCitations, fromCache = cachedJson != null)
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val diag = recordAndLogFallback("askYourBook", t)
      val fallbackCitations = buildLocalCitations(topChunks)
      val fallbackAnswer =
        if (fallbackCitations.isNotEmpty()) {
          "Showing the closest matching passages inside \"$bookTitle\" — tap any citation pill to jump directly there."
        } else {
          diag.userMessage
        }
      libraryDao?.insertBookChatMessage(
        AiBookMessageEntity(
          bookId = bookId,
          isUser = false,
          message = fallbackAnswer,
          citationsJson = citationListAdapter.toJson(fallbackCitations),
        ),
      )
      AskBookResult(answer = fallbackAnswer, citations = fallbackCitations, diagnosticError = diag)
    }
  }

  suspend fun generateStudySummary(
    bookId: String,
    bookTitle: String,
    chapterIndex: Int?,
    chapterTitle: String?,
    sourceText: String,
    depth: SummaryDepth,
    isOnline: Boolean,
  ): Result<StudySummaryEntity> {
    val excerpt = sourceText.trim().take(5500)
    if (excerpt.isEmpty()) return Result.failure(IllegalArgumentException("No readable text available to summarize."))

    val isLocalOnDevice = aiClient.runsOfflineOnDevice
    val cacheKey = usageManager.buildCacheKey("summary", bookId, chapterTitle.orEmpty(), depth.name, excerpt.take(240))
    val cachedJson = if (isLocalOnDevice) null else usageManager.getCachedPayload(cacheKey)
    if (!isLocalOnDevice && !isOnline && cachedJson == null) {
      return Result.failure(IllegalStateException("Offline: internet is needed to generate a new summary. Saved summaries remain available offline."))
    }
    if (!isLocalOnDevice && cachedJson == null && projectAiUnavailableError != null) {
      return Result.failure(IllegalStateException(projectAiUnavailableError!!.userMessage))
    }
    if (!isLocalOnDevice && cachedJson == null && !usageManager.canMakeRequest()) {
      return Result.failure(IllegalStateException("Daily AI limit reached (${usageManager.dailyRequestLimit}/day)."))
    }

    val prompt =
      buildString {
        appendLine("Create a ${depth.label} summary (${depth.targetDescription}) strictly from this book excerpt.")
        appendLine("Match the language of the book excerpt (Arabic, French, or English).")
        appendLine("Book: $bookTitle${chapterTitle?.let { " — $it" }.orEmpty()}")
        appendLine("Excerpt:\n$excerpt")
      }

    return try {
      val jsonText =
        if (cachedJson != null) cachedJson
        else {
          val generated = aiClient.generateJson(prompt, AiSchemaKind.STUDY_SUMMARY)
          if (!isLocalOnDevice) {
            usageManager.recordUsage(prompt.length, generated.length)
            usageManager.putCachedPayload(cacheKey, "summary", generated)
          }
          generated
        }
      val parsed = summaryAdapter.fromJson(jsonText) ?: StudySummaryJsonPayload()
      val entity =
        StudySummaryEntity(
          id = UUID.randomUUID().toString(),
          bookId = bookId,
          bookTitle = bookTitle,
          chapterIndex = chapterIndex,
          chapterTitle = chapterTitle,
          depthLevel = depth.name,
          content = parsed.summary.trim().ifBlank { "Summary generated." },
          keyTakeawaysJson = stringListAdapter.toJson(parsed.keyTakeaways.filter { it.isNotBlank() }),
        )
      libraryDao?.upsertStudySummary(entity)
      Result.success(entity)
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val diag = recordAndLogFallback("generateStudySummary", t)
      Result.failure(IllegalStateException(diag.userMessage))
    }
  }

  suspend fun generateQuiz(
    bookId: String,
    bookTitle: String,
    sourceText: String,
    difficulty: QuizDifficulty,
    questionCount: Int = 5,
    isOnline: Boolean,
  ): Result<StudyQuizEntity> {
    val excerpt = sourceText.trim().take(5500)
    if (excerpt.isEmpty()) return Result.failure(IllegalArgumentException("No text extracted for quiz generation."))

    val isLocalOnDevice = aiClient.runsOfflineOnDevice
    val safeCount = questionCount.coerceIn(3, 8)
    val cacheKey = usageManager.buildCacheKey("quiz", bookId, difficulty.name, safeCount.toString(), excerpt.take(240))
    val cachedJson = if (isLocalOnDevice) null else usageManager.getCachedPayload(cacheKey)
    if (!isLocalOnDevice && !isOnline && cachedJson == null) {
      return Result.failure(IllegalStateException("Offline: internet is needed to create a new quiz. Saved quizzes remain playable offline."))
    }
    if (!isLocalOnDevice && cachedJson == null && projectAiUnavailableError != null) {
      return Result.failure(IllegalStateException(projectAiUnavailableError!!.userMessage))
    }
    if (!isLocalOnDevice && cachedJson == null && !usageManager.canMakeRequest()) {
      return Result.failure(IllegalStateException("Daily AI limit reached (${usageManager.dailyRequestLimit}/day)."))
    }

    val prompt =
      buildString {
        appendLine("Generate $safeCount ${difficulty.label} comprehension quiz questions strictly from this excerpt.")
        appendLine("Include a mix of MCQ (4 options), TRUE_FALSE (options: [\"True\", \"False\"]), and 1 SHORT_ANSWER.")
        appendLine("Match the language of the excerpt.")
        appendLine("Book: $bookTitle\nExcerpt:\n$excerpt")
      }

    return try {
      val jsonText =
        if (cachedJson != null) cachedJson
        else {
          val generated = aiClient.generateJson(prompt, AiSchemaKind.STUDY_QUIZ)
          if (!isLocalOnDevice) {
            usageManager.recordUsage(prompt.length, generated.length)
            usageManager.putCachedPayload(cacheKey, "quiz", generated)
          }
          generated
        }
      val parsed = quizAdapter.fromJson(jsonText) ?: StudyQuizJsonPayload()
      val cleanQuestions = parsed.questions.filter { it.prompt.isNotBlank() && it.correctAnswer.isNotBlank() }
      if (cleanQuestions.isEmpty()) {
        return Result.failure(IllegalStateException("Quiz generator returned zero valid questions. Please retry."))
      }
      val entity =
        StudyQuizEntity(
          id = UUID.randomUUID().toString(),
          bookId = bookId,
          bookTitle = bookTitle,
          title = parsed.title.ifBlank { "$bookTitle (${difficulty.label} Quiz)" },
          difficulty = difficulty.name,
          questionsJson = quizQuestionsAdapter.toJson(cleanQuestions),
          bestScore = 0,
          totalQuestions = cleanQuestions.size,
          attempts = 0,
        )
      libraryDao?.upsertStudyQuiz(entity)
      Result.success(entity)
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val diag = recordAndLogFallback("generateQuiz", t)
      Result.failure(IllegalStateException(diag.userMessage))
    }
  }

  suspend fun recordQuizAttempt(quiz: StudyQuizEntity, score: Int) {
    val best = maxOf(quiz.bestScore, score.coerceIn(0, quiz.totalQuestions))
    libraryDao?.updateQuizAttempt(quiz.id, best, quiz.attempts + 1)
  }

  suspend fun generateFlashcards(
    bookId: String,
    bookTitle: String,
    chapterRef: String,
    sourceText: String,
    cardCount: Int = 6,
    isOnline: Boolean,
  ): Result<List<FlashcardEntity>> {
    val excerpt = sourceText.trim().take(5000)
    if (excerpt.isEmpty()) return Result.failure(IllegalArgumentException("No text extracted for flashcards."))

    val isLocalOnDevice = aiClient.runsOfflineOnDevice
    val safeCount = cardCount.coerceIn(3, 10)
    val cacheKey = usageManager.buildCacheKey("flashcards", bookId, chapterRef, safeCount.toString(), excerpt.take(240))
    val cachedJson = if (isLocalOnDevice) null else usageManager.getCachedPayload(cacheKey)
    if (!isLocalOnDevice && !isOnline && cachedJson == null) {
      return Result.failure(IllegalStateException("Offline: internet is needed to generate new flashcards. Saved decks work offline."))
    }
    if (!isLocalOnDevice && cachedJson == null && projectAiUnavailableError != null) {
      return Result.failure(IllegalStateException(projectAiUnavailableError!!.userMessage))
    }
    if (!isLocalOnDevice && cachedJson == null && !usageManager.canMakeRequest()) {
      return Result.failure(IllegalStateException("Daily AI limit reached (${usageManager.dailyRequestLimit}/day)."))
    }

    val prompt =
      buildString {
        appendLine("Create $safeCount high-yield study flashcards (question/concept on front, concise answer on back) strictly from this excerpt.")
        appendLine("Match the language of the excerpt.")
        appendLine("Book: $bookTitle ($chapterRef)\nExcerpt:\n$excerpt")
      }

    return try {
      val jsonText =
        if (cachedJson != null) cachedJson
        else {
          val generated = aiClient.generateJson(prompt, AiSchemaKind.FLASHCARDS)
          if (!isLocalOnDevice) {
            usageManager.recordUsage(prompt.length, generated.length)
            usageManager.putCachedPayload(cacheKey, "flashcards", generated)
          }
          generated
        }
      val parsed = flashcardDeckAdapter.fromJson(jsonText) ?: FlashcardDeckJsonPayload()
      val now = System.currentTimeMillis()
      val entities =
        parsed.cards
          .filter { it.front.isNotBlank() && it.back.isNotBlank() }
          .map { card ->
            FlashcardEntity(
              id = UUID.randomUUID().toString(),
              bookId = bookId,
              bookTitle = bookTitle,
              front = card.front.trim(),
              back = card.back.trim(),
              chapterRef = card.chapterRef.ifBlank { chapterRef },
              masteryState = "NEW",
              repetitions = 0,
              easeFactor = 2.5f,
              intervalDays = 1,
              nextReviewAt = now,
              lastReviewedAt = 0L,
            )
          }
      if (entities.isEmpty()) {
        return Result.failure(IllegalStateException("Could not extract flashcards from this passage."))
      }
      libraryDao?.upsertFlashcards(entities)
      Result.success(entities)
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val diag = recordAndLogFallback("generateFlashcards", t)
      Result.failure(IllegalStateException(diag.userMessage))
    }
  }

  /**
   * SM-2 spaced repetition review update.
   * Quality scores: Difficult = 1, Review Later = 3, Known = 5.
   */
  suspend fun reviewFlashcard(card: FlashcardEntity, quality: Int, nowMs: Long = System.currentTimeMillis()): FlashcardEntity {
    val q = quality.coerceIn(0, 5)
    val nextEf =
      (card.easeFactor + (0.1f - (5 - q) * (0.08f + (5 - q) * 0.02f)))
        .coerceAtLeast(1.3f)

    val nextReps: Int
    val nextIntervalDays: Int
    val nextState: String

    if (q < 3) {
      nextReps = 0
      nextIntervalDays = 1
      nextState = "LEARNING"
    } else {
      nextReps = card.repetitions + 1
      nextIntervalDays =
        when (nextReps) {
          1 -> 1
          2 -> 6
          else -> (card.intervalDays * nextEf).roundToInt().coerceAtLeast(1)
        }
      nextState = if (nextReps >= 3 && q >= 4) "MASTERED" else "REVIEW"
    }

    val updated =
      card.copy(
        masteryState = nextState,
        repetitions = nextReps,
        easeFactor = nextEf,
        intervalDays = nextIntervalDays,
        lastReviewedAt = nowMs,
        nextReviewAt = nowMs + nextIntervalDays * 86_400_000L,
      )
    libraryDao?.upsertFlashcard(updated)
    return updated
  }

  suspend fun explainOrDefinePassage(
    bookTitle: String,
    passage: String,
    mode: PassageAiMode,
    isOnline: Boolean,
  ): Result<String> {
    val clean = passage.trim().take(2400)
    if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Passage is empty."))

    val isLocalOnDevice = aiClient.runsOfflineOnDevice
    val cacheKey = usageManager.buildCacheKey("passage_${mode.name}", bookTitle, clean)
    val cached = if (isLocalOnDevice) null else usageManager.getCachedPayload(cacheKey)
    if (cached != null) return Result.success(cached)

    if (!isLocalOnDevice && !isOnline) {
      return Result.failure(IllegalStateException("Offline: internet is required for AI ${mode.label}. Try ML Kit Offline Translate for on-device translation."))
    }
    if (!isLocalOnDevice && projectAiUnavailableError != null) {
      return Result.failure(IllegalStateException(projectAiUnavailableError!!.userMessage))
    }
    if (!isLocalOnDevice && !usageManager.canMakeRequest()) {
      return Result.failure(IllegalStateException("Daily AI limit reached (${usageManager.dailyRequestLimit}/day)."))
    }

    val instruction =
      when (mode) {
        PassageAiMode.EXPLAIN_SIMPLY ->
          "Explain this book passage clearly and simply in plain words (same language as the passage, under 150 words)."
        PassageAiMode.DEFINE_TERMS ->
          "Identify and concisely define the 3-5 most important terms or concepts in this passage (same language as the passage)."
      }
    val prompt = "$instruction\nBook: $bookTitle\nPassage:\n$clean"

    return try {
      val answer = aiClient.generateQuickText(prompt).trim()
      if (!isLocalOnDevice) {
        usageManager.recordUsage(prompt.length, answer.length)
        usageManager.putCachedPayload(cacheKey, "passage_${mode.name}", answer)
      }
      Result.success(answer)
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val diag = recordAndLogFallback("explainOrDefinePassage", t)
      Result.failure(IllegalStateException(diag.userMessage))
    }
  }

  fun summarizeAvailableContent(
    bookTitle: String,
    author: String,
    chapterTitle: String,
    excerptText: String,
  ): Flow<String> {
    if (!aiClient.runsOfflineOnDevice) {
      projectAiUnavailableError?.let { diag ->
        return flow { throw IllegalStateException(diag.userMessage) }
      }
    }
    val safeExcerpt = excerptText.take(6000)
    val prompt =
      buildString {
        appendLine("Summarize ONLY the following legitimate book excerpt cleanly in concise bullet points plus key takeaways.")
        appendLine("Do not invent plot events outside the excerpt.")
        appendLine("Book: $bookTitle by $author ($chapterTitle)")
        appendLine("Excerpt:")
        appendLine(safeExcerpt)
      }
    return aiClient.streamSummary(prompt).catch { t ->
      if (t is CancellationException) throw t
      val diag = recordAndLogFallback("summarizeAvailableContent", t)
      throw IllegalStateException(diag.userMessage)
    }
  }

  private suspend fun lookupVerifiedBooks(
    queries: List<String>,
    context: AiUserContext,
    isOnline: Boolean,
  ): List<BookItem> =
    lookupVerifiedMap(queries, context, isOnline)
      .values
      .flatten()
      .distinctBy { it.dedupKey }
      .take(10)

  private suspend fun lookupVerifiedMap(
    queries: List<String>,
    context: AiUserContext,
    isOnline: Boolean,
  ): Map<String, List<BookItem>> =
    coroutineScope {
      queries.map { q ->
        async {
          val res =
            searchRepository.search(
              query =
                SearchQuery(
                  query = q,
                  language = context.preferredLanguage,
                  priceFilter = if (context.freeOnly) PriceFilter.FREE_ONLY else PriceFilter.ALL,
                  tierScope = if (context.freeOnly) ProviderTier.FREE else null,
                ),
              isOnline = isOnline,
              forceRefresh = false,
            )
          q to res.books.take(4)
        }
      }.awaitAll().toMap()
    }
}
