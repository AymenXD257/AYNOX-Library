package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.BookCitation
import com.example.core.ai.local.CuratedLocalModels
import com.example.core.ai.local.DeviceAiCapabilities
import com.example.core.ai.local.LocalAssistantMode
import com.example.core.ai.local.LocalModelSpec
import com.example.core.ai.local.ModelTransferStatus
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.data.local.AiBookMessageEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FlashcardEntity
import com.example.data.local.LocalAiModelEntity
import com.example.data.local.StudyQuizEntity
import com.example.data.local.StudySummaryEntity
import com.example.data.repository.AiReadingPathStep
import com.example.data.repository.QuizDifficulty
import com.example.data.repository.QuizQuestion
import com.example.data.repository.SummaryDepth
import com.example.ui.components.BookCoverThumbnail
import com.example.ui.theme.CairoArabicFamily
import com.example.ui.theme.StatusOnline
import com.example.ui.viewmodel.AiAssistantChatMode
import com.example.ui.viewmodel.AiAssistantViewModel
import com.example.ui.viewmodel.AiChatMessage
import com.example.ui.viewmodel.AiWorkspaceTab

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
  viewModel: AiAssistantViewModel,
  onBack: () -> Unit,
  onOpenBookDetail: (BookItem) -> Unit,
  onOpenReader: (String) -> Unit,
  onOpenReaderAtLocation: (bookId: String, chapterIndex: Int, paragraphIndex: Int, pdfPageNumber: Int) -> Unit = { id, _, _, _ ->
    onOpenReader(id)
  },
  showBackButton: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val installedModels by viewModel.installedLocalModels.collectAsStateWithLifecycle()
  val modelTransfers by viewModel.modelTransfers.collectAsStateWithLifecycle()
  val engineStatus by viewModel.engineStatus.collectAsStateWithLifecycle()
  val deviceCaps by viewModel.deviceCapabilities.collectAsStateWithLifecycle()
  val modelStatusMessage by viewModel.modelStatusMessage.collectAsStateWithLifecycle()
  val downloadedBooks by viewModel.downloadedBooks.collectAsStateWithLifecycle()
  val downloadedIds by viewModel.downloadedIds.collectAsStateWithLifecycle()
  val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
  val selectedBookId by viewModel.selectedBookId.collectAsStateWithLifecycle()
  val bookMessages by viewModel.selectedBookMessages.collectAsStateWithLifecycle()
  val bookQuestionInput by viewModel.bookQuestionInput.collectAsStateWithLifecycle()
  val isBookThinking by viewModel.isBookThinking.collectAsStateWithLifecycle()
  val bookStatusMessage by viewModel.bookStatusMessage.collectAsStateWithLifecycle()
  val studySummaries by viewModel.studySummaries.collectAsStateWithLifecycle()
  val studyQuizzes by viewModel.studyQuizzes.collectAsStateWithLifecycle()
  val flashcards by viewModel.flashcards.collectAsStateWithLifecycle()
  val isStudyGenerating by viewModel.isStudyGenerating.collectAsStateWithLifecycle()
  val studyStatusMessage by viewModel.studyStatusMessage.collectAsStateWithLifecycle()

  val selectedLocalModel = installedModels.firstOrNull { it.isSelected } ?: installedModels.firstOrNull()

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Text(strings.localAiTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        },
        navigationIcon = {
          if (showBackButton) {
            IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.close)
            }
          }
        },
        actions = {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = StatusOnline.copy(alpha = 0.14f),
            modifier =
              Modifier
                .padding(end = 12.dp)
                .clickable { viewModel.selectWorkspaceTab(AiWorkspaceTab.LOCAL_MODELS) },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(14.dp), tint = StatusOnline)
              Text(
                text = selectedLocalModel?.displayName?.substringBefore(" (") ?: "On-Device",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = StatusOnline,
                maxLines = 1,
                softWrap = false,
              )
            }
          }
        },
      )
    },
    bottomBar = {
      when (activeTab) {
        AiWorkspaceTab.ASK_BOOK -> {
          Surface(
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth().imePadding(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = bookQuestionInput,
                onValueChange = viewModel::onBookQuestionChange,
                placeholder = { Text("Ask a question about your book…", maxLines = 1) },
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f).testTag("ai_book_prompt_input"),
              )
              IconButton(
                onClick = { viewModel.askSelectedBook() },
                enabled = selectedBookId != null && bookQuestionInput.isNotBlank() && !isBookThinking,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_book_send_btn"),
              ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Ask book")
              }
            }
          }
        }

        AiWorkspaceTab.DISCOVERY -> {
          Surface(
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth().imePadding(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = uiState.inputText,
                onValueChange = viewModel::onInputChange,
                placeholder = { Text(strings.askAiHint, maxLines = 1) },
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f).testTag("ai_prompt_input"),
              )
              if (uiState.isThinking) {
                IconButton(
                  onClick = viewModel::stopGeneration,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_stop_btn"),
                ) {
                  Icon(
                    Icons.Filled.Stop,
                    contentDescription = strings.stopGeneratingLabel,
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              } else {
                IconButton(
                  onClick = { viewModel.sendMessage() },
                  enabled = uiState.inputText.isNotBlank(),
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_send_btn"),
                ) {
                  Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt")
                }
              }
            }
          }
        }

        AiWorkspaceTab.STUDY_STUDIO -> Unit
        AiWorkspaceTab.LOCAL_MODELS -> Unit
      }
    },
    modifier = modifier.testTag("ai_assistant_screen"),
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(modifier = Modifier.fillMaxSize().widthIn(max = 860.dp)) {
        // Segmented One UI 9 mode selector
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp)
              .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = activeTab == AiWorkspaceTab.ASK_BOOK,
            onClick = { viewModel.selectWorkspaceTab(AiWorkspaceTab.ASK_BOOK) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(strings.askYourBook) },
            modifier = Modifier.testTag("ai_tab_ask_book"),
          )
          FilterChip(
            selected = activeTab == AiWorkspaceTab.DISCOVERY,
            onClick = { viewModel.selectWorkspaceTab(AiWorkspaceTab.DISCOVERY) },
            leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(strings.aiDiscovery) },
            modifier = Modifier.testTag("ai_tab_discovery"),
          )
          FilterChip(
            selected = activeTab == AiWorkspaceTab.STUDY_STUDIO,
            onClick = { viewModel.selectWorkspaceTab(AiWorkspaceTab.STUDY_STUDIO) },
            leadingIcon = { Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(strings.studyStudio) },
            modifier = Modifier.testTag("ai_tab_study_studio"),
          )
          FilterChip(
            selected = activeTab == AiWorkspaceTab.LOCAL_MODELS,
            onClick = {
              viewModel.refreshDeviceCapabilities()
              viewModel.selectWorkspaceTab(AiWorkspaceTab.LOCAL_MODELS)
            },
            leadingIcon = { Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = {
              val installedCount = installedModels.size
              Text(if (installedCount > 0) "${strings.localModelsTab} ($installedCount)" else strings.localModelsTab)
            },
            modifier = Modifier.testTag("ai_tab_local_models"),
          )
        }

        if (activeTab != AiWorkspaceTab.LOCAL_MODELS && selectedLocalModel == null) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            shape = RoundedCornerShape(14.dp),
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clickable { viewModel.selectWorkspaceTab(AiWorkspaceTab.LOCAL_MODELS) },
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
              Text(
                text = strings.noModelInstalledHint,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }

        when (activeTab) {
          AiWorkspaceTab.ASK_BOOK -> {
            AskYourBookContent(
              downloadedBooks = downloadedBooks,
              selectedBookId = selectedBookId,
              messages = bookMessages,
              isThinking = isBookThinking,
              statusMessage = bookStatusMessage,
              decodeCitations = viewModel::decodeCitations,
              onSelectBook = viewModel::selectBook,
              onQuickAsk = { q -> viewModel.askSelectedBook(q) },
              onClearChat = viewModel::clearSelectedBookChat,
              onDismissStatus = viewModel::clearBookStatus,
              onJumpCitation = { bookId, cit ->
                onOpenReaderAtLocation(
                  bookId,
                  cit.chapterIndex,
                  cit.paragraphIndex,
                  cit.pdfPageNumber ?: -1,
                )
              },
            )
          }

          AiWorkspaceTab.DISCOVERY -> {
            DiscoveryAssistantContent(
              viewModel = viewModel,
              downloadedIds = downloadedIds,
              onOpenBookDetail = onOpenBookDetail,
              onOpenReader = onOpenReader,
            )
          }

          AiWorkspaceTab.STUDY_STUDIO -> {
            StudyStudioContent(
              downloadedBooks = downloadedBooks,
              selectedBookId = selectedBookId,
              summaries = studySummaries,
              quizzes = studyQuizzes,
              flashcards = flashcards,
              isGenerating = isStudyGenerating,
              statusMessage = studyStatusMessage,
              decodeTakeaways = viewModel::decodeTakeaways,
              decodeQuizQuestions = viewModel::decodeQuizQuestions,
              onSelectBook = viewModel::selectBook,
              onGenerateSummary = viewModel::generateStudySummary,
              onGenerateQuiz = viewModel::generateStudyQuiz,
              onRecordQuizAttempt = viewModel::recordQuizAttempt,
              onGenerateFlashcards = { viewModel.generateFlashcards() },
              onReviewFlashcard = viewModel::reviewFlashcard,
              onDismissStatus = viewModel::clearStudyStatus,
            )
          }

          AiWorkspaceTab.LOCAL_MODELS -> {
            LocalModelManagerContent(
              catalog = viewModel.localModelCatalog,
              installedModels = installedModels,
              transfers = modelTransfers,
              deviceCapabilities = deviceCaps,
              engineNote = engineStatus.note,
              statusMessage = modelStatusMessage,
              onDownload = viewModel::downloadLocalModel,
              onPause = viewModel::pauseLocalModel,
              onResume = viewModel::resumeLocalModel,
              onCancel = viewModel::cancelLocalModel,
              onSelect = viewModel::selectLocalModel,
              onDelete = viewModel::deleteLocalModel,
              onDismissStatus = viewModel::clearModelStatusMessage,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun BookSelectorRibbon(
  books: List<DownloadedBookEntity>,
  selectedBookId: String?,
  onSelectBook: (String) -> Unit,
) {
  if (books.isEmpty()) return
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    books.forEach { book ->
      FilterChip(
        selected = book.bookId == selectedBookId,
        onClick = { onSelectBook(book.bookId) },
        label = {
          Text(
            text = "${book.title} (${book.format})",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp),
          )
        },
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskYourBookContent(
  downloadedBooks: List<DownloadedBookEntity>,
  selectedBookId: String?,
  messages: List<AiBookMessageEntity>,
  isThinking: Boolean,
  statusMessage: String?,
  decodeCitations: (String) -> List<BookCitation>,
  onSelectBook: (String) -> Unit,
  onQuickAsk: (String) -> Unit,
  onClearChat: () -> Unit,
  onDismissStatus: () -> Unit,
  onJumpCitation: (bookId: String, BookCitation) -> Unit,
) {
  val listState = rememberLazyListState()
  LaunchedEffect(messages.size, isThinking) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    BookSelectorRibbon(
      books = downloadedBooks,
      selectedBookId = selectedBookId,
      onSelectBook = onSelectBook,
    )

    if (!statusMessage.isNullOrBlank()) {
      Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(statusMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
          TextButton(onClick = onDismissStatus) { Text("OK") }
        }
      }
    }

    if (downloadedBooks.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
          Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            Text("Download or Import a Book First", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              text = "Ask Your Book searches inside your downloaded EPUB, PDF, HTML, or TXT files and jumps directly to cited chapters and PDF pages.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      return
    }

    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (messages.isEmpty()) {
        val activeBook = downloadedBooks.firstOrNull { it.bookId == selectedBookId }
        item {
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text(
                text = "Ask \"${activeBook?.title ?: "Your Book"}\"",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "Answers are grounded in passages retrieved from this book with clickable page and chapter citations.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                listOf(
                  "What is the main argument of this book?",
                  "Summarize the core ideas so far",
                  "Explain the key concepts simply",
                ).forEach { qp ->
                  AssistChip(
                    onClick = { onQuickAsk(qp) },
                    leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(qp) },
                  )
                }
              }
            }
          }
        }
      } else {
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onClearChat) {
              Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Clear chat")
            }
          }
        }
      }

      items(messages, key = { it.id }) { msg ->
        val citations = if (msg.isUser) emptyList() else decodeCitations(msg.citationsJson)
        val isRtl = BookItem.containsArabicScript(msg.message)
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start,
        ) {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color =
              if (msg.isUser) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 680.dp),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              CompositionLocalProvider(
                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
              ) {
                Text(
                  text = msg.message,
                  style =
                    MaterialTheme.typography.bodyMedium.copy(
                      fontFamily = if (isRtl) CairoArabicFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                    ),
                  color =
                    if (msg.isUser) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                )
              }

              if (citations.isNotEmpty() && selectedBookId != null) {
                HorizontalDivider()
                Text("Sources & Jump Links", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  citations.forEachIndexed { idx, cit ->
                    AssistChip(
                      onClick = { onJumpCitation(selectedBookId, cit) },
                      leadingIcon = { Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(15.dp)) },
                      label = { Text(cit.displayLocationLabel()) },
                      modifier = Modifier.testTag("citation_pill_$idx"),
                    )
                  }
                }
                citations.firstOrNull()?.quote?.takeIf { it.isNotBlank() }?.let { quote ->
                  Text(
                    text = "\"${quote.take(150)}…\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }

      if (isThinking) {
        item {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(8.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("Searching book chapters & grounding answer…", style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
  }
}

@Composable
private fun DiscoveryAssistantContent(
  viewModel: AiAssistantViewModel,
  downloadedIds: Set<String>,
  onOpenBookDetail: (BookItem) -> Unit,
  onOpenReader: (String) -> Unit,
) {
  val strings = LocalAynoxStrings.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val listState = rememberLazyListState()
  val lastMsgLen = uiState.messages.lastOrNull()?.text?.length ?: 0

  LaunchedEffect(uiState.messages.size, lastMsgLen, uiState.isThinking) {
    if (uiState.messages.isNotEmpty()) {
      listState.animateScrollToItem(uiState.messages.lastIndex)
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp)
          .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = uiState.chatMode == AiAssistantChatMode.LOCAL_CHAT,
        onClick = { viewModel.setChatMode(AiAssistantChatMode.LOCAL_CHAT) },
        leadingIcon = { Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(strings.localChatModeLabel) },
        modifier = Modifier.testTag("ai_mode_local_chat"),
      )
      FilterChip(
        selected = uiState.chatMode == AiAssistantChatMode.CATALOG_DISCOVERY,
        onClick = { viewModel.setChatMode(AiAssistantChatMode.CATALOG_DISCOVERY) },
        leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(strings.bookAdvisorModeLabel) },
        modifier = Modifier.testTag("ai_mode_book_advisor"),
      )
      listOf("Beginner", "Intermediate", "Advanced").forEach { level ->
        FilterChip(
          selected = uiState.readingLevel == level,
          onClick = { viewModel.setReadingLevel(level) },
          label = { Text(level) },
        )
      }
      FilterChip(
        selected = uiState.freeOnly,
        onClick = viewModel::toggleFreeOnly,
        label = { Text("Free Only") },
      )
      listOf(LanguageFilter.ALL, LanguageFilter.ARABIC, LanguageFilter.ENGLISH, LanguageFilter.FRENCH).forEach { lang ->
        FilterChip(
          selected = uiState.preferredLanguage == lang,
          onClick = { viewModel.setLanguagePreference(lang) },
          label = { Text(lang.label) },
        )
      }
    }

    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (uiState.messages.isEmpty()) {
        item {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text(strings.localAiTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              Text(
                text = strings.localAiPrivacyHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                AssistChip(
                  onClick = { viewModel.sendLocalStudyPrompt("Explain linear equations and limits step by step", LocalAssistantMode.MATH_HELPER) },
                  label = { Text(strings.mathHelpPromptLabel) },
                )
                AssistChip(
                  onClick = { viewModel.sendLocalStudyPrompt("Explain binary search and time complexity with a clean example", LocalAssistantMode.CODE_HELPER) },
                  label = { Text(strings.codeHelpPromptLabel) },
                )
                AssistChip(
                  onClick = { viewModel.sendLocalStudyPrompt("Create 3 practice exercises on derivatives and arrays", LocalAssistantMode.STUDY_EXERCISES) },
                  label = { Text(strings.studyQuestionsPromptLabel) },
                )
              }
              listOf(
                "Build a beginner-to-advanced Computer Science reading path",
                "Recommend classic Arabic literature books",
                "Create a 20-minute daily philosophy reading plan",
                "Suggest accessible books on mathematics and logic",
              ).forEach { qp ->
                AssistChip(
                  onClick = { viewModel.discoverWithBooks(qp) },
                  leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                  label = { Text(qp) },
                )
              }
            }
          }
        }
      } else {
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(
              onClick = viewModel::clearDiscoveryChat,
              modifier = Modifier.testTag("ai_clear_chat_btn"),
            ) {
              Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(strings.clearChatLabel)
            }
          }
        }
      }

      items(uiState.messages, key = { it.id }) { msg ->
        AiChatBubble(
          message = msg,
          downloadedIds = downloadedIds,
          onOpenBook = { book ->
            viewModel.rememberBook(book)
            onOpenBookDetail(book)
          },
          onDownloadBook = { book ->
            val opt = book.downloadOptions.firstOrNull()
            if (opt != null) viewModel.startDownload(book, opt)
            else {
              viewModel.rememberBook(book)
              onOpenBookDetail(book)
            }
          },
          onOpenReader = onOpenReader,
          onRetry = viewModel::retryLastFailedPrompt,
        )
      }

      if (uiState.isThinking) {
        item {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxWidth().testTag("ai_thinking_indicator"),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
              Text(
                text = uiState.generationStatusText ?: strings.localThinkingLabel,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
              )
              TextButton(
                onClick = viewModel::stopGeneration,
                modifier = Modifier.testTag("ai_thinking_stop_btn"),
              ) {
                Text(strings.stopGeneratingLabel)
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudyStudioContent(
  downloadedBooks: List<DownloadedBookEntity>,
  selectedBookId: String?,
  summaries: List<StudySummaryEntity>,
  quizzes: List<StudyQuizEntity>,
  flashcards: List<FlashcardEntity>,
  isGenerating: Boolean,
  statusMessage: String?,
  decodeTakeaways: (String) -> List<String>,
  decodeQuizQuestions: (String) -> List<QuizQuestion>,
  onSelectBook: (String) -> Unit,
  onGenerateSummary: (SummaryDepth) -> Unit,
  onGenerateQuiz: (QuizDifficulty, Int) -> Unit,
  onRecordQuizAttempt: (StudyQuizEntity, Int) -> Unit,
  onGenerateFlashcards: () -> Unit,
  onReviewFlashcard: (FlashcardEntity, Int) -> Unit,
  onDismissStatus: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  var studioSubTab by remember { mutableIntStateOf(0) } // 0=Summaries, 1=Quizzes, 2=Flashcards
  var activeQuiz by remember { mutableStateOf<StudyQuizEntity?>(null) }

  Column(modifier = Modifier.fillMaxSize()) {
    BookSelectorRibbon(
      books = downloadedBooks,
      selectedBookId = selectedBookId,
      onSelectBook = onSelectBook,
    )

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = studioSubTab == 0,
        onClick = { studioSubTab = 0 },
        leadingIcon = { Icon(Icons.Filled.Summarize, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("${strings.summaries} (${summaries.size})") },
        modifier = Modifier.testTag("study_tab_summaries"),
      )
      FilterChip(
        selected = studioSubTab == 1,
        onClick = { studioSubTab = 1 },
        leadingIcon = { Icon(Icons.Filled.Quiz, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("${strings.quizzes} (${quizzes.size})") },
        modifier = Modifier.testTag("study_tab_quizzes"),
      )
      FilterChip(
        selected = studioSubTab == 2,
        onClick = { studioSubTab = 2 },
        leadingIcon = { Icon(Icons.Filled.Style, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("${strings.flashcards} (${flashcards.size})") },
        modifier = Modifier.testTag("study_tab_flashcards"),
      )
    }

    if (isGenerating) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Text("Generating AI study material…", style = MaterialTheme.typography.bodySmall)
      }
    }

    if (!statusMessage.isNullOrBlank()) {
      Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(statusMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
          TextButton(onClick = onDismissStatus) { Text("OK") }
        }
      }
    }

    when (studioSubTab) {
      0 -> {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item {
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Generate Offline Summary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  SummaryDepth.entries.forEach { depth ->
                    Button(
                      onClick = { onGenerateSummary(depth) },
                      enabled = selectedBookId != null && !isGenerating,
                    ) {
                      Text(depth.label)
                    }
                  }
                }
              }
            }
          }

          items(summaries, key = { it.id }) { summary ->
            val takeaways = decodeTakeaways(summary.keyTakeawaysJson)
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = summary.bookTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                      text = summary.depthLevel,
                      style = MaterialTheme.typography.labelSmall,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                }
                Text(summary.content, style = MaterialTheme.typography.bodyMedium)
                if (takeaways.isNotEmpty()) {
                  HorizontalDivider()
                  Text("Key Takeaways", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                  takeaways.forEach { bullet ->
                    Text("• $bullet", style = MaterialTheme.typography.bodySmall)
                  }
                }
              }
            }
          }
        }
      }

      1 -> {
        val currentQuiz = activeQuiz
        if (currentQuiz != null) {
          InteractiveQuizRunner(
            quiz = currentQuiz,
            questions = decodeQuizQuestions(currentQuiz.questionsJson),
            onFinishScore = { score ->
              onRecordQuizAttempt(currentQuiz, score)
              activeQuiz = null
            },
            onExit = { activeQuiz = null },
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            item {
              Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
              ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Text("Create Comprehension Quiz", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuizDifficulty.entries.forEach { diff ->
                      Button(
                        onClick = { onGenerateQuiz(diff, 5) },
                        enabled = selectedBookId != null && !isGenerating,
                      ) {
                        Text(diff.label)
                      }
                    }
                  }
                }
              }
            }

            items(quizzes, key = { it.id }) { quiz ->
              Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(quiz.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                      text = "${quiz.difficulty} • ${quiz.totalQuestions} questions • Best: ${quiz.bestScore}/${quiz.totalQuestions}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                  Button(onClick = { activeQuiz = quiz }) {
                    Text("Start")
                  }
                }
              }
            }
          }
        }
      }

      else -> {
        FlashcardsStudioPane(
          selectedBookId = selectedBookId,
          flashcards = flashcards,
          isGenerating = isGenerating,
          onGenerateFlashcards = onGenerateFlashcards,
          onReviewFlashcard = onReviewFlashcard,
        )
      }
    }
  }
}

