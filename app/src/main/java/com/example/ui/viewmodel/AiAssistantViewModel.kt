package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.ai.AiUsageSnapshot
import com.example.core.ai.BookCitation
import com.example.core.ai.BookExtractionResult
import com.example.core.ai.BookRagEngine
import com.example.core.ai.local.CuratedLocalModels
import com.example.core.ai.local.DeviceAiCapabilities
import com.example.core.ai.local.DeviceAiCapabilityInspector
import com.example.core.ai.local.LocalAiChatEvent
import com.example.core.ai.local.LocalAssistantMode
import com.example.core.ai.local.LocalChatTurn
import com.example.core.ai.local.LocalEngineStatusSnapshot
import com.example.core.ai.local.LocalModelSpec
import com.example.core.ai.local.ModelTransferStatus
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.data.local.AiBookMessageEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FlashcardEntity
import com.example.data.local.LocalAiModelEntity
import com.example.data.local.StudyQuizEntity
import com.example.data.local.StudySummaryEntity
import com.example.data.repository.AiAssistantTurnResult
import com.example.data.repository.AiReadingPathStep
import com.example.data.repository.AiUserContext
import com.example.data.repository.QuizDifficulty
import com.example.data.repository.QuizQuestion
import com.example.data.repository.SummaryDepth
import com.example.reader.EpubParser
import com.example.reader.PlainTextParser
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AiWorkspaceTab {
  ASK_BOOK,
  DISCOVERY,
  STUDY_STUDIO,
  LOCAL_MODELS,
}

enum class AiAssistantChatMode {
  LOCAL_CHAT,
  CATALOG_DISCOVERY,
}

data class AiChatMessage(
  val id: String,
  val isUser: Boolean,
  val text: String,
  val verifiedBooks: List<BookItem> = emptyList(),
  val readingPathSteps: List<AiReadingPathStep> = emptyList(),
  val usedFallback: Boolean = false,
  val errorNote: String? = null,
  val isStreaming: Boolean = false,
  val isError: Boolean = false,
  val modelName: String? = null,
)

