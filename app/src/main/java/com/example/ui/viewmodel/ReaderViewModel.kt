package com.example.ui.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.ai.BookRagEngine
import com.example.core.model.BookFormat
import com.example.core.translation.LanguagePackState
import com.example.core.translation.TranslationOutcome
import com.example.data.local.BookmarkEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.PageTurnStyle
import com.example.data.local.PdfFitMode
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderImageZoomSettings
import com.example.data.local.ReaderSettings
import com.example.data.local.ReaderThemeMode
import com.example.data.local.ReadingDirectionMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.TranslationVisibilityMode
import com.example.data.repository.PassageAiMode
import com.example.reader.BookPaginationHelper
import com.example.reader.EpubParser
import com.example.reader.InBookSearchMatch
import com.example.reader.ParsedBookDocument
import com.example.reader.PdfReaderEngine
import com.example.reader.PlainTextParser
import com.example.reader.ReaderPageSlice
import com.example.reader.ReaderParagraph
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ReaderPassageActionState {
  data object Idle : ReaderPassageActionState
  data class Loading(val actionLabel: String) : ReaderPassageActionState
  data class Translation(val outcome: TranslationOutcome, val sourceText: String) : ReaderPassageActionState
  data class AiExplanation(val title: String, val body: String, val mode: PassageAiMode) : ReaderPassageActionState
  data class Error(val message: String) : ReaderPassageActionState
}

enum class PendingTranslationScope {
  NONE,
  SINGLE_PASSAGE,
  CURRENT_EPUB_PAGE,
  CURRENT_PDF_PAGE,
}

data class ReaderOverlayTranslationState(
  val isVisible: Boolean = false,
  val isLoading: Boolean = false,
  val isDownloadingPacks: Boolean = false,
  val title: String = "",
  val originalText: String = "",
  val outcome: TranslationOutcome? = null,
  val pendingScope: PendingTranslationScope = PendingTranslationScope.NONE,
  val pendingChapterIndex: Int = 0,
  val pendingParagraphIndex: Int? = null,
  val pendingSlice: ReaderPageSlice? = null,
)

data class ReaderUiState(
  val isLoading: Boolean = true,
  val errorMessage: String? = null,
  val bookEntity: DownloadedBookEntity? = null,
  val format: BookFormat = BookFormat.EPUB,
  val document: ParsedBookDocument? = null,
  val currentChapterIndex: Int = 0,
  val anchorParagraphIndex: Int = 0,
  val currentPdfPage: Int = 0,
  val pdfPageCount: Int = 0,
  val pdfBitmap: Bitmap? = null,
  val pdfNeighborPageIndex: Int? = null,
  val pdfNeighborBitmap: Bitmap? = null,
  val isRenderingPdf: Boolean = false,
  val pdfNightInvert: Boolean = false,
  val pdfZoomScale: Float = 1f,
  val searchQuery: String = "",
  val searchMatches: List<InBookSearchMatch> = emptyList(),
  val scrollToParagraphIndex: Int? = null,
  val isSummarizing: Boolean = false,
  val aiChapterSummary: String? = null,
  val aiSummaryError: String? = null,
)

