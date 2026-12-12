package com.example.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.translation.TranslationOutcome
import com.example.data.local.HighlightEntity
import com.example.data.local.PageTurnStyle
import com.example.data.local.PdfFitMode
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderThemeMode
import com.example.data.local.ReadingDirectionMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.TranslationVisibilityMode
import com.example.data.repository.HighlightColorOption
import com.example.data.repository.PassageAiMode
import com.example.reader.BookPaginationHelper
import com.example.reader.BookPrintManager
import com.example.reader.BookPrintManager.toPrintableRequest
import com.example.reader.MathFormulaRenderer
import com.example.reader.PrintLaunchResult
import com.example.reader.ReaderPageSlice
import com.example.reader.ReaderParagraph
import com.example.ui.components.PageCurlReaderBox
import com.example.ui.components.ReaderTranslationOverlayPanel
import androidx.compose.ui.graphics.luminance
import com.example.ui.theme.AmiriArabicFamily
import com.example.ui.theme.CairoArabicFamily
import com.example.ui.theme.NotoNaskhArabicFamily
import com.example.ui.theme.PlayfairDisplayFamily
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.resolveReaderBackground
import com.example.ui.theme.resolveReaderFontFamily
import com.example.ui.theme.resolveReaderForeground
import com.example.ui.viewmodel.ReaderViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
  viewModel: ReaderViewModel,
  onBack: () -> Unit,
  onAskAiAboutBook: (bookId: String, passage: String) -> Unit = { _, _ -> },
  onOpenTranslationLanguages: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  BackHandler {
    viewModel.finishSession()
    onBack()
  }

  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val imageZoomSettings by viewModel.imageZoomSettings.collectAsStateWithLifecycle()
  val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
  val highlights by viewModel.highlights.collectAsStateWithLifecycle()
  val targetTranslationLang by viewModel.targetTranslationLang.collectAsStateWithLifecycle()
  val contextualActionState by viewModel.contextualActionState.collectAsStateWithLifecycle()
  val pdfPageText by viewModel.pdfPageText.collectAsStateWithLifecycle()
  val paragraphTranslations by viewModel.paragraphTranslations.collectAsStateWithLifecycle()
  val overlayTranslation by viewModel.overlayTranslation.collectAsStateWithLifecycle()
  val translationCacheBytes by viewModel.translationCacheBytes.collectAsStateWithLifecycle()
  val translationCacheCount by viewModel.translationCacheCount.collectAsStateWithLifecycle()

  var showContentsSheet by remember { mutableStateOf(false) }
  var showSearchSheet by remember { mutableStateOf(false) }
  var showSettingsSheet by remember { mutableStateOf(false) }
  var showImageZoomSheet by remember { mutableStateOf(false) }
  var showPrintDialog by remember { mutableStateOf(false) }
  var printNoticeMessage by remember { mutableStateOf<String?>(null) }
  var isExportingPrintablePdf by remember { mutableStateOf(false) }
  var activeContextualParagraph by remember { mutableStateOf<Pair<ReaderParagraph, HighlightEntity?>?>(null) }
  var activeParagraphDialog by remember { mutableStateOf<Pair<ReaderParagraph, HighlightEntity?>?>(null) }
  var showPdfHighlightDialog by remember { mutableStateOf(false) }
  var showTextZoomControls by remember { mutableStateOf(false) }
  val strings = LocalAynoxStrings.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val clipboardManager = LocalClipboardManager.current
  val initMetrics = context.resources.displayMetrics
  var pagedViewportWidthDp by remember {
    mutableFloatStateOf((initMetrics.widthPixels / initMetrics.density.coerceAtLeast(1f)).coerceIn(300f, 900f))
  }
  var pagedViewportHeightDp by remember {
    mutableFloatStateOf(((initMetrics.heightPixels / initMetrics.density.coerceAtLeast(1f)) - 140f).coerceIn(360f, 1200f))
  }
  var hasMeasuredViewport by remember { mutableStateOf(false) }
  var pendingPanDelta by remember { mutableStateOf(Offset.Zero) }
  var panRequestSeq by remember { mutableIntStateOf(0) }
  val pdfScale = uiState.pdfZoomScale

  val printablePdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
      val entity = uiState.bookEntity ?: return@rememberLauncherForActivityResult
      if (uri == null) return@rememberLauncherForActivityResult
      isExportingPrintablePdf = true
      scope.launch {
        val result =
          BookPrintManager.exportPrintablePdfToUri(
            context = context,
            request = entity.toPrintableRequest(),
            settings = settings,
            destUri = uri,
            parsedDocument = uiState.document,
          )
        isExportingPrintablePdf = false
        val msg =
          result.fold(
            onSuccess = { pages -> "${strings.savePrintablePdf}: ${entity.title} ($pages pages)" },
            onFailure = { err -> err.localizedMessage ?: "Printable PDF export failed." },
          )
        showPrintDialog = false
        snackbarHostState.showSnackbar(msg)
      }
    }

  LaunchedEffect(settings.brightnessOverride) {
    val activity = context as? Activity ?: return@LaunchedEffect
    val lp = activity.window.attributes
    lp.screenBrightness = settings.brightnessOverride
    activity.window.attributes = lp
  }

  DisposableEffect(Unit) {
    onDispose {
      (context as? Activity)?.window?.let { win ->
        val lp = win.attributes
        lp.screenBrightness = -1f
        win.attributes = lp
      }
      viewModel.finishSession()
    }
  }

  val isPdf = uiState.format == BookFormat.PDF
  val readerBg = resolveReaderBackground(settings)
  val readerFg = resolveReaderForeground(settings)
  val isDarkReader = readerBg.luminance() < 0.45f

  val doc = uiState.document
  val currentChapter = doc?.chapters?.getOrNull(uiState.currentChapterIndex)
  val highlightsByChapter =
    remember(highlights) {
      highlights.groupBy { it.chapterIndex }.mapValues { (_, list) -> list.associateBy { it.paragraphIndex } }
    }
  val isEffectiveRtl =
    when (settings.readingDirectionMode) {
      ReadingDirectionMode.RTL -> true
      ReadingDirectionMode.LTR -> false
      ReadingDirectionMode.AUTO ->
        settings.forceRtl || (doc?.isRtl == true) || (currentChapter?.isRtl == true) || (uiState.bookEntity?.isRtl == true)
    }

  val slices =
    remember(
      doc,
      settings.fontSizeSp,
      settings.lineHeightMultiplier,
      settings.marginDp,
      pagedViewportWidthDp,
      pagedViewportHeightDp,
      isEffectiveRtl,
    ) {
      if (doc == null) emptyList()
      else {
        BookPaginationHelper.paginate(
          document = doc,
          fontSizeSp = settings.fontSizeSp,
          lineHeightMultiplier = settings.lineHeightMultiplier,
          marginDp = settings.marginDp,
          viewportWidthDp = pagedViewportWidthDp,
          viewportHeightDp = pagedViewportHeightDp,
          forceRtl = isEffectiveRtl,
        )
      }
    }

  var activePagedIndex by remember(doc) { mutableIntStateOf(0) }
  val pagerState =
    rememberPagerState(
      initialPage = 0,
      pageCount = { slices.size.coerceAtLeast(1) },
    )

  // Re-anchor cleanly whenever doc loads, viewport rotates, or font size/margins re-paginate slices
  var isReanchoringSlices by remember { mutableStateOf(false) }
  LaunchedEffect(doc, slices) {
    if (doc != null && slices.isNotEmpty()) {
      isReanchoringSlices = true
      val anchorPage =
        BookPaginationHelper.findGlobalPageForLocation(
          slices = slices,
          chapterIndex = uiState.currentChapterIndex,
          paragraphIndex = uiState.anchorParagraphIndex,
        ).coerceIn(0, slices.lastIndex)
      activePagedIndex = anchorPage
      if (pagerState.currentPage != anchorPage) {
        pagerState.scrollToPage(anchorPage)
      }
      isReanchoringSlices = false
    }
  }

  // Handle explicit chapter/search/highlight paragraph jump in Curl or Slide mode
  LaunchedEffect(slices, uiState.currentChapterIndex, uiState.scrollToParagraphIndex, settings.pageTurnStyle) {
    if (settings.pageTurnStyle != PageTurnStyle.SCROLL && slices.isNotEmpty()) {
      val targetPara = uiState.scrollToParagraphIndex
      if (targetPara != null) {
        val targetPage =
          BookPaginationHelper.findGlobalPageForLocation(slices, uiState.currentChapterIndex, targetPara)
            .coerceIn(0, slices.lastIndex)
        activePagedIndex = targetPage
        if (settings.pageTurnStyle == PageTurnStyle.SLIDE) {
          pagerState.animateScrollToPage(targetPage)
        }
        viewModel.clearScrollTarget()
      }
    }
  }

  // Sync settled HorizontalPager turns to persisted anchor progress in SLIDE mode without racing font re-anchoring
  LaunchedEffect(pagerState, settings.pageTurnStyle) {
    if (settings.pageTurnStyle == PageTurnStyle.SLIDE) {
      snapshotFlow { pagerState.settledPage }
        .distinctUntilChanged()
        .collect { settled ->
          if (!isReanchoringSlices && slices.isNotEmpty()) {
            val safeIdx = settled.coerceIn(0, slices.lastIndex)
            activePagedIndex = safeIdx
            val slice = slices[safeIdx]
            viewModel.recordPageTurn(
              chapterIndex = slice.chapterIndex,
              anchorParagraphIndex = slice.paragraphs.firstOrNull()?.index ?: 0,
              pageOrSliceIndex = safeIdx,
              totalPages = slices.size,
            )
          }
        }
    }
  }

  Scaffold(
    containerColor = if (isPdf) MaterialTheme.colorScheme.background else readerBg,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = if (isPdf) MaterialTheme.colorScheme.surface else readerBg.copy(alpha = 0.96f),
            titleContentColor = if (isPdf) MaterialTheme.colorScheme.onSurface else readerFg,
            navigationIconContentColor = if (isPdf) MaterialTheme.colorScheme.onSurface else readerFg,
            actionIconContentColor = if (isPdf) MaterialTheme.colorScheme.onSurface else readerFg,
          ),
        title = {
          Text(
            text = uiState.bookEntity?.title ?: "Reader",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = {
              viewModel.finishSession()
              onBack()
            },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to library")
          }
        },
        actions = {
          if (!isPdf) {
            IconButton(
              onClick = {
                if (slices.isNotEmpty() && settings.pageTurnStyle != PageTurnStyle.SCROLL) {
                  viewModel.translateCurrentEpubPage(slices[activePagedIndex.coerceIn(0, slices.lastIndex)])
                } else if (currentChapter != null) {
                  val scrollSlice =
                    ReaderPageSlice(
                      globalPageIndex = 0,
                      chapterIndex = currentChapter.index,
                      chapterTitle = currentChapter.title,
                      isFirstPageOfChapter = true,
                      pageInChapter = 1,
                      totalPagesInChapter = 1,
                      isRtl = isEffectiveRtl,
                      paragraphs = currentChapter.paragraphs.drop(uiState.anchorParagraphIndex).take(8),
                    )
                  viewModel.translateCurrentEpubPage(scrollSlice)
                }
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_translate_page_btn"),
            ) {
              Icon(Icons.Filled.Translate, contentDescription = "Translate current page")
            }
            IconButton(
              onClick = viewModel::summarizeCurrentChapter,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_ai_summary_btn"),
            ) {
              Icon(Icons.Filled.AutoAwesome, contentDescription = "Chapter summary")
            }
            IconButton(
              onClick = { showSearchSheet = true },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_search_btn"),
            ) {
              Icon(Icons.Filled.Search, contentDescription = "Search inside book")
            }
          } else {
            IconButton(
              onClick = { viewModel.translateCurrentPdfPage() },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_translate_page_btn"),
            ) {
              Icon(Icons.Filled.Translate, contentDescription = "Translate current PDF page")
            }
            IconButton(
              onClick = { showPdfHighlightDialog = true },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_pdf_highlight_btn"),
            ) {
              Icon(Icons.Filled.BorderColor, contentDescription = "Add PDF highlight note")
            }
          }
          IconButton(
            onClick = {
              viewModel.addBookmark()
              scope.launch { snackbarHostState.showSnackbar("Bookmark saved") }
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_bookmark_btn"),
          ) {
            Icon(Icons.Filled.BookmarkAdd, contentDescription = "Add bookmark")
          }
          IconButton(
            onClick = { showContentsSheet = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_contents_btn"),
          ) {
            Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = "Chapters, bookmarks, highlights")
          }
          IconButton(
            onClick = {
              printNoticeMessage = null
              showPrintDialog = true
            },
            enabled = uiState.bookEntity != null && !uiState.isLoading,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_print_btn"),
          ) {
            Icon(Icons.Filled.Print, contentDescription = strings.printBook)
          }
          IconButton(
            onClick = { showSettingsSheet = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_settings_btn"),
          ) {
            Icon(Icons.Filled.Tune, contentDescription = "Reading settings")
          }
        },
      )
    },
    bottomBar = {
      if (!uiState.isLoading && uiState.errorMessage == null) {
        Surface(
          color = if (isPdf) MaterialTheme.colorScheme.surface else readerBg.copy(alpha = 0.96f),
          tonalElevation = 3.dp,
          modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
        ) {
          CompositionLocalProvider(
            LocalLayoutDirection provides if (isEffectiveRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
          ) {
            if (isPdf) {
              Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                val total = uiState.pdfPageCount.coerceAtLeast(1)
                val remaining = (total - 1 - uiState.currentPdfPage).coerceAtLeast(0)
                val pct = (((uiState.currentPdfPage + 1).toFloat() / total) * 100).toInt()
                // Accessible non-obstructive PDF Zoom Controls (+, -, %, Fit/Reset, Customize)
                FlowRow(
                  modifier = Modifier.fillMaxWidth().testTag("reader_pdf_zoom_controls"),
                  verticalArrangement = Arrangement.Center,
                  horizontalArrangement = Arrangement.Center,
                ) {
                  IconButton(
                    onClick = { viewModel.zoomPdfOut() },
                    enabled = pdfScale > 1.01f,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_pdf_zoom_out_btn"),
                  ) {
                    Icon(Icons.Filled.Remove, contentDescription = strings.zoomOutLabel)
                  }
                  Text(
                    text = "${(pdfScale * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 8.dp).testTag("reader_pdf_zoom_label"),
                  )
                  IconButton(
                    onClick = { viewModel.zoomPdfIn() },
                    enabled = pdfScale < imageZoomSettings.maxZoomScale - 0.01f,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_pdf_zoom_in_btn"),
                  ) {
                    Icon(Icons.Filled.Add, contentDescription = strings.zoomInLabel)
                  }
                  TextButton(
                    onClick = { viewModel.resetPdfZoom() },
                    enabled = pdfScale > 1.02f,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_pdf_zoom_reset_btn"),
                  ) {
                    Text(strings.resetZoomFitLabel, maxLines = 1, softWrap = false)
                  }
                  IconButton(
                    onClick = { showImageZoomSheet = true },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_pdf_zoom_customize_btn"),
                  ) {
                    Icon(Icons.Filled.ZoomIn, contentDescription = strings.pdfZoomCustomizeBtnDesc)
                  }
                }
                if (pdfScale > 1.02f || imageZoomSettings.fitMode == PdfFitMode.FIT_WIDTH) {
                  Row(
                    modifier = Modifier.fillMaxWidth().testTag("reader_pdf_pan_controls"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                  ) {
                    IconButton(
                      onClick = {
                        pendingPanDelta = Offset(120f, 0f)
                        panRequestSeq++
                      },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_pdf_pan_left_btn"),
                    ) {
                      Icon(Icons.Filled.KeyboardArrowLeft, contentDescription = strings.pdfPanLeftDesc)
                    }
                    IconButton(
                      onClick = {
                        pendingPanDelta = Offset(0f, 120f)
                        panRequestSeq++
                      },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_pdf_pan_up_btn"),
                    ) {
                      Icon(Icons.Filled.KeyboardArrowUp, contentDescription = strings.pdfPanUpDesc)
                    }
                    IconButton(
                      onClick = {
                        pendingPanDelta = Offset(0f, -120f)
                        panRequestSeq++
                      },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_pdf_pan_down_btn"),
                    ) {
                      Icon(Icons.Filled.KeyboardArrowDown, contentDescription = strings.pdfPanDownDesc)
                    }
                    IconButton(
                      onClick = {
                        pendingPanDelta = Offset(-120f, 0f)
                        panRequestSeq++
                      },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_pdf_pan_right_btn"),
                    ) {
                      Icon(Icons.Filled.KeyboardArrowRight, contentDescription = strings.pdfPanRightDesc)
                    }
                  }
                }
                if (total > 1) {
                  Slider(
                    value = uiState.currentPdfPage.toFloat(),
                    onValueChange = { viewModel.goToPdfPage(it.toInt()) },
                    valueRange = 0f..(total - 1).toFloat(),
                    modifier = Modifier.testTag("reader_page_slider"),
                  )
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  IconButton(
                    onClick = { viewModel.goToPdfPage(uiState.currentPdfPage - 1) },
                    enabled = uiState.currentPdfPage > 0,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_prev_page_btn"),
                  ) {
                    Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous page")
                  }
                  Text(
                    text = "Page ${uiState.currentPdfPage + 1}/$total • $remaining left • $pct%",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  IconButton(
                    onClick = { viewModel.goToPdfPage(uiState.currentPdfPage + 1) },
                    enabled = uiState.currentPdfPage < total - 1,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_next_page_btn"),
                  ) {
                    Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next page")
                  }
                }
              }
            } else if (settings.pageTurnStyle != PageTurnStyle.SCROLL && slices.isNotEmpty()) {
              val safeIdx = activePagedIndex.coerceIn(0, slices.lastIndex)
              val activeSlice = slices[safeIdx]
              val totalPages = slices.size.coerceAtLeast(1)
              val currentOneBased = (safeIdx + 1).coerceIn(1, totalPages)
              val remaining = (totalPages - currentOneBased).coerceAtLeast(0)
              val pct = ((currentOneBased.toFloat() / totalPages.toFloat()) * 100f).toInt()
              Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                AnimatedVisibility(visible = showTextZoomControls) {
                  ReaderTextZoomBar(
                    fontSizeSp = settings.fontSizeSp,
                    textColor = readerFg,
                    resetLabel = strings.resetTextSizeLabel,
                    zoomInDesc = strings.zoomInLabel,
                    zoomOutDesc = strings.zoomOutLabel,
                    onDecrease = { viewModel.updateFontSize(-2f) },
                    onIncrease = { viewModel.updateFontSize(2f) },
                    onReset = { viewModel.resetFontSize() },
                  )
                }
                if (totalPages > 1) {
                  Slider(
                    value = safeIdx.toFloat(),
                    onValueChange = { target ->
                      val nextIdx = target.toInt().coerceIn(0, totalPages - 1)
                      activePagedIndex = nextIdx
                      val nextSlice = slices[nextIdx]
                      if (settings.pageTurnStyle == PageTurnStyle.SLIDE) {
                        scope.launch { pagerState.scrollToPage(nextIdx) }
                      }
                      viewModel.recordPageTurn(
                        chapterIndex = nextSlice.chapterIndex,
                        anchorParagraphIndex = nextSlice.paragraphs.firstOrNull()?.index ?: 0,
                        pageOrSliceIndex = nextIdx,
                        totalPages = totalPages,
                      )
                    },
                    valueRange = 0f..(totalPages - 1).toFloat(),
                    modifier = Modifier.testTag("reader_page_slider"),
                  )
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  IconButton(
                    onClick = {
                      val prevIdx = (safeIdx - 1).coerceAtLeast(0)
                      activePagedIndex = prevIdx
                      val prevSlice = slices[prevIdx]
                      if (settings.pageTurnStyle == PageTurnStyle.SLIDE) {
                        scope.launch { pagerState.animateScrollToPage(prevIdx) }
                      }
                      viewModel.recordPageTurn(
                        chapterIndex = prevSlice.chapterIndex,
                        anchorParagraphIndex = prevSlice.paragraphs.firstOrNull()?.index ?: 0,
                        pageOrSliceIndex = prevIdx,
                        totalPages = totalPages,
                      )
                    },
                    enabled = safeIdx > 0,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_prev_page_btn"),
                  ) {
                    Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous page", tint = readerFg)
                  }
                  Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(
                      text = activeSlice.chapterTitle,
                      style = MaterialTheme.typography.labelMedium,
                      color = readerFg,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "Page $currentOneBased/$totalPages • $remaining left • $pct%",
                      style = MaterialTheme.typography.labelSmall,
                      color = readerFg.copy(alpha = 0.78f),
                      modifier = Modifier.testTag("reader_page_indicator"),
                    )
                  }
                  TextButton(
                    onClick = { showTextZoomControls = !showTextZoomControls },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_text_zoom_toggle_btn"),
                  ) {
                    Text(
                      text = "Aa ${settings.fontSizeSp.toInt()}",
                      style = MaterialTheme.typography.labelMedium,
                      fontWeight = FontWeight.Bold,
                      color = readerFg,
                      maxLines = 1,
                      softWrap = false,
                    )
                  }
                  IconButton(
                    onClick = {
                      val nextIdx = (safeIdx + 1).coerceAtMost(totalPages - 1)
                      activePagedIndex = nextIdx
                      val nextSlice = slices[nextIdx]
                      if (settings.pageTurnStyle == PageTurnStyle.SLIDE) {
                        scope.launch { pagerState.animateScrollToPage(nextIdx) }
                      }
                      viewModel.recordPageTurn(
                        chapterIndex = nextSlice.chapterIndex,
                        anchorParagraphIndex = nextSlice.paragraphs.firstOrNull()?.index ?: 0,
                        pageOrSliceIndex = nextIdx,
                        totalPages = totalPages,
                      )
                    },
                    enabled = safeIdx < totalPages - 1,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_next_page_btn"),
                  ) {
                    Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next page", tint = readerFg)
                  }
                }
              }
            } else {
              val chapters = doc?.chapters.orEmpty()
              Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                AnimatedVisibility(visible = showTextZoomControls) {
                  ReaderTextZoomBar(
                    fontSizeSp = settings.fontSizeSp,
                    textColor = readerFg,
                    resetLabel = strings.resetTextSizeLabel,
                    zoomInDesc = strings.zoomInLabel,
                    zoomOutDesc = strings.zoomOutLabel,
                    onDecrease = { viewModel.updateFontSize(-2f) },
                    onIncrease = { viewModel.updateFontSize(2f) },
                    onReset = { viewModel.resetFontSize() },
                  )
                }
                Row(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  IconButton(
                    onClick = { viewModel.selectChapter(uiState.currentChapterIndex - 1) },
                    enabled = uiState.currentChapterIndex > 0,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_prev_page_btn"),
                  ) {
                    Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous chapter", tint = readerFg)
                  }
                  Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(
                      text = currentChapter?.title ?: "",
                      style = MaterialTheme.typography.labelMedium,
                      color = readerFg,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    val pct =
                      if (chapters.isNotEmpty()) (((uiState.currentChapterIndex + 1).toFloat() / chapters.size) * 100).toInt()
                      else 0
                    Text(
                      text = "Chapter ${uiState.currentChapterIndex + 1}/${chapters.size.coerceAtLeast(1)} • $pct%",
                      style = MaterialTheme.typography.labelSmall,
                      color = readerFg.copy(alpha = 0.7f),
                      modifier = Modifier.testTag("reader_page_indicator"),
                    )
                  }
                  TextButton(
                    onClick = { showTextZoomControls = !showTextZoomControls },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_text_zoom_toggle_btn"),
                  ) {
                    Text(
                      text = "Aa ${settings.fontSizeSp.toInt()}",
                      style = MaterialTheme.typography.labelMedium,
                      fontWeight = FontWeight.Bold,
                      color = readerFg,
                      maxLines = 1,
                      softWrap = false,
                    )
                  }
                  IconButton(
                    onClick = { viewModel.selectChapter(uiState.currentChapterIndex + 1) },
                    enabled = uiState.currentChapterIndex < chapters.lastIndex,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_next_page_btn"),
                  ) {
                    Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next chapter", tint = readerFg)
                  }
                }
              }
            }
          }
        }
      }
    },
    modifier = modifier.testTag("reader_screen"),
  ) { innerPadding ->
    val density = LocalDensity.current
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.Center,
    ) {
      SideEffect {
        val w = maxWidth.value
        val h = maxHeight.value
        if (!hasMeasuredViewport ||
          kotlin.math.abs(w - pagedViewportWidthDp) > 24f ||
          kotlin.math.abs(h - pagedViewportHeightDp) > 120f
        ) {
          pagedViewportWidthDp = w
          pagedViewportHeightDp = h
          hasMeasuredViewport = true
          viewModel.updateTextViewportDp(w, h)
        }
      }
      val isWideBilingual = maxWidth >= 540.dp
      val viewportWidthPx = with(density) { maxWidth.roundToPx() }

      LaunchedEffect(viewportWidthPx) {
        viewModel.updatePdfViewportWidthPx(viewportWidthPx)
      }

      when {
        uiState.isLoading -> CircularProgressIndicator()
        uiState.errorMessage != null -> {
          Text(
            text = uiState.errorMessage ?: "Reader error",
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(24.dp),
          )
        }
        isPdf -> {
          val canCurlPdf =
            settings.pageTurnStyle == PageTurnStyle.CURL &&
              pdfScale <= 1.02f &&
              imageZoomSettings.fitMode == PdfFitMode.FIT_PAGE &&
              imageZoomSettings.rotationDegrees % 180 == 0
          PageCurlReaderBox(
            pageCount = uiState.pdfPageCount.coerceAtLeast(1),
            currentPage = uiState.currentPdfPage,
            isRtl = isEffectiveRtl,
            curlEnabled = canCurlPdf,
            gesturesEnabled = canCurlPdf,
            paperColor = if (uiState.pdfNightInvert) Color(0xFF141817) else Color(0xFFFCF9F2),
            isDarkTheme = uiState.pdfNightInvert,
            onPageChanged = { targetPage -> viewModel.goToPdfPage(targetPage) },
            onCurlStarted = { targetPage -> viewModel.preparePdfCurlNeighbor(targetPage) },
            onCurlSettled = { viewModel.clearPdfCurlNeighbor() },
            modifier = Modifier.fillMaxSize().testTag("reader_pdf_curl_box"),
          ) { renderedPageIdx ->
            val pageBitmap =
              when (renderedPageIdx) {
                uiState.currentPdfPage -> uiState.pdfBitmap
                uiState.pdfNeighborPageIndex -> uiState.pdfNeighborBitmap
                else -> null
              }
            PdfZoomablePageView(
              pageIndex = renderedPageIdx,
              bitmap = pageBitmap,
              isRendering = uiState.isRenderingPdf && renderedPageIdx == uiState.currentPdfPage,
              pageHighlights = highlights.filter { it.pdfPage == renderedPageIdx },
              scale = if (renderedPageIdx == uiState.currentPdfPage) pdfScale else 1f,
              fitMode = if (renderedPageIdx == uiState.currentPdfPage) imageZoomSettings.fitMode else PdfFitMode.FIT_PAGE,
              maxZoomScale = imageZoomSettings.maxZoomScale,
              rotationDegrees = if (renderedPageIdx == uiState.currentPdfPage) imageZoomSettings.rotationDegrees else 0,
              panRequestSeq = if (renderedPageIdx == uiState.currentPdfPage) panRequestSeq else 0,
              pendingPanDelta = if (renderedPageIdx == uiState.currentPdfPage) pendingPanDelta else Offset.Zero,
              onScaleChanged = { newScale ->
                if (renderedPageIdx == uiState.currentPdfPage) {
                  viewModel.setPdfZoomScale(newScale)
                }
              },
              onDoubleTapToggleZoom = {
                if (renderedPageIdx == uiState.currentPdfPage) {
                  viewModel.togglePdfDoubleTapZoom()
                }
              },
            )
          }
        }
        doc != null -> {
          val chosenFont = resolveReaderFontFamily(settings.fontChoice, isEffectiveRtl)
          val textAlign = if (settings.textAlignJustify) TextAlign.Justify else TextAlign.Start

          CompositionLocalProvider(
            LocalLayoutDirection provides if (isEffectiveRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
          ) {
            if (settings.pageTurnStyle == PageTurnStyle.CURL && slices.isNotEmpty()) {
              PageCurlReaderBox(
                pageCount = slices.size,
                currentPage = activePagedIndex.coerceIn(0, slices.lastIndex),
                isRtl = isEffectiveRtl,
                curlEnabled = true,
                gesturesEnabled = true,
                paperColor = readerBg,
                isDarkTheme = isDarkReader,
                onPageChanged = { nextIdx ->
                  val safeIdx = nextIdx.coerceIn(0, slices.lastIndex)
                  activePagedIndex = safeIdx
                  val nextSlice = slices[safeIdx]
                  viewModel.recordPageTurn(
                    chapterIndex = nextSlice.chapterIndex,
                    anchorParagraphIndex = nextSlice.paragraphs.firstOrNull()?.index ?: 0,
                    pageOrSliceIndex = safeIdx,
                    totalPages = slices.size,
                  )
                },
                modifier = Modifier.fillMaxSize().widthIn(max = 820.dp).testTag("reader_page_curl_box"),
              ) { pageIdx ->
                val slice = slices[pageIdx.coerceIn(0, slices.lastIndex)]
                val sliceHighlights = highlightsByChapter[slice.chapterIndex].orEmpty()
                Surface(color = readerBg, modifier = Modifier.fillMaxSize()) {
                  SelectionContainer {
                    Column(
                      modifier =
                        Modifier
                          .fillMaxSize()
                          .verticalScroll(rememberScrollState())
                          .padding(horizontal = settings.marginDp.dp, vertical = 18.dp),
                      verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                      if (slice.isFirstPageOfChapter) {
                        Text(
                          text = slice.chapterTitle,
                          style =
                            MaterialTheme.typography.headlineSmall.copy(
                              fontFamily = if (isEffectiveRtl || slice.isRtl) CairoArabicFamily else PlayfairDisplayFamily,
                              fontWeight = FontWeight.Bold,
                            ),
                          color = readerFg,
                        )
                        Spacer(Modifier.height(4.dp))
                      }
                      slice.paragraphs.forEach { paragraph ->
                        ReaderParagraphBlock(
                          paragraph = paragraph,
                          existingHighlight = sliceHighlights[paragraph.index],
                          cachedTranslation = paragraphTranslations[slice.chapterIndex to paragraph.index],
                          translationDisplayMode = settings.translationDisplayMode,
                          translationVisibilityMode = settings.translationVisibilityMode,
                          isWideBilingual = isWideBilingual,
                          isRtl = isEffectiveRtl || slice.isRtl,
                          chosenFont = chosenFont,
                          baseFontSizeSp = settings.fontSizeSp,
                          lineHeightMultiplier = settings.lineHeightMultiplier,
                          textAlign = textAlign,
                          readerFg = readerFg,
                          isDarkTheme = isDarkReader,
                          onClick = {
                            viewModel.clearContextualAction()
                            activeContextualParagraph = paragraph to sliceHighlights[paragraph.index]
                          },
                        )
                      }
                    }
                  }
                }
              }
            } else if (settings.pageTurnStyle == PageTurnStyle.SLIDE && slices.isNotEmpty()) {
              HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().widthIn(max = 820.dp).testTag("reader_horizontal_pager"),
              ) { pageIdx ->
                val slice = slices[pageIdx]
                val sliceHighlights = highlightsByChapter[slice.chapterIndex].orEmpty()
                SelectionContainer {
                  Column(
                    modifier =
                      Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = settings.marginDp.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                  ) {
                    if (slice.isFirstPageOfChapter) {
                      Text(
                        text = slice.chapterTitle,
                        style =
                          MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = if (isEffectiveRtl || slice.isRtl) CairoArabicFamily else PlayfairDisplayFamily,
                            fontWeight = FontWeight.Bold,
                          ),
                        color = readerFg,
                      )
                      Spacer(Modifier.height(4.dp))
                    }
                    slice.paragraphs.forEach { paragraph ->
                      ReaderParagraphBlock(
                        paragraph = paragraph,
                        existingHighlight = sliceHighlights[paragraph.index],
                        cachedTranslation = paragraphTranslations[slice.chapterIndex to paragraph.index],
                        translationDisplayMode = settings.translationDisplayMode,
                        translationVisibilityMode = settings.translationVisibilityMode,
                        isWideBilingual = isWideBilingual,
                        isRtl = isEffectiveRtl || slice.isRtl,
                        chosenFont = chosenFont,
                        baseFontSizeSp = settings.fontSizeSp,
                        lineHeightMultiplier = settings.lineHeightMultiplier,
                        textAlign = textAlign,
                        readerFg = readerFg,
                        isDarkTheme = isDarkReader,
                        onClick = {
                          viewModel.clearContextualAction()
                          activeContextualParagraph = paragraph to sliceHighlights[paragraph.index]
                        },
                      )
                    }
                  }
                }
              }
            } else if (currentChapter != null) {
              val listState = rememberLazyListState()
              val chapterHighlights = highlightsByChapter[currentChapter.index].orEmpty()

              LaunchedEffect(uiState.currentChapterIndex, uiState.scrollToParagraphIndex) {
                val targetIdx = uiState.scrollToParagraphIndex
                if (targetIdx != null) {
                  listState.animateScrollToItem((targetIdx + 1).coerceIn(0, currentChapter.paragraphs.size))
                  viewModel.clearScrollTarget()
                } else {
                  listState.scrollToItem((uiState.anchorParagraphIndex).coerceIn(0, currentChapter.paragraphs.size))
                }
              }

              LaunchedEffect(listState, currentChapter.index) {
                snapshotFlow { listState.firstVisibleItemIndex }
                  .distinctUntilChanged()
                  .collect { firstItem ->
                    val paraIdx = (firstItem - 1).coerceAtLeast(0)
                    viewModel.saveTextProgress(currentChapter.index, paraIdx)
                  }
              }

              SelectionContainer {
                LazyColumn(
                  state = listState,
                  modifier = Modifier.fillMaxSize().widthIn(max = 820.dp).testTag("reader_scroll_list"),
                  contentPadding = PaddingValues(horizontal = settings.marginDp.dp, vertical = 18.dp),
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  item {
                    Text(
                      text = currentChapter.title,
                      style =
                        MaterialTheme.typography.headlineSmall.copy(
                          fontFamily = if (isEffectiveRtl) CairoArabicFamily else PlayfairDisplayFamily,
                          fontWeight = FontWeight.Bold,
                        ),
                      color = readerFg,
                    )
                    Spacer(Modifier.height(6.dp))
                  }

                  items(currentChapter.paragraphs, key = { "${currentChapter.index}_${it.index}" }) { paragraph ->
                    ReaderParagraphBlock(
                      paragraph = paragraph,
                      existingHighlight = chapterHighlights[paragraph.index],
                      cachedTranslation = paragraphTranslations[currentChapter.index to paragraph.index],
                      translationDisplayMode = settings.translationDisplayMode,
                      translationVisibilityMode = settings.translationVisibilityMode,
                      isWideBilingual = isWideBilingual,
                      isRtl = isEffectiveRtl,
                      chosenFont = chosenFont,
                      baseFontSizeSp = settings.fontSizeSp,
                      lineHeightMultiplier = settings.lineHeightMultiplier,
                      textAlign = textAlign,
                      readerFg = readerFg,
                      isDarkTheme = isDarkReader,
                      onClick = {
                        viewModel.clearContextualAction()
                        activeContextualParagraph = paragraph to chapterHighlights[paragraph.index]
                      },
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Floating translation panel above the reading page for OVERLAY mode or pack download consent
      ReaderTranslationOverlayPanel(
        state = overlayTranslation,
        displayMode = settings.translationDisplayMode,
        visibilityMode = settings.translationVisibilityMode,
        onVisibilityModeChange = viewModel::updateTranslationVisibilityMode,
        onApproveDownloadPacks = viewModel::approveAndDownloadMissingPacks,
        onOpenTranslationLanguages = {
          viewModel.dismissOverlayTranslation()
          onOpenTranslationLanguages()
        },
        onCopyTranslated = { translated ->
          clipboardManager.setText(AnnotatedString(translated))
          scope.launch { snackbarHostState.showSnackbar("Copied translation") }
        },
        onDismiss = viewModel::dismissOverlayTranslation,
        modifier = Modifier.align(Alignment.BottomCenter),
      )
    }
  }

  activeContextualParagraph?.let { (paragraph, existing) ->
    val chIdx = uiState.currentChapterIndex
    val chTitle = doc?.chapters?.getOrNull(chIdx)?.title ?: "Passage"
    ReaderContextualActionSheet(
      passageText = paragraph.text,
      locationLabel = "$chTitle • §${paragraph.index + 1}",
      targetLangCode = targetTranslationLang,
      actionState = contextualActionState,
      isDownloadingPacks = overlayTranslation.isDownloadingPacks,
      onSelectTargetLang = viewModel::setTargetTranslationLang,
      onTranslate = {
        if (settings.translationDisplayMode == TranslationDisplayMode.OVERLAY) {
          activeContextualParagraph = null
          viewModel.translatePassage(
            text = paragraph.text,
            chapterIndex = chIdx,
            paragraphIndex = paragraph.index,
            showInOverlay = true,
          )
        } else {
          viewModel.translatePassage(
            text = paragraph.text,
            chapterIndex = chIdx,
            paragraphIndex = paragraph.index,
            showInOverlay = false,
          )
        }
      },
      onApproveDownloadPacks = viewModel::approveAndDownloadMissingPacks,
      onExplain = { viewModel.explainOrDefinePassage(paragraph.text, PassageAiMode.EXPLAIN_SIMPLY) },
      onDefine = { viewModel.explainOrDefinePassage(paragraph.text, PassageAiMode.DEFINE_TERMS) },
      onCopy = {
        clipboardManager.setText(AnnotatedString(paragraph.text))
        scope.launch { snackbarHostState.showSnackbar("Copied passage") }
      },
      onHighlight = {
        activeContextualParagraph = null
        viewModel.clearContextualAction()
        activeParagraphDialog = paragraph to existing
      },
      onAskAi = {
        val bid = uiState.bookEntity?.bookId.orEmpty()
        activeContextualParagraph = null
        viewModel.clearContextualAction()
        if (bid.isNotEmpty()) {
          onAskAiAboutBook(bid, paragraph.text)
        }
      },
      onOpenTranslationLanguages = {
        activeContextualParagraph = null
        viewModel.clearContextualAction()
        onOpenTranslationLanguages()
      },
      onDismiss = {
        activeContextualParagraph = null
        viewModel.clearContextualAction()
      },
    )
  }

  pdfPageText?.let { pageTxt ->
    ReaderContextualActionSheet(
      passageText = pageTxt,
      locationLabel = "PDF Page ${uiState.currentPdfPage + 1} of ${uiState.pdfPageCount}",
      targetLangCode = targetTranslationLang,
      actionState = contextualActionState,
      isDownloadingPacks = overlayTranslation.isDownloadingPacks,
      onSelectTargetLang = viewModel::setTargetTranslationLang,
      onTranslate = { viewModel.translatePassage(pageTxt, showInOverlay = true) },
      onApproveDownloadPacks = viewModel::approveAndDownloadMissingPacks,
      onExplain = { viewModel.explainOrDefinePassage(pageTxt, PassageAiMode.EXPLAIN_SIMPLY) },
      onDefine = { viewModel.explainOrDefinePassage(pageTxt, PassageAiMode.DEFINE_TERMS) },
      onCopy = {
        clipboardManager.setText(AnnotatedString(pageTxt))
        scope.launch { snackbarHostState.showSnackbar("Copied PDF page text") }
      },
      onHighlight = {
        viewModel.clearPdfPageText()
        viewModel.clearContextualAction()
        showPdfHighlightDialog = true
      },
      onAskAi = {
        val bid = uiState.bookEntity?.bookId.orEmpty()
        viewModel.clearPdfPageText()
        viewModel.clearContextualAction()
        if (bid.isNotEmpty()) {
          onAskAiAboutBook(bid, pageTxt.take(400))
        }
      },
      onOpenTranslationLanguages = {
        viewModel.clearPdfPageText()
        viewModel.clearContextualAction()
        onOpenTranslationLanguages()
      },
      onDismiss = {
        viewModel.clearPdfPageText()
        viewModel.clearContextualAction()
      },
    )
  }

  if (showContentsSheet) {
    ReaderContentsSheet(
      chapters = uiState.document?.chapters.orEmpty(),
      currentChapterIndex = uiState.currentChapterIndex,
      bookmarks = bookmarks,
      highlights = highlights,
      isPdf = isPdf,
      onSelectChapter = { idx ->
        viewModel.selectChapter(idx, scrollToParagraph = 0)
      },
      onJumpBookmark = { bm ->
        if (isPdf) {
          viewModel.goToPdfPage(bm.pdfPage)
        } else {
          viewModel.selectChapter(bm.chapterIndex, scrollToParagraph = bm.scrollOffset)
        }
      },
      onDeleteBookmark = viewModel::removeBookmark,
      onJumpHighlight = { hl ->
        if (isPdf) {
          viewModel.goToPdfPage(hl.pdfPage)
        } else {
          viewModel.selectChapter(hl.chapterIndex, scrollToParagraph = hl.paragraphIndex)
        }
      },
      onDeleteHighlight = viewModel::deleteHighlight,
      onDismiss = { showContentsSheet = false },
    )
  }

  if (showSearchSheet) {
    ReaderSearchSheet(
      query = uiState.searchQuery,
      matches = uiState.searchMatches,
      onQueryChange = viewModel::searchInBook,
      onSelectMatch = { match -> viewModel.selectChapter(match.chapterIndex, match.paragraphIndex) },
      onDismiss = { showSearchSheet = false },
    )
  }

  if (showSettingsSheet) {
    ReaderSettingsSheet(
      settings = settings,
      isPdf = isPdf,
      pdfNightInvert = uiState.pdfNightInvert,
      targetTranslationLang = targetTranslationLang,
      translationCacheCount = translationCacheCount,
      translationCacheBytes = translationCacheBytes,
      onFontSizeDelta = viewModel::updateFontSize,
      onFontSizeSet = viewModel::setFontSize,
      onFontSizeReset = viewModel::resetFontSize,
      onLineHeightChange = viewModel::updateLineHeight,
      onMarginChange = viewModel::updateMargin,
      onThemeChange = viewModel::updateThemeMode,
      onFontChange = viewModel::updateFontChoice,
      onPageTurnStyleChange = viewModel::updatePageTurnStyle,
      onReadingDirectionChange = viewModel::updateReadingDirectionMode,
      onTranslationDisplayModeChange = viewModel::updateTranslationDisplayMode,
      onTranslationVisibilityModeChange = viewModel::updateTranslationVisibilityMode,
      onSelectTranslationTargetLang = viewModel::setTargetTranslationLang,
      onClearTranslationCache = {
        viewModel.clearAllCachedTranslations()
        scope.launch { snackbarHostState.showSnackbar("Cleared cached offline translations") }
      },
      onOpenTranslationLanguages = {
        showSettingsSheet = false
        onOpenTranslationLanguages()
      },
      onToggleForceRtl = viewModel::toggleForceRtl,
      onSetPagedMode = viewModel::setPagedMode,
      onBrightnessChange = viewModel::updateBrightnessOverride,
      onSetTextAlignJustify = viewModel::setTextAlignJustify,
      onResetDefaults = viewModel::resetReaderDefaults,
      onTogglePdfNightInvert = viewModel::togglePdfNightInvert,
      onDismiss = { showSettingsSheet = false },
    )
  }

  if (showImageZoomSheet && isPdf) {
    ReaderImageZoomSheet(
      currentZoomScale = pdfScale,
      imageZoomSettings = imageZoomSettings,
      onSelectFitMode = viewModel::setPdfFitMode,
      onMaxZoomChange = viewModel::setPdfMaxZoomScale,
      onDoubleTapZoomChange = viewModel::setPdfDoubleTapZoomScale,
      onRotateClockwise = viewModel::rotatePdfClockwise,
      onResetCurrentZoom = { viewModel.resetPdfZoom() },
      onResetImageDefaults = viewModel::resetPdfImageSettings,
      onDismiss = { showImageZoomSheet = false },
    )
  }

  if (uiState.isSummarizing || uiState.aiChapterSummary != null || uiState.aiSummaryError != null) {
    val activeTitle =
      doc?.chapters?.getOrNull(uiState.currentChapterIndex)?.title ?: uiState.bookEntity?.title.orEmpty()
    ReaderAiSummaryDialog(
      chapterTitle = activeTitle,
      isSummarizing = uiState.isSummarizing,
      summaryText = uiState.aiChapterSummary,
      errorText = uiState.aiSummaryError,
      onRetry = viewModel::summarizeCurrentChapter,
      onDismiss = viewModel::dismissChapterSummary,
    )
  }

  activeParagraphDialog?.let { (paragraph, existing) ->
    HighlightEditorDialog(
      excerpt = paragraph.text,
      initialColorKey = existing?.colorKey ?: HighlightColorOption.AMBER.key,
      initialNote = existing?.note.orEmpty(),
      isExisting = existing != null,
      onSave = { colorKey, note ->
        if (existing != null) {
          viewModel.updateHighlight(existing.id, colorKey, note)
        } else {
          viewModel.addHighlight(
            chapterIndex = uiState.currentChapterIndex,
            paragraphIndex = paragraph.index,
            pdfPage = 0,
            selectedText = paragraph.text.take(280),
            colorKey = colorKey,
            note = note,
          )
        }
        activeParagraphDialog = null
      },
      onDelete =
        existing?.let {
          {
            viewModel.deleteHighlight(it.id)
            activeParagraphDialog = null
          }
        },
      onDismiss = { activeParagraphDialog = null },
    )
  }

  if (showPdfHighlightDialog) {
    HighlightEditorDialog(
      excerpt = "PDF Page ${uiState.currentPdfPage + 1} of ${uiState.pdfPageCount}",
      initialColorKey = HighlightColorOption.AMBER.key,
      initialNote = "",
      isExisting = false,
      onSave = { colorKey, note ->
        viewModel.addHighlight(
          chapterIndex = 0,
          paragraphIndex = 0,
          pdfPage = uiState.currentPdfPage,
          selectedText = "Page ${uiState.currentPdfPage + 1} Annotation",
          colorKey = colorKey,
          note = note,
        )
        showPdfHighlightDialog = false
      },
      onDelete = null,
      onDismiss = { showPdfHighlightDialog = false },
    )
  }

  if (showPrintDialog) {
    val entity = uiState.bookEntity
    if (entity != null) {
      val req = entity.toPrintableRequest()
      AlertDialog(
        onDismissRequest = { if (!isExportingPrintablePdf) showPrintDialog = false },
        title = { Text(strings.printBook) },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(entity.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
              text =
                if (isPdf) "PDF • ${uiState.pdfPageCount.coerceAtLeast(1)} pages"
                else "${entity.format} • ${settings.fontChoice.label} • ${settings.fontSizeSp.toInt()}sp • ${settings.lineHeightMultiplier}x",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (req.isDrmProtected) {
              Text(
                text = strings.printDrmBlocked,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
              )
            }
            printNoticeMessage?.let { notice ->
              Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
            if (isExportingPrintablePdf) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(strings.printingPreparing, style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        },
        confirmButton = {
          Button(
            enabled = !req.isDrmProtected && !isExportingPrintablePdf,
            onClick = {
              when (val res = BookPrintManager.launchSystemPrint(context, req, settings, doc)) {
                is PrintLaunchResult.Started -> {
                  showPrintDialog = false
                  scope.launch { snackbarHostState.showSnackbar("${strings.printingPreparing} (${entity.title})") }
                }
                PrintLaunchResult.DrmBlocked -> printNoticeMessage = strings.printDrmBlocked
                is PrintLaunchResult.ServiceUnavailable -> printNoticeMessage = strings.printServiceUnavailable
                is PrintLaunchResult.Error -> printNoticeMessage = res.message
              }
            },
            modifier = Modifier.testTag("confirm_print_btn"),
          ) {
            Text(strings.printBook)
          }
        },
        dismissButton = {
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(
              enabled = !req.isDrmProtected && !isExportingPrintablePdf,
              onClick = {
                val safeName = entity.title.take(36).ifBlank { "book" }
                printablePdfLauncher.launch("${safeName}_printable.pdf")
              },
              modifier = Modifier.testTag("export_printable_pdf_btn"),
            ) {
              Text(strings.savePrintablePdf, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(
              enabled = !isExportingPrintablePdf,
              onClick = { showPrintDialog = false },
            ) {
              Text(strings.close)
            }
          }
        },
      )
    }
  }
}

@Composable
private fun ReaderParagraphBlock(
  paragraph: ReaderParagraph,
  existingHighlight: HighlightEntity?,
  cachedTranslation: TranslationOutcome.Success?,
  translationDisplayMode: TranslationDisplayMode,
  translationVisibilityMode: TranslationVisibilityMode,
  isWideBilingual: Boolean,
  isRtl: Boolean,
  chosenFont: FontFamily,
  baseFontSizeSp: Float,
  lineHeightMultiplier: Float,
  textAlign: TextAlign,
  readerFg: Color,
  isDarkTheme: Boolean,
  onClick: () -> Unit,
) {
  val highlightBg =
    existingHighlight?.let { highlightColorForKey(it.colorKey).copy(alpha = 0.45f) }
      ?: Color.Transparent
  val paraRtl = isRtl || BookItem.containsArabicScript(paragraph.text)
  val fontSize =
    if (paragraph.isHeading) (baseFontSizeSp + 4f).coerceAtMost(52f).sp else baseFontSizeSp.sp
  val lineHeight = (fontSize.value * lineHeightMultiplier).sp
  val textColor = if (existingHighlight != null && isDarkTheme) Color(0xFF1A1D1B) else readerFg

  val showOriginal =
    cachedTranslation == null || translationVisibilityMode != TranslationVisibilityMode.TRANSLATED_ONLY
  val showTranslated =
    cachedTranslation != null &&
      translationVisibilityMode != TranslationVisibilityMode.ORIGINAL_ONLY &&
      (translationDisplayMode == TranslationDisplayMode.INLINE ||
        translationDisplayMode == TranslationDisplayMode.BILINGUAL ||
        translationVisibilityMode == TranslationVisibilityMode.TRANSLATED_ONLY)

  val hasMath = remember(paragraph.text) { MathFormulaRenderer.containsMath(paragraph.text) }
  val mathDisplayBg =
    if (hasMath) MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f) else Color.Transparent
  val mathTint = textColor
  val formattedMathText =
    remember(paragraph.text, baseFontSizeSp, mathTint, mathDisplayBg, hasMath) {
      if (!hasMath) null
      else {
        MathFormulaRenderer.formatToAnnotatedString(
          text = paragraph.text,
          baseFontSizeSp = baseFontSizeSp,
          mathTextColor = mathTint,
          displayBgColor = mathDisplayBg,
        )
      }
    }
  val effectiveAlign =
    if (hasMath && MathFormulaRenderer.isStandaloneDisplayFormula(paragraph.text)) TextAlign.Center
    else textAlign

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(highlightBg, RoundedCornerShape(8.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = if (existingHighlight != null) 8.dp else 0.dp, vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (cachedTranslation != null && translationDisplayMode == TranslationDisplayMode.BILINGUAL && isWideBilingual && showOriginal && showTranslated) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        CompositionLocalProvider(
          LocalLayoutDirection provides if (paraRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          if (formattedMathText != null) {
            Text(
              text = formattedMathText,
              color = textColor,
              fontFamily = if (paraRtl) CairoArabicFamily else chosenFont,
              fontSize = fontSize,
              lineHeight = lineHeight,
              textAlign = effectiveAlign,
              fontWeight = if (paragraph.isHeading) FontWeight.Bold else FontWeight.Normal,
              fontStyle = if (paragraph.isQuote) FontStyle.Italic else FontStyle.Normal,
              modifier = Modifier.weight(1f),
            )
          } else {
            Text(
              text = paragraph.text,
              color = textColor,
              fontFamily = if (paraRtl) CairoArabicFamily else chosenFont,
              fontSize = fontSize,
              lineHeight = lineHeight,
              textAlign = textAlign,
              fontWeight = if (paragraph.isHeading) FontWeight.Bold else FontWeight.Normal,
              fontStyle = if (paragraph.isQuote) FontStyle.Italic else FontStyle.Normal,
              modifier = Modifier.weight(1f),
            )
          }
        }
        VerticalDivider(color = readerFg.copy(alpha = 0.16f))
        TranslatedParagraphCard(
          outcome = cachedTranslation,
          baseFontSizeSp = baseFontSizeSp,
          lineHeightMultiplier = lineHeightMultiplier,
          readerFg = readerFg,
          isDarkTheme = isDarkTheme,
          modifier = Modifier.weight(1f),
        )
      }
    } else {
      if (showOriginal) {
        CompositionLocalProvider(
          LocalLayoutDirection provides if (paraRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          if (formattedMathText != null) {
            Text(
              text = formattedMathText,
              color = textColor,
              fontFamily = if (paraRtl) CairoArabicFamily else chosenFont,
              fontSize = fontSize,
              lineHeight = lineHeight,
              textAlign = effectiveAlign,
              fontWeight = if (paragraph.isHeading) FontWeight.Bold else FontWeight.Normal,
              fontStyle = if (paragraph.isQuote) FontStyle.Italic else FontStyle.Normal,
              modifier = Modifier.fillMaxWidth(),
            )
          } else {
            Text(
              text = paragraph.text,
              color = textColor,
              fontFamily = if (paraRtl) CairoArabicFamily else chosenFont,
              fontSize = fontSize,
              lineHeight = lineHeight,
              textAlign = textAlign,
              fontWeight = if (paragraph.isHeading) FontWeight.Bold else FontWeight.Normal,
              fontStyle = if (paragraph.isQuote) FontStyle.Italic else FontStyle.Normal,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }
      if (cachedTranslation != null && showTranslated) {
        if (translationDisplayMode == TranslationDisplayMode.BILINGUAL && showOriginal) {
          HorizontalDivider(color = readerFg.copy(alpha = 0.14f))
        }
        TranslatedParagraphCard(
          outcome = cachedTranslation,
          baseFontSizeSp = baseFontSizeSp,
          lineHeightMultiplier = lineHeightMultiplier,
          readerFg = readerFg,
          isDarkTheme = isDarkTheme,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }

    if (!existingHighlight?.note.isNullOrBlank()) {
      Text(
        text = "Note: ${existingHighlight?.note}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
      )
    }
  }
}

@Composable
private fun TranslatedParagraphCard(
  outcome: TranslationOutcome.Success,
  baseFontSizeSp: Float,
  lineHeightMultiplier: Float,
  readerFg: Color,
  isDarkTheme: Boolean,
  modifier: Modifier = Modifier,
) {
  val translatedFontSize = (baseFontSizeSp - 0.5f).coerceAtLeast(12f).sp
  val translatedLineHeight = (translatedFontSize.value * lineHeightMultiplier).sp
  Surface(
    shape = RoundedCornerShape(10.dp),
    color =
      if (isDarkTheme) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
      else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
    modifier = modifier.testTag("reader_inline_translation_card"),
  ) {
    CompositionLocalProvider(
      LocalLayoutDirection provides if (outcome.targetIsRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(
          text = outcome.translatedText,
          color = readerFg.copy(alpha = 0.94f),
          fontFamily = if (outcome.targetIsRtl) CairoArabicFamily else PlusJakartaSansFamily,
          fontSize = translatedFontSize,
          lineHeight = translatedLineHeight,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderTextZoomBar(
  fontSizeSp: Float,
  textColor: Color,
  resetLabel: String,
  zoomInDesc: String,
  zoomOutDesc: String,
  onDecrease: () -> Unit,
  onIncrease: () -> Unit,
  onReset: () -> Unit,
) {
  FlowRow(
    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("reader_text_zoom_controls"),
    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
  ) {
    OutlinedButton(
      onClick = onDecrease,
      enabled = fontSizeSp > 12f,
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
      modifier =
        Modifier
          .minimumInteractiveComponentSize()
          .semantics { contentDescription = zoomOutDesc }
          .testTag("reader_text_zoom_out_btn"),
    ) {
      Text("A-", maxLines = 1, softWrap = false)
    }
    Text(
      text = "${fontSizeSp.toInt()}sp (${((fontSizeSp / 18f) * 100f).roundToInt()}%)",
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.Bold,
      color = textColor,
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 4.dp).align(Alignment.CenterVertically).testTag("reader_text_zoom_label"),
    )
    OutlinedButton(
      onClick = onIncrease,
      enabled = fontSizeSp < 48f,
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
      modifier =
        Modifier
          .minimumInteractiveComponentSize()
          .semantics { contentDescription = zoomInDesc }
          .testTag("reader_text_zoom_in_btn"),
    ) {
      Text("A+", maxLines = 1, softWrap = false)
    }
    TextButton(
      onClick = onReset,
      enabled = kotlin.math.abs(fontSizeSp - 18f) > 0.5f,
      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
      modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_text_zoom_reset_btn"),
    ) {
      Text(resetLabel, maxLines = 1, softWrap = false)
    }
  }
}

@Composable
private fun PdfZoomablePageView(
  pageIndex: Int,
  bitmap: Bitmap?,
  isRendering: Boolean,
  pageHighlights: List<HighlightEntity>,
  scale: Float,
  fitMode: PdfFitMode,
  maxZoomScale: Float,
  rotationDegrees: Int,
  panRequestSeq: Int,
  pendingPanDelta: Offset,
  onScaleChanged: (Float) -> Unit,
  onDoubleTapToggleZoom: () -> Unit,
) {
  var localScale by remember(pageIndex) { mutableFloatStateOf(scale) }
  var offset by remember(pageIndex) { mutableStateOf(Offset.Zero) }
  var isGestureTransforming by remember(pageIndex) { mutableStateOf(false) }
  val density = LocalDensity.current

  fun computeBaseFitFactor(
    containerW: Float,
    containerH: Float,
    bmp: Bitmap?,
    mode: PdfFitMode,
    rotDeg: Int,
  ): Float {
    if (containerW <= 0f || containerH <= 0f) return 1f
    val rawW = (bmp?.width ?: 1080).toFloat().coerceAtLeast(1f)
    val rawH = (bmp?.height ?: 1440).toFloat().coerceAtLeast(1f)
    val swapped = (rotDeg % 180) != 0
    val effW = if (swapped) rawH else rawW
    val effH = if (swapped) rawW else rawH
    val fitPageFactor = minOf(containerW / rawW, containerH / rawH)
    if (mode == PdfFitMode.FIT_PAGE) {
      return if (swapped) {
        val rotFit = minOf(containerW / effW, containerH / effH)
        (rotFit / fitPageFactor).coerceAtLeast(0.4f)
      } else {
        1f
      }
    }
    // FIT_WIDTH relative to ContentScale.Fit layout size
    val renderedFitW = effW * fitPageFactor
    return (containerW / renderedFitW.coerceAtLeast(1f)).coerceAtLeast(1f)
  }

  fun clampPanOffset(
    candidate: Offset,
    targetScale: Float,
    containerW: Float,
    containerH: Float,
    bmp: Bitmap?,
    mode: PdfFitMode,
    rotDeg: Int,
  ): Offset {
    if (containerW <= 0f || containerH <= 0f) return Offset.Zero
    if (targetScale <= 1.02f && mode == PdfFitMode.FIT_PAGE && rotDeg % 180 == 0) return Offset.Zero
    val rawW = (bmp?.width ?: 1080).toFloat().coerceAtLeast(1f)
    val rawH = (bmp?.height ?: 1440).toFloat().coerceAtLeast(1f)
    val swapped = (rotDeg % 180) != 0
    val effW = if (swapped) rawH else rawW
    val effH = if (swapped) rawW else rawH
    val baseFitFactor = minOf(containerW / rawW, containerH / rawH)
    val modeScale = computeBaseFitFactor(containerW, containerH, bmp, mode, rotDeg)
    val totalScale = modeScale * targetScale
    val displayedW = effW * baseFitFactor * totalScale
    val displayedH = effH * baseFitFactor * totalScale
    val maxPanX = ((displayedW - containerW) / 2f).coerceAtLeast(0f)
    val maxPanY = ((displayedH - containerH) / 2f).coerceAtLeast(0f)
    return Offset(
      x = candidate.x.coerceIn(-maxPanX, maxPanX),
      y = candidate.y.coerceIn(-maxPanY, maxPanY),
    )
  }

  BoxWithConstraints(
    modifier = Modifier.fillMaxSize().clipToBounds().testTag("reader_pdf_page_viewport"),
    contentAlignment = Alignment.Center,
  ) {
    val containerWidthPx = with(density) { maxWidth.toPx() }
    val containerHeightPx = with(density) { maxHeight.toPx() }

    val latestBitmap by rememberUpdatedState(bitmap)
    val latestContainerW by rememberUpdatedState(containerWidthPx)
    val latestContainerH by rememberUpdatedState(containerHeightPx)
    val latestFitMode by rememberUpdatedState(fitMode)
    val latestMaxZoom by rememberUpdatedState(maxZoomScale.coerceIn(2.0f, 8.0f))
    val latestRotation by rememberUpdatedState(rotationDegrees)
    val latestOnScaleChanged by rememberUpdatedState(onScaleChanged)
    val latestOnDoubleTapToggleZoom by rememberUpdatedState(onDoubleTapToggleZoom)

    LaunchedEffect(scale, containerWidthPx, containerHeightPx, bitmap, fitMode, rotationDegrees, isGestureTransforming) {
      if (!isGestureTransforming) {
        localScale = scale
        offset = clampPanOffset(offset, scale, containerWidthPx, containerHeightPx, bitmap, fitMode, rotationDegrees)
      }
    }

    LaunchedEffect(panRequestSeq) {
      if (panRequestSeq > 0) {
        offset =
          clampPanOffset(
            offset + pendingPanDelta,
            localScale,
            containerWidthPx,
            containerHeightPx,
            bitmap,
            fitMode,
            rotationDegrees,
          )
      }
    }

    val effectiveBaseScale =
      computeBaseFitFactor(containerWidthPx, containerHeightPx, bitmap, fitMode, rotationDegrees)
    val graphicsScale = effectiveBaseScale * localScale

    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .pointerInput(pageIndex) {
            detectTapGestures(
              onDoubleTap = {
                offset = Offset.Zero
                latestOnDoubleTapToggleZoom()
              },
            )
          }
          .pointerInput(pageIndex) {
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false)
              var hadMultiTouch = false
              try {
                do {
                  val event = awaitPointerEvent()
                  val pressedCount = event.changes.count { it.pressed }
                  if (pressedCount >= 2) {
                    hadMultiTouch = true
                  }
                  val isPannable =
                    pressedCount >= 2 ||
                      localScale > 1.02f ||
                      latestFitMode == PdfFitMode.FIT_WIDTH ||
                      hadMultiTouch
                  if (isPannable) {
                    isGestureTransforming = true
                    val zoomChange = event.calculateZoom()
                    val panChange = event.calculatePan()
                    val centroid = event.calculateCentroid(useCurrent = true)
                    val prevScale = localScale
                    val nextScale = (prevScale * zoomChange).coerceIn(1.0f, latestMaxZoom)
                    val effectiveZoom = if (prevScale > 0f) nextScale / prevScale else 1f
                    val w = latestContainerW.coerceAtLeast(1f)
                    val h = latestContainerH.coerceAtLeast(1f)
                    val center = Offset(w / 2f, h / 2f)
                    val c = if (centroid != Offset.Unspecified) centroid - center else Offset.Zero
                    val rawOffset =
                      if (nextScale > 1.02f || latestFitMode == PdfFitMode.FIT_WIDTH) {
                        offset * effectiveZoom + c * (1f - effectiveZoom) + panChange
                      } else {
                        Offset.Zero
                      }
                    localScale = nextScale
                    offset =
                      clampPanOffset(
                        rawOffset,
                        nextScale,
                        w,
                        h,
                        latestBitmap,
                        latestFitMode,
                        latestRotation,
                      )
                    if (kotlin.math.abs(nextScale - prevScale) > 0.002f) {
                      latestOnScaleChanged(nextScale)
                    }
                    event.changes.forEach { it.consume() }
                  }
                } while (event.changes.any { it.pressed })
              } finally {
                if (isGestureTransforming) {
                  isGestureTransforming = false
                  if (localScale <= 1.03f) {
                    localScale = 1.0f
                    offset =
                      clampPanOffset(
                        offset,
                        1.0f,
                        latestContainerW,
                        latestContainerH,
                        latestBitmap,
                        latestFitMode,
                        latestRotation,
                      )
                    latestOnScaleChanged(1.0f)
                  }
                }
              }
            }
          },
      contentAlignment = Alignment.Center,
    ) {
      if (bitmap != null && !bitmap.isRecycled) {
        Image(
          bitmap = bitmap.asImageBitmap(),
          contentDescription = "Rendered PDF page",
          contentScale = ContentScale.Fit,
          modifier =
            Modifier
              .fillMaxSize()
              .graphicsLayer(
                scaleX = graphicsScale,
                scaleY = graphicsScale,
                rotationZ = rotationDegrees.toFloat(),
                translationX = offset.x,
                translationY = offset.y,
              ),
        )
      }
      if (isRendering) {
        CircularProgressIndicator(modifier = Modifier.size(32.dp))
      }
      if (pageHighlights.isNotEmpty()) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = highlightColorForKey(pageHighlights.last().colorKey).copy(alpha = 0.92f),
          modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
        ) {
          Text(
            text = pageHighlights.last().note.ifBlank { "Highlighted Page (${pageHighlights.size})" },
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF1A1D1B),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }
    }
  }
}