data class AiAssistantUiState(
  val messages: List<AiChatMessage> = emptyList(),
  val inputText: String = "",
  val chatMode: AiAssistantChatMode = AiAssistantChatMode.CATALOG_DISCOVERY,
  val readingLevel: String = "Intermediate",
  val preferredLanguage: LanguageFilter = LanguageFilter.ALL,
  val readingGoal: String = "Deepen knowledge",
  val dailyMinutes: Int = 20,
  val freeOnly: Boolean = false,
  val isThinking: Boolean = false,
  val generationStatusText: String? = null,
  val errorMessage: String? = null,
  val lastFailedPrompt: String? = null,
  val lastFailedMode: LocalAssistantMode = LocalAssistantMode.GENERAL_OFFLINE,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AiAssistantViewModel(
  private val container: AppContainer,
) : ViewModel() {

  private val aiRepo = container.aiAssistantRepository
  private val downloadRepo = container.downloadRepository
  private val prefs = container.preferencesStore
  private val modelManager = container.localModelDownloadManager
  private val localEngine = container.localLlmEngine
  private val localAiClient = container.localAiAssistantClient

  private val _uiState = MutableStateFlow(AiAssistantUiState())
  val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

  val isOnline: StateFlow<Boolean> = container.connectivityObserver.isOnline

  val localModelCatalog: List<LocalModelSpec> = CuratedLocalModels.catalog
  val installedLocalModels: StateFlow<List<LocalAiModelEntity>> =
    modelManager.installedModels.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val modelTransfers: StateFlow<Map<String, ModelTransferStatus>> = modelManager.transfers
  val engineStatus: StateFlow<LocalEngineStatusSnapshot> = localEngine.status
  private val _deviceCapabilities =
    MutableStateFlow(
      DeviceAiCapabilities(
        totalRamMb = 4096,
        availableRamMb = 2048,
        availableStorageBytes = 0L,
        totalStorageBytes = 0L,
        supportedAbis = android.os.Build.SUPPORTED_ABIS.toList(),
      ),
    )
  val deviceCapabilities: StateFlow<DeviceAiCapabilities> = _deviceCapabilities.asStateFlow()
  private val _modelStatusMessage = MutableStateFlow<String?>(null)
  val modelStatusMessage: StateFlow<String?> = _modelStatusMessage.asStateFlow()

  val downloadedBooks: StateFlow<List<DownloadedBookEntity>> =
    downloadRepo.downloadedBooks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val downloadedIds: StateFlow<Set<String>> =
    downloadedBooks
      .map { list -> list.map { it.bookId }.toSet() }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val todayUsage: StateFlow<AiUsageSnapshot> =
    aiRepo.observeTodayUsage().stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5000),
      AiUsageSnapshot(
        dateKey = aiRepo.usageManager.todayDateKey(),
        requestsUsed = 0,
        dailyLimit = aiRepo.usageManager.dailyRequestLimit,
        estimatedTokens = 0,
      ),
    )

  private val _activeTab = MutableStateFlow(AiWorkspaceTab.DISCOVERY)
  val activeTab: StateFlow<AiWorkspaceTab> = _activeTab.asStateFlow()

  private val _selectedBookId = MutableStateFlow<String?>(null)
  val selectedBookId: StateFlow<String?> = _selectedBookId.asStateFlow()

  val selectedBookMessages: StateFlow<List<AiBookMessageEntity>> =
    _selectedBookId
      .flatMapLatest { bookId ->
        if (bookId == null) flowOf(emptyList()) else aiRepo.observeBookChatMessages(bookId)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val studySummaries: StateFlow<List<StudySummaryEntity>> =
    aiRepo.observeAllSummaries().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val studyQuizzes: StateFlow<List<StudyQuizEntity>> =
    aiRepo.observeAllQuizzes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val flashcards: StateFlow<List<FlashcardEntity>> =
    aiRepo.observeAllFlashcards().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _bookQuestionInput = MutableStateFlow("")
  val bookQuestionInput: StateFlow<String> = _bookQuestionInput.asStateFlow()

  private val _isBookThinking = MutableStateFlow(false)
  val isBookThinking: StateFlow<Boolean> = _isBookThinking.asStateFlow()

  private val _bookStatusMessage = MutableStateFlow<String?>(null)
  val bookStatusMessage: StateFlow<String?> = _bookStatusMessage.asStateFlow()

  private val _isStudyGenerating = MutableStateFlow(false)
  val isStudyGenerating: StateFlow<Boolean> = _isStudyGenerating.asStateFlow()

  private val _studyStatusMessage = MutableStateFlow<String?>(null)
  val studyStatusMessage: StateFlow<String?> = _studyStatusMessage.asStateFlow()

  private var activeJob: Job? = null
  private var userPinnedChatMode: Boolean = false
  private val extractionCache = mutableMapOf<String, BookExtractionResult>()

  init {
    viewModelScope.launch(Dispatchers.IO) {
      _deviceCapabilities.value = DeviceAiCapabilityInspector.inspect(container.appContext)
    }
    viewModelScope.launch {
      downloadedBooks.collect { list ->
        val current = _selectedBookId.value
        if (list.isNotEmpty() && (current == null || list.none { it.bookId == current })) {
          _selectedBookId.value = list.first().bookId
        }
      }
    }
    viewModelScope.launch {
      installedLocalModels.collect { models ->
        if (!userPinnedChatMode) {
          val targetMode =
            if (models.isNotEmpty()) AiAssistantChatMode.LOCAL_CHAT
            else AiAssistantChatMode.CATALOG_DISCOVERY
          _uiState.update { it.copy(chatMode = targetMode) }
        }
      }
    }
  }

  fun selectWorkspaceTab(tab: AiWorkspaceTab) {
    _activeTab.value = tab
  }

  fun selectBook(bookId: String) {
    _selectedBookId.value = bookId
    _bookStatusMessage.value = null
  }

  fun openBookWorkspace(bookId: String, passageToAsk: String? = null) {
    _activeTab.value = AiWorkspaceTab.ASK_BOOK
    _selectedBookId.value = bookId
    _bookStatusMessage.value = null
    if (!passageToAsk.isNullOrBlank()) {
      _bookQuestionInput.value = "Explain the key meaning and context of this passage:\n\"${passageToAsk.trim().take(360)}\""
    }
  }

  fun onBookQuestionChange(text: String) {
    _bookQuestionInput.value = text
  }

  fun clearBookStatus() {
    _bookStatusMessage.value = null
  }

  fun clearStudyStatus() {
    _studyStatusMessage.value = null
  }

  fun askSelectedBook(overrideQuestion: String? = null) {
    val question = (overrideQuestion ?: _bookQuestionInput.value).trim()
    val bookId = _selectedBookId.value
    val book = downloadedBooks.value.firstOrNull { it.bookId == bookId }
    if (book == null || question.isEmpty() || _isBookThinking.value) return

    if (overrideQuestion == null) {
      _bookQuestionInput.value = ""
    }
    _isBookThinking.value = true
    _bookStatusMessage.value = null

    viewModelScope.launch {
      try {
        val extraction = getOrExtractBookChunks(book)
        if (extraction.isScannedOrEmpty) {
          _bookStatusMessage.value =
            "\"${book.title}\" appears to contain scanned images or empty text; OCR-only PDFs cannot be indexed."
        }
        val result =
          aiRepo.askYourBook(
            bookId = book.bookId,
            bookTitle = book.title,
            question = question,
            chunks = extraction.chunks,
            isOnline = isOnline.value,
          )
        _bookStatusMessage.value = result.diagnosticError?.userMessage
      } catch (c: CancellationException) {
        throw c
      } catch (t: Throwable) {
        _bookStatusMessage.value = t.localizedMessage ?: "Unable to query book."
      } finally {
        _isBookThinking.value = false
      }
    }
  }

  fun clearSelectedBookChat() {
    val id = _selectedBookId.value ?: return
    viewModelScope.launch {
      aiRepo.clearBookChat(id)
    }
  }

  fun generateStudySummary(depth: SummaryDepth) {
    val bookId = _selectedBookId.value ?: return
    val book = downloadedBooks.value.firstOrNull { it.bookId == bookId } ?: return
    if (_isStudyGenerating.value) return

    _isStudyGenerating.value = true
    _studyStatusMessage.value = null
    viewModelScope.launch {
      try {
        val extraction = getOrExtractBookChunks(book)
        val sourceText = buildStudyExcerpt(extraction)
        val res =
          aiRepo.generateStudySummary(
            bookId = book.bookId,
            bookTitle = book.title,
            chapterIndex = book.currentChapterIndex,
            chapterTitle =
              extraction.chunks.firstOrNull { it.chapterIndex == book.currentChapterIndex }?.chapterTitle
                ?: extraction.chunks.firstOrNull()?.chapterTitle,
            sourceText = sourceText,
            depth = depth,
            isOnline = isOnline.value,
          )
        _studyStatusMessage.value =
          res.fold(
            onSuccess = { "${depth.label} summary saved offline." },
            onFailure = { it.localizedMessage ?: "Failed to create summary." },
          )
      } finally {
        _isStudyGenerating.value = false
      }
    }
  }

  fun generateStudyQuiz(difficulty: QuizDifficulty, questionCount: Int = 5) {
    val bookId = _selectedBookId.value ?: return
    val book = downloadedBooks.value.firstOrNull { it.bookId == bookId } ?: return
    if (_isStudyGenerating.value) return

    _isStudyGenerating.value = true
    _studyStatusMessage.value = null
    viewModelScope.launch {
      try {
        val extraction = getOrExtractBookChunks(book)
        val sourceText = buildStudyExcerpt(extraction)
        val res =
          aiRepo.generateQuiz(
            bookId = book.bookId,
            bookTitle = book.title,
            sourceText = sourceText,
            difficulty = difficulty,
            questionCount = questionCount,
            isOnline = isOnline.value,
          )
        _studyStatusMessage.value =
          res.fold(
            onSuccess = { "Created ${it.totalQuestions}-question ${difficulty.label} quiz offline." },
            onFailure = { it.localizedMessage ?: "Failed to create quiz." },
          )
      } finally {
        _isStudyGenerating.value = false
      }
    }
  }

  fun recordQuizAttempt(quiz: StudyQuizEntity, score: Int) {
    viewModelScope.launch {
      aiRepo.recordQuizAttempt(quiz, score)
      _studyStatusMessage.value = "Recorded quiz score: $score / ${quiz.totalQuestions}"
    }
  }

  fun generateFlashcards(cardCount: Int = 6) {
    val bookId = _selectedBookId.value ?: return
    val book = downloadedBooks.value.firstOrNull { it.bookId == bookId } ?: return
    if (_isStudyGenerating.value) return

    _isStudyGenerating.value = true
    _studyStatusMessage.value = null
    viewModelScope.launch {
      try {
        val extraction = getOrExtractBookChunks(book)
        val sourceText = buildStudyExcerpt(extraction)
        val chapterRef =
          extraction.chunks.firstOrNull { it.chapterIndex == book.currentChapterIndex }?.chapterTitle
            ?: extraction.chunks.firstOrNull()?.chapterTitle
            ?: "Overview"
        val res =
          aiRepo.generateFlashcards(
            bookId = book.bookId,
            bookTitle = book.title,
            chapterRef = chapterRef,
            sourceText = sourceText,
            cardCount = cardCount,
            isOnline = isOnline.value,
          )
        _studyStatusMessage.value =
          res.fold(
            onSuccess = { "Added ${it.size} spaced-repetition flashcards offline." },
            onFailure = { it.localizedMessage ?: "Failed to create flashcards." },
          )
      } finally {
        _isStudyGenerating.value = false
      }
    }
  }

  fun reviewFlashcard(card: FlashcardEntity, quality: Int) {
    viewModelScope.launch {
      aiRepo.reviewFlashcard(card, quality)
    }
  }

  fun decodeCitations(json: String): List<BookCitation> = aiRepo.decodeCitations(json)

  fun decodeTakeaways(json: String): List<String> = aiRepo.decodeTakeaways(json)

  fun decodeQuizQuestions(json: String): List<QuizQuestion> = aiRepo.decodeQuizQuestions(json)

  private suspend fun getOrExtractBookChunks(book: DownloadedBookEntity): BookExtractionResult {
    extractionCache[book.bookId]?.let { return it }
    val file = File(book.localFilePath)
    val format = runCatching { BookFormat.valueOf(book.format) }.getOrDefault(BookFormat.EPUB)
    val extracted =
      when (format) {
        BookFormat.PDF ->
          BookRagEngine.extractPdfChunks(
            context = container.appContext,
            bookId = book.bookId,
            pdfFile = file,
          )
        BookFormat.HTML ->
          withContext(Dispatchers.IO) {
            if (!file.exists()) BookExtractionResult(emptyList(), 0, isScannedOrEmpty = true, pageCount = 0)
            else {
              val doc = PlainTextParser.parse(file, isHtml = true, fallbackTitle = book.title)
              val chunks = BookRagEngine.indexParsedDocument(book.bookId, doc)
              BookExtractionResult(chunks, chunks.sumOf { it.text.length }, chunks.isEmpty(), doc.chapters.size)
            }
          }
        BookFormat.TXT ->
          withContext(Dispatchers.IO) {
            if (!file.exists()) BookExtractionResult(emptyList(), 0, isScannedOrEmpty = true, pageCount = 0)
            else {
              val doc = PlainTextParser.parse(file, isHtml = false, fallbackTitle = book.title)
              val chunks = BookRagEngine.indexParsedDocument(book.bookId, doc)
              BookExtractionResult(chunks, chunks.sumOf { it.text.length }, chunks.isEmpty(), doc.chapters.size)
            }
          }
        else ->
          withContext(Dispatchers.IO) {
            if (!file.exists()) BookExtractionResult(emptyList(), 0, isScannedOrEmpty = true, pageCount = 0)
            else {
              val doc = EpubParser.parse(file)
              val chunks = BookRagEngine.indexParsedDocument(book.bookId, doc)
              BookExtractionResult(chunks, chunks.sumOf { it.text.length }, chunks.isEmpty(), doc.chapters.size)
            }
          }
      }
    extractionCache[book.bookId] = extracted
    return extracted
  }

  private fun buildStudyExcerpt(extraction: BookExtractionResult): String {
    if (extraction.chunks.isEmpty()) return ""
    val sampled = BookRagEngine.retrieveRelevantChunks("", extraction.chunks, topK = 6, maxTotalChars = 5200)
    return sampled.joinToString("\n\n") { chunk ->
      val header = chunk.pdfPageNumber?.let { "[Page $it]" } ?: "[${chunk.chapterTitle}]"
      "$header\n${chunk.text}"
    }
  }

  fun onInputChange(text: String) {
    _uiState.update { it.copy(inputText = text) }
  }

  fun setChatMode(mode: AiAssistantChatMode) {
    userPinnedChatMode = true
    _uiState.update { it.copy(chatMode = mode, errorMessage = null) }
  }

  fun setReadingLevel(level: String) {
    _uiState.update { it.copy(readingLevel = level) }
  }

  fun setLanguagePreference(lang: LanguageFilter) {
    _uiState.update { it.copy(preferredLanguage = lang) }
  }

  fun setReadingGoal(goal: String) {
    _uiState.update { it.copy(readingGoal = goal) }
  }

  fun setDailyMinutes(minutes: Int) {
    _uiState.update { it.copy(dailyMinutes = minutes.coerceIn(5, 180)) }
  }

  fun toggleFreeOnly() {
    _uiState.update { it.copy(freeOnly = !it.freeOnly) }
  }

  fun sendMessage(overridePrompt: String? = null) {
    val prompt = (overridePrompt ?: _uiState.value.inputText).trim()
    if (prompt.isEmpty() || _uiState.value.isThinking) return

    val activeInstalled =
      installedLocalModels.value.firstOrNull { it.isSelected } ?: installedLocalModels.value.firstOrNull()
    val useLocalChat =
      _uiState.value.chatMode == AiAssistantChatMode.LOCAL_CHAT ||
        (!userPinnedChatMode && activeInstalled != null)

    if (useLocalChat) {
      executeLocalStreamingChat(
        prompt = prompt,
        mode = LocalAssistantMode.GENERAL_OFFLINE,
        clearInputField = overridePrompt == null,
      )
    } else {
      discoverWithBooks(
        overridePrompt = prompt,
        clearInputField = overridePrompt == null,
      )
    }
  }

  fun discoverWithBooks(
    overridePrompt: String? = null,
    clearInputField: Boolean = true,
  ) {
    val prompt = (overridePrompt ?: _uiState.value.inputText).trim()
    if (prompt.isEmpty() || _uiState.value.isThinking) return

    val userMsg =
      AiChatMessage(
        id = "u_${System.nanoTime()}",
        isUser = true,
        text = prompt,
      )
    _uiState.update {
      it.copy(
        messages = it.messages + userMsg,
        inputText = if (clearInputField) "" else it.inputText,
        isThinking = true,
        generationStatusText = "Analyzing preferences & verifying real catalogs…",
        errorMessage = null,
        lastFailedPrompt = null,
      )
    }

    activeJob?.cancel()
    activeJob =
      viewModelScope.launch {
        try {
          val state = _uiState.value
          val localBooks = downloadRepo.downloadedBooks.first()
          val appPrefs = prefs.getCurrentAppPreferences()
          val ctx =
            AiUserContext(
              readingLevel = state.readingLevel,
              preferredLanguage = state.preferredLanguage,
              favoriteCategories = appPrefs.preferredCategories.toList(),
              readingGoal = state.readingGoal,
              dailyMinutes = state.dailyMinutes,
              freeOnly = state.freeOnly,
              recentBookTitles = localBooks.take(6).map { it.title },
            )
          val result: AiAssistantTurnResult =
            aiRepo.askAssistant(
              userPrompt = prompt,
              context = ctx,
              isOnline = isOnline.value,
            )
          container.rememberBooks(result.verifiedBooks)
          container.rememberBooks(result.readingPathSteps.mapNotNull { it.verifiedBook })
          val aiMsg =
            AiChatMessage(
              id = "a_${System.nanoTime()}",
              isUser = false,
              text = result.replyText,
              verifiedBooks = result.verifiedBooks,
              readingPathSteps = result.readingPathSteps,
              usedFallback = result.usedFallback,
              errorNote = result.errorNote,
            )
          _uiState.update {
            it.copy(
              messages = it.messages + aiMsg,
              isThinking = false,
              generationStatusText = null,
              errorMessage = result.errorNote,
            )
          }
        } catch (c: CancellationException) {
          throw c
        } catch (t: Throwable) {
          _uiState.update {
            it.copy(
              isThinking = false,
              generationStatusText = null,
              errorMessage = t.localizedMessage ?: "AI Assistant error",
            )
          }
        } finally {
          _uiState.update { it.copy(isThinking = false, generationStatusText = null) }
        }
      }
  }

  fun startDownload(book: BookItem, opt: BookDownloadOption) {
    container.rememberBook(book)
    downloadRepo.startDownload(book, opt)
  }

  fun rememberBook(book: BookItem) = container.rememberBook(book)

  fun sendLocalStudyPrompt(
    prompt: String,
    mode: LocalAssistantMode = LocalAssistantMode.GENERAL_OFFLINE,
  ) {
    val clean = prompt.trim()
    if (clean.isEmpty() || _uiState.value.isThinking) return
    executeLocalStreamingChat(prompt = clean, mode = mode, clearInputField = true)
  }

  private fun executeLocalStreamingChat(
    prompt: String,
    mode: LocalAssistantMode,
    clearInputField: Boolean,
  ) {
    val rawHistory =
      _uiState.value.messages
        .filter { !it.isError && !it.isStreaming && it.text.isNotBlank() && it.verifiedBooks.isEmpty() }
        .map { LocalChatTurn(isUser = it.isUser, text = it.text) }
    val priorHistory =
      buildList<LocalChatTurn> {
        for (turn in rawHistory) {
          if (isEmpty() && !turn.isUser) continue
          val prev = lastOrNull()
          if (prev != null && prev.isUser == turn.isUser) {
            this[lastIndex] = prev.copy(text = "${prev.text}\n${turn.text}")
          } else {
            add(turn)
          }
        }
        if (lastOrNull()?.isUser == true) removeAt(lastIndex)
      }

    val userMsg =
      AiChatMessage(
        id = "u_${System.nanoTime()}",
        isUser = true,
        text = prompt,
      )
    val streamingAiId = "a_${System.nanoTime()}"
    val activeModelName =
      (installedLocalModels.value.firstOrNull { it.isSelected } ?: installedLocalModels.value.firstOrNull())
        ?.displayName
        ?.substringBefore(" (")

    _uiState.update {
      it.copy(
        messages = it.messages + userMsg,
        inputText = if (clearInputField) "" else it.inputText,
        isThinking = true,
        generationStatusText =
          activeModelName?.let { name -> "Preparing $name…" } ?: "Generating locally…",
        errorMessage = null,
        lastFailedPrompt = null,
      )
    }

    activeJob?.cancel()
    activeJob =
      viewModelScope.launch {
        try {
          val langCode = _uiState.value.preferredLanguage.code.ifBlank {
            prefs.getCurrentAppPreferences().appLanguage.code
          }
          localAiClient
            .streamLocalChatTurn(
              userPrompt = prompt,
              history = priorHistory,
              mode = mode,
              languageHint = langCode,
            )
            .collect { event ->
              when (event) {
                is LocalAiChatEvent.LoadingModel -> {
                  _uiState.update {
                    it.copy(generationStatusText = "Loading ${event.modelName.substringBefore(" (")}…")
                  }
                }

                is LocalAiChatEvent.Thinking -> {
                  _uiState.update {
                    it.copy(generationStatusText = "${event.modelName.substringBefore(" (")} is thinking…")
                  }
                }

                is LocalAiChatEvent.ContentDelta -> {
                  _uiState.update { state ->
                    val updatedList =
                      upsertStreamingAssistantMessage(
                        current = state.messages,
                        streamingId = streamingAiId,
                        text = event.accumulatedText,
                        modelName = event.modelName,
                        isStreaming = true,
                        usedFallback = false,
                      )
                    state.copy(
                      messages = updatedList,
                      generationStatusText = "Generating with ${event.modelName.substringBefore(" (")}…",
                    )
                  }
                }

                is LocalAiChatEvent.Completed -> {
                  _uiState.update { state ->
                    val updatedList =
                      upsertStreamingAssistantMessage(
                        current = state.messages,
                        streamingId = streamingAiId,
                        text = event.fullText,
                        modelName = event.modelName,
                        isStreaming = false,
                        usedFallback = !event.usedNativeWeights,
                      )
                    state.copy(
                      messages = updatedList,
                      isThinking = false,
                      generationStatusText = null,
                      errorMessage = null,
                      lastFailedPrompt = null,
                    )
                  }
                }

                is LocalAiChatEvent.Failed -> {
                  val errMsg = event.message
                  _uiState.update { state ->
                    val pruned =
                      state.messages.filterNot { it.id == streamingAiId && it.text.isBlank() }
                    val errorBubble =
                      AiChatMessage(
                        id = "e_${System.nanoTime()}",
                        isUser = false,
                        text = errMsg,
                        isError = true,
                        errorNote = errMsg,
                        modelName = activeModelName,
                      )
                    state.copy(
                      messages = pruned + errorBubble,
                      isThinking = false,
                      generationStatusText = null,
                      errorMessage = errMsg,
                      lastFailedPrompt = prompt,
                      lastFailedMode = mode,
                    )
                  }
                }
              }
            }
        } catch (c: CancellationException) {
          _uiState.update { state ->
            state.copy(
              messages =
                state.messages.map {
                  if (it.id == streamingAiId) it.copy(isStreaming = false) else it
                },
              isThinking = false,
              generationStatusText = null,
            )
          }
          throw c
        } catch (t: Throwable) {
          val errMsg = t.localizedMessage?.takeIf { it.isNotBlank() } ?: "Local AI inference error."
          _uiState.update { state ->
            val pruned = state.messages.filterNot { it.id == streamingAiId && it.text.isBlank() }
            val errorBubble =
              AiChatMessage(
                id = "e_${System.nanoTime()}",
                isUser = false,
                text = errMsg,
                isError = true,
                errorNote = errMsg,
                modelName = activeModelName,
              )
            state.copy(
              messages = pruned + errorBubble,
              isThinking = false,
              generationStatusText = null,
              errorMessage = errMsg,
              lastFailedPrompt = prompt,
              lastFailedMode = mode,
            )
          }
        } finally {
          _uiState.update { state ->
            state.copy(
              messages = state.messages.map { if (it.isStreaming) it.copy(isStreaming = false) else it },
              isThinking = false,
              generationStatusText = null,
            )
          }
        }
      }
  }

  private fun upsertStreamingAssistantMessage(
    current: List<AiChatMessage>,
    streamingId: String,
    text: String,
    modelName: String?,
    isStreaming: Boolean,
    usedFallback: Boolean,
  ): List<AiChatMessage> {
    val idx = current.indexOfFirst { it.id == streamingId }
    val msg =
      AiChatMessage(
        id = streamingId,
        isUser = false,
        text = text,
        usedFallback = usedFallback,
        isStreaming = isStreaming,
        modelName = modelName,
      )
    return if (idx >= 0) {
      current.toMutableList().apply { set(idx, msg) }
    } else {
      current + msg
    }
  }

  fun stopGeneration() {
    localEngine.cancelActiveGeneration()
    activeJob?.cancel()
    activeJob = null
    _uiState.update { state ->
      state.copy(
        messages = state.messages.map { if (it.isStreaming) it.copy(isStreaming = false) else it },
        isThinking = false,
        generationStatusText = null,
      )
    }
  }

  fun retryLastFailedPrompt() {
    val prompt = _uiState.value.lastFailedPrompt ?: return
    val mode = _uiState.value.lastFailedMode
    if (_uiState.value.isThinking) return
    _uiState.update { state ->
      val trimmed =
        if (state.messages.lastOrNull()?.isError == true) state.messages.dropLast(1)
        else state.messages
      val withoutDupUser =
        if (trimmed.lastOrNull()?.let { it.isUser && it.text == prompt } == true) trimmed.dropLast(1)
        else trimmed
      state.copy(messages = withoutDupUser, errorMessage = null, lastFailedPrompt = null)
    }
    executeLocalStreamingChat(prompt = prompt, mode = mode, clearInputField = false)
  }

  fun clearDiscoveryChat() {
    stopGeneration()
    _uiState.update {
      it.copy(
        messages = emptyList(),
        errorMessage = null,
        lastFailedPrompt = null,
        generationStatusText = null,
      )
    }
    viewModelScope.launch {
      localEngine.resetConversation()
    }
  }

  fun refreshDeviceCapabilities() {
    _deviceCapabilities.value = DeviceAiCapabilityInspector.inspect(container.appContext)
  }

  fun downloadLocalModel(spec: LocalModelSpec) {
    refreshDeviceCapabilities()
    modelManager.startDownload(spec, isResume = false)
    _modelStatusMessage.value = null
  }

  fun pauseLocalModel(modelId: String) {
    modelManager.pauseDownload(modelId)
  }

  fun resumeLocalModel(modelId: String) {
    modelManager.resumeDownload(modelId)
  }

  fun cancelLocalModel(modelId: String) {
    modelManager.cancelDownload(modelId)
  }

  fun selectLocalModel(modelId: String) {
    viewModelScope.launch {
      val prevId = engineStatus.value.loadedModelId
      modelManager.selectModel(modelId)
      if (prevId != null && prevId != modelId) {
        localEngine.unloadModel()
      } else {
        localEngine.resetConversation()
      }
      userPinnedChatMode = false
      _uiState.update { it.copy(chatMode = AiAssistantChatMode.LOCAL_CHAT, errorMessage = null) }
      val selected = modelManager.getActiveInstalledModel()
      val prepNote =
        if (selected != null) {
          val prepRes =
            localEngine.prepareModel(
              modelId = selected.modelId,
              modelName = selected.displayName,
              modelPath = selected.filePath,
              minRamMb = selected.minRamMb,
            )
          prepRes.fold(
            onSuccess = { "Activated local model: ${selected.displayName} (Ready)" },
            onFailure = { "Selected ${selected.displayName}, initialization warning: ${it.localizedMessage}" },
          )
        } else {
          "Activated local model: ${CuratedLocalModels.findById(modelId)?.displayName ?: modelId}"
        }
      _modelStatusMessage.value = prepNote
    }
  }

  fun deleteLocalModel(modelId: String) {
    viewModelScope.launch {
      if (engineStatus.value.loadedModelId == modelId) {
        localEngine.unloadModel()
      }
      modelManager.deleteModel(modelId)
      refreshDeviceCapabilities()
      _modelStatusMessage.value = "Removed local model from device storage."
    }
  }

  fun clearModelStatusMessage() {
    _modelStatusMessage.value = null
  }

  class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      AiAssistantViewModel(container) as T
  }
}
