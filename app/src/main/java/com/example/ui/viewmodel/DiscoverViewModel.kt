package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.model.AvailabilityFilter
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookItem
import com.example.core.model.FormatFilter
import com.example.core.model.LanguageFilter
import com.example.core.model.LibraryCategory
import com.example.core.model.LiveSuggestionsPayload
import com.example.core.model.PriceFilter
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderTier
import com.example.core.model.SearchField
import com.example.core.model.SearchQuery
import com.example.core.model.SortOption
import com.example.core.model.SourceAccessType
import com.example.core.model.YearFilter
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.IslamicSubcategory
import com.example.core.recommendation.RecommendationEngine
import com.example.core.search.SearchTextNormalizer
import com.example.core.search.UserSearchSignals
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.RecentSearchEntity
import com.example.data.provider.SourcePreset
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ExploreMode {
  ALL,
  FREE,
  PREMIUM,
}

data class FilterDraft(
  val searchField: SearchField = SearchField.ALL,
  val languageFilter: LanguageFilter = LanguageFilter.ALL,
  val formatFilter: FormatFilter = FormatFilter.ALL,
  val availabilityFilter: AvailabilityFilter = AvailabilityFilter.ALL,
  val yearFilter: YearFilter = YearFilter.ALL,
  val selectedProviderIds: Set<String> = emptySet(),
  val priceFilter: PriceFilter = PriceFilter.ALL,
  val sortOption: SortOption = SortOption.RELEVANCE,
  val categoryFilter: String = "",
  val authorFilter: String = "",
) {
  fun activeCount(): Int {
    var c = 0
    if (searchField != SearchField.ALL) c++
    if (languageFilter != LanguageFilter.ALL) c++
    if (formatFilter != FormatFilter.ALL) c++
    if (availabilityFilter != AvailabilityFilter.ALL) c++
    if (yearFilter != YearFilter.ALL) c++
    if (selectedProviderIds.isNotEmpty()) c++
    if (priceFilter != PriceFilter.ALL) c++
    if (sortOption != SortOption.RELEVANCE) c++
    if (categoryFilter.isNotBlank()) c++
    if (authorFilter.isNotBlank()) c++
    return c
  }
}

data class DiscoverUiState(
  val exploreMode: ExploreMode = ExploreMode.ALL,
  val selectedLibraryCategory: LibraryCategory? = null,
  val selectedIslamicSubcategory: IslamicSubcategory = IslamicSubcategory.ALL,
  val accessTypeFilter: SourceAccessType? = null,
  val queryText: String = "",
  val isPreSearchMode: Boolean = false,
  val hasSearchedOnce: Boolean = false,
  val searchAllLibraries: Boolean = false,
  val searchField: SearchField = SearchField.ALL,
  val languageFilter: LanguageFilter = LanguageFilter.ALL,
  val formatFilter: FormatFilter = FormatFilter.ALL,
  val availabilityFilter: AvailabilityFilter = AvailabilityFilter.ALL,
  val yearFilter: YearFilter = YearFilter.ALL,
  val selectedProviderIds: Set<String> = emptySet(),
  val priceFilter: PriceFilter = PriceFilter.ALL,
  val sortOption: SortOption = SortOption.RELEVANCE,
  val categoryFilter: String = "",
  val authorFilter: String = "",
  val currentPage: Int = 1,
  val isLoading: Boolean = false,
  val isStreamingPartial: Boolean = false,
  val isRevalidating: Boolean = false,
  val isLoadingMore: Boolean = false,
  val hasMore: Boolean = false,
  val fromCache: Boolean = false,
  val elapsedMs: Long = 0L,
  val completedSourcesCount: Int = 0,
  val targetSourcesCount: Int = 0,
  val books: List<BookItem> = emptyList(),
  val exactMatches: List<BookItem> = emptyList(),
  val broaderResults: List<BookItem> = emptyList(),
  val originalQuery: String = "",
  val effectiveQuery: String = "",
  val spellingSuggestion: String? = null,
  val autoAppliedCorrection: Boolean = false,
  val noExactMatchesFound: Boolean = false,
  val bypassCorrection: Boolean = false,
  val providerStatuses: List<ProviderStatus> = emptyList(),
  val liveSuggestions: LiveSuggestionsPayload = LiveSuggestionsPayload(),
  val errorMessage: String? = null,
) {
  fun toFilterDraft(): FilterDraft =
    FilterDraft(
      searchField = searchField,
      languageFilter = languageFilter,
      formatFilter = formatFilter,
      availabilityFilter = availabilityFilter,
      yearFilter = yearFilter,
      selectedProviderIds = selectedProviderIds,
      priceFilter = priceFilter,
      sortOption = sortOption,
      categoryFilter = categoryFilter,
      authorFilter = authorFilter,
    )
}