class ReaderViewModel(
  private val bookId: String,
  private val container: AppContainer,
  private val initialChapter: Int = -1,
  private val initialParagraph: Int = -1,
  private val initialPdfPage: Int = -1,
  private val pdfEngineFactory: (File) -> PdfReaderEngine = { file -> PdfReaderEngine(file, container.appContext) },
  private val preferredFormat: String = "",
) : ViewModel() {

  private val readerRepo = container.readerRepository
  private val collectionsRepo = container.collectionsRepository
  private val aiRepo = container.aiAssistantRepository
  private val translationManager = container.mlKitTranslationManager
  private val prefs = container.preferencesStore

  private val _uiState = MutableStateFlow(ReaderUiState())
  val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

  val isOnline: StateFlow<Boolean> = container.connectivityObserver.isOnline

  val settings: StateFlow<ReaderSettings> =
    prefs.readerSettings.stateIn(viewModelScope, SharingStarted.Eagerly, ReaderSettings())

  val imageZoomSettings: StateFlow<ReaderImageZoomSettings> =
    prefs.imageZoomSettings.stateIn(viewModelScope, SharingStarted.Eagerly, ReaderImageZoomSettings())

  val targetTranslationLang: StateFlow<String> =
    prefs.appPreferences
      .map { it.translationTargetLangCode }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "ar")

  val bookmarks: StateFlow<List<BookmarkEntity>> =
    readerRepo.observeBookmarks(bookId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val highlights: StateFlow<List<HighlightEntity>> =
    readerRepo.observeHighlights(bookId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val translationPacks: StateFlow<List<LanguagePackState>> = translationManager.packStates

  val translationCacheBytes: StateFlow<Long> =
    readerRepo.observeTranslationCacheBytes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

  val translationCacheCount: StateFlow<Int> =
    readerRepo.observeTranslationCacheCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  private val _contextualActionState = MutableStateFlow<ReaderPassageActionState>(ReaderPassageActionState.Idle)
  val contextualActionState: StateFlow<ReaderPassageActionState> = _contextualActionState.asStateFlow()

  private val _paragraphTranslations =
    MutableStateFlow<Map<Pair<Int, Int>, TranslationOutcome.Success>>(emptyMap())
  val paragraphTranslations: StateFlow<Map<Pair<Int, Int>, TranslationOutcome.Success>> =
    _paragraphTranslations.asStateFlow()

  private val _overlayTranslation = MutableStateFlow(ReaderOverlayTranslationState())
  val overlayTranslation: StateFlow<ReaderOverlayTranslationState> = _overlayTranslation.asStateFlow()

  private val _pdfPageText = MutableStateFlow<String?>(null)
  val pdfPageText: StateFlow<String?> = _pdfPageText.asStateFlow()

  private val initialDisplayMetrics = container.appContext.resources.displayMetrics
  private var pdfEngine: PdfReaderEngine? = null
  private var pdfViewportWidthPx: Int = initialDisplayMetrics.widthPixels.coerceIn(480, 1180)
  @Volatile private var textViewportWidthDp: Float =
    (initialDisplayMetrics.widthPixels / initialDisplayMetrics.density.coerceAtLeast(1f)).coerceIn(300f, 900f)
  @Volatile private var textViewportHeightDp: Float =
    ((initialDisplayMetrics.heightPixels / initialDisplayMetrics.density.coerceAtLeast(1f)) - 140f).coerceIn(360f, 1200f)
  private var pdfRenderDebounceJob: Job? = null
  private var pdfZoomPersistJob: Job? = null
  private val pdfPageTextCache =
    object : LinkedHashMap<Int, String>(8, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, String>?): Boolean = size > 8
    }
  private val sessionStartMs = System.currentTimeMillis()
  private var pagesOrSlicesViewed = 1
  private var sessionLogged = false
  private val readerSessionId = java.util.UUID.randomUUID().toString()
  @Volatile private var activeFormatName: String = preferredFormat.trim().uppercase()

  init {
    loadBook()
  }

  private fun loadBook() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, errorMessage = null) }
      try {
        val loadedMeta =
          withContext(Dispatchers.IO) {
            val entity =
              readerRepo.getBookForFormat(bookId, preferredFormat)
                ?: error("Book is not registered in offline library.")
            val file = File(entity.localFilePath)
            if (!file.exists()) error("Local book file not found on device.")

            val format = runCatching { BookFormat.valueOf(entity.format.uppercase()) }.getOrDefault(BookFormat.EPUB)
            activeFormatName = format.name
            container.downloadRepository.registerOpenReaderFile(
              sessionId = readerSessionId,
              bookId = bookId,
              format = format.name,
              filePath = file.absolutePath,
            )
            Triple(entity, file, format)
          }
        val entity = loadedMeta.first
        val file = loadedMeta.second
        val format = loadedMeta.third

        if (format == BookFormat.PDF) {
          val openedEngineRef = java.util.concurrent.atomic.AtomicReference<PdfReaderEngine?>(null)
          try {
            val nightInvert = _uiState.value.pdfNightInvert
            val (engine, savedZoom, page, initialBitmap) =
              withContext(Dispatchers.IO) {
                val (eng, zoomPrefs) =
                  coroutineScope {
                    val engineDef = async {
                      pdfEngineFactory(file).also { created ->
                        openedEngineRef.getAndSet(created)?.let { prev -> runCatching { prev.close() } }
                      }
                    }
                    val zoomPrefsDef = async {
                      runCatching { prefs.imageZoomSettings.first() }.getOrDefault(ReaderImageZoomSettings())
                    }
                    engineDef.await() to zoomPrefsDef.await()
                  }
                val maxZoom = zoomPrefs.maxZoomScale.coerceIn(2.0f, 8.0f)
                val z = runCatching { prefs.getPdfBookZoom(bookId, maxZoom) }.getOrDefault(1.0f).coerceIn(1.0f, maxZoom)
                val maxPage = (eng.pageCount - 1).coerceAtLeast(0)
                val p =
                  if (initialPdfPage > 0) (initialPdfPage - 1).coerceIn(0, maxPage)
                  else entity.currentPdfPage.coerceIn(0, maxPage)
                val bmp =
                  runCatching {
                    eng.renderPage(
                      pageIndex = p,
                      targetWidthPx = pdfViewportWidthPx,
                      nightInvert = nightInvert,
                      zoomScale = z,
                    )
                  }.getOrNull()
                listOf(eng, z, p, bmp)
              }
            val typedEngine = engine as PdfReaderEngine
            pdfEngine = typedEngine
            openedEngineRef.set(null)
            val typedZoom = savedZoom as Float
            val typedPage = page as Int
            val typedBitmap = initialBitmap as Bitmap?
            _uiState.update {
              it.copy(
                isLoading = false,
                bookEntity = entity,
                format = format,
                currentPdfPage = typedPage,
                pdfPageCount = typedEngine.pageCount,
                pdfZoomScale = typedZoom,
                pdfBitmap = typedBitmap,
                isRenderingPdf = typedBitmap == null,
              )
            }
            if (typedBitmap == null) {
              renderPdfPage(typedPage, zoomScale = typedZoom)
            }
          } catch (ce: CancellationException) {
            val leaked = openedEngineRef.getAndSet(null)
            runCatching { leaked?.close() }
            if (pdfEngine === leaked) pdfEngine = null
            throw ce
          } catch (t: Throwable) {
            val leaked = openedEngineRef.getAndSet(null)
            runCatching { leaked?.close() }
            if (pdfEngine === leaked) pdfEngine = null
            throw t
          }
        } else {
          val startChapterHint = if (initialChapter >= 0) initialChapter else entity.currentChapterIndex
          val progressiveResult =
            withContext(Dispatchers.IO) {
              when (format) {
                BookFormat.EPUB -> EpubParser.parseProgressive(file, targetChapterHint = startChapterHint)
                BookFormat.HTML ->
                  com.example.reader.ProgressiveEpubResult(
                    PlainTextParser.parse(file, isHtml = true, fallbackTitle = entity.title),
                  )
                else ->
                  com.example.reader.ProgressiveEpubResult(
                    PlainTextParser.parse(file, isHtml = false, fallbackTitle = entity.title),
                  )
              }
            }
          val doc = progressiveResult.initialDocument
          val maxChapter = (doc.chapters.size - 1).coerceAtLeast(0)
          val startChapter =
            if (initialChapter >= 0) initialChapter.coerceIn(0, maxChapter)
            else entity.currentChapterIndex.coerceIn(0, maxChapter)
          val startPara =
            if (initialParagraph >= 0) initialParagraph
            else entity.currentScrollOffset.coerceAtLeast(0)
          val targetPara = if (initialParagraph >= 0) initialParagraph else null

          _uiState.update {
            it.copy(
              isLoading = false,
              bookEntity = entity,
              format = format,
              document = doc,
              currentChapterIndex = startChapter,
              anchorParagraphIndex = startPara,
              scrollToParagraphIndex = targetPara,
            )
          }
          saveTextProgress(startChapter, startPara)

          val remainingLoader = progressiveResult.loadRemaining
          if (remainingLoader != null) {
            viewModelScope.launch(Dispatchers.IO) {
              delay(180L)
              val fullDoc = remainingLoader()
              val s = settings.value
              if (s.pageTurnStyle != PageTurnStyle.SCROLL) {
                withContext(Dispatchers.Default) {
                  val rtl =
                    when (s.readingDirectionMode) {
                      ReadingDirectionMode.RTL -> true
                      ReadingDirectionMode.LTR -> false
                      ReadingDirectionMode.AUTO -> s.forceRtl || fullDoc.isRtl || entity.isRtl
                    }
                  BookPaginationHelper.paginate(
                    document = fullDoc,
                    fontSizeSp = s.fontSizeSp,
                    lineHeightMultiplier = s.lineHeightMultiplier,
                    marginDp = s.marginDp,
                    viewportWidthDp = textViewportWidthDp,
                    viewportHeightDp = textViewportHeightDp,
                    forceRtl = rtl,
                  )
                }
              }
              _uiState.update { cur ->
                if (cur.document == null) cur else cur.copy(document = fullDoc)
              }
            }
          }
        }
      } catch (ce: CancellationException) {
        container.downloadRepository.unregisterOpenReaderFile(readerSessionId)
        throw ce
      } catch (t: Throwable) {
        container.downloadRepository.unregisterOpenReaderFile(readerSessionId)
        _uiState.update {
          it.copy(
            isLoading = false,
            errorMessage = "Unable to open book: ${t.localizedMessage ?: "Corrupt or unsupported file"}",
          )
        }
      }
    }
  }

  fun updateTextViewportDp(widthDp: Float, heightDp: Float) {
    if (widthDp > 100f && heightDp > 100f) {
      textViewportWidthDp = widthDp
      textViewportHeightDp = heightDp
    }
  }

  fun updatePdfViewportWidthPx(widthPx: Int) {
    val st = _uiState.value
    val tolerance = if (st.pdfZoomScale <= 1.05f) 120 else 64
    if (widthPx > 100 && kotlin.math.abs(pdfViewportWidthPx - widthPx) > tolerance) {
      pdfViewportWidthPx = widthPx
      if (pdfEngine != null && st.format == BookFormat.PDF && !st.isLoading) {
        renderPdfPage(st.currentPdfPage, zoomScale = st.pdfZoomScale)
      }
    }
  }

  fun selectChapter(index: Int, scrollToParagraph: Int? = null) {
    val doc = _uiState.value.document ?: return
    val clamped = index.coerceIn(0, (doc.chapters.size - 1).coerceAtLeast(0))
    if (clamped != _uiState.value.currentChapterIndex) {
      pagesOrSlicesViewed++
    }
    val paraAnchor = (scrollToParagraph ?: 0).coerceAtLeast(0)
    _uiState.update {
      it.copy(
        currentChapterIndex = clamped,
        anchorParagraphIndex = paraAnchor,
        scrollToParagraphIndex = scrollToParagraph,
      )
    }
    saveTextProgress(clamped, paraAnchor)
  }

  fun recordPageTurn(
    chapterIndex: Int,
    anchorParagraphIndex: Int,
    pageOrSliceIndex: Int,
    totalPages: Int,
  ) {
    pagesOrSlicesViewed++
    val doc = _uiState.value.document ?: return
    val safeChapter = chapterIndex.coerceIn(0, (doc.chapters.size - 1).coerceAtLeast(0))
    val safeAnchorPara = anchorParagraphIndex.coerceAtLeast(0)
    val safeTotal = totalPages.coerceAtLeast(1)
    val progress = ((pageOrSliceIndex + 1).toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
    _uiState.update {
      it.copy(
        currentChapterIndex = safeChapter,
        anchorParagraphIndex = safeAnchorPara,
      )
    }
    viewModelScope.launch {
      readerRepo.saveProgress(
        bookId = bookId,
        chapterIndex = safeChapter,
        scrollOffset = safeAnchorPara,
        pdfPage = 0,
        totalCount = safeTotal,
        progressPercent = progress,
        isRtl = isEffectiveRtl(),
        format = activeFormatName,
      )
    }
  }

  fun isEffectiveRtl(): Boolean {
    val st = settings.value
    val doc = _uiState.value.document
    val entity = _uiState.value.bookEntity
    return when (st.readingDirectionMode) {
      ReadingDirectionMode.RTL -> true
      ReadingDirectionMode.LTR -> false
      ReadingDirectionMode.AUTO -> st.forceRtl || (doc?.isRtl == true) || (entity?.isRtl == true)
    }
  }

  fun clearScrollTarget() {
    _uiState.update { it.copy(scrollToParagraphIndex = null) }
  }

  fun saveTextProgress(chapterIndex: Int, scrollOffset: Int) {
    val doc = _uiState.value.document ?: return
    val total = doc.chapters.size.coerceAtLeast(1)
    val progress = ((chapterIndex + 1).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    viewModelScope.launch {
      readerRepo.saveProgress(
        bookId = bookId,
        chapterIndex = chapterIndex,
        scrollOffset = scrollOffset,
        pdfPage = 0,
        totalCount = total,
        progressPercent = progress,
        isRtl = isEffectiveRtl(),
        format = activeFormatName,
      )
    }
  }

  fun goToPdfPage(pageIndex: Int) {
    val engine = pdfEngine ?: return
    val safe = pageIndex.coerceIn(0, (engine.pageCount - 1).coerceAtLeast(0))
    if (safe != _uiState.value.currentPdfPage) {
      pagesOrSlicesViewed++
    }
    val zoomScale = _uiState.value.pdfZoomScale
    val preRenderedNeighbor =
      if (_uiState.value.pdfNeighborPageIndex == safe) _uiState.value.pdfNeighborBitmap else null
    _uiState.update {
      it.copy(
        currentPdfPage = safe,
        pdfBitmap = preRenderedNeighbor ?: it.pdfBitmap,
        pdfNeighborPageIndex = null,
        pdfNeighborBitmap = null,
      )
    }
    if (preRenderedNeighbor == null || zoomScale > 1.25f) {
      renderPdfPage(safe, zoomScale = zoomScale)
    } else {
      viewModelScope.launch {
        engine.pruneCacheToActivePage(safe, _uiState.value.pdfNightInvert)
      }
    }
    val total = engine.pageCount.coerceAtLeast(1)
    val progress = ((safe + 1).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    viewModelScope.launch {
      readerRepo.saveProgress(
        bookId = bookId,
        chapterIndex = 0,
        scrollOffset = 0,
        pdfPage = safe,
        totalCount = total,
        progressPercent = progress,
        isRtl = isEffectiveRtl(),
        format = activeFormatName,
      )
    }
  }

  fun setPdfZoomScale(
    scale: Float,
    immediateRender: Boolean = false,
    immediatePersist: Boolean = false,
  ) {
    val maxZoom = imageZoomSettings.value.maxZoomScale.coerceIn(2.0f, 8.0f)
    val clamped = scale.coerceIn(1.0f, maxZoom)
    if (kotlin.math.abs(_uiState.value.pdfZoomScale - clamped) < 0.005f && !immediateRender) return
    _uiState.update { it.copy(pdfZoomScale = clamped) }

    pdfZoomPersistJob?.cancel()
    pdfZoomPersistJob =
      viewModelScope.launch {
        if (!immediatePersist) delay(220L)
        prefs.savePdfBookZoom(bookId, clamped, maxZoom)
      }

    pdfRenderDebounceJob?.cancel()
    pdfRenderDebounceJob =
      viewModelScope.launch {
        if (!immediateRender) delay(150L)
        renderPdfPageInternal(_uiState.value.currentPdfPage, zoomScale = clamped)
      }
  }

  fun zoomPdfIn() {
    val maxZoom = imageZoomSettings.value.maxZoomScale.coerceIn(2.0f, 8.0f)
    val next = (_uiState.value.pdfZoomScale + 0.25f).coerceIn(1.0f, maxZoom)
    setPdfZoomScale(next, immediateRender = true, immediatePersist = true)
  }

  fun zoomPdfOut() {
    val maxZoom = imageZoomSettings.value.maxZoomScale.coerceIn(2.0f, 8.0f)
    val rawNext = _uiState.value.pdfZoomScale - 0.25f
    val next = if (rawNext <= 1.05f) 1.0f else rawNext.coerceIn(1.0f, maxZoom)
    setPdfZoomScale(next, immediateRender = true, immediatePersist = true)
  }

  fun resetPdfZoom() {
    setPdfZoomScale(1.0f, immediateRender = true, immediatePersist = true)
  }

  fun togglePdfDoubleTapZoom() {
    val zoomPrefs = imageZoomSettings.value
    val target =
      if (_uiState.value.pdfZoomScale > 1.25f) {
        1.0f
      } else {
        zoomPrefs.doubleTapZoomScale.coerceIn(1.5f, zoomPrefs.maxZoomScale)
      }
    setPdfZoomScale(target, immediateRender = true, immediatePersist = true)
  }

  fun setPdfFitMode(fitMode: PdfFitMode) {
    viewModelScope.launch {
      prefs.updateImageZoomSettings { it.copy(fitMode = fitMode) }
    }
  }

  fun setPdfMaxZoomScale(maxZoom: Float) {
    val safeMax = maxZoom.coerceIn(2.0f, 8.0f)
    viewModelScope.launch {
      prefs.updateImageZoomSettings { current ->
        current.copy(
          maxZoomScale = safeMax,
          doubleTapZoomScale = current.doubleTapZoomScale.coerceIn(1.5f, safeMax),
        )
      }
    }
    if (_uiState.value.pdfZoomScale > safeMax) {
      setPdfZoomScale(safeMax, immediateRender = true, immediatePersist = true)
    }
  }

  fun setPdfDoubleTapZoomScale(doubleTapZoom: Float) {
    viewModelScope.launch {
      prefs.updateImageZoomSettings { current ->
        val maxZoom = current.maxZoomScale.coerceIn(2.0f, 8.0f)
        current.copy(doubleTapZoomScale = doubleTapZoom.coerceIn(1.5f, maxZoom))
      }
    }
  }

  fun rotatePdfClockwise() {
    viewModelScope.launch {
      prefs.updateImageZoomSettings { current ->
        current.copy(rotationDegrees = (current.rotationDegrees + 90) % 360)
      }
    }
  }

  fun resetPdfImageSettings() {
    viewModelScope.launch {
      prefs.resetImageZoomSettings()
    }
    setPdfZoomScale(1.0f, immediateRender = true, immediatePersist = true)
  }

  fun preparePdfCurlNeighbor(targetPage: Int) {
    val engine = pdfEngine ?: return
    if (targetPage !in 0 until engine.pageCount) return
    if (_uiState.value.pdfNeighborPageIndex == targetPage && _uiState.value.pdfNeighborBitmap != null) return
    viewModelScope.launch {
      try {
        val bmp =
          engine.getCachedOrRenderNeighbor(
            pageIndex = targetPage,
            targetWidthPx = pdfViewportWidthPx,
            nightInvert = _uiState.value.pdfNightInvert,
            zoomScale = _uiState.value.pdfZoomScale,
          )
        if (bmp != null) {
          _uiState.update {
            it.copy(
              pdfNeighborPageIndex = targetPage,
              pdfNeighborBitmap = bmp,
            )
          }
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: OutOfMemoryError) {
        // Ignore background neighbor pre-render OOM cleanly
      } catch (_: Throwable) {
        // Ignore background neighbor pre-render failures
      }
    }
  }

  fun clearPdfCurlNeighbor() {
    val activePage = _uiState.value.currentPdfPage
    val night = _uiState.value.pdfNightInvert
    _uiState.update { it.copy(pdfNeighborPageIndex = null, pdfNeighborBitmap = null) }
    viewModelScope.launch {
      pdfEngine?.pruneCacheToActivePage(activePage, night)
    }
  }

  fun togglePdfNightInvert() {
    val next = !_uiState.value.pdfNightInvert
    _uiState.update {
      it.copy(
        pdfNightInvert = next,
        pdfNeighborPageIndex = null,
        pdfNeighborBitmap = null,
      )
    }
    renderPdfPage(_uiState.value.currentPdfPage, zoomScale = _uiState.value.pdfZoomScale)
  }

  private fun renderPdfPage(
    pageIndex: Int,
    zoomScale: Float = _uiState.value.pdfZoomScale,
  ) {
    viewModelScope.launch {
      renderPdfPageInternal(pageIndex, zoomScale)
    }
  }

  private suspend fun renderPdfPageInternal(
    pageIndex: Int,
    zoomScale: Float,
  ) {
    val engine = pdfEngine ?: return
    _uiState.update { it.copy(isRenderingPdf = it.pdfBitmap == null) }
    try {
      val bmp =
        engine.renderPage(
          pageIndex = pageIndex,
          targetWidthPx = pdfViewportWidthPx,
          nightInvert = _uiState.value.pdfNightInvert,
          zoomScale = zoomScale,
        )
      _uiState.update { it.copy(pdfBitmap = bmp, isRenderingPdf = false) }
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: OutOfMemoryError) {
      _uiState.update {
        it.copy(
          isRenderingPdf = false,
          pdfZoomScale = 1.0f,
          errorMessage = "Device memory is low for high zoom; reset to Fit scale.",
        )
      }
    } catch (err: Throwable) {
      _uiState.update { it.copy(isRenderingPdf = false, errorMessage = err.localizedMessage) }
    }
  }

  private suspend fun getOrExtractPdfPageText(pdfFile: File, oneBasedPage: Int): String {
    synchronized(pdfPageTextCache) {
      pdfPageTextCache[oneBasedPage]?.let { return it }
    }
    val extracted =
      BookRagEngine.extractSinglePdfPageText(
        context = container.appContext,
        pdfFile = pdfFile,
        oneBasedPage = oneBasedPage,
      )
    if (extracted.isNotBlank()) {
      synchronized(pdfPageTextCache) {
        pdfPageTextCache[oneBasedPage] = extracted
      }
    }
    return extracted
  }

  fun loadCurrentPdfPageText() {
    val entity = _uiState.value.bookEntity ?: return
    val pageOneBased = _uiState.value.currentPdfPage + 1
    viewModelScope.launch {
      _contextualActionState.value = ReaderPassageActionState.Loading("Extracting page $pageOneBased text…")
      val extracted = getOrExtractPdfPageText(File(entity.localFilePath), pageOneBased)
      _contextualActionState.value = ReaderPassageActionState.Idle
      _pdfPageText.value =
        extracted.ifBlank {
          "No selectable text on PDF Page $pageOneBased (may be scanned image)."
        }
    }
  }

  fun clearPdfPageText() {
    _pdfPageText.value = null
  }

  fun setTargetTranslationLang(code: String) {
    viewModelScope.launch {
      prefs.updateAppPreferences { it.copy(translationTargetLangCode = code.lowercase()) }
    }
  }

  private suspend fun translateWithLocalCache(
    text: String,
    sourceLangCode: String,
    targetLangCode: String,
  ): TranslationOutcome {
    val clean = text.trim()
    if (clean.isEmpty()) return TranslationOutcome.Failure("Select or open non-empty text to translate.")

    val cached = readerRepo.getCachedTranslation(clean, sourceLangCode, targetLangCode)
    if (cached != null) {
      return TranslationOutcome.Success(
        translatedText = cached.translatedText,
        sourceLangCode = cached.sourceLangCode,
        targetLangCode = cached.targetLangCode,
        targetIsRtl = cached.targetIsRtl,
        fromCache = true,
      )
    }

    val outcome =
      translationManager.translateText(
        text = clean,
        sourceLangCode = sourceLangCode,
        targetLangCode = targetLangCode,
        isOnline = isOnline.value,
      )
    if (outcome is TranslationOutcome.Success) {
      readerRepo.saveCachedTranslation(bookId, clean, outcome)
    }
    return outcome
  }

  fun translatePassage(
    text: String,
    targetLangOverride: String? = null,
    chapterIndex: Int? = null,
    paragraphIndex: Int? = null,
    showInOverlay: Boolean = false,
  ) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    val targetCode = (targetLangOverride ?: targetTranslationLang.value).lowercase()
    val sourceLang =
      translationManager.detectLikelySourceLanguage(
        sampleText = clean,
        bookLanguageHint = _uiState.value.bookEntity?.language,
      )

    viewModelScope.launch {
      _contextualActionState.value = ReaderPassageActionState.Loading("Translating to ${targetCode.uppercase()}…")
      if (showInOverlay) {
        _overlayTranslation.value =
          ReaderOverlayTranslationState(
            isVisible = true,
            isLoading = true,
            title = "Passage Translation (${sourceLang.uppercase()} → ${targetCode.uppercase()})",
            originalText = clean,
            pendingScope = PendingTranslationScope.SINGLE_PASSAGE,
            pendingChapterIndex = chapterIndex ?: _uiState.value.currentChapterIndex,
            pendingParagraphIndex = paragraphIndex,
          )
      }

      val outcome = translateWithLocalCache(clean, sourceLang, targetCode)
      _contextualActionState.value = ReaderPassageActionState.Translation(outcome, clean)

      if (outcome is TranslationOutcome.Success && chapterIndex != null && paragraphIndex != null) {
        _paragraphTranslations.update { it + ((chapterIndex to paragraphIndex) to outcome) }
      }

      if (showInOverlay || outcome is TranslationOutcome.MissingLanguagePack) {
        _overlayTranslation.update {
          it.copy(
            isVisible = showInOverlay || it.isVisible,
            isLoading = false,
            title = "Passage Translation (${sourceLang.uppercase()} → ${targetCode.uppercase()})",
            originalText = clean,
            outcome = outcome,
            pendingScope = PendingTranslationScope.SINGLE_PASSAGE,
            pendingChapterIndex = chapterIndex ?: _uiState.value.currentChapterIndex,
            pendingParagraphIndex = paragraphIndex,
          )
        }
      }
    }
  }

  fun translateCurrentEpubPage(
    slice: ReaderPageSlice,
    targetLangOverride: String? = null,
  ) {
    val paragraphs = slice.paragraphs.filter { it.text.isNotBlank() }
    if (paragraphs.isEmpty()) return
    val targetCode = (targetLangOverride ?: targetTranslationLang.value).lowercase()
    val combinedSource = paragraphs.joinToString("\n\n") { it.text }
    val sourceLang =
      translationManager.detectLikelySourceLanguage(
        sampleText = combinedSource,
        bookLanguageHint = _uiState.value.bookEntity?.language,
      )
    val shouldShowOverlay = settings.value.translationDisplayMode == TranslationDisplayMode.OVERLAY

    viewModelScope.launch {
      _overlayTranslation.value =
        ReaderOverlayTranslationState(
          isVisible = shouldShowOverlay,
          isLoading = true,
          title = "${slice.chapterTitle} • Page ${slice.pageInChapter}/${slice.totalPagesInChapter}",
          originalText = combinedSource,
          pendingScope = PendingTranslationScope.CURRENT_EPUB_PAGE,
          pendingChapterIndex = slice.chapterIndex,
          pendingSlice = slice,
        )

      val translatedChunks = mutableListOf<String>()
      var anyFromCache = false
      var missingPack: TranslationOutcome.MissingLanguagePack? = null
      var failureOutcome: TranslationOutcome.Failure? = null

      for (para in paragraphs) {
        when (val res = translateWithLocalCache(para.text, sourceLang, targetCode)) {
          is TranslationOutcome.Success -> {
            if (res.fromCache) anyFromCache = true
            translatedChunks += res.translatedText
            _paragraphTranslations.update { map ->
              map + ((slice.chapterIndex to para.index) to res)
            }
          }
          is TranslationOutcome.MissingLanguagePack -> {
            missingPack = res
            break
          }
          is TranslationOutcome.Failure -> {
            failureOutcome = res
            break
          }
        }
      }

      if (missingPack != null) {
        _overlayTranslation.update {
          it.copy(
            isVisible = true,
            isLoading = false,
            outcome = missingPack,
            pendingScope = PendingTranslationScope.CURRENT_EPUB_PAGE,
            pendingSlice = slice,
          )
        }
      } else if (failureOutcome != null) {
        _overlayTranslation.update {
          it.copy(
            isVisible = true,
            isLoading = false,
            outcome = failureOutcome,
          )
        }
      } else {
        val targetIsRtl = translationManager.optionForCode(targetCode)?.isRtl == true
        val pageOutcome =
          TranslationOutcome.Success(
            translatedText = translatedChunks.joinToString("\n\n"),
            sourceLangCode = sourceLang,
            targetLangCode = targetCode,
            targetIsRtl = targetIsRtl,
            fromCache = anyFromCache,
          )
        _overlayTranslation.update {
          it.copy(
            isVisible = shouldShowOverlay,
            isLoading = false,
            outcome = pageOutcome,
            pendingScope = PendingTranslationScope.NONE,
          )
        }
      }
    }
  }

  fun translateCurrentPdfPage(targetLangOverride: String? = null) {
    val entity = _uiState.value.bookEntity ?: return
    val pageOneBased = _uiState.value.currentPdfPage + 1
    val targetCode = (targetLangOverride ?: targetTranslationLang.value).lowercase()

    viewModelScope.launch {
      _overlayTranslation.value =
        ReaderOverlayTranslationState(
          isVisible = true,
          isLoading = true,
          title = "PDF Page $pageOneBased Translation",
          originalText = "",
          pendingScope = PendingTranslationScope.CURRENT_PDF_PAGE,
        )

      val extracted =
        getOrExtractPdfPageText(File(entity.localFilePath), pageOneBased).trim()

      if (extracted.isBlank()) {
        _overlayTranslation.update {
          it.copy(
            isVisible = true,
            isLoading = false,
            outcome =
              TranslationOutcome.Failure(
                "No selectable text on PDF Page $pageOneBased (scanned image PDFs cannot be translated without OCR).",
              ),
          )
        }
        return@launch
      }

      val sourceLang =
        translationManager.detectLikelySourceLanguage(
          sampleText = extracted,
          bookLanguageHint = entity.language,
        )
      val outcome = translateWithLocalCache(extracted, sourceLang, targetCode)
      _overlayTranslation.update {
        it.copy(
          isVisible = true,
          isLoading = false,
          title = "PDF Page $pageOneBased (${sourceLang.uppercase()} → ${targetCode.uppercase()})",
          originalText = extracted,
          outcome = outcome,
          pendingScope =
            if (outcome is TranslationOutcome.MissingLanguagePack) PendingTranslationScope.CURRENT_PDF_PAGE
            else PendingTranslationScope.NONE,
        )
      }
    }
  }

  fun approveAndDownloadMissingPacks(langCodes: List<String>) {
    if (langCodes.isEmpty()) return
    viewModelScope.launch {
      _overlayTranslation.update { it.copy(isDownloadingPacks = true) }
      val currentCtx = _contextualActionState.value
      val downloadRes = translationManager.downloadLanguagePair(langCodes)
      _overlayTranslation.update { it.copy(isDownloadingPacks = false) }

      if (downloadRes.isFailure) {
        val errMsg = downloadRes.exceptionOrNull()?.localizedMessage ?: "Failed to download language pack."
        _overlayTranslation.update { it.copy(outcome = TranslationOutcome.Failure(errMsg)) }
        _contextualActionState.value = ReaderPassageActionState.Translation(TranslationOutcome.Failure(errMsg), "")
        return@launch
      }

      // Retry pending translation only after explicit user download finished
      val pending = _overlayTranslation.value
      when (pending.pendingScope) {
        PendingTranslationScope.CURRENT_EPUB_PAGE -> {
          pending.pendingSlice?.let { translateCurrentEpubPage(it) }
        }
        PendingTranslationScope.CURRENT_PDF_PAGE -> {
          translateCurrentPdfPage()
        }
        PendingTranslationScope.SINGLE_PASSAGE -> {
          val text =
            pending.originalText.ifBlank {
              (currentCtx as? ReaderPassageActionState.Translation)?.sourceText.orEmpty()
            }
          if (text.isNotBlank()) {
            translatePassage(
              text = text,
              chapterIndex = pending.pendingChapterIndex,
              paragraphIndex = pending.pendingParagraphIndex,
              showInOverlay = pending.isVisible,
            )
          }
        }
        PendingTranslationScope.NONE -> {
          val ctxText = (currentCtx as? ReaderPassageActionState.Translation)?.sourceText.orEmpty()
          if (ctxText.isNotBlank()) {
            translatePassage(ctxText)
          }
        }
      }
    }
  }

  fun dismissOverlayTranslation() {
    _overlayTranslation.update { it.copy(isVisible = false) }
  }

  fun clearParagraphTranslations() {
    _paragraphTranslations.value = emptyMap()
    _overlayTranslation.value = ReaderOverlayTranslationState()
  }

  fun clearAllCachedTranslations() {
    viewModelScope.launch {
      readerRepo.clearAllTranslationCache()
      clearParagraphTranslations()
    }
  }

  fun explainOrDefinePassage(text: String, mode: PassageAiMode) {
    val clean = text.trim()
    val bookTitle = _uiState.value.bookEntity?.title ?: "Book"
    if (clean.isEmpty()) return
    viewModelScope.launch {
      _contextualActionState.value = ReaderPassageActionState.Loading("${mode.label}…")
      val result =
        aiRepo.explainOrDefinePassage(
          bookTitle = bookTitle,
          passage = clean,
          mode = mode,
          isOnline = isOnline.value,
        )
      result.onSuccess { answer ->
        _contextualActionState.value =
          ReaderPassageActionState.AiExplanation(
            title = mode.label,
            body = answer,
            mode = mode,
          )
      }.onFailure { err ->
        _contextualActionState.value =
          ReaderPassageActionState.Error(err.localizedMessage ?: "Unable to analyze passage.")
      }
    }
  }

  fun clearContextualAction() {
    _contextualActionState.value = ReaderPassageActionState.Idle
  }

  fun summarizeCurrentChapter() {
    val state = _uiState.value
    val entity = state.bookEntity ?: return
    val ch = state.document?.chapters?.getOrNull(state.currentChapterIndex) ?: return
    val excerpt = ch.paragraphs.joinToString("\n") { it.text }.take(6000)
    if (excerpt.isBlank()) return

    if (!isOnline.value) {
      _uiState.update {
        it.copy(
          isSummarizing = false,
          aiChapterSummary = "",
          aiSummaryError = "You appear to be offline. Connect to the internet to summarize chapters, or use ML Kit Offline Translate.",
        )
      }
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(isSummarizing = true, aiChapterSummary = "", aiSummaryError = null) }
      try {
        aiRepo.summarizeAvailableContent(
          bookTitle = entity.title,
          author = entity.authors,
          chapterTitle = ch.title,
          excerptText = excerpt,
        ).collect { partial ->
          _uiState.update { it.copy(aiChapterSummary = partial) }
        }
        _uiState.update { it.copy(isSummarizing = false) }
      } catch (c: CancellationException) {
        throw c
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            isSummarizing = false,
            aiSummaryError = aiRepo.classifyError(t).userMessage,
          )
        }
      }
    }
  }

  fun dismissChapterSummary() {
    _uiState.update { it.copy(aiChapterSummary = null, aiSummaryError = null, isSummarizing = false) }
  }

  fun addBookmark(snippet: String = "") {
    val state = _uiState.value
    viewModelScope.launch {
      if (state.format == BookFormat.PDF) {
        readerRepo.addBookmark(
          bookId = bookId,
          chapterIndex = 0,
          chapterTitle = "Page ${state.currentPdfPage + 1}",
          scrollOffset = 0,
          pdfPage = state.currentPdfPage,
          snippet = snippet.ifBlank { "PDF Page ${state.currentPdfPage + 1} of ${state.pdfPageCount}" },
        )
      } else {
        val doc = state.document ?: return@launch
        val ch = doc.chapters.getOrNull(state.currentChapterIndex) ?: return@launch
        val preview = snippet.ifBlank { ch.paragraphs.firstOrNull { it.index >= state.anchorParagraphIndex }?.text ?: ch.paragraphs.firstOrNull()?.text ?: ch.title }
        readerRepo.addBookmark(
          bookId = bookId,
          chapterIndex = ch.index,
          chapterTitle = ch.title,
          scrollOffset = state.anchorParagraphIndex,
          pdfPage = 0,
          snippet = preview,
        )
      }
    }
  }

  fun removeBookmark(id: Long) {
    viewModelScope.launch { readerRepo.removeBookmark(id) }
  }

  fun addHighlight(
    chapterIndex: Int,
    paragraphIndex: Int,
    pdfPage: Int,
    selectedText: String,
    colorKey: String,
    note: String = "",
  ) {
    viewModelScope.launch {
      readerRepo.addHighlight(
        bookId = bookId,
        chapterIndex = chapterIndex,
        paragraphIndex = paragraphIndex,
        pdfPage = pdfPage,
        selectedText = selectedText,
        colorKey = colorKey,
        note = note,
      )
    }
  }

  fun updateHighlight(id: Long, colorKey: String, note: String) {
    viewModelScope.launch { readerRepo.updateHighlight(id, colorKey, note) }
  }

  fun deleteHighlight(id: Long) {
    viewModelScope.launch { readerRepo.deleteHighlight(id) }
  }

  fun searchInBook(query: String) {
    val doc = _uiState.value.document
    val matches = if (doc != null) EpubParser.searchInDocument(doc, query) else emptyList()
    _uiState.update { it.copy(searchQuery = query, searchMatches = matches) }
  }

  fun updateFontSize(delta: Float) {
    val next = (settings.value.fontSizeSp + delta).coerceIn(12f, 48f)
    setFontSize(next)
  }

  fun setFontSize(sizeSp: Float) {
    val clamped = sizeSp.coerceIn(12f, 48f)
    viewModelScope.launch {
      prefs.updateReaderSettings { it.copy(fontSizeSp = clamped) }
    }
  }

  fun resetFontSize() {
    setFontSize(18f)
  }

  fun updateLineHeight(multiplier: Float) {
    viewModelScope.launch {
      prefs.updateReaderSettings { it.copy(lineHeightMultiplier = multiplier) }
    }
  }

  fun updateMargin(marginDp: Float) {
    viewModelScope.launch {
      prefs.updateReaderSettings { it.copy(marginDp = marginDp) }
    }
  }

  fun updateThemeMode(mode: ReaderThemeMode) {
    viewModelScope.launch {
      prefs.updateReaderSettings { it.copy(themeMode = mode) }
    }
  }

  fun updateFontChoice(choice: ReaderFontChoice) {
    viewModelScope.launch {
      prefs.updateReaderSettings { it.copy(fontChoice = choice) }
    }
  }

  fun toggleForceRtl() {
    viewModelScope.launch {
      prefs.updateReaderSettings { current ->
        val nextRtl = current.readingDirectionMode != ReadingDirectionMode.RTL
        current.copy(
          forceRtl = nextRtl,
          readingDirectionMode = if (nextRtl) ReadingDirectionMode.RTL else ReadingDirectionMode.AUTO,
        )
      }
    }
  }

  fun updateReadingDirectionMode(mode: ReadingDirectionMode) {
    viewModelScope.launch {
      prefs.updateReaderSettings {
        it.copy(
          readingDirectionMode = mode,
          forceRtl = mode == ReadingDirectionMode.RTL,
        )
      }
    }
  }

  fun setPagedMode(isPaged: Boolean) {
    viewModelScope.launch {
      prefs.updateReaderSettings {
        it.copy(
          isPagedMode = isPaged,
          pageTurnStyle =
            if (!isPaged) PageTurnStyle.SCROLL
            else if (it.pageTurnStyle == PageTurnStyle.SCROLL) PageTurnStyle.CURL
            else it.pageTurnStyle,
        )
      }
    }
  }

  fun updatePageTurnStyle(style: PageTurnStyle) {
    viewModelScope.launch {
      prefs.updateReaderSettings {
        it.copy(
          pageTurnStyle = style,
          isPagedMode = style != PageTurnStyle.SCROLL,
        )
      }
    }
  }

  fun updateTranslationDisplayMode(mode: TranslationDisplayMode) {
    viewModelScope.launch {
      prefs.updateReaderSettings { it.copy(translationDisplayMode = mode) }
    }
  }

  fun updateTranslationVisibilityMode(mode: TranslationVisibilityMode) {
    viewModelScope.launch {
      prefs.updateReaderSettings { it.copy(translationVisibilityMode = mode) }
    }
  }

  fun updateBrightnessOverride(brightness: Float) {
    viewModelScope.launch {
      prefs.updateReaderSettings { it.copy(brightnessOverride = brightness) }
    }
  }

  fun setTextAlignJustify(justify: Boolean) {
    viewModelScope.launch {
      prefs.updateReaderSettings { it.copy(textAlignJustify = justify) }
    }
  }

  fun resetReaderDefaults() {
    viewModelScope.launch {
      prefs.updateReaderSettings {
        ReaderSettings()
      }
    }
  }

  fun finishSession() {
    if (sessionLogged) return
    val entity = _uiState.value.bookEntity ?: return
    sessionLogged = true
    val durationSec = ((System.currentTimeMillis() - sessionStartMs) / 1000L).toInt().coerceAtLeast(1)
    container.appScope.launch {
      if (_uiState.value.format == BookFormat.PDF) {
        val maxZoom = imageZoomSettings.value.maxZoomScale.coerceIn(2.0f, 8.0f)
        runCatching { prefs.savePdfBookZoom(bookId, _uiState.value.pdfZoomScale, maxZoom) }
      }
      collectionsRepo.logReadingSession(
        bookId = entity.bookId,
        bookTitle = entity.title,
        author = entity.authors,
        startedAt = sessionStartMs,
        durationSeconds = durationSec,
        pagesOrChaptersRead = pagesOrSlicesViewed.coerceAtLeast(1),
        format = entity.format,
      )
      runCatching {
        readerRepo.getBook(entity.bookId)?.let { latest ->
          container.firestoreSyncRepository.queueOrPushBookProgress(latest, isOnline.value)
        }
      }
    }
  }

  override fun onCleared() {
    container.downloadRepository.unregisterOpenReaderFile(readerSessionId)
    finishSession()
    synchronized(pdfPageTextCache) { pdfPageTextCache.clear() }
    _uiState.update { it.copy(pdfBitmap = null, pdfNeighborBitmap = null, pdfNeighborPageIndex = null) }
    pdfEngine?.close()
    pdfEngine = null
    super.onCleared()
  }

  class Factory(
    private val bookId: String,
    private val container: AppContainer,
    private val initialChapter: Int = -1,
    private val initialParagraph: Int = -1,
    private val initialPdfPage: Int = -1,
    private val preferredFormat: String = "",
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      ReaderViewModel(
        bookId = bookId,
        container = container,
        initialChapter = initialChapter,
        initialParagraph = initialParagraph,
        initialPdfPage = initialPdfPage,
        preferredFormat = preferredFormat,
      ) as T
  }
}