@Composable
private fun InteractiveQuizRunner(
  quiz: StudyQuizEntity,
  questions: List<QuizQuestion>,
  onFinishScore: (Int) -> Unit,
  onExit: () -> Unit,
) {
  var qIdx by remember(quiz.id) { mutableIntStateOf(0) }
  var selectedOption by remember(quiz.id, qIdx) { mutableStateOf("") }
  var checked by remember(quiz.id, qIdx) { mutableStateOf(false) }
  var score by remember(quiz.id) { mutableIntStateOf(0) }

  if (questions.isEmpty()) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Quiz contains no questions.")
        Button(onClick = onExit) { Text("Back") }
      }
    }
    return
  }

  val q = questions[qIdx]
  val isCorrect = selectedOption.trim().equals(q.correctAnswer.trim(), ignoreCase = true)

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Question ${qIdx + 1} / ${questions.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        TextButton(onClick = onExit) { Text("Exit") }
      }
      Text(q.prompt, style = MaterialTheme.typography.titleSmall)
    }

    item {
      if (q.options.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          q.options.forEach { opt ->
            val picked = selectedOption == opt
            Surface(
              shape = RoundedCornerShape(14.dp),
              color =
                if (picked) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable(enabled = !checked) { selectedOption = opt },
            ) {
              Text(opt, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
            }
          }
        }
      } else {
        OutlinedTextField(
          value = selectedOption,
          onValueChange = { if (!checked) selectedOption = it },
          label = { Text("Your answer") },
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }

    if (checked) {
      item {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = if (isCorrect) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = if (isCorrect) "Correct!" else "Answer: ${q.correctAnswer}",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
            if (q.explanation.isNotBlank()) {
              Text(q.explanation, style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }
    }

    item {
      if (!checked) {
        Button(
          onClick = {
            checked = true
            if (isCorrect) score++
          },
          enabled = selectedOption.isNotBlank(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Check Answer")
        }
      } else if (qIdx < questions.lastIndex) {
        Button(
          onClick = { qIdx++ },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Next Question")
        }
      } else {
        Button(
          onClick = { onFinishScore(score) },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Finish Quiz ($score / ${questions.size})")
        }
      }
    }
  }
}

@Composable
private fun FlashcardsStudioPane(
  selectedBookId: String?,
  flashcards: List<FlashcardEntity>,
  isGenerating: Boolean,
  onGenerateFlashcards: () -> Unit,
  onReviewFlashcard: (FlashcardEntity, Int) -> Unit,
) {
  val bookCards =
    if (selectedBookId == null) flashcards
    else flashcards.filter { it.bookId == selectedBookId }.ifEmpty { flashcards }
  var cardIdx by remember(bookCards.size, selectedBookId) { mutableIntStateOf(0) }
  var flipped by remember(bookCards.size, cardIdx) { mutableStateOf(false) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val mastered = bookCards.count { it.masteryState == "MASTERED" }
        Text(
          text = "Cards: ${bookCards.size} • Mastered: $mastered",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Button(
          onClick = onGenerateFlashcards,
          enabled = selectedBookId != null && !isGenerating,
        ) {
          Text("Generate Cards")
        }
      }
    }

    if (bookCards.isNotEmpty()) {
      val safeIdx = cardIdx.coerceIn(0, bookCards.lastIndex)
      val card = bookCards[safeIdx]
      item {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          modifier =
            Modifier
              .fillMaxWidth()
              .clickable { flipped = !flipped }
              .testTag("flashcard_card"),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "${safeIdx + 1}/${bookCards.size} • ${card.chapterRef}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = "${card.masteryState} (${card.intervalDays}d)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
            Text(
              text = if (flipped) card.back else card.front,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = if (flipped) "Tap to see question" else "Tap to reveal answer",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = {
              onReviewFlashcard(card, 1)
              cardIdx = (safeIdx + 1) % bookCards.size
            },
            modifier = Modifier.weight(1f),
          ) {
            Text("Difficult")
          }
          OutlinedButton(
            onClick = {
              onReviewFlashcard(card, 3)
              cardIdx = (safeIdx + 1) % bookCards.size
            },
            modifier = Modifier.weight(1f),
          ) {
            Text("Review Later")
          }
          Button(
            onClick = {
              onReviewFlashcard(card, 5)
              cardIdx = (safeIdx + 1) % bookCards.size
            },
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Known")
          }
        }
      }
    } else {
      item {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Select a downloaded book and tap \"Generate Cards\" to create SM-2 spaced-repetition flashcards saved offline.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun AiChatBubble(
  message: AiChatMessage,
  downloadedIds: Set<String>,
  onOpenBook: (BookItem) -> Unit,
  onDownloadBook: (BookItem) -> Unit,
  onOpenReader: (String) -> Unit,
  onRetry: () -> Unit = {},
) {
  val strings = LocalAynoxStrings.current
  val isRtl = BookItem.containsArabicScript(message.text)
  val containerColor =
    when {
      message.isError -> MaterialTheme.colorScheme.errorContainer
      message.isUser -> MaterialTheme.colorScheme.primaryContainer
      else -> MaterialTheme.colorScheme.surfaceVariant
    }
  val contentColor =
    when {
      message.isError -> MaterialTheme.colorScheme.onErrorContainer
      message.isUser -> MaterialTheme.colorScheme.onPrimaryContainer
      else -> MaterialTheme.colorScheme.onSurface
    }

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
  ) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = containerColor,
      modifier =
        Modifier
          .widthIn(max = 680.dp)
          .testTag(
            when {
              message.isError -> "ai_error_bubble"
              message.isUser -> "ai_user_bubble"
              else -> "ai_assistant_bubble"
            },
          ),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!message.isUser && !message.modelName.isNullOrBlank() && !message.isError) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
              text = message.modelName.substringBefore(" ("),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
            if (message.isStreaming) {
              CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.6.dp)
            }
          }
        }

        if (message.isError) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Filled.WarningAmber, contentDescription = null, modifier = Modifier.size(18.dp), tint = contentColor)
            Text(
              text = message.modelName?.let { "${it.substringBefore(" (")} — Error" } ?: "Local AI Error",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = contentColor,
            )
          }
        } else if (message.usedFallback && !message.errorNote.isNullOrBlank()) {
          Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            shape = RoundedCornerShape(10.dp),
          ) {
            Text(
              text = message.errorNote,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }

        CompositionLocalProvider(
          LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          Text(
            text = if (message.isStreaming) "${message.text} ▍" else message.text,
            style =
              MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (isRtl) CairoArabicFamily else MaterialTheme.typography.bodyMedium.fontFamily,
              ),
            color = contentColor,
          )
        }

        if (message.isError) {
          OutlinedButton(
            onClick = onRetry,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_retry_btn"),
          ) {
            Text(strings.retry)
          }
        }

        if (message.readingPathSteps.isNotEmpty()) {
          Text("Recommended Reading Path", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          message.readingPathSteps.forEach { step ->
            AiPathStepCard(
              step = step,
              isDownloaded = step.verifiedBook?.id in downloadedIds,
              onOpenBook = onOpenBook,
              onOpenReader = onOpenReader,
            )
          }
        }

        if (message.verifiedBooks.isNotEmpty()) {
          Text("Verified Catalog Matches", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            message.verifiedBooks.forEach { book ->
              val isDl = book.id in downloadedIds
              Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.width(210.dp).clickable { onOpenBook(book) },
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BookCoverThumbnail(
                      coverUrl = book.coverUrl,
                      title = book.title,
                      isPremium = !book.isFree,
                      modifier = Modifier.width(48.dp).height(70.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                      Text(book.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                      Text(book.primaryAuthor, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                      Text(book.providerName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                  }
                  if (isDl) {
                    AssistChip(
                      onClick = { onOpenReader(book.id) },
                      leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) },
                      label = { Text("Read Offline") },
                    )
                  } else if (book.hasDownloadableFile) {
                    AssistChip(
                      onClick = { onDownloadBook(book) },
                      leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp)) },
                      label = { Text("Download") },
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AiPathStepCard(
  step: AiReadingPathStep,
  isDownloaded: Boolean,
  onOpenBook: (BookItem) -> Unit,
  onOpenReader: (String) -> Unit,
) {
  Card(
    shape = RoundedCornerShape(12.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        text = "${step.stage.uppercase()} • ${step.title}",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
      )
      if (step.rationale.isNotBlank()) {
        Text(step.rationale, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      step.verifiedBook?.let { book ->
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clickable { if (isDownloaded) onOpenReader(book.id) else onOpenBook(book) }
              .padding(top = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Matched: ${book.title} (${book.providerName})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = if (isDownloaded) "Open" else "Details",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalModelManagerContent(
  catalog: List<LocalModelSpec>,
  installedModels: List<LocalAiModelEntity>,
  transfers: Map<String, ModelTransferStatus>,
  deviceCapabilities: DeviceAiCapabilities,
  engineNote: String?,
  statusMessage: String?,
  onDownload: (LocalModelSpec) -> Unit,
  onPause: (String) -> Unit,
  onResume: (String) -> Unit,
  onCancel: (String) -> Unit,
  onSelect: (String) -> Unit,
  onDelete: (String) -> Unit,
  onDismissStatus: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  val installedMap = installedModels.associateBy { it.modelId }
  val selectedModel = installedModels.firstOrNull { it.isSelected } ?: installedModels.firstOrNull()

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("local_models_screen"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(strings.localAiTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          }
          Text(
            text = strings.localAiPrivacyHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(Icons.Filled.Storage, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                  text = strings.availableStorageFormat.format("${deviceCapabilities.availableStorageMb} MB"),
                  style = MaterialTheme.typography.labelMedium,
                )
              }
            }
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                  text = strings.deviceRamFormat.format(deviceCapabilities.totalRamMb),
                  style = MaterialTheme.typography.labelMedium,
                )
              }
            }
          }
          if (selectedModel != null) {
            Text(
              text = "${strings.activeModelLabel}: ${selectedModel.displayName} (${selectedModel.quantization})",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
          }
          if (!engineNote.isNullOrBlank()) {
            Text(
              text = engineNote,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.secondary,
            )
          }
        }
      }
    }

    if (!statusMessage.isNullOrBlank()) {
      item {
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(statusMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onDismissStatus) { Text("OK") }
          }
        }
      }
    }

    items(catalog, key = { it.id }) { spec ->
      val installed = installedMap[spec.id]
      val transfer = transfers[spec.id] ?: ModelTransferStatus.Idle
      val isSelected = installed?.isSelected == true
      val lowRam = deviceCapabilities.totalRamMb in 1 until spec.minRamMb
      val lowStorage = installed == null && deviceCapabilities.availableStorageBytes in 1 until (spec.sizeBytes + 32L * 1024L * 1024L)
      val localizedDesc =
        when (strings.inferredLanguage()) {
          AppLanguage.ARABIC -> spec.descriptionAr
          AppLanguage.FRENCH -> spec.descriptionFr
          else -> spec.descriptionEn
        }

      Card(
        shape = RoundedCornerShape(18.dp),
        colors =
          CardDefaults.cardColors(
            containerColor =
              if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
              else MaterialTheme.colorScheme.surfaceVariant,
          ),
        modifier = Modifier.fillMaxWidth().testTag("local_model_card_${spec.id}"),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(spec.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              Text(
                text = "${spec.sizeMb} MB • RAM >= ${spec.minRamMb / 1024.0} GB • ${spec.quantization}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            if (isSelected) {
              Surface(shape = RoundedCornerShape(10.dp), color = StatusOnline.copy(alpha = 0.16f)) {
                Text(
                  text = strings.activeChipLabel,
                  style = MaterialTheme.typography.labelSmall,
                  color = StatusOnline,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
          }

          Text(localizedDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            spec.supportedLanguages.forEach { lang ->
              Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface) {
                Text(
                  text = lang.uppercase(),
                  style = MaterialTheme.typography.labelSmall,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface) {
              Text(
                text = spec.recommendedFor,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }

          if (lowRam) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Filled.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
              Text(strings.insufficientRamWarning, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
          }
          if (lowStorage) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Filled.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
              Text(strings.insufficientStorageWarning, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
          }

          when {
            installed != null -> {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (!isSelected) {
                  Button(
                    onClick = { onSelect(spec.id) },
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("local_model_select_btn_${spec.id}"),
                  ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.installUseModel)
                  }
                }
                OutlinedButton(
                  onClick = { onDelete(spec.id) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("local_model_delete_btn_${spec.id}"),
                ) {
                  Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(strings.delete)
                }
              }
            }

            transfer is ModelTransferStatus.Downloading -> {
              LinearProgressIndicator(progress = { transfer.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
              Text(
                text = "${transfer.bytesRead / (1024L * 1024L)} MB / ${spec.sizeMb} MB",
                style = MaterialTheme.typography.labelSmall,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = { onPause(spec.id) },
                  modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("local_model_pause_btn_${spec.id}"),
                ) {
                  Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(strings.pause)
                }
                OutlinedButton(
                  onClick = { onCancel(spec.id) },
                  modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("local_model_cancel_btn_${spec.id}"),
                ) {
                  Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(strings.cancel)
                }
              }
            }

            transfer is ModelTransferStatus.Paused -> {
              LinearProgressIndicator(progress = { transfer.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
              Text(
                text = "${strings.pause} (${transfer.bytesRead / (1024L * 1024L)} / ${spec.sizeMb} MB)",
                style = MaterialTheme.typography.labelSmall,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = { onResume(spec.id) },
                  modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("local_model_resume_btn_${spec.id}"),
                ) {
                  Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(strings.resume)
                }
                OutlinedButton(
                  onClick = { onCancel(spec.id) },
                  modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("local_model_cancel_btn_${spec.id}"),
                ) {
                  Text(strings.cancel)
                }
              }
            }

            transfer is ModelTransferStatus.Verifying -> {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(strings.verifyingChecksumLabel, style = MaterialTheme.typography.bodySmall)
              }
            }

            transfer is ModelTransferStatus.Failed -> {
              Text(transfer.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
              Button(
                onClick = { onDownload(spec) },
                enabled = !lowStorage,
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("local_model_download_btn_${spec.id}"),
              ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("${strings.retry} (${spec.sizeMb} MB)")
              }
            }

            else -> {
              Button(
                onClick = { onDownload(spec) },
                enabled = !lowStorage,
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("local_model_download_btn_${spec.id}"),
              ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("${strings.download} (${spec.sizeMb} MB)")
              }
            }
          }
        }
      }
    }
  }
}