@OptIn(FlowPreview::class)
class DiscoverViewModel(
  private val container: AppContainer,
) : ViewModel() {

  private val searchRepo = container.searchRepository
  private val downloadRepo = container.downloadRepository
  private val collectionsRepo = container.collectionsRepository
  private val prefs = container.preferencesStore
  private val stateFlowScope = CoroutineScope(viewModelScope.coroutineContext + Dispatchers.Default)

  private val _uiState = MutableStateFlow(DiscoverUiState())
  val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

  val isOnline: StateFlow<Boolean> = container.connectivityObserver.isOnline

  val recentSearches: StateFlow<List<RecentSearchEntity>> =
    searchRepo.recentSearches.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val downloadTasks: StateFlow<Map<String, DownloadTaskInfo>> = downloadRepo.tasks

  val downloadedBooksById: StateFlow<Map<String, DownloadedBookEntity>> =
    downloadRepo.downloadedBooks
      .map { list -> list.associateBy { it.bookId } }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyMap())

  val downloadedIds: StateFlow<Set<String>> =
    downloadRepo.downloadedBooks
      .map { list -> list.map { it.bookId }.toSet() }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val favoriteIds: StateFlow<Set<String>> =
    collectionsRepo.favorites
      .map { list -> list.map { it.bookId }.toSet() }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val queueIds: StateFlow<Set<String>> =
    collectionsRepo.readingQueue
      .map { list -> list.map { it.bookId }.toSet() }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val disabledProviderIds: StateFlow<Set<String>> =
    prefs.appPreferences
      .map { it.disabledProviderIds }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptySet())

  private val _pendingAutoOpenBookId = MutableStateFlow<String?>(null)
  val pendingAutoOpenBookId: StateFlow<String?> = _pendingAutoOpenBookId.asStateFlow()

  private var autoOpenTargetBookId: String? = null

  private val _compareBooks = MutableStateFlow<List<BookItem>>(emptyList())
  val compareBooks: StateFlow<List<BookItem>> = _compareBooks.asStateFlow()

  val availableProviders: List<ProviderDescriptor> = searchRepo.getProviders()

  private val debouncedQueryFlow = MutableStateFlow("")
  private var activeSearchJob: Job? = null
  private var suggestionJob: Job? = null

  init {
    viewModelScope.launch {
      debouncedQueryFlow
        .drop(1)
        .debounce(380L)
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinctUntilChanged()
        .collect { term ->
          executeSearch(page = 1, forceRefresh = false, overrideQuery = term)
        }
    }
    viewModelScope.launch(Dispatchers.Default) {
      downloadRepo.tasks.collect { tasks ->
        val targetId = autoOpenTargetBookId ?: return@collect
        val status = tasks[targetId]?.status
        if (status is DownloadStatus.Completed) {
          autoOpenTargetBookId = null
          _pendingAutoOpenBookId.value = targetId
        } else if (status is DownloadStatus.Failed || status is DownloadStatus.Cancelled) {
          autoOpenTargetBookId = null
        }
      }
    }
    // Load local cached suggestions only — ZERO network requests at initialization
    refreshLiveSuggestions("")
  }

  fun consumePendingAutoOpen() {
    _pendingAutoOpenBookId.value = null
  }

  fun setPreSearchMode(active: Boolean) {
    _uiState.update { it.copy(isPreSearchMode = active) }
    if (active) {
      refreshLiveSuggestions(_uiState.value.queryText)
    }
  }

  fun setExploreMode(mode: ExploreMode) {
    _uiState.update {
      it.copy(
        exploreMode = mode,
        selectedProviderIds = emptySet(),
        priceFilter =
          when (mode) {
            ExploreMode.FREE -> PriceFilter.FREE_ONLY
            ExploreMode.PREMIUM -> PriceFilter.ALL
            ExploreMode.ALL -> PriceFilter.ALL
          },
      )
    }
    val snap = _uiState.value
    if (snap.hasSearchedOnce || snap.queryText.isNotBlank() || snap.categoryFilter.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun toggleSearchAllLibraries() {
    val next = !_uiState.value.searchAllLibraries
    _uiState.update { it.copy(searchAllLibraries = next) }
    val snap = _uiState.value
    if (snap.hasSearchedOnce || snap.queryText.isNotBlank() || snap.categoryFilter.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun setSearchAllLibraries(enabled: Boolean) {
    _uiState.update { it.copy(searchAllLibraries = enabled) }
    val snap = _uiState.value
    if (snap.hasSearchedOnce || snap.queryText.isNotBlank() || snap.categoryFilter.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun openLibraryCategory(category: LibraryCategory) {
    cancelSearch()
    _uiState.update {
      it.copy(
        selectedLibraryCategory = category,
        selectedIslamicSubcategory = IslamicSubcategory.ALL,
        queryText = "",
        hasSearchedOnce = false,
        books = emptyList(),
        exactMatches = emptyList(),
        broaderResults = emptyList(),
        originalQuery = "",
        effectiveQuery = "",
        spellingSuggestion = null,
        autoAppliedCorrection = false,
        noExactMatchesFound = false,
        bypassCorrection = false,
        providerStatuses = emptyList(),
        errorMessage = null,
        selectedProviderIds = emptySet(),
        isPreSearchMode = false,
      )
    }
  }

  fun exitLibraryCategory() {
    cancelSearch()
    _uiState.update {
      it.copy(
        selectedLibraryCategory = null,
        selectedIslamicSubcategory = IslamicSubcategory.ALL,
        queryText = "",
        hasSearchedOnce = false,
        books = emptyList(),
        exactMatches = emptyList(),
        broaderResults = emptyList(),
        originalQuery = "",
        effectiveQuery = "",
        spellingSuggestion = null,
        autoAppliedCorrection = false,
        noExactMatchesFound = false,
        bypassCorrection = false,
        providerStatuses = emptyList(),
        errorMessage = null,
        selectedProviderIds = emptySet(),
        isPreSearchMode = false,
      )
    }
  }

  fun selectIslamicSubcategory(subcategory: IslamicSubcategory) {
    val next =
      if (_uiState.value.selectedIslamicSubcategory == subcategory) IslamicSubcategory.ALL
      else subcategory
    _uiState.update { it.copy(selectedIslamicSubcategory = next) }
    val snap = _uiState.value
    if (next != IslamicSubcategory.ALL &&
      (!snap.hasSearchedOnce || snap.books.none { next in HomeCategoryClassifier.classifyIslamicSubcategories(it) })
    ) {
      openCategoryWithQuery(LibraryCategory.ISLAMIC_HERITAGE, next.sampleQuery)
    }
  }

  fun browseCategoryTopBooks(category: LibraryCategory) {
    openCategoryWithQuery(category, category.defaultQuery)
  }

  fun openCategoryWithQuery(category: LibraryCategory, query: String) {
    _uiState.update {
      it.copy(
        selectedLibraryCategory = category,
        queryText = query,
        isPreSearchMode = false,
      )
    }
    executeSearch(page = 1, forceRefresh = false, overrideQuery = query)
  }

  fun updateAccessTypeFilter(accessType: SourceAccessType?) {
    _uiState.update { it.copy(accessTypeFilter = accessType) }
    val snap = _uiState.value
    if (snap.hasSearchedOnce || snap.queryText.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun toggleProviderEnabled(providerId: String) {
    viewModelScope.launch(Dispatchers.Default) {
      val currentlyDisabled = providerId in disabledProviderIds.value
      prefs.setProviderEnabled(providerId, enabled = currentlyDisabled)
    }
  }

  fun toggleCategoryProviders(category: LibraryCategory, enabled: Boolean) {
    viewModelScope.launch(Dispatchers.Default) {
      val ids = availableProviders.filter { it.primaryCategory == category }.map { it.id }.toSet()
      prefs.setProvidersEnabled(ids, enabled = enabled)
    }
  }

  fun applySourcePreset(preset: SourcePreset) {
    viewModelScope.launch(Dispatchers.Default) {
      val presetIds = VerifiedSourceRegistry.providerIdsForPreset(availableProviders, preset)
      val toDisable = availableProviders.map { it.id }.filter { it !in presetIds }.toSet()
      prefs.setDisabledProviders(toDisable)
    }
  }

  fun enableAllProviders() {
    viewModelScope.launch(Dispatchers.Default) {
      prefs.enableAllProviders()
    }
  }

  fun disableAllProviders() {
    viewModelScope.launch(Dispatchers.Default) {
      prefs.setDisabledProviders(availableProviders.map { it.id }.toSet())
    }
  }

  fun searchSubject(subject: String, mode: ExploreMode = ExploreMode.ALL) {
    _uiState.update {
      it.copy(
        exploreMode = mode,
        queryText = subject,
        searchField = SearchField.SUBJECT,
        categoryFilter = subject,
        selectedProviderIds = emptySet(),
        isPreSearchMode = false,
      )
    }
    executeSearch(page = 1, forceRefresh = true, overrideQuery = subject)
  }

  fun searchAuthor(author: String) {
    _uiState.update {
      it.copy(
        queryText = author,
        searchField = SearchField.AUTHOR,
        authorFilter = author,
        isPreSearchMode = false,
      )
    }
    executeSearch(page = 1, forceRefresh = true, overrideQuery = author)
  }

  fun onQueryChange(newText: String) {
    _uiState.update {
      it.copy(
        queryText = newText,
        bypassCorrection = false,
        isPreSearchMode = newText.isEmpty(),
      )
    }
    refreshLiveSuggestions(newText)
    debouncedQueryFlow.value = newText
  }

  fun submitSearch(queryOverride: String? = null) {
    val target = (queryOverride ?: _uiState.value.queryText).trim()
    if (target.isBlank() && _uiState.value.selectedProviderIds.isEmpty() && _uiState.value.categoryFilter.isBlank()) {
      return
    }
    _uiState.update {
      it.copy(
        queryText = target,
        bypassCorrection = false,
        isPreSearchMode = false,
      )
    }
    refreshLiveSuggestions(target)
    executeSearch(page = 1, forceRefresh = true, overrideQuery = target, bypassCorrectionOverride = false)
  }

  fun acceptSpellingSuggestion(corrected: String) {
    val target = corrected.trim()
    if (target.isBlank()) return
    _uiState.update {
      it.copy(
        queryText = target,
        bypassCorrection = false,
        isPreSearchMode = false,
      )
    }
    refreshLiveSuggestions(target)
    executeSearch(page = 1, forceRefresh = true, overrideQuery = target, bypassCorrectionOverride = false)
  }

  fun searchOriginalUnchanged() {
    val snap = _uiState.value
    val original = snap.originalQuery.ifBlank { snap.queryText }.trim()
    if (original.isBlank()) return
    _uiState.update {
      it.copy(
        queryText = original,
        bypassCorrection = true,
        isPreSearchMode = false,
      )
    }
    executeSearch(page = 1, forceRefresh = true, overrideQuery = original, bypassCorrectionOverride = true)
  }

  fun cancelSearch() {
    activeSearchJob?.cancel()
    activeSearchJob = null
    _uiState.update {
      it.copy(
        isLoading = false,
        isStreamingPartial = false,
        isRevalidating = false,
        isLoadingMore = false,
      )
    }
  }

  fun applyFilterDraft(draft: FilterDraft) {
    _uiState.update {
      it.copy(
        searchField = draft.searchField,
        languageFilter = draft.languageFilter,
        formatFilter = draft.formatFilter,
        availabilityFilter = draft.availabilityFilter,
        yearFilter = draft.yearFilter,
        selectedProviderIds = draft.selectedProviderIds,
        priceFilter = draft.priceFilter,
        sortOption = draft.sortOption,
        categoryFilter = draft.categoryFilter,
        authorFilter = draft.authorFilter,
        isPreSearchMode = false,
      )
    }
    val snap = _uiState.value
    if (snap.hasSearchedOnce ||
      snap.queryText.isNotBlank() ||
      draft.selectedProviderIds.isNotEmpty() ||
      draft.categoryFilter.isNotBlank() ||
      draft.authorFilter.isNotBlank()
    ) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun updateSearchField(field: SearchField) {
    _uiState.update { it.copy(searchField = field) }
    if (_uiState.value.hasSearchedOnce || _uiState.value.queryText.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun updateLanguageFilter(lang: LanguageFilter) {
    _uiState.update { it.copy(languageFilter = lang) }
    if (_uiState.value.hasSearchedOnce || _uiState.value.queryText.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun updateFormatFilter(format: FormatFilter) {
    _uiState.update { it.copy(formatFilter = format) }
    if (_uiState.value.hasSearchedOnce || _uiState.value.queryText.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun updateAvailabilityFilter(availability: AvailabilityFilter) {
    _uiState.update { it.copy(availabilityFilter = availability) }
    if (_uiState.value.hasSearchedOnce || _uiState.value.queryText.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun updateYearFilter(year: YearFilter) {
    _uiState.update { it.copy(yearFilter = year) }
    if (_uiState.value.hasSearchedOnce || _uiState.value.queryText.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun toggleProviderFilter(providerId: String) {
    _uiState.update { state ->
      val next =
        if (providerId in state.selectedProviderIds) state.selectedProviderIds - providerId
        else state.selectedProviderIds + providerId
      state.copy(selectedProviderIds = next)
    }
    executeSearch(page = 1, forceRefresh = false)
  }

  fun clearProviderFilters() {
    _uiState.update { it.copy(selectedProviderIds = emptySet()) }
    if (_uiState.value.hasSearchedOnce || _uiState.value.queryText.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun updatePriceFilter(filter: PriceFilter) {
    _uiState.update { it.copy(priceFilter = filter) }
    if (_uiState.value.hasSearchedOnce || _uiState.value.queryText.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun updateSortOption(sort: SortOption) {
    _uiState.update { it.copy(sortOption = sort) }
    if (_uiState.value.hasSearchedOnce || _uiState.value.queryText.isNotBlank()) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  fun resetAllFilters() {
    applyFilterDraft(FilterDraft())
  }

  fun loadNextPage() {
    val state = _uiState.value
    if (state.isLoading || state.isLoadingMore || !state.hasMore) return
    executeSearch(page = state.currentPage + 1, forceRefresh = false)
  }

  fun retrySearch() {
    executeSearch(page = 1, forceRefresh = true)
  }

  fun clearRecentSearches() {
    viewModelScope.launch(Dispatchers.Default) {
      searchRepo.clearRecentSearches()
      refreshLiveSuggestions(_uiState.value.queryText)
    }
  }

  fun toggleFavorite(book: BookItem) {
    viewModelScope.launch(Dispatchers.Default) { collectionsRepo.toggleFavorite(book) }
  }

  fun toggleReadingQueue(book: BookItem) {
    viewModelScope.launch(Dispatchers.Default) {
      if (book.id in queueIds.value) collectionsRepo.removeFromReadingQueue(book.id)
      else collectionsRepo.addToReadingQueue(book)
    }
  }

  fun toggleCompareBook(book: BookItem) {
    _compareBooks.update { list ->
      if (list.any { it.id == book.id }) list.filterNot { it.id == book.id }
      else (list + book).takeLast(4)
    }
  }

  fun clearCompareBooks() {
    _compareBooks.value = emptyList()
  }

  fun findSimilarForBook(book: BookItem): List<BookItem> =
    RecommendationEngine.findSimilarBooks(
      target = book,
      pool = (_uiState.value.books + container.getKnownBooksPool()).distinctBy { it.id },
      limit = 6,
    )

  fun startDownload(book: BookItem, option: BookDownloadOption) {
    container.rememberBook(book)
    downloadRepo.startDownload(book, option)
  }

  fun downloadAndRead(book: BookItem, option: BookDownloadOption) {
    container.rememberBook(book)
    if (book.id in downloadedIds.value) {
      _pendingAutoOpenBookId.value = book.id
      return
    }
    autoOpenTargetBookId = book.id
    downloadRepo.startDownload(book, option)
  }

  fun pauseDownload(bookId: String) = downloadRepo.pauseDownload(bookId)

  fun resumeDownload(bookId: String) = downloadRepo.resumeDownload(bookId)

  fun cancelDownload(bookId: String) {
    if (autoOpenTargetBookId == bookId) autoOpenTargetBookId = null
    downloadRepo.cancelDownload(bookId)
  }

  fun retryDownload(bookId: String) = downloadRepo.retryDownload(bookId)

  fun rememberBook(book: BookItem) = container.rememberBook(book)

  private fun refreshLiveSuggestions(input: String) {
    suggestionJob?.cancel()
    suggestionJob =
      viewModelScope.launch(Dispatchers.Default) {
        val recent = recentSearches.value
        val payload = searchRepo.buildLiveSuggestions(input, recent)
        container.rememberBooks(payload.matchingCachedBooks)
        _uiState.update { it.copy(liveSuggestions = payload) }
      }
  }

  private fun executeSearch(
    page: Int,
    forceRefresh: Boolean,
    overrideQuery: String? = null,
    bypassCorrectionOverride: Boolean? = null,
  ) {
    activeSearchJob?.cancel()
    activeSearchJob =
      viewModelScope.launch {
        try {
          val snapshot = _uiState.value
          val term = (overrideQuery ?: snapshot.queryText).trim()
          val effectiveBypass = bypassCorrectionOverride ?: snapshot.bypassCorrection
          if (term.isBlank() &&
            snapshot.selectedProviderIds.isEmpty() &&
            snapshot.categoryFilter.isBlank() &&
            snapshot.authorFilter.isBlank()
          ) {
            _uiState.update {
              it.copy(
                isLoading = false,
                isStreamingPartial = false,
                isLoadingMore = false,
              )
            }
            return@launch
          }
          val effectiveTerm =
            term.ifBlank {
              snapshot.categoryFilter.ifBlank {
                snapshot.authorFilter.ifBlank {
                  snapshot.selectedLibraryCategory?.defaultQuery ?: "books"
                }
              }
            }

          if (page == 1) {
            _uiState.update {
              it.copy(
                hasSearchedOnce = true,
                isLoading = true,
                isStreamingPartial = true,
                errorMessage = null,
                currentPage = 1,
                completedSourcesCount = 0,
                noExactMatchesFound = false,
              )
            }
          } else {
            _uiState.update { it.copy(isLoadingMore = true, errorMessage = null) }
          }

          val tierScope =
            when {
              snapshot.exploreMode == ExploreMode.FREE -> ProviderTier.FREE
              snapshot.exploreMode == ExploreMode.PREMIUM -> ProviderTier.PREMIUM
              snapshot.selectedProviderIds.isEmpty() && snapshot.priceFilter == PriceFilter.FREE_ONLY -> ProviderTier.FREE
              else -> null
            }

          val appPrefs = prefs.getCurrentAppPreferences()
          val localBooks = downloadRepo.downloadedBooks.first()
          val favBooks = collectionsRepo.favorites.first()
          val signals =
            UserSearchSignals(
              preferredLanguages = setOf(appPrefs.appLanguage.code),
              preferredSubjects =
                (appPrefs.preferredCategories + localBooks.flatMap { it.subjects.split("|") })
                  .map { SearchTextNormalizer.normalize(it) }
                  .filter { it.length >= 3 }
                  .toSet(),
              favoriteAuthors =
                (localBooks.flatMap { it.authors.split(",") } + favBooks.flatMap { it.authors.split(",") })
                  .map { SearchTextNormalizer.normalize(it) }
                  .filter { it.length >= 3 }
                  .toSet(),
              downloadedBookIds = localBooks.map { it.bookId }.toSet(),
            )

          val query =
            SearchQuery(
              query = effectiveTerm,
              field = snapshot.searchField,
              language = snapshot.languageFilter,
              formatFilter = snapshot.formatFilter,
              availabilityFilter = snapshot.availabilityFilter,
              yearFilter = snapshot.yearFilter,
              providerIds = snapshot.selectedProviderIds,
              priceFilter = snapshot.priceFilter,
              sortOption = snapshot.sortOption,
              page = page,
              tierScope = tierScope,
              categoryFilter = snapshot.categoryFilter,
              authorFilter = snapshot.authorFilter,
              libraryCategoryId = snapshot.selectedLibraryCategory?.id,
              accessTypeFilter = snapshot.accessTypeFilter,
              bypassCorrection = effectiveBypass,
            )

          searchRepo.searchStream(
            query = query,
            isOnline = isOnline.value,
            forceRefresh = forceRefresh,
            ttlMinutes = appPrefs.searchCacheTtlMinutes,
            signals = signals,
            downloadedIds = signals.downloadedBookIds,
            searchAllLibraries = snapshot.searchAllLibraries,
          ).collect { response ->
            val combinedExact =
              if (page == 1) response.exactMatches
              else (snapshot.exactMatches + response.exactMatches).distinctBy { it.dedupKey }
            val combinedBroader =
              if (combinedExact.size >= 5) {
                emptyList()
              } else if (page == 1) {
                response.broaderResults
              } else {
                (snapshot.broaderResults + response.broaderResults)
                  .distinctBy { it.dedupKey }
                  .filterNot { b -> combinedExact.any { it.dedupKey == b.dedupKey } }
              }
            val combinedBooks = combinedExact + combinedBroader
            container.rememberBooks(combinedBooks)

            val allFailed =
              !response.isPartial &&
                combinedBooks.isEmpty() &&
                response.providerStatuses.isNotEmpty() &&
                response.providerStatuses.all { it.resultCount == 0 && it.message.isNotBlank() }

            _uiState.update {
              it.copy(
                isLoading = response.isPartial && combinedBooks.isEmpty(),
                isStreamingPartial = response.isPartial,
                isRevalidating = response.revalidating,
                isLoadingMore = false,
                currentPage = page,
                books = combinedBooks,
                exactMatches = combinedExact,
                broaderResults = combinedBroader,
                originalQuery = response.originalQuery,
                effectiveQuery = response.effectiveQuery,
                spellingSuggestion = response.spellingSuggestion,
                autoAppliedCorrection = response.autoAppliedCorrection,
                noExactMatchesFound = !response.isPartial && combinedExact.isEmpty() && response.originalQuery.isNotBlank(),
                providerStatuses = response.providerStatuses,
                completedSourcesCount = response.providerStatuses.size,
                targetSourcesCount = response.targetProviderCount,
                fromCache = response.fromCache,
                elapsedMs = response.elapsedMs,
                hasMore = response.hasMore,
                errorMessage =
                  if (allFailed && !isOnline.value) {
                    "You are offline and no cached results exist for this query."
                  } else {
                    null
                  },
              )
            }
          }
        } catch (c: CancellationException) {
          throw c
        } catch (t: Throwable) {
          _uiState.update {
            it.copy(
              isLoading = false,
              isStreamingPartial = false,
              isRevalidating = false,
              isLoadingMore = false,
              errorMessage = t.localizedMessage ?: "Search failed.",
            )
          }
        }
      }
  }

  class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      DiscoverViewModel(container) as T
  }
}

private fun AppContainer.getKnownBooksPool(): List<BookItem> =
  getAllRememberedBooks()
