package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.model.BookItem
import com.example.core.search.DuplicateAndComparisonHelper
import com.example.core.search.DuplicateGroup
import com.example.data.local.CollectionBookEntity
import com.example.data.local.CollectionEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FavoriteBookEntity
import com.example.data.local.ReadingQueueEntity
import com.example.data.local.ReadingStatus
import com.example.data.local.ReaderSettings
import com.example.data.repository.DownloadTaskInfo
import com.example.data.repository.toBookItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTabFilter {
  ALL,
  READING_NOW,
  FAVORITES,
  DOWNLOADED,
  IMPORTED,
  HISTORY,
  QUEUE,
  COLLECTIONS,
}

enum class LibrarySortOption {
  CUSTOM_ORDER,
  RECENT,
  TITLE,
  AUTHOR,
  PROGRESS,
}

class LibraryViewModel(
  private val container: AppContainer,
) : ViewModel() {

  private val downloadRepo = container.downloadRepository
  private val collectionsRepo = container.collectionsRepository
  private val readerRepo = container.readerRepository
  private val stateFlowScope = CoroutineScope(viewModelScope.coroutineContext + Dispatchers.Default)

  val downloadedBooks: StateFlow<List<DownloadedBookEntity>> =
    downloadRepo.downloadedBooks.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val readingNowBooks: StateFlow<List<DownloadedBookEntity>> =
    downloadRepo.downloadedBooks
      .map { list ->
        list
          .filter { book ->
            !book.hideFromReadingNow &&
              (book.lastReadAt > 0L || book.progressPercent > 0f || book.statusEnum == ReadingStatus.READING_NOW)
          }
          .sortedByDescending { maxOf(it.lastReadAt, it.downloadedAt) }
      }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val favorites: StateFlow<List<FavoriteBookEntity>> =
    collectionsRepo.favorites.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val collections: StateFlow<List<CollectionEntity>> =
    collectionsRepo.collections.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val collectionBooks: StateFlow<List<CollectionBookEntity>> =
    collectionsRepo.collectionBooks.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val readingQueue: StateFlow<List<ReadingQueueEntity>> =
    collectionsRepo.readingQueue.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val duplicateGroups: StateFlow<List<DuplicateGroup>> =
    downloadRepo.downloadedBooks
      .map { DuplicateAndComparisonHelper.findLibraryDuplicates(it) }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val downloadTasks: StateFlow<Map<String, DownloadTaskInfo>> = downloadRepo.tasks

  val readerSettings: StateFlow<ReaderSettings> =
    container.preferencesStore.readerSettings.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), ReaderSettings())

  private val _selectedTab = MutableStateFlow(LibraryTabFilter.ALL)
  val selectedTab: StateFlow<LibraryTabFilter> = _selectedTab.asStateFlow()

  private val _selectedStatusFilter = MutableStateFlow<ReadingStatus?>(null)
  val selectedStatusFilter: StateFlow<ReadingStatus?> = _selectedStatusFilter.asStateFlow()

  private val _sortOption = MutableStateFlow(LibrarySortOption.RECENT)
  val sortOption: StateFlow<LibrarySortOption> = _sortOption.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _selectedCollectionId = MutableStateFlow<Long?>(null)
  val selectedCollectionId: StateFlow<Long?> = _selectedCollectionId.asStateFlow()

  private val _isGridView = MutableStateFlow(false)
  val isGridView: StateFlow<Boolean> = _isGridView.asStateFlow()

  private val _selectionMode = MutableStateFlow(false)
  val selectionMode: StateFlow<Boolean> = _selectionMode.asStateFlow()

  private val _selectedBookIds = MutableStateFlow<Set<String>>(emptySet())
  val selectedBookIds: StateFlow<Set<String>> = _selectedBookIds.asStateFlow()

  private val _message = MutableStateFlow<String?>(null)
  val message: StateFlow<String?> = _message.asStateFlow()

  fun setTab(tab: LibraryTabFilter) {
    _selectedTab.value = tab
    if (tab != LibraryTabFilter.COLLECTIONS) {
      _selectedCollectionId.value = null
    }
    clearSelection()
  }

  fun setStatusFilter(status: ReadingStatus?) {
    _selectedStatusFilter.value = status
  }

  fun setSort(sort: LibrarySortOption) {
    _sortOption.value = sort
  }

  fun setSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun selectCollection(id: Long?) {
    _selectedCollectionId.value = id
    clearSelection()
  }

  fun toggleViewMode() {
    _isGridView.value = !_isGridView.value
  }

  fun toggleSelectionMode(active: Boolean? = null) {
    val next = active ?: !_selectionMode.value
    _selectionMode.value = next
    if (!next) _selectedBookIds.value = emptySet()
  }

  fun toggleBookSelection(bookId: String) {
    if (!_selectionMode.value) _selectionMode.value = true
    _selectedBookIds.value =
      if (bookId in _selectedBookIds.value) _selectedBookIds.value - bookId
      else _selectedBookIds.value + bookId
  }

  fun selectAllVisible(bookIds: List<String>) {
    _selectionMode.value = true
    _selectedBookIds.value = bookIds.toSet()
  }

  fun clearSelection() {
    _selectionMode.value = false
    _selectedBookIds.value = emptySet()
  }

  fun pauseDownload(bookId: String) = downloadRepo.pauseDownload(bookId)

  fun resumeDownload(bookId: String) = downloadRepo.resumeDownload(bookId)

  fun cancelDownload(bookId: String) = downloadRepo.cancelDownload(bookId)

  fun retryDownload(bookId: String) = downloadRepo.retryDownload(bookId)

  fun dismissTask(bookId: String) = downloadRepo.dismissTask(bookId)

  fun toggleFavoriteDownloaded(entity: DownloadedBookEntity) {
    viewModelScope.launch { collectionsRepo.toggleDownloadedFavorite(entity) }
  }

  fun toggleFavoriteBook(book: BookItem) {
    viewModelScope.launch { collectionsRepo.toggleFavorite(book) }
  }

  fun decodeFavorite(fav: FavoriteBookEntity): BookItem = collectionsRepo.decodeFavoriteBook(fav)

  fun decodeQueueBook(entry: ReadingQueueEntity): BookItem = collectionsRepo.decodeQueueBook(entry)

  fun addToReadingQueue(book: BookItem) {
    viewModelScope.launch {
      collectionsRepo.addToReadingQueue(book)
      _message.value = "Added '${book.title}' to Reading Queue."
    }
  }

  fun removeFromReadingQueue(bookId: String) {
    viewModelScope.launch { collectionsRepo.removeFromReadingQueue(bookId) }
  }

  fun updateReadingStatus(bookId: String, status: ReadingStatus) {
    viewModelScope.launch {
      collectionsRepo.updateBookReadingStatus(bookId, status)
      _message.value = "Updated status to ${status.label}."
    }
  }

  fun removeFromReadingNow(bookId: String) {
    viewModelScope.launch(Dispatchers.Default) {
      readerRepo.removeFromReadingNow(bookId)
      _message.value = "Removed from Reading Now (book file & notes preserved)."
    }
  }

  fun moveBookInShelf(orderedIds: List<String>, bookId: String, delta: Int) {
    val idx = orderedIds.indexOf(bookId)
    val targetIdx = idx + delta
    if (idx < 0 || targetIdx !in orderedIds.indices) return
    val mutable = orderedIds.toMutableList()
    val moved = mutable.removeAt(idx)
    mutable.add(targetIdx, moved)
    viewModelScope.launch {
      _sortOption.value = LibrarySortOption.CUSTOM_ORDER
      collectionsRepo.reorderBooks(mutable)
    }
  }

  fun bulkMoveSelectedToCollection(targetCollectionId: Long) {
    val ids = _selectedBookIds.value.toList()
    if (ids.isEmpty()) return
    val fromCol = if (_selectedTab.value == LibraryTabFilter.COLLECTIONS) _selectedCollectionId.value else null
    viewModelScope.launch {
      collectionsRepo.bulkMoveToCollection(ids, fromCol, targetCollectionId)
      _message.value = "Updated ${ids.size} book(s) in collection."
      clearSelection()
    }
  }

  fun bulkRemoveSelectedFromCurrentCollection() {
    val colId = _selectedCollectionId.value ?: return
    val ids = _selectedBookIds.value.toList()
    if (ids.isEmpty()) return
    viewModelScope.launch {
      collectionsRepo.bulkRemoveFromCollection(colId, ids)
      _message.value = "Removed ${ids.size} book(s) from collection (files & progress preserved)."
      clearSelection()
    }
  }

  fun bulkDeleteSelectedBooks() {
    val ids = _selectedBookIds.value
    if (ids.isEmpty()) return
    val targets = downloadedBooks.value.filter { it.bookId in ids }
    viewModelScope.launch {
      targets.forEach { downloadRepo.deleteDownloadedBook(it) }
      _message.value = "Removed ${targets.size} offline book(s)."
      clearSelection()
    }
  }

  fun rememberBook(book: BookItem) = container.rememberBook(book)

  fun rememberDownloadedBook(entity: DownloadedBookEntity) = container.rememberBook(entity.toBookItem())

  fun createCollection(
    name: String,
    colorHex: String = "#7C4DFF",
    coverPresetId: String = "DEFAULT",
    customCoverPath: String? = null,
  ) {
    viewModelScope.launch(Dispatchers.Default) {
      val id =
        collectionsRepo.createCollection(
          name = name,
          colorHex = colorHex,
          coverPresetId = coverPresetId,
          customCoverPath = customCoverPath,
        )
      if (id != null) _message.value = "Created shelf '$name'."
    }
  }

  fun createStarterCollectionTemplate(
    name: String,
    colorHex: String,
    coverPresetId: String,
  ) {
    viewModelScope.launch(Dispatchers.Default) {
      val existing = collections.value.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
      if (existing != null) {
        _selectedTab.value = LibraryTabFilter.COLLECTIONS
        _selectedCollectionId.value = existing.id
        return@launch
      }
      val id =
        collectionsRepo.createCollection(
          name = name,
          colorHex = colorHex,
          coverPresetId = coverPresetId,
        )
      if (id != null) _message.value = "Created shelf '$name'."
    }
  }

  fun updateCollection(
    id: Long,
    name: String,
    colorHex: String,
    coverPresetId: String,
    customCoverPath: String?,
  ) {
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.updateCollection(
        id = id,
        name = name,
        colorHex = colorHex,
        coverPresetId = coverPresetId,
        customCoverPath = customCoverPath,
      )
      _message.value = "Updated shelf '$name'."
    }
  }

  fun renameCollection(id: Long, newName: String) {
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.renameCollection(id, newName)
      _message.value = "Renamed collection to '$newName'."
    }
  }

  fun deleteCollection(id: Long) {
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.deleteCollection(id)
      if (_selectedCollectionId.value == id) _selectedCollectionId.value = null
      _message.value = "Shelf deleted (books remain safe in Library)."
    }
  }

  fun moveShelfInList(orderedIds: List<Long>, shelfId: Long, delta: Int) {
    val idx = orderedIds.indexOf(shelfId)
    val targetIdx = idx + delta
    if (idx < 0 || targetIdx !in orderedIds.indices) return
    val mutable = orderedIds.toMutableList()
    val moved = mutable.removeAt(idx)
    mutable.add(targetIdx, moved)
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.reorderCollections(mutable)
    }
  }

  fun reorderBooksInShelf(
    collectionId: Long?,
    orderedIds: List<String>,
    fromIndex: Int,
    toIndex: Int,
  ) {
    if (fromIndex !in orderedIds.indices || toIndex !in orderedIds.indices || fromIndex == toIndex) return
    val mutable = orderedIds.toMutableList()
    val moved = mutable.removeAt(fromIndex)
    mutable.add(toIndex, moved)
    viewModelScope.launch(Dispatchers.Default) {
      if (collectionId != null) {
        collectionsRepo.reorderBooksInCollection(collectionId, mutable)
      } else {
        _sortOption.value = LibrarySortOption.CUSTOM_ORDER
        collectionsRepo.reorderBooks(mutable)
      }
    }
  }

  fun moveBookInShelfWithCollection(
    collectionId: Long?,
    orderedIds: List<String>,
    bookId: String,
    delta: Int,
  ) {
    val idx = orderedIds.indexOf(bookId)
    val targetIdx = idx + delta
    if (idx < 0 || targetIdx !in orderedIds.indices) return
    reorderBooksInShelf(collectionId, orderedIds, idx, targetIdx)
  }

  fun addDownloadedBookToCollection(collectionId: Long, bookId: String) {
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.addDownloadedBookToCollection(collectionId, bookId)
      _message.value = "Added to shelf."
    }
  }

  fun addBookToCollection(collectionId: Long, book: BookItem) {
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.addBookToCollection(collectionId, book)
      _message.value = "Added '${book.title}' to shelf."
    }
  }

  fun removeBookFromCollection(collectionId: Long, bookId: String) {
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.removeBookFromCollection(collectionId, bookId)
      _message.value = "Removed from shelf (book & notes preserved)."
    }
  }

  fun moveBookToCollection(bookId: String, fromCollectionId: Long?, toCollectionId: Long) {
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.moveBookBetweenCollections(bookId, fromCollectionId, toCollectionId)
      _message.value = "Moved book to shelf."
    }
  }

  fun deleteBook(book: DownloadedBookEntity) {
    viewModelScope.launch {
      downloadRepo.deleteDownloadedBook(book)
      _message.value = "Removed '${book.title}' from offline storage."
    }
  }

  fun importLocalBook(uri: Uri) {
    viewModelScope.launch {
      val result = downloadRepo.importLocalBook(uri)
      _message.value =
        result.fold(
          onSuccess = { "Imported '${it.title}' for offline reading." },
          onFailure = { "Import failed: ${it.localizedMessage ?: "Unsupported file"}" },
        )
    }
  }

  fun exportBook(book: DownloadedBookEntity, destUri: Uri) {
    viewModelScope.launch {
      val result = downloadRepo.exportBookToUri(book, destUri)
      _message.value =
        result.fold(
          onSuccess = { "Exported '${book.title}' successfully." },
          onFailure = { "Export failed: ${it.localizedMessage ?: "I/O error"}" },
        )
    }
  }

  fun setStatusMessage(msg: String) {
    _message.value = msg
  }

  fun clearMessage() {
    _message.value = null
  }

  class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      LibraryViewModel(container) as T
  }
}
