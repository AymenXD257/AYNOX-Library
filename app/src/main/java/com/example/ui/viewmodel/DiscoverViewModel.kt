package com.example.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.filter.ContentFilterCandidate
import com.example.core.filter.IslamicContentFilter
import com.example.core.filter.IslamicContentFilterConfig
import com.example.core.model.AvailabilityFilter
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookIdentityHelper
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
import com.example.core.recommendation.HomeCategoryId
import com.example.core.recommendation.IslamicSubcategory
import com.example.core.recommendation.RecommendationEngine
import com.example.core.search.SearchRanker
import com.example.core.search.SearchTextNormalizer
import com.example.core.search.UserSearchSignals
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.DownloadedBookFormatEntity
import com.example.data.local.RecentSearchEntity
import com.example.data.provider.SourcePreset
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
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

@Immutable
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
  val filterConfig: IslamicContentFilterConfig = IslamicContentFilterConfig.DEFAULT,
  val hiddenFilteredBooks: List<ContentFilterCandidate> = emptyList(),
  val hiddenFilteredCount: Int = 0,
  val markedRestrictedBookIds: Set<String> = emptySet(),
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

  val formatDownloadTasks: StateFlow<Map<String, DownloadTaskInfo>> = downloadRepo.formatTasks

  val downloadedBooksById: StateFlow<Map<String, DownloadedBookEntity>> =
    downloadRepo.downloadedBooks
      .map { list -> list.associateBy { it.bookId } }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyMap())

  val downloadedFormatsByBook: StateFlow<Map<String, List<DownloadedBookFormatEntity>>> =
    downloadRepo.downloadedFormats
      .map { list -> list.groupBy { it.bookId } }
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

  val filterConfig: StateFlow<IslamicContentFilterConfig> =
    prefs.appPreferences
      .map { it.toIslamicFilterConfig() }
      .distinctUntilChanged()
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), IslamicContentFilterConfig.DEFAULT)

  @Volatile private var currentFilterConfig: IslamicContentFilterConfig = IslamicContentFilterConfig.DEFAULT
  private val rawLock = Any()
  private var rawCombinedExact: List<BookItem> = emptyList()
  private var rawCombinedBroader: List<BookItem> = emptyList()
  private var rawLiveSuggestions: LiveSuggestionsPayload = LiveSuggestionsPayload()

  private val _pendingAutoOpenBookId = MutableStateFlow<String?>(null)
  val pendingAutoOpenBookId: StateFlow<String?> = _pendingAutoOpenBookId.asStateFlow()

  private var autoOpenTargetBookId: String? = null

  private val _compareBooks = MutableStateFlow<List<BookItem>>(emptyList())
  val compareBooks: StateFlow<List<BookItem>> = _compareBooks.asStateFlow()

  val availableProviders: List<ProviderDescriptor> by lazy { searchRepo.getProviders() }

  private val providerMap: Map<String, ProviderDescriptor> by lazy { availableProviders.associateBy { it.id } }

  val providersByCategory: Map<LibraryCategory, List<ProviderDescriptor>> by lazy {
    val map = LinkedHashMap<LibraryCategory, MutableList<ProviderDescriptor>>(LibraryCategory.entries.size)
    for (cat in LibraryCategory.entries) {
      map[cat] = ArrayList()
    }
    for (provider in availableProviders) {
      for (cat in provider.categories) {
        map[cat]?.add(provider)
      }
    }
    map
  }

  private val _providersByCategoryState =
    MutableStateFlow<Map<LibraryCategory, List<ProviderDescriptor>>>(emptyMap())
  val providersByCategoryState: StateFlow<Map<LibraryCategory, List<ProviderDescriptor>>> =
    _providersByCategoryState.asStateFlow()

  private val categoryMemoLock = Any()
  private var categoryMemoConfig: IslamicContentFilterConfig? = null
  private val categoryBookMemo = LinkedHashMap<String, Triple<Boolean, String, List<LibraryCategory>>>(300)

  val categoryBookCounts: StateFlow<Map<LibraryCategory, Int>> =
    combine(
      container.libraryDao.observeCachedBookCountMeta().debounce(40L),
      downloadRepo.downloadedBooks.debounce(40L),
      filterConfig,
    ) { cached, downloaded, cfg ->
      val counts = LibraryCategory.entries.associateWith { LinkedHashSet<String>() }
      synchronized(categoryMemoLock) {
        if (categoryMemoConfig != cfg || categoryBookMemo.size > 600) {
          categoryBookMemo.clear()
          categoryMemoConfig = cfg
        }
      }
      fun classifyAndAccumulate(
        bookId: String,
        title: String,
        authorsStr: String,
        subjectsStr: String,
        language: String,
        providerId: String,
      ) {
        val memoKey = "$bookId|$providerId|$language|$subjectsStr"
        val cachedOutcome = synchronized(categoryMemoLock) { categoryBookMemo[memoKey] }
        val (hidden, dedupKey, matchedCats) =
          if (cachedOutcome != null) {
            cachedOutcome
          } else {
            val item =
              BookItem(
                id = bookId,
                providerId = providerId,
                providerName = providerMap[providerId]?.name ?: providerId,
                tier = ProviderTier.FREE,
                title = title,
                authors = authorsStr.split(",").map { it.trim() }.filter { it.isNotBlank() },
                subjects = subjectsStr.split('|', ',').map { it.trim() }.filter { it.isNotBlank() },
                language = language,
              )
            if (IslamicContentFilter.classify(item, cfg).shouldHideInDiscovery(cfg)) {
              Triple(true, "", emptyList())
            } else {
              val matched = linkedSetOf<LibraryCategory>()
              providerMap[providerId]?.categories?.let { matched += it }
              HomeCategoryClassifier.classifyTopics(item).forEach { topic ->
                when (topic) {
                  HomeCategoryId.MATHEMATICS -> matched += LibraryCategory.MATH_STATS
                  HomeCategoryId.CS_PROGRAMMING -> matched += LibraryCategory.CS_PROGRAMMING
                  HomeCategoryId.ENGINEERING_TECH, HomeCategoryId.PHYSICS -> matched += LibraryCategory.SCIENCE_ENGINEERING
                  HomeCategoryId.LITERATURE_NOVELS -> matched += LibraryCategory.LITERATURE_PUBLIC_DOMAIN
                  HomeCategoryId.HISTORY, HomeCategoryId.PHILOSOPHY -> matched += LibraryCategory.HISTORY_HUMANITIES
                  HomeCategoryId.ISLAMIC_STUDIES -> matched += LibraryCategory.ISLAMIC_HERITAGE
                  HomeCategoryId.PSYCHOLOGY, HomeCategoryId.LANGUAGES -> matched += LibraryCategory.ACADEMIC_RESEARCH
                  else -> Unit
                }
              }
              when (language.lowercase().take(2)) {
                "ar" -> matched += LibraryCategory.ARABIC_LIBRARIES
                "fr" -> matched += LibraryCategory.FRENCH_LIBRARIES
                "en" -> matched += LibraryCategory.ENGLISH_LIBRARIES
              }
              if (matched.isEmpty()) matched += LibraryCategory.GENERAL_MULTIDISCIPLINARY
              Triple(false, item.dedupKey, matched.toList())
            }.also { outcome ->
              synchronized(categoryMemoLock) {
                if (categoryBookMemo.size <= 600) {
                  categoryBookMemo[memoKey] = outcome
                }
              }
            }
          }
        if (hidden) return
        matchedCats.forEach { cat -> counts[cat]?.add(dedupKey) }
      }
      cached.forEach { c ->
        classifyAndAccumulate(c.bookId, c.title, c.authors, c.subjects, c.language, c.providerId)
      }
      downloaded.forEach { d ->
        classifyAndAccumulate(d.bookId, d.title, d.authors, d.subjects, d.language, d.providerId)
      }
      counts.mapValues { it.value.size }
    }
      .distinctUntilChanged()
      .flowOn(Dispatchers.Default)
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyMap())

  private val userSearchSignals: StateFlow<UserSearchSignals> =
    combine(
      prefs.appPreferences,
      downloadRepo.downloadedBooks,
      collectionsRepo.favorites,
    ) { appPrefs, localBooks, favBooks ->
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
    }
      .flowOn(Dispatchers.Default)
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), UserSearchSignals())

  private val debouncedQueryFlow = MutableStateFlow("")
  @Volatile private var lastExplicitSearchTerm: String? = null
  private val searchGenerationId = AtomicLong(0L)
  private val resortGenerationId = AtomicLong(0L)
  private var activeSearchJob: Job? = null
  private var suggestionJob: Job? = null

  init {
    viewModelScope.launch {
      debouncedQueryFlow
        .drop(1)
        .debounce(280L)
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinctUntilChanged()
        .collect { term ->
          if (term == lastExplicitSearchTerm) return@collect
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
    viewModelScope.launch(Dispatchers.Default) {
      filterConfig.collect { nextConfig ->
        currentFilterConfig = nextConfig
        reapplyDiscoverContentFilter(nextConfig)
      }
    }
    viewModelScope.launch(Dispatchers.Default) {
      _providersByCategoryState.value = providersByCategory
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
    viewModelScope.launch(Dispatchers.IO) {
      prefs.recordCategoryExploreSignal(category.name)
    }
    synchronized(rawLock) {
      rawCombinedExact = emptyList()
      rawCombinedBroader = emptyList()
    }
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
    viewModelScope.launch(Dispatchers.Default) {
      reapplyDiscoverContentFilter(currentFilterConfig)
    }
  }

  fun exitLibraryCategory() {
    cancelSearch()
    synchronized(rawLock) {
      rawCombinedExact = emptyList()
      rawCombinedBroader = emptyList()
    }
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
    viewModelScope.launch(Dispatchers.Default) {
      reapplyDiscoverContentFilter(currentFilterConfig)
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
    if (newText.trim() != lastExplicitSearchTerm) {
      lastExplicitSearchTerm = null
    }
    _uiState.update {
      it.copy(
        queryText = newText,
        bypassCorrection = false,
        isPreSearchMode = newText.isEmpty(),
      )
    }
    refreshLiveSuggestions(newText, debounceMs = if (newText.isBlank()) 0L else 140L)
    debouncedQueryFlow.value = newText
  }

  fun submitSearch(queryOverride: String? = null) {
    val target = (queryOverride ?: _uiState.value.queryText).trim()
    if (target.isBlank() && _uiState.value.selectedProviderIds.isEmpty() && _uiState.value.categoryFilter.isBlank()) {
      return
    }
    lastExplicitSearchTerm = target
    debouncedQueryFlow.value = target
    _uiState.update {
      it.copy(
        queryText = target,
        bypassCorrection = false,
        isPreSearchMode = false,
      )
    }
    refreshLiveSuggestions(target, debounceMs = 0L)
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
    searchGenerationId.incrementAndGet()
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
    val snap = _uiState.value
    if (snap.sortOption == sort) return
    _uiState.update { it.copy(sortOption = sort) }
    val hasRaw = synchronized(rawLock) { rawCombinedExact.isNotEmpty() || rawCombinedBroader.isNotEmpty() }
    if (hasRaw) {
      resortCurrentResultsInMemory(sort)
    }
    val needsNetworkResync = !hasRaw || snap.hasMore || snap.currentPage > 1
    if (needsNetworkResync && (snap.hasSearchedOnce || snap.queryText.isNotBlank())) {
      executeSearch(page = 1, forceRefresh = false)
    }
  }

  private fun resortCurrentResultsInMemory(sort: SortOption) {
    val gen = resortGenerationId.incrementAndGet()
    viewModelScope.launch(Dispatchers.Default) {
      val snapshot = _uiState.value
      val (rawExact, rawBroader) =
        synchronized(rawLock) {
          Pair(rawCombinedExact, rawCombinedBroader)
        }
      val combined = BookIdentityHelper.stabilizeBookList(rawExact + rawBroader, mergeSameItems = true)
      if (combined.isEmpty() || gen != resortGenerationId.get()) return@launch
      val query =
        SearchQuery(
          query = snapshot.effectiveQuery.ifBlank { snapshot.queryText },
          field = snapshot.searchField,
          language = snapshot.languageFilter,
          formatFilter = snapshot.formatFilter,
          availabilityFilter = snapshot.availabilityFilter,
          yearFilter = snapshot.yearFilter,
          providerIds = snapshot.selectedProviderIds,
          priceFilter = snapshot.priceFilter,
          sortOption = sort,
          categoryFilter = snapshot.categoryFilter,
          authorFilter = snapshot.authorFilter,
          libraryCategoryId = snapshot.selectedLibraryCategory?.id,
          accessTypeFilter = snapshot.accessTypeFilter,
          bypassCorrection = snapshot.bypassCorrection,
        )
      val partitioned = SearchRanker.rankAndPartition(combined, query)
      val sortedExact =
        SearchRanker.sortSubsetByOption(
          subset = partitioned.exactMatches,
          sortOption = sort,
          evaluations = partitioned.evaluations,
        )
      val sortedBroader =
        if (sortedExact.size >= 5) emptyList()
        else {
          SearchRanker.sortSubsetByOption(
            subset = partitioned.broaderResults,
            sortOption = sort,
            evaluations = partitioned.evaluations,
          )
        }
      if (gen != resortGenerationId.get()) return@launch
      synchronized(rawLock) {
        rawCombinedExact = sortedExact
        rawCombinedBroader = sortedBroader
      }
      reapplyDiscoverContentFilter(currentFilterConfig)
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

  fun findSimilarForBook(book: BookItem): List<BookItem> {
    val cfg = currentFilterConfig
    val pool =
      (_uiState.value.books + container.getKnownBooksPool())
        .distinctBy { it.id }
        .filterNot { IslamicContentFilter.classify(it, cfg).shouldHideInDiscovery(cfg) }
    return RecommendationEngine.findSimilarBooks(
      target = book,
      pool = pool,
      limit = 6,
    )
  }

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

  fun pauseFormatDownload(bookId: String, format: String) =
    downloadRepo.pauseDownloadFormat(bookId, format)

  fun resumeDownload(bookId: String) = downloadRepo.resumeDownload(bookId)

  fun resumeFormatDownload(bookId: String, format: String) =
    downloadRepo.resumeDownloadFormat(bookId, format)

  fun cancelDownload(bookId: String) {
    if (autoOpenTargetBookId == bookId) autoOpenTargetBookId = null
    downloadRepo.cancelDownload(bookId)
  }

  fun cancelFormatDownload(bookId: String, format: String) {
    if (autoOpenTargetBookId == bookId) autoOpenTargetBookId = null
    downloadRepo.cancelDownloadFormat(bookId, format)
  }

  fun retryDownload(bookId: String) = downloadRepo.retryDownload(bookId)

  fun retryFormatDownload(bookId: String, format: String) =
    downloadRepo.retryDownloadFormat(bookId, format)

  fun rememberBook(book: BookItem) = container.rememberBook(book)

  fun setBookFilterOverride(
    bookId: String,
    allowed: Boolean,
  ) {
    viewModelScope.launch { prefs.setBookFilterOverride(bookId, allowed) }
  }

  fun clearBookFilterOverrides() {
    viewModelScope.launch { prefs.clearBookFilterOverrides() }
  }

  fun deleteDownloadedBookSafe(entity: DownloadedBookEntity) {
    viewModelScope.launch { downloadRepo.deleteDownloadedBook(entity) }
  }

  private fun refreshLiveSuggestions(input: String, debounceMs: Long = 0L) {
    suggestionJob?.cancel()
    suggestionJob =
      viewModelScope.launch(Dispatchers.Default) {
        if (debounceMs > 0L) delay(debounceMs)
        val recent = recentSearches.value
        val payload = searchRepo.buildLiveSuggestions(input, recent)
        container.rememberBooks(payload.matchingCachedBooks)
        synchronized(rawLock) {
          rawLiveSuggestions = payload
        }
        reapplyDiscoverContentFilter(currentFilterConfig)
      }
  }

  private data class DiscoverFilterOutcome(
    val visibleExact: List<BookItem>,
    val visibleBroader: List<BookItem>,
    val payload: LiveSuggestionsPayload,
    val reviewCandidates: List<ContentFilterCandidate>,
    val hiddenCount: Int,
    val markedBookIds: Set<String>,
  )

  private fun filterDiscoverSuggestions(
    payload: LiveSuggestionsPayload,
    config: IslamicContentFilterConfig,
    dlMap: Map<String, DownloadedBookEntity>,
  ): DiscoverFilterOutcome =
    computeDiscoverFilterOutcome(
      rawExact = emptyList(),
      rawBroader = emptyList(),
      rawSug = payload,
      config = config,
      dlMap = dlMap,
    )

  private fun computeDiscoverFilterOutcome(
    rawExact: List<BookItem>,
    rawBroader: List<BookItem>,
    rawSug: LiveSuggestionsPayload,
    config: IslamicContentFilterConfig,
    dlMap: Map<String, DownloadedBookEntity>,
  ): DiscoverFilterOutcome {
    val reviewMap = LinkedHashMap<String, ContentFilterCandidate>()
    val markedIds = LinkedHashSet<String>()
    val hiddenTitles = HashSet<String>()

    fun processList(items: List<BookItem>): List<BookItem> =
      items.filter { book ->
        val cls = IslamicContentFilter.classify(book, config)
        if (cls.shouldShowMarkedBadge(config)) {
          markedIds.add(book.id)
        }
        if (cls.isFlaggedByConfig || cls.isOverridden) {
          reviewMap.putIfAbsent(
            book.id,
            ContentFilterCandidate(book = book, classification = cls, downloadedEntity = dlMap[book.id]),
          )
        }
        val hide = cls.shouldHideInDiscovery(config)
        if (hide) hiddenTitles.add(book.title)
        !hide
      }

    val visibleExact = processList(rawExact)
    val visibleBroader = processList(rawBroader)
    val visibleSugBooks = processList(rawSug.matchingCachedBooks)
    val filteredPayload =
      rawSug.copy(
        matchingCachedBooks = visibleSugBooks,
        matchingTitles = rawSug.matchingTitles.filterNot { it in hiddenTitles },
      )
    val reviewList = reviewMap.values.toList()
    val hiddenCount = reviewList.count { it.classification.shouldHideInDiscovery(config) }
    return DiscoverFilterOutcome(
      visibleExact = visibleExact,
      visibleBroader = visibleBroader,
      payload = filteredPayload,
      reviewCandidates = reviewList,
      hiddenCount = hiddenCount,
      markedBookIds = markedIds,
    )
  }

  private fun reapplyDiscoverContentFilter(config: IslamicContentFilterConfig) {
    val (exactSnapshot, broaderSnapshot, sugSnapshot) =
      synchronized(rawLock) {
        Triple(rawCombinedExact, rawCombinedBroader, rawLiveSuggestions)
      }
    val dlMap = downloadedBooksById.value
    _uiState.update { state ->
      val hasRawResults = exactSnapshot.isNotEmpty() || broaderSnapshot.isNotEmpty()
      val effectiveRawExact =
        when {
          hasRawResults -> exactSnapshot
          state.exactMatches.isNotEmpty() || state.broaderResults.isNotEmpty() -> state.exactMatches
          else -> state.books
        }
      val effectiveRawBroader =
        if (hasRawResults) {
          broaderSnapshot
        } else {
          state.broaderResults
        }
      val outcome =
        computeDiscoverFilterOutcome(
          rawExact = effectiveRawExact,
          rawBroader = effectiveRawBroader,
          rawSug = sugSnapshot,
          config = config,
          dlMap = dlMap,
        )
      val visibleBooks = outcome.visibleExact + outcome.visibleBroader
      state.copy(
        books = visibleBooks,
        exactMatches = outcome.visibleExact,
        broaderResults = outcome.visibleBroader,
        liveSuggestions = outcome.payload,
        noExactMatchesFound =
          state.hasSearchedOnce &&
            !state.isLoading &&
            !state.isStreamingPartial &&
            outcome.visibleExact.isEmpty() &&
            state.originalQuery.isNotBlank(),
        filterConfig = config,
        hiddenFilteredBooks = outcome.reviewCandidates,
        hiddenFilteredCount = outcome.hiddenCount,
        markedRestrictedBookIds = outcome.markedBookIds,
      )
    }
  }

  private fun executeSearch(
    page: Int,
    forceRefresh: Boolean,
    overrideQuery: String? = null,
    bypassCorrectionOverride: Boolean? = null,
  ) {
    val myGeneration = searchGenerationId.incrementAndGet()
    activeSearchJob?.cancel()
    activeSearchJob =
      viewModelScope.launch(Dispatchers.Default) {
        try {
          container.beginUserSearch()
          val snapshot = _uiState.value
          val term = (overrideQuery ?: snapshot.queryText).trim()
          val effectiveBypass = bypassCorrectionOverride ?: snapshot.bypassCorrection
          if (term.isBlank() &&
            snapshot.selectedProviderIds.isEmpty() &&
            snapshot.categoryFilter.isBlank() &&
            snapshot.authorFilter.isBlank()
          ) {
            if (myGeneration == searchGenerationId.get()) {
              _uiState.update {
                it.copy(
                  isLoading = false,
                  isStreamingPartial = false,
                  isLoadingMore = false,
                )
              }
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

          if (myGeneration != searchGenerationId.get()) return@launch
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
          val signals = userSearchSignals.first()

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
            if (myGeneration != searchGenerationId.get()) return@collect
            val (prevRawExact, prevRawBroader, sugSnapshot) =
              synchronized(rawLock) {
                Triple(rawCombinedExact, rawCombinedBroader, rawLiveSuggestions)
              }
            val combinedExact =
              if (page == 1) BookIdentityHelper.stabilizeBookList(response.exactMatches, mergeSameItems = true)
              else BookIdentityHelper.stabilizeBookList(prevRawExact + response.exactMatches, mergeSameItems = true)
            val exactIds = combinedExact.mapTo(HashSet(combinedExact.size)) { it.id }
            val exactDedupKeys = combinedExact.mapTo(HashSet(combinedExact.size)) { it.dedupKey }
            val combinedBroader =
              if (combinedExact.size >= 5) {
                emptyList()
              } else {
                val rawBroaderCandidates =
                  (if (page == 1) response.broaderResults else prevRawBroader + response.broaderResults)
                    .filterNot { b -> b.id in exactIds || b.dedupKey in exactDedupKeys }
                BookIdentityHelper.stabilizeBookList(
                  items = rawBroaderCandidates,
                  usedIdsSeed = exactIds,
                  mergeSameItems = true,
                )
              }
            val combinedBooks = combinedExact + combinedBroader
            container.rememberBooks(combinedBooks)
            if (myGeneration != searchGenerationId.get()) return@collect
            synchronized(rawLock) {
              rawCombinedExact = combinedExact
              rawCombinedBroader = combinedBroader
            }

            val cfg = currentFilterConfig
            val outcome =
              computeDiscoverFilterOutcome(
                rawExact = combinedExact,
                rawBroader = combinedBroader,
                rawSug = sugSnapshot,
                config = cfg,
                dlMap = downloadedBooksById.value,
              )
            val visibleBooks = outcome.visibleExact + outcome.visibleBroader

            val allFailed =
              !response.isPartial &&
                combinedBooks.isEmpty() &&
                response.providerStatuses.isNotEmpty() &&
                response.providerStatuses.all { it.resultCount == 0 && it.message.isNotBlank() }

            if (myGeneration != searchGenerationId.get()) return@collect
            _uiState.update {
              it.copy(
                isLoading = response.isPartial && visibleBooks.isEmpty(),
                isStreamingPartial = response.isPartial,
                isRevalidating = response.revalidating,
                isLoadingMore = false,
                currentPage = page,
                books = visibleBooks,
                exactMatches = outcome.visibleExact,
                broaderResults = outcome.visibleBroader,
                liveSuggestions = outcome.payload,
                originalQuery = response.originalQuery,
                effectiveQuery = response.effectiveQuery,
                spellingSuggestion = response.spellingSuggestion,
                autoAppliedCorrection = response.autoAppliedCorrection,
                noExactMatchesFound = !response.isPartial && outcome.visibleExact.isEmpty() && response.originalQuery.isNotBlank(),
                providerStatuses = response.providerStatuses,
                completedSourcesCount = response.providerStatuses.size,
                targetSourcesCount = response.targetProviderCount,
                fromCache = response.fromCache,
                elapsedMs = response.elapsedMs,
                hasMore = response.hasMore,
                filterConfig = cfg,
                hiddenFilteredBooks = outcome.reviewCandidates,
                hiddenFilteredCount = outcome.hiddenCount,
                markedRestrictedBookIds = outcome.markedBookIds,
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
          if (myGeneration == searchGenerationId.get()) {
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
        } finally {
          container.endUserSearch()
        }
      }
  }

  fun recordBookOpened(book: BookItem) {
    container.rememberBook(book)
    viewModelScope.launch(Dispatchers.IO) {
      prefs.recordBookViewSignal(book)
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
