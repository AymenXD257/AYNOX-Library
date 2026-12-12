package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.filter.ContentFilterCandidate
import com.example.core.filter.IslamicContentFilter
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookItem
import com.example.data.local.CollectionEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.ReadingStatus
import com.example.data.repository.toBookItem
import com.example.reader.BookPrintManager
import com.example.reader.BookPrintManager.toPrintableRequest
import com.example.reader.PrintLaunchResult
import com.example.ui.components.BookCoverThumbnail
import com.example.ui.components.FilteredBooksReviewDialog
import com.example.ui.components.HiddenBooksNoticeBanner
import com.example.ui.components.RestrictedContentBadge
import com.example.ui.components.ShelfCoverBannerArtwork
import com.example.ui.components.ManageDownloadedFormatsDialog
import com.example.ui.components.PendingRemoveFormatTarget
import com.example.ui.components.RemoveFormatDownloadDialog
import com.example.ui.components.ShelfCoverPreset
import com.example.ui.theme.CairoArabicFamily
import com.example.ui.viewmodel.LibrarySortOption
import com.example.ui.viewmodel.LibraryTabFilter
import com.example.ui.viewmodel.LibraryViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
  viewModel: LibraryViewModel,
  onOpenReader: (String) -> Unit,
  onOpenBookDetails: (BookItem) -> Unit,
  modifier: Modifier = Modifier,
  onOpenReaderFormat: (bookId: String, format: String) -> Unit = { id, _ -> onOpenReader(id) },
) {
  val strings = LocalAynoxStrings.current
  val downloadedBooks by viewModel.downloadedBooks.collectAsStateWithLifecycle()
  val downloadedFormatsByBook by viewModel.downloadedFormatsByBook.collectAsStateWithLifecycle()
  val formatTasks by viewModel.formatDownloadTasks.collectAsStateWithLifecycle()
  val openReaderKeys by viewModel.openReaderKeys.collectAsStateWithLifecycle()
  val missingFormatKeys by viewModel.missingFormatKeys.collectAsStateWithLifecycle()
  val readingNowBooks by viewModel.readingNowBooks.collectAsStateWithLifecycle()
  val favorites by viewModel.favorites.collectAsStateWithLifecycle()
  val collections by viewModel.collections.collectAsStateWithLifecycle()
  val collectionBooks by viewModel.collectionBooks.collectAsStateWithLifecycle()
  val readingQueue by viewModel.readingQueue.collectAsStateWithLifecycle()
  val libraryFilterOutcome by viewModel.libraryFilterOutcome.collectAsStateWithLifecycle()
  val duplicateGroups by viewModel.duplicateGroups.collectAsStateWithLifecycle()
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val selectedStatus by viewModel.selectedStatusFilter.collectAsStateWithLifecycle()
  val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val selectedCollectionId by viewModel.selectedCollectionId.collectAsStateWithLifecycle()
  val isGridView by viewModel.isGridView.collectAsStateWithLifecycle()
  val selectionMode by viewModel.selectionMode.collectAsStateWithLifecycle()
  val selectedBookIds by viewModel.selectedBookIds.collectAsStateWithLifecycle()
  val statusMessage by viewModel.message.collectAsStateWithLifecycle()
  val readerSettings by viewModel.readerSettings.collectAsStateWithLifecycle()
  val filterConfig by viewModel.filterConfig.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var pendingDeleteBook by remember { mutableStateOf<DownloadedBookEntity?>(null) }
  var pendingManageFormatsBook by remember { mutableStateOf<DownloadedBookEntity?>(null) }
  var pendingRemoveFormat by remember { mutableStateOf<PendingRemoveFormatTarget?>(null) }
  var pendingExportBook by remember { mutableStateOf<DownloadedBookEntity?>(null) }
  var pendingPrintablePdfBook by remember { mutableStateOf<DownloadedBookEntity?>(null) }
  var pendingPrintFallback by remember { mutableStateOf<Pair<DownloadedBookEntity, String>?>(null) }
  var pendingCollectionForBook by remember { mutableStateOf<String?>(null) }
  var pendingStatusForBook by remember { mutableStateOf<DownloadedBookEntity?>(null) }
  var showCreateCollectionDialog by remember { mutableStateOf(false) }
  var showBulkMoveDialog by remember { mutableStateOf(false) }
  var showDuplicateDialog by remember { mutableStateOf(false) }
  var pendingRenameCollection by remember { mutableStateOf<CollectionEntity?>(null) }
  var pendingDeleteCollection by remember { mutableStateOf<CollectionEntity?>(null) }
  var showAddExistingBookToShelfDialog by remember { mutableStateOf(false) }
  var showShelfFilters by remember { mutableStateOf(false) }
  var showReviewFilteredDialog by remember { mutableStateOf(false) }

  // Drag & Drop state for book reordering
  var draggingBookIndex by remember { mutableIntStateOf(-1) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }
  val dragStepPx = with(LocalDensity.current) { 148.dp.toPx() }
  val listState = rememberLazyListState()

  val inFocusedShelf = selectedTab == LibraryTabFilter.COLLECTIONS && selectedCollectionId != null
  LaunchedEffect(selectedTab, selectedCollectionId) {
    listState.scrollToItem(0)
  }

  BackHandler(enabled = inFocusedShelf) {
    viewModel.selectCollection(null)
  }

  val importLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) viewModel.importLocalBook(uri)
    }

  val exportLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
      val target = pendingExportBook
      pendingExportBook = null
      if (uri != null && target != null) {
        viewModel.exportBook(target, uri)
      }
    }

  val printablePdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
      val target = pendingPrintablePdfBook
      pendingPrintablePdfBook = null
      if (uri != null && target != null) {
        viewModel.setStatusMessage(strings.printingPreparing)
        scope.launch {
          val result =
            BookPrintManager.exportPrintablePdfToUri(
              context = context,
              request = target.toPrintableRequest(),
              settings = readerSettings,
              destUri = uri,
            )
          viewModel.setStatusMessage(
            result.fold(
              onSuccess = { pages -> "${strings.savePrintablePdf}: ${target.title} ($pages pages)" },
              onFailure = { err -> err.localizedMessage ?: "Printable PDF export failed." },
            ),
          )
        }
      }
    }

  val favIds = remember(favorites) { favorites.mapTo(HashSet(favorites.size * 2)) { it.bookId } }
  val downloadedById = remember(downloadedBooks) { downloadedBooks.associateBy { it.bookId } }

  val reviewFilteredCandidates = libraryFilterOutcome.reviewCandidates
  val hiddenFilteredCount = libraryFilterOutcome.hiddenCount
  val markedRestrictedIds = libraryFilterOutcome.markedRestrictedIds

  val filteredDownloaded =
    remember(downloadedBooks, selectedTab, selectedStatus, sortOption, searchQuery, selectedCollectionId, collectionBooks, filterConfig) {
      val q = searchQuery.trim()
      val base =
        when (selectedTab) {
          LibraryTabFilter.ALL -> downloadedBooks
          LibraryTabFilter.READING_NOW -> emptyList()
          LibraryTabFilter.DOWNLOADED -> downloadedBooks.filter { !it.isImported }
          LibraryTabFilter.IMPORTED -> downloadedBooks.filter { it.isImported }
          LibraryTabFilter.HISTORY -> downloadedBooks.filter { it.lastReadAt > 0L }
          LibraryTabFilter.FAVORITES -> downloadedBooks.filter { it.isFavorite || it.bookId in favIds }
          LibraryTabFilter.QUEUE -> emptyList()
          LibraryTabFilter.COLLECTIONS -> {
            val cid = selectedCollectionId
            if (cid == null) emptyList()
            else {
              val ids = collectionBooks.filter { it.collectionId == cid }.map { it.bookId }.toSet()
              downloadedBooks.filter { it.bookId in ids }
            }
          }
        }.filter {
          (selectedStatus == null || it.statusEnum == selectedStatus) &&
            (q.isEmpty() || it.title.contains(q, ignoreCase = true) || it.authors.contains(q, ignoreCase = true)) &&
            !IslamicContentFilter.classifyDownloaded(it, filterConfig).shouldHideInDiscovery(filterConfig)
        }
      if (selectedTab == LibraryTabFilter.COLLECTIONS && selectedCollectionId != null && sortOption == LibrarySortOption.RECENT) {
        val orderMap =
          collectionBooks
            .filter { it.collectionId == selectedCollectionId }
            .associate { it.bookId to it.sortOrder }
        base.sortedWith(compareBy<DownloadedBookEntity> { orderMap[it.bookId] ?: Int.MAX_VALUE }.thenByDescending { it.downloadedAt })
      } else {
        when (sortOption) {
          LibrarySortOption.CUSTOM_ORDER ->
            if (selectedTab == LibraryTabFilter.COLLECTIONS && selectedCollectionId != null) {
              val orderMap =
                collectionBooks
                  .filter { it.collectionId == selectedCollectionId }
                  .associate { it.bookId to it.sortOrder }
              base.sortedBy { orderMap[it.bookId] ?: Int.MAX_VALUE }
            } else {
              base.sortedWith(compareBy<DownloadedBookEntity> { it.sortOrder }.thenByDescending { it.downloadedAt })
            }
          LibrarySortOption.RECENT -> base.sortedByDescending { maxOf(it.lastReadAt, it.downloadedAt) }
          LibrarySortOption.TITLE -> base.sortedBy { it.title.lowercase() }
          LibrarySortOption.AUTHOR -> base.sortedBy { it.authors.lowercase() }
          LibrarySortOption.PROGRESS -> base.sortedByDescending { it.progressPercent }
        }
      }
    }

  val onlineOnlyFavorites =
    remember(favorites, downloadedById, selectedTab, searchQuery, selectedCollectionId, collectionBooks, libraryFilterOutcome.isReady, libraryFilterOutcome.visibleFavoriteIds) {
      val q = searchQuery.trim()
      val base =
        when (selectedTab) {
          LibraryTabFilter.FAVORITES, LibraryTabFilter.ALL ->
            favorites.filter { it.bookId !in downloadedById }
          LibraryTabFilter.COLLECTIONS -> {
            val cid = selectedCollectionId
            if (cid == null) emptyList()
            else {
              val ids = collectionBooks.filter { it.collectionId == cid }.map { it.bookId }.toSet()
              favorites.filter { it.bookId in ids && it.bookId !in downloadedById }
            }
          }
          else -> emptyList()
        }
      val filterReady = libraryFilterOutcome.isReady
      val visibleFavs = libraryFilterOutcome.visibleFavoriteIds
      base.filter { fav ->
        (q.isEmpty() || fav.title.contains(q, ignoreCase = true) || fav.authors.contains(q, ignoreCase = true)) &&
          (!filterReady || fav.bookId in visibleFavs)
      }
    }

  val filteredQueue =
    remember(readingQueue, searchQuery, libraryFilterOutcome.isReady, libraryFilterOutcome.visibleQueueIds) {
      val q = searchQuery.trim()
      val filterReady = libraryFilterOutcome.isReady
      val visibleQueue = libraryFilterOutcome.visibleQueueIds
      readingQueue.filter { entry ->
        (q.isEmpty() || entry.title.contains(q, ignoreCase = true) || entry.authors.contains(q, ignoreCase = true)) &&
          (!filterReady || entry.bookId in visibleQueue)
      }
    }

  val filteredReadingNow =
    remember(readingNowBooks, searchQuery) {
      val q = searchQuery.trim()
      readingNowBooks.filter {
        q.isEmpty() || it.title.contains(q, ignoreCase = true) || it.authors.contains(q, ignoreCase = true)
      }
    }

  val visibleDownloadedIds = remember(filteredDownloaded) { filteredDownloaded.map { it.bookId } }
  val activeShelfId = if (selectedTab == LibraryTabFilter.COLLECTIONS) selectedCollectionId else null

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize().widthIn(max = 860.dp),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      // Header + View Toggle + Select + Import (hidden during focused shelf drill-down unless filters expanded)
      if (!inFocusedShelf) {
        item {
          Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(strings.myLibraryTitle, style = MaterialTheme.typography.headlineMedium)
            Text(
              text = "${downloadedBooks.size} ${strings.downloaded.lowercase()} • ${readingQueue.size} ${strings.readingQueue.lowercase()} • ${collections.size} ${strings.collections.lowercase()}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconButton(
              onClick = viewModel::toggleViewMode,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("library_view_toggle_btn"),
            ) {
              Icon(
                imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
              )
            }
            IconButton(
              onClick = { viewModel.toggleSelectionMode() },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("library_multiselect_btn"),
            ) {
              Icon(Icons.Filled.Checklist, contentDescription = "Multi-select books", tint = if (selectionMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(
              onClick = {
                importLauncher.launch(
                  arrayOf("application/epub+zip", "application/pdf", "text/plain", "text/html"),
                )
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("import_book_button"),
            ) {
              Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text(strings.importBook, maxLines = 1)
            }
          }
        }
        }
      }

      // Contextual Multi-Select Action Bar
      if (selectionMode) {
        item {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("library_bulk_bar"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("${selectedBookIds.size} selected", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
              Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.selectAllVisible(visibleDownloadedIds) }) {
                  Icon(Icons.Filled.SelectAll, contentDescription = "Select all")
                }
                IconButton(
                  onClick = { showBulkMoveDialog = true },
                  enabled = selectedBookIds.isNotEmpty(),
                ) {
                  Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Bulk move to collection")
                }
                if (selectedTab == LibraryTabFilter.COLLECTIONS && selectedCollectionId != null) {
                  TextButton(
                    onClick = viewModel::bulkRemoveSelectedFromCurrentCollection,
                    enabled = selectedBookIds.isNotEmpty(),
                  ) {
                    Text("Remove from shelf")
                  }
                }
                IconButton(
                  onClick = viewModel::bulkDeleteSelectedBooks,
                  enabled = selectedBookIds.isNotEmpty(),
                ) {
                  Icon(Icons.Filled.Delete, contentDescription = "Delete selected")
                }
                IconButton(onClick = viewModel::clearSelection) {
                  Icon(Icons.Filled.Close, contentDescription = "Exit selection")
                }
              }
            }
          }
        }
      }

      // Search & Duplicates Chip (shown at library level or when shelf filters toggled)
      if (!inFocusedShelf || showShelfFilters) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedTextField(
              value = searchQuery,
              onValueChange = viewModel::setSearchQuery,
              placeholder = { Text("Filter my books…", maxLines = 1) },
              leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
              trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                  IconButton(onClick = { viewModel.setSearchQuery("") }) {
                    Icon(Icons.Filled.Close, contentDescription = strings.close)
                  }
                }
              },
              singleLine = true,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.weight(1f),
            )
            if (duplicateGroups.isNotEmpty()) {
              AssistChip(
                onClick = { showDuplicateDialog = true },
                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("${duplicateGroups.size} Dup") },
              )
            }
          }
        }
      }

      // Library Filter Tabs (hidden during focused shelf drill-down so shelf banner & books sit at top)
      if (!inFocusedShelf) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val tabs = listOf(
              LibraryTabFilter.ALL to "All",
              LibraryTabFilter.READING_NOW to "${strings.readingNow} (${readingNowBooks.size})",
              LibraryTabFilter.QUEUE to strings.readingQueue,
              LibraryTabFilter.FAVORITES to strings.favorites,
              LibraryTabFilter.DOWNLOADED to strings.downloaded,
              LibraryTabFilter.IMPORTED to strings.imported,
              LibraryTabFilter.HISTORY to strings.history,
              LibraryTabFilter.COLLECTIONS to strings.collections,
            )
            tabs.forEach { (tab, label) ->
              FilterChip(
                selected = selectedTab == tab,
                onClick = { viewModel.setTab(tab) },
                label = { Text(label) },
                modifier = Modifier.testTag("library_tab_${tab.name.lowercase()}"),
              )
            }
          }
        }
      }

      // Status & Sort Chips
      if (selectedTab != LibraryTabFilter.QUEUE &&
        selectedTab != LibraryTabFilter.READING_NOW &&
        (!inFocusedShelf || showShelfFilters) &&
        (selectedTab != LibraryTabFilter.COLLECTIONS || selectedCollectionId != null)
      ) {
        item {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = selectedStatus == null,
                onClick = { viewModel.setStatusFilter(null) },
                label = { Text("All Statuses") },
              )
              ReadingStatus.entries.forEach { st ->
                FilterChip(
                  selected = selectedStatus == st,
                  onClick = { viewModel.setStatusFilter(if (selectedStatus == st) null else st) },
                  label = { Text(st.label) },
                )
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              LibrarySortOption.entries.forEach { sort ->
                FilterChip(
                  selected = sortOption == sort,
                  onClick = { viewModel.setSort(sort) },
                  label = {
                    val text =
                      if (sort == LibrarySortOption.CUSTOM_ORDER) "Custom Order"
                      else "Sort: ${sort.name.lowercase().replaceFirstChar { c -> c.uppercase() }}"
                    Text(text)
                  },
                )
              }
            }
          }
        }
      }

      statusMessage?.let { msg ->
        item {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
              IconButton(onClick = viewModel::clearMessage) {
                Icon(Icons.Filled.Close, contentDescription = strings.close)
              }
            }
          }
        }
      }

      if (hiddenFilteredCount > 0) {
        item(key = "library_hidden_books_banner") {
          HiddenBooksNoticeBanner(
            hiddenCount = hiddenFilteredCount,
            onReviewClick = { showReviewFilteredDialog = true },
          )
        }
      }

      // READING NOW DEDICATED SECTION
      if (selectedTab == LibraryTabFilter.READING_NOW) {
        if (filteredReadingNow.isEmpty()) {
          item {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().testTag("reading_now_empty"),
            ) {
              Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(strings.readingNow, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                  text = "Open any downloaded book to track it here with your exact page and progress.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          items(filteredReadingNow, key = { "rn_${it.bookId}" }) { book ->
            val rtl = book.isRtl || BookItem.containsArabicScript(book.title)
            val pct = (book.progressPercent * 100).toInt().coerceIn(0, 100)
            val totalUnits = book.totalChaptersOrPages.coerceAtLeast(1)
            val positionLabel =
              if (book.format.equals("PDF", ignoreCase = true)) {
                String.format(java.util.Locale.getDefault(), strings.positionPageFormat, (book.currentPdfPage + 1).coerceIn(1, totalUnits), totalUnits)
              } else {
                String.format(java.util.Locale.getDefault(), strings.positionChapterFormat, (book.currentChapterIndex + 1).coerceIn(1, totalUnits), totalUnits)
              }
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
              modifier = Modifier.fillMaxWidth().testTag("reading_now_card_${book.bookId}"),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  BookCoverThumbnail(
                    coverUrl = book.coverUrl,
                    title = book.title,
                    isPremium = book.tier == "PREMIUM",
                    modifier = Modifier.width(56.dp).height(82.dp).clickable { onOpenReader(book.bookId) },
                  )
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    CompositionLocalProvider(
                      LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                      Column(modifier = Modifier.fillMaxWidth()) {
                        if (book.bookId in markedRestrictedIds) {
                          RestrictedContentBadge(bookId = book.bookId)
                        }
                        Text(
                          text = book.title,
                          style =
                            MaterialTheme.typography.titleSmall.copy(
                              fontWeight = FontWeight.SemiBold,
                              fontFamily = if (rtl) CairoArabicFamily else MaterialTheme.typography.titleSmall.fontFamily,
                            ),
                          maxLines = 2,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                          text = book.authors,
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                    LinearProgressIndicator(progress = { book.progressPercent.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text(
                      text = "${book.format} • $pct% • $positionLabel",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Button(
                    onClick = { onOpenReader(book.bookId) },
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("reading_now_continue_${book.bookId}"),
                  ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.continueReading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                  OutlinedButton(
                    onClick = { viewModel.removeFromReadingNow(book.bookId) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reading_now_remove_${book.bookId}"),
                  ) {
                    Icon(Icons.Filled.Close, contentDescription = strings.removeFromReadingNow, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.removeFromReadingNow, maxLines = 1)
                  }
                }
              }
            }
          }
        }
      } else if (selectedTab == LibraryTabFilter.QUEUE) {
        if (filteredQueue.isEmpty()) {
          item {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Reading Queue is Empty", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Tap 'To Read' on any discovered book to line up your next reads.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          }
        } else {
          items(filteredQueue, key = { "q_${it.bookId}" }) { qItem ->
            val decoded = viewModel.decodeQueueBook(qItem)
            val isDl = qItem.bookId in downloadedById
            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
              modifier = Modifier.fillMaxWidth().clickable {
                viewModel.rememberBook(decoded)
                onOpenBookDetails(decoded)
              },
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                BookCoverThumbnail(
                  coverUrl = decoded.coverUrl ?: qItem.coverUrl,
                  title = qItem.title,
                  isPremium = qItem.tier == "PREMIUM",
                  modifier = Modifier.width(54.dp).height(80.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                  if (qItem.bookId in markedRestrictedIds) {
                    RestrictedContentBadge(bookId = qItem.bookId)
                  }
                  Text(qItem.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                  Text(qItem.authors, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                  Text(qItem.providerName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (isDl) {
                  Button(onClick = { onOpenReader(qItem.bookId) }) { Text("Read") }
                }
                IconButton(onClick = { viewModel.removeFromReadingQueue(qItem.bookId) }) {
                  Icon(Icons.Filled.Delete, contentDescription = "Remove from queue")
                }
              }
            }
          }
        }
      } else if (selectedTab == LibraryTabFilter.COLLECTIONS && selectedCollectionId == null) {
        // CUSTOM BOOKSHELVES & COLLECTIONS OVERVIEW
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(strings.myShelves, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
              Text(
                text = strings.quickTemplates,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Button(
              onClick = { showCreateCollectionDialog = true },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("create_collection_button"),
            ) {
              Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text(strings.newCollection)
            }
          }
        }

        // 1-Tap Quick Collection Templates (University, Programming, Novels, Favorites)
        item {
          val isArabic = strings.myShelves == "رفوفي"
          val isFrench = strings.myShelves == "Mes étagères"
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            listOf(
              ShelfCoverPreset.UNIVERSITY,
              ShelfCoverPreset.PROGRAMMING,
              ShelfCoverPreset.NOVELS,
              ShelfCoverPreset.FAVORITES,
            ).forEach { preset ->
              val label =
                when {
                  isArabic -> preset.labelAr
                  isFrench -> preset.labelFr
                  else -> preset.labelEn
                }
              AssistChip(
                onClick = {
                  viewModel.createStarterCollectionTemplate(
                    name = label,
                    colorHex = preset.defaultColorHex,
                    coverPresetId = preset.id,
                  )
                },
                leadingIcon = { Icon(preset.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(label) },
                modifier = Modifier.testTag("starter_shelf_${preset.id.lowercase()}"),
              )
            }
          }
        }

        if (collections.isEmpty()) {
          item {
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No shelves yet", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                  "Create custom shelves with your own colors & covers, or tap a quick shelf above.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          items(collections, key = { it.id }) { col ->
            val colBookIds = collectionBooks.filter { it.collectionId == col.id }.map { it.bookId }
            Card(
              shape = RoundedCornerShape(20.dp),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .height(104.dp)
                  .clickable { viewModel.selectCollection(col.id) }
                  .testTag("shelf_card_${col.id}"),
            ) {
              Box(modifier = Modifier.fillMaxSize()) {
                ShelfCoverBannerArtwork(
                  coverPresetId = col.coverPresetId,
                  colorHex = col.colorHex,
                  customCoverPath = col.customCoverPath,
                  modifier = Modifier.fillMaxSize(),
                )
                Row(
                  modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                      text = col.name,
                      style = MaterialTheme.typography.titleLarge,
                      fontWeight = FontWeight.Bold,
                      color = Color.White,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                      shape = RoundedCornerShape(10.dp),
                      color = Color.Black.copy(alpha = 0.28f),
                    ) {
                      Text(
                        text = "${colBookIds.size} ${strings.booksCountSuffix}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      )
                    }
                  }
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                      onClick = { pendingRenameCollection = col },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("edit_shelf_${col.id}"),
                    ) {
                      Icon(Icons.Filled.Edit, contentDescription = strings.editShelf, tint = Color.White)
                    }
                    IconButton(
                      onClick = { pendingDeleteCollection = col },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("delete_shelf_${col.id}"),
                    ) {
                      Icon(Icons.Filled.Delete, contentDescription = strings.delete, tint = Color.White)
                    }
                    Icon(
                      imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                      contentDescription = null,
                      tint = Color.White,
                    )
                  }
                }
              }
            }
          }
        }
      } else {
        // Collection Sub-Header
        if (selectedTab == LibraryTabFilter.COLLECTIONS && selectedCollectionId != null) {
          val activeCol = collections.firstOrNull { it.id == selectedCollectionId }
          item {
            Card(
              shape = RoundedCornerShape(20.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Box(modifier = Modifier.fillMaxWidth().height(56.dp)) {
                ShelfCoverBannerArtwork(
                  coverPresetId = activeCol?.coverPresetId ?: "DEFAULT",
                  colorHex = activeCol?.colorHex ?: "#7C4DFF",
                  customCoverPath = activeCol?.customCoverPath,
                  modifier = Modifier.fillMaxSize(),
                )
                Row(
                  modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = { viewModel.selectCollection(null) }) {
                      Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to shelves", tint = Color.White)
                    }
                    Column {
                      Text(
                        text = activeCol?.name ?: strings.myShelves,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                      )
                      Text(
                        text = strings.dragToReorderHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                      )
                    }
                  }
                  Row {
                    IconButton(onClick = { showShelfFilters = !showShelfFilters }) {
                      Icon(Icons.Filled.FilterList, contentDescription = "Filter and sort", tint = Color.White)
                    }
                    IconButton(onClick = { showAddExistingBookToShelfDialog = true }) {
                      Icon(Icons.Filled.Add, contentDescription = strings.addToCollection, tint = Color.White)
                    }
                    if (activeCol != null) {
                      IconButton(onClick = { pendingRenameCollection = activeCol }) {
                        Icon(Icons.Filled.Edit, contentDescription = strings.editShelf, tint = Color.White)
                      }
                    }
                  }
                }
              }
            }
          }
        }

        if (filteredDownloaded.isEmpty() && onlineOnlyFavorites.isEmpty()) {
          item {
            Surface(
              shape = RoundedCornerShape(20.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                  painter = painterResource(id = R.drawable.img_empty_shelf),
                  contentDescription = stringResource(R.string.cd_empty_shelf),
                  modifier = Modifier.height(150.dp).clip(RoundedCornerShape(16.dp)),
                  contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.height(12.dp))
                Text(strings.emptyLibraryTitle, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(strings.emptyLibraryHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          }
        }

        if (isGridView && filteredDownloaded.isNotEmpty()) {
          val rows = filteredDownloaded.chunked(2)
          items(rows, key = { row -> row.joinToString("_") { it.bookId } }) { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              pair.forEach { book ->
                LibraryGridBookTile(
                  book = book,
                  selectionMode = selectionMode,
                  isSelected = book.bookId in selectedBookIds,
                  isRestrictedMarked = book.bookId in markedRestrictedIds,
                  onClick = {
                    if (selectionMode) viewModel.toggleBookSelection(book.bookId)
                    else onOpenReader(book.bookId)
                  },
                  onChangeStatus = { pendingStatusForBook = book },
                  modifier = Modifier.weight(1f),
                )
              }
              if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
          }
        } else {
          itemsIndexed(filteredDownloaded, key = { _, book -> book.bookId }) { index, book ->
            val rtl = book.isRtl || BookItem.containsArabicScript(book.title)
            val isFav = book.isFavorite || book.bookId in favIds
            val isSelected = book.bookId in selectedBookIds
            val isDragging = draggingBookIndex == index
            Card(
              shape = RoundedCornerShape(18.dp),
              colors =
                CardDefaults.cardColors(
                  containerColor =
                    if (isDragging) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                ),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .zIndex(if (isDragging) 2f else 0f)
                  .offset { IntOffset(0, if (isDragging) dragOffsetY.roundToInt() else 0) }
                  .pointerInput(book.bookId, visibleDownloadedIds, activeShelfId) {
                    detectDragGesturesAfterLongPress(
                      onDragStart = {
                        draggingBookIndex = visibleDownloadedIds.indexOf(book.bookId)
                        dragOffsetY = 0f
                      },
                      onDragEnd = {
                        draggingBookIndex = -1
                        dragOffsetY = 0f
                      },
                      onDragCancel = {
                        draggingBookIndex = -1
                        dragOffsetY = 0f
                      },
                      onDrag = { change, dragAmount ->
                        change.consume()
                        dragOffsetY += dragAmount.y
                        val currentIdx = draggingBookIndex
                        if (currentIdx >= 0) {
                          if (dragOffsetY > dragStepPx * 0.65f && currentIdx < visibleDownloadedIds.lastIndex) {
                            viewModel.reorderBooksInShelf(activeShelfId, visibleDownloadedIds, currentIdx, currentIdx + 1)
                            draggingBookIndex = currentIdx + 1
                            dragOffsetY -= dragStepPx
                          } else if (dragOffsetY < -dragStepPx * 0.65f && currentIdx > 0) {
                            viewModel.reorderBooksInShelf(activeShelfId, visibleDownloadedIds, currentIdx, currentIdx - 1)
                            draggingBookIndex = currentIdx - 1
                            dragOffsetY += dragStepPx
                          }
                        }
                      },
                    )
                  }
                  .clickable {
                    if (selectionMode) viewModel.toggleBookSelection(book.bookId)
                  }
                  .testTag("offline_book_${book.bookId}"),
            ) {
              var showCardOverflow by remember(book.bookId) { mutableStateOf(false) }
              Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                  if (selectionMode) {
                    IconButton(onClick = { viewModel.toggleBookSelection(book.bookId) }) {
                      Icon(
                        imageVector = if (isSelected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                        contentDescription = "Select ${book.title}",
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  } else {
                    Icon(
                      imageVector = Icons.Filled.DragIndicator,
                      contentDescription = strings.dragToReorderHint,
                      tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                      modifier = Modifier.size(18.dp),
                    )
                  }
                  BookCoverThumbnail(
                    coverUrl = book.coverUrl,
                    title = book.title,
                    isPremium = book.tier == "PREMIUM",
                    modifier = Modifier.width(52.dp).height(74.dp),
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    CompositionLocalProvider(
                      LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                      Column(modifier = Modifier.fillMaxWidth()) {
                        if (book.bookId in markedRestrictedIds) {
                          RestrictedContentBadge(bookId = book.bookId)
                        }
                        Text(
                          text = book.title,
                          style =
                            MaterialTheme.typography.titleSmall.copy(
                              fontWeight = FontWeight.SemiBold,
                              fontFamily = if (rtl) CairoArabicFamily else MaterialTheme.typography.titleSmall.fontFamily,
                            ),
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                          text = book.authors,
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                    Spacer(Modifier.height(2.dp))
                    val bookFormats = downloadedFormatsByBook[book.bookId].orEmpty()
                    val formatsSummary =
                      if (bookFormats.size > 1) bookFormats.joinToString(" • ") { it.format }
                      else book.format
                    val totalSizeBytes =
                      if (bookFormats.isNotEmpty()) bookFormats.sumOf { it.fileSizeBytes }
                      else book.fileSizeBytes
                    FlowRow(
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                      verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.clickable { pendingStatusForBook = book },
                      ) {
                        Text(
                          text = book.statusEnum.label,
                          style = MaterialTheme.typography.labelSmall,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                      }
                      Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier =
                          Modifier
                            .clickable { pendingManageFormatsBook = book }
                            .testTag("book_formats_badge_${book.bookId}"),
                      ) {
                        Text(
                          text = "$formatsSummary • ${(book.progressPercent * 100).toInt()}% • ${formatBytes(totalSizeBytes)}",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.primary,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                      }
                    }
                    Spacer(Modifier.height(3.dp))
                    LinearProgressIndicator(progress = { book.progressPercent.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                  }
                }

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(2.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Button(
                    onClick = { onOpenReader(book.bookId) },
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("read_offline_${book.bookId}"),
                  ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                      text = if (book.progressPercent > 0f || book.lastReadAt > 0L) strings.continueReading else strings.readNow,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  IconButton(
                    onClick = { viewModel.moveBookInShelfWithCollection(activeShelfId, visibleDownloadedIds, book.bookId, -1) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("move_up_${book.bookId}"),
                  ) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up")
                  }
                  IconButton(
                    onClick = { viewModel.moveBookInShelfWithCollection(activeShelfId, visibleDownloadedIds, book.bookId, +1) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("move_down_${book.bookId}"),
                  ) {
                    Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down")
                  }
                  Box {
                    IconButton(
                      onClick = { showCardOverflow = true },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("book_menu_${book.bookId}"),
                    ) {
                      Icon(Icons.Filled.MoreVert, contentDescription = "More actions")
                    }
                    DropdownMenu(
                      expanded = showCardOverflow,
                      onDismissRequest = { showCardOverflow = false },
                    ) {
                      DropdownMenuItem(
                        leadingIcon = {
                          Icon(
                            imageVector = if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = null,
                            tint = if (isFav) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                          )
                        },
                        text = { Text(strings.favorites) },
                        onClick = {
                          showCardOverflow = false
                          viewModel.toggleFavoriteDownloaded(book)
                        },
                      )
                      DropdownMenuItem(
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                        text = { Text(strings.addToCollection) },
                        onClick = {
                          showCardOverflow = false
                          pendingCollectionForBook = book.bookId
                        },
                      )
                      DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.Print, contentDescription = null) },
                        text = { Text(strings.printBook) },
                        onClick = {
                          showCardOverflow = false
                          val req = book.toPrintableRequest()
                          when (val res = BookPrintManager.launchSystemPrint(context, req, readerSettings)) {
                            is PrintLaunchResult.Started ->
                              viewModel.setStatusMessage("${strings.printingPreparing} (${book.title})")
                            PrintLaunchResult.DrmBlocked ->
                              viewModel.setStatusMessage(strings.printDrmBlocked)
                            is PrintLaunchResult.ServiceUnavailable ->
                              pendingPrintFallback = book to strings.printServiceUnavailable
                            is PrintLaunchResult.Error ->
                              viewModel.setStatusMessage(res.message)
                          }
                        },
                      )
                      DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null) },
                        text = { Text(strings.savePrintablePdf) },
                        onClick = {
                          showCardOverflow = false
                          if (book.isDrmProtected) {
                            viewModel.setStatusMessage(strings.printDrmBlocked)
                          } else {
                            pendingPrintablePdfBook = book
                            val safeName = book.title.take(36).ifBlank { "book" }
                            printablePdfLauncher.launch("${safeName}_printable.pdf")
                          }
                        },
                      )
                      DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.FileUpload, contentDescription = null) },
                        text = { Text("Export") },
                        onClick = {
                          showCardOverflow = false
                          pendingExportBook = book
                          exportLauncher.launch("${book.title.take(32)}.${book.format.lowercase()}")
                        },
                      )
                      if (!book.hideFromReadingNow &&
                        (book.lastReadAt > 0L || book.progressPercent > 0f || book.statusEnum == ReadingStatus.READING_NOW)
                      ) {
                        DropdownMenuItem(
                          leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                          text = { Text(strings.removeFromReadingNow) },
                          onClick = {
                            showCardOverflow = false
                            viewModel.removeFromReadingNow(book.bookId)
                          },
                        )
                      }
                      DropdownMenuItem(
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                        text = { Text(strings.manageDownloadedFormatsLabel) },
                        onClick = {
                          showCardOverflow = false
                          pendingManageFormatsBook = book
                        },
                        modifier = Modifier.testTag("book_manage_formats_${book.bookId}"),
                      )
                      DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        text = { Text(strings.deleteEntireBookLabel, color = MaterialTheme.colorScheme.error) },
                        onClick = {
                          showCardOverflow = false
                          pendingDeleteBook = book
                        },
                        modifier = Modifier.testTag("book_delete_entire_${book.bookId}"),
                      )
                    }
                  }
                }
              }
            }
          }
        }

        // Online-only saved/favorited books
        items(onlineOnlyFavorites, key = { "fav_${it.bookId}" }) { fav ->
          val itemBook = viewModel.decodeFavorite(fav)
          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable {
                  viewModel.rememberBook(itemBook)
                  onOpenBookDetails(itemBook)
                },
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              BookCoverThumbnail(
                coverUrl = itemBook.coverUrl ?: fav.coverUrl,
                title = fav.title,
                isPremium = fav.tier == "PREMIUM",
                modifier = Modifier.width(54.dp).height(80.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                if (fav.bookId in markedRestrictedIds) {
                  RestrictedContentBadge(bookId = fav.bookId)
                }
                Text(fav.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(fav.authors, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("${strings.onlineOnly} • ${fav.providerName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
              }
              IconButton(onClick = { pendingCollectionForBook = fav.bookId }) {
                Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = strings.addToCollection)
              }
              IconButton(onClick = { viewModel.toggleFavoriteBook(itemBook) }) {
                Icon(Icons.Filled.Favorite, contentDescription = strings.favorites, tint = MaterialTheme.colorScheme.tertiary)
              }
            }
          }
        }
      }
    }
  }

  pendingStatusForBook?.let { target ->
    ReadingStatusPickerDialog(
      currentStatus = target.statusEnum,
      onSelectStatus = { st -> viewModel.updateReadingStatus(target.bookId, st) },
      onDismiss = { pendingStatusForBook = null },
    )
  }

  if (showDuplicateDialog) {
    DuplicateManagerDialog(
      duplicateGroups = duplicateGroups,
      onDeleteDuplicate = viewModel::deleteBook,
      onDismiss = { showDuplicateDialog = false },
    )
  }

  if (showBulkMoveDialog) {
    BulkMoveCollectionDialog(
      collections = collections,
      onMoveToCollection = viewModel::bulkMoveSelectedToCollection,
      onCreateCollection = viewModel::createCollection,
      onDismiss = { showBulkMoveDialog = false },
    )
  }

  pendingManageFormatsBook?.let { book ->
    val formatsForBook =
      downloadedFormatsByBook[book.bookId]?.takeIf { it.isNotEmpty() }
        ?: listOf(
          com.example.data.local.DownloadedBookFormatEntity(
            bookId = book.bookId,
            format = book.format.uppercase(),
            localFilePath = book.localFilePath,
            fileSizeBytes = book.fileSizeBytes,
            fileHash = book.fileHash,
            sourceUrl = book.sourceUrl,
            downloadedAt = book.downloadedAt,
            lastReadAt = book.lastReadAt,
            currentChapterIndex = book.currentChapterIndex,
            currentScrollOffset = book.currentScrollOffset,
            currentPdfPage = book.currentPdfPage,
            totalChaptersOrPages = book.totalChaptersOrPages,
            progressPercent = book.progressPercent,
            isRtl = book.isRtl,
            isImported = book.isImported,
            isDrmProtected = book.isDrmProtected,
          ),
        )
    val cachedBookItem by androidx.compose.runtime.produceState<BookItem?>(
      initialValue = null,
      key1 = book.bookId,
    ) {
      value = viewModel.getCachedBook(book.bookId)
    }
    val onlineOptions = cachedBookItem?.downloadOptions ?: emptyList()
    val effectiveBookItem = cachedBookItem ?: book.toBookItem()
    ManageDownloadedFormatsDialog(
      bookId = book.bookId,
      bookTitle = book.title,
      downloadedFormats = formatsForBook,
      onlineOptions = onlineOptions,
      formatTasks = formatTasks,
      openReaderKeys = openReaderKeys,
      missingFormatKeys = missingFormatKeys,
      onOpenReaderFormat = { fmt -> onOpenReaderFormat(book.bookId, fmt) },
      onDownloadOption = { opt -> viewModel.downloadBookFormat(effectiveBookItem, opt) },
      onPauseDownload = { fmt -> viewModel.pauseFormatDownload(book.bookId, fmt) },
      onResumeDownload = { fmt -> viewModel.resumeFormatDownload(book.bookId, fmt) },
      onCancelDownload = { fmt -> viewModel.cancelFormatDownload(book.bookId, fmt) },
      onRetryDownload = { fmt -> viewModel.retryFormatDownload(book.bookId, fmt) },
      onRequestRemoveFormat = { fmtEntity ->
        pendingRemoveFormat =
          PendingRemoveFormatTarget(
            bookId = book.bookId,
            bookTitle = book.title,
            format = fmtEntity.format.uppercase(),
            fileSizeBytes = fmtEntity.fileSizeBytes,
          )
      },
      onRequestDeleteEntireBook = { pendingDeleteBook = book },
      onDismiss = { pendingManageFormatsBook = null },
    )
  }

  pendingRemoveFormat?.let { target ->
    RemoveFormatDownloadDialog(
      target = target,
      onConfirmRemove = {
        pendingRemoveFormat = null
        viewModel.deleteDownloadedFormat(
          bookId = target.bookId,
          format = target.format,
          deletedMessage = { strings.formatRemovedMsgFormat.format(target.format) },
          blockedMessage = strings.formatBlockedInReaderMsgFormat.format(target.format),
        )
      },
      onDismiss = { pendingRemoveFormat = null },
    )
  }

  pendingDeleteBook?.let { target ->
    AlertDialog(
      onDismissRequest = { pendingDeleteBook = null },
      title = { Text(strings.safeDeleteBookTitle) },
      text = { Text(strings.safeDeleteBookMessageFormat.format(target.title)) },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteBook(target)
            pendingDeleteBook = null
          },
          colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("confirm_delete_entire_book_btn"),
        ) { Text(strings.deleteEntireBookLabel) }
      },
      dismissButton = { TextButton(onClick = { pendingDeleteBook = null }) { Text(strings.cancel) } },
    )
  }

  if (showCreateCollectionDialog) {
    ShelfEditorDialog(
      initialCollection = null,
      onSave = { name, colorHex, coverPresetId, customCoverPath ->
        viewModel.createCollection(
          name = name,
          colorHex = colorHex,
          coverPresetId = coverPresetId,
          customCoverPath = customCoverPath,
        )
        showCreateCollectionDialog = false
      },
      onDismiss = { showCreateCollectionDialog = false },
    )
  }

  pendingRenameCollection?.let { col ->
    ShelfEditorDialog(
      initialCollection = col,
      onSave = { name, colorHex, coverPresetId, customCoverPath ->
        viewModel.updateCollection(
          id = col.id,
          name = name,
          colorHex = colorHex,
          coverPresetId = coverPresetId,
          customCoverPath = customCoverPath,
        )
        pendingRenameCollection = null
      },
      onDismiss = { pendingRenameCollection = null },
    )
  }

  if (showAddExistingBookToShelfDialog && activeShelfId != null) {
    val existingInShelf = collectionBooks.filter { it.collectionId == activeShelfId }.map { it.bookId }.toSet()
    val candidates = downloadedBooks.filter { it.bookId !in existingInShelf }
    AlertDialog(
      onDismissRequest = { showAddExistingBookToShelfDialog = false },
      title = { Text(strings.addToCollection) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (candidates.isEmpty()) {
            Text("All offline books are already on this shelf.", style = MaterialTheme.typography.bodySmall)
          } else {
            candidates.take(25).forEach { candidate ->
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable {
                      viewModel.addDownloadedBookToCollection(activeShelfId, candidate.bookId)
                      showAddExistingBookToShelfDialog = false
                    }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(candidate.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(strings.create, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
              }
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showAddExistingBookToShelfDialog = false }) { Text(strings.close) } },
    )
  }

  pendingDeleteCollection?.let { col ->
    AlertDialog(
      onDismissRequest = { pendingDeleteCollection = null },
      title = { Text("Delete Collection?") },
      text = { Text("Delete '${col.name}'? Your downloaded books will remain safe in My Library.") },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteCollection(col.id)
            pendingDeleteCollection = null
          },
        ) { Text(strings.delete) }
      },
      dismissButton = { TextButton(onClick = { pendingDeleteCollection = null }) { Text(strings.cancel) } },
    )
  }

  pendingCollectionForBook?.let { targetBookId ->
    val activeColId = selectedCollectionId
    AlertDialog(
      onDismissRequest = { pendingCollectionForBook = null },
      title = { Text(strings.addToCollection) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (collections.isEmpty()) {
            Text("No collections created yet.", style = MaterialTheme.typography.bodySmall)
          } else {
            collections.forEach { col ->
              val inCol = collectionBooks.any { it.collectionId == col.id && it.bookId == targetBookId }
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable {
                      if (inCol) viewModel.removeBookFromCollection(col.id, targetBookId)
                      else if (activeColId != null && activeColId != col.id) {
                        viewModel.moveBookToCollection(targetBookId, activeColId, col.id)
                      } else {
                        viewModel.addDownloadedBookToCollection(col.id, targetBookId)
                      }
                      pendingCollectionForBook = null
                    }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(col.name, style = MaterialTheme.typography.bodyMedium)
                Text(
                  text = if (inCol) "Remove" else if (activeColId != null) "Move here" else "Add",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }
          TextButton(
            onClick = {
              pendingCollectionForBook = null
              showCreateCollectionDialog = true
            },
          ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text(strings.newCollection)
          }
        }
      },
      confirmButton = { TextButton(onClick = { pendingCollectionForBook = null }) { Text(strings.close) } },
    )
  }

  pendingPrintFallback?.let { (book, reason) ->
    AlertDialog(
      onDismissRequest = { pendingPrintFallback = null },
      title = { Text(strings.printBook) },
      text = { Text(reason, style = MaterialTheme.typography.bodyMedium) },
      confirmButton = {
        Button(
          onClick = {
            pendingPrintFallback = null
            pendingPrintablePdfBook = book
            val safeName = book.title.take(36).ifBlank { "book" }
            printablePdfLauncher.launch("${safeName}_printable.pdf")
          },
        ) {
          Text(strings.savePrintablePdf)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingPrintFallback = null }) { Text(strings.close) }
      },
    )
  }

  if (showReviewFilteredDialog) {
    FilteredBooksReviewDialog(
      candidates = reviewFilteredCandidates,
      onToggleOverride = viewModel::setBookFilterOverride,
      onOpenBookDetails = { book ->
        showReviewFilteredDialog = false
        viewModel.rememberBook(book)
        onOpenBookDetails(book)
      },
      onDeleteDownloadedBook = viewModel::deleteBook,
      onClearOverrides = viewModel::clearBookFilterOverrides,
      onDismiss = { showReviewFilteredDialog = false },
    )
  }
}

@Composable
private fun LibraryGridBookTile(
  book: DownloadedBookEntity,
  selectionMode: Boolean,
  isSelected: Boolean,
  isRestrictedMarked: Boolean = false,
  onClick: () -> Unit,
  onChangeStatus: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    modifier = modifier.clickable(onClick = onClick),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Box(modifier = Modifier.fillMaxWidth().height(150.dp)) {
        BookCoverThumbnail(
          coverUrl = book.coverUrl,
          title = book.title,
          isPremium = book.tier == "PREMIUM",
          modifier = Modifier.fillMaxSize(),
        )
        if (selectionMode) {
          Icon(
            imageVector = if (isSelected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
          )
        }
        if (isRestrictedMarked) {
          RestrictedContentBadge(
            bookId = book.bookId,
            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
          )
        }
      }
      Text(book.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.clickable(onClick = onChangeStatus),
      ) {
        Text(
          text = "${book.statusEnum.label} • ${(book.progressPercent * 100).toInt()}%",
          style = MaterialTheme.typography.labelSmall,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
  }
}

private fun formatBytes(bytes: Long): String =
  when {
    bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
  }
