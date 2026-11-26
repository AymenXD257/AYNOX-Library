package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.model.BookCategories
import com.example.core.model.BookCategory
import com.example.core.model.BookItem
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchField
import com.example.core.model.SearchQuery
import com.example.core.model.SourceAccessType
import com.example.core.model.UnifiedSearchResponse
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.HomeCategoryId
import com.example.core.recommendation.IslamicSubcategory
import com.example.core.recommendation.RecommendationEngine
import com.example.core.recommendation.RecommendedBookEntry
import com.example.core.recommendation.UserTasteProfile
import com.example.data.local.AppPreferences
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.ReadingStatus
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.toBookItem
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class HomeCategorySection(
  val id: HomeCategoryId,
  val books: List<BookItem> = emptyList(),
  val recommendedEntries: List<RecommendedBookEntry> = emptyList(),
  val isLoading: Boolean = false,
  val isLoadingMore: Boolean = false,
  val hasMore: Boolean = true,
  val currentPage: Int = 1,
  val errorMessage: String? = null,
)

data class HomeUiState(
  val isLoading: Boolean = false,
  val isBackgroundRefreshing: Boolean = false,
  val isOfflineNotice: Boolean = false,
  val lastDiscoveryAtMs: Long = 0L,
  val recommendationBasis: String? = null,
  val recommendedEntries: List<RecommendedBookEntry> = emptyList(),
  val popularBooks: List<BookItem> = emptyList(),
  val freeBooks: List<BookItem> = emptyList(),
  val premiumBooks: List<BookItem> = emptyList(),
  val recentlyAddedBooks: List<BookItem> = emptyList(),
  val sections: List<HomeCategorySection> =
    HomeCategoryId.ordered.map { HomeCategorySection(id = it) },
  val activeCategoryFilter: HomeCategoryId? = null,
  val selectedIslamicSubcategory: IslamicSubcategory = IslamicSubcategory.ALL,
  val selectedSeeAllCategory: HomeCategoryId? = null,
  val loadingCategoryId: HomeCategoryId? = null,
  val errorMessage: String? = null,
)

class HomeViewModel(
  private val container: AppContainer,
  private val discoverySearchRepo: BookSearchRepository = container.searchRepository,
  private val autoDiscoverOnInit: Boolean = true,
  private val staleThresholdMs: Long = 15 * 60_000L,
) : ViewModel() {

  private val searchRepo = container.searchRepository
  private val downloadRepo = container.downloadRepository
  private val collectionsRepo = container.collectionsRepository
  private val readerRepo = container.readerRepository
  private val libraryDao = container.libraryDao
  private val prefs = container.preferencesStore
  private val moshi = container.moshi
  private val bookAdapter by lazy { moshi.adapter(BookItem::class.java) }
  private val stateFlowScope = CoroutineScope(viewModelScope.coroutineContext + Dispatchers.Default)

  private val providerAccessMap: Map<String, SourceAccessType> =
    container.providers.associate { it.descriptor.id to it.descriptor.accessType }

  private val _uiState = MutableStateFlow(HomeUiState())
  val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

  private val stateLock = Any()
  private var rawCandidatePool: List<BookItem> = emptyList()
  private val categoryOrigins = ConcurrentHashMap<String, MutableSet<HomeCategoryId>>()
  private val categoryPages = ConcurrentHashMap<HomeCategoryId, Int>()
  private val categoryHasMore = ConcurrentHashMap<HomeCategoryId, Boolean>()
  private val categoryErrors = ConcurrentHashMap<HomeCategoryId, String>()
  private val loadingCategories = ConcurrentHashMap.newKeySet<HomeCategoryId>()
  private val loadingMoreCategories = ConcurrentHashMap.newKeySet<HomeCategoryId>()
  private val lazyLoadedCategories = ConcurrentHashMap.newKeySet<HomeCategoryId>()

  // Bound concurrent category queries so Home never blasts all 100 sources at once.
  private val discoverySemaphore = Semaphore(2)
  private val discoveryMutex = Mutex()
  private val rebuildMutex = Mutex()
  private val initialSnapshotReady = AtomicBoolean(false)
  private val rebuildPending = AtomicBoolean(false)
  private var lastRebuildAtMs: Long = 0L
  private var throttledRebuildJob: Job? = null
  private var waveDiscoveryJob: Job? = null
  private val lazyPrefetchParentJob = SupervisorJob(viewModelScope.coroutineContext[Job])
  private val lazyPrefetchScope = CoroutineScope(lazyPrefetchParentJob + Dispatchers.Default)
  private val lazyPrefetchJobs = ConcurrentHashMap<HomeCategoryId, Job>()
  private var lastForegroundCheckAtMs: Long = 0L

  @Volatile private var cachedLocalEntities: List<DownloadedBookEntity> = emptyList()
  @Volatile private var cachedTasteProfile: UserTasteProfile = UserTasteProfile()

  val isOnline: StateFlow<Boolean> = container.connectivityObserver.isOnline
  val appPreferences: StateFlow<AppPreferences> =
    prefs.appPreferences.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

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

  val continueReading: StateFlow<List<DownloadedBookEntity>> =
    readingNowBooks
      .map { it.take(8) }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val downloadedBooks: StateFlow<List<DownloadedBookEntity>> =
    downloadRepo.downloadedBooks.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val favoriteIds: StateFlow<Set<String>> =
    collectionsRepo.favorites
      .map { list -> list.map { it.bookId }.toSet() }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val todayReadingMinutes: StateFlow<Int> =
    collectionsRepo.readingSessions
      .map { sessions ->
        val startOfDay =
          java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
          }.timeInMillis
        (sessions.filter { it.startedAt >= startOfDay }.sumOf { it.durationSeconds } / 60)
      }
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), 0)

  val categories: List<BookCategory> = BookCategories.defaults

  init {
    observeConnectivityRestoration()
    observeRecommendationRebuilds()
    viewModelScope.launch(Dispatchers.Default) {
      val hasLocal = loadLocalHomeSnapshotSync()
      initialSnapshotReady.set(true)
      if (autoDiscoverOnInit) {
        if (isOnline.value) {
          startWaveOneDiscoveryIfNeeded(hasLocal = hasLocal, forceRefresh = false)
        } else {
          _uiState.update { it.copy(isOfflineNotice = true) }
        }
      }
    }
  }

  @OptIn(FlowPreview::class)
  private fun observeRecommendationRebuilds() {
    viewModelScope.launch(Dispatchers.Default) {
      combine(
        collectionsRepo.dismissedRecommendations,
        collectionsRepo.favorites,
        prefs.appPreferences,
        downloadRepo.downloadedBooks,
        collectionsRepo.readingQueue,
      ) { dismissed, favs, appPrefs, downloaded, queue ->
        Triple(
          UserTasteProfile.fromLocalData(
            downloaded = downloaded,
            favorites = favs,
            queue = queue,
            recentSearches = emptyList(),
            preferredCategories = appPrefs.preferredCategories,
            appLanguageCode = appPrefs.appLanguage.code,
            dismissedIds = dismissed.map { it.bookId }.toSet(),
          ),
          downloaded,
          appPrefs,
        )
      }
        .debounce(80L)
        .collect { (profile, downloaded, _) ->
          cachedLocalEntities = downloaded
          cachedTasteProfile = profile
          if (!initialSnapshotReady.get()) return@collect
          if (rawCandidatePool.isNotEmpty() || downloaded.isNotEmpty()) {
            val localBooks = downloaded.map { it.toBookItem() }
            if (localBooks.isNotEmpty()) {
              mergeIntoCandidatePool(null, localBooks)
            }
            rebuildSectionsFromPool(immediate = false)
          }
        }
    }
  }

  private fun observeConnectivityRestoration() {
    viewModelScope.launch(Dispatchers.Default) {
      var previousOnline: Boolean? = null
      isOnline.collect { nowOnline ->
        val wasOffline = previousOnline == false
        previousOnline = nowOnline
        if (!nowOnline) {
          _uiState.update { it.copy(isOfflineNotice = true) }
        } else {
          _uiState.update { it.copy(isOfflineNotice = false, errorMessage = null) }
          if (wasOffline && autoDiscoverOnInit) {
            onConnectivityRestored()
          }
        }
      }
    }
  }

  /**
   * Instant cold-start path: reads local Room data (cached discovery items, downloaded books,
   * and favorites) immediately with zero network wait so HomeScreen renders right away.
   */
  private suspend fun loadLocalHomeSnapshotSync(): Boolean =
    withContext(Dispatchers.Default) {
      val cachedEntities = runCatching { libraryDao.getCachedBooksOnce() }.getOrDefault(emptyList())
      val cachedBooks =
        cachedEntities.mapNotNull { runCatching { bookAdapter.fromJson(it.bookJson) }.getOrNull() }
      val localEntities = downloadRepo.downloadedBooks.first()
      cachedLocalEntities = localEntities
      val localBooks = localEntities.map { it.toBookItem() }
      val favEntities = collectionsRepo.favorites.first()
      val favBooks =
        favEntities.mapNotNull { fav ->
          runCatching { bookAdapter.fromJson(fav.bookJson) }.getOrNull()
        }
      val pool = (localBooks + favBooks + cachedBooks).distinctBy { it.dedupKey }
      synchronized(stateLock) {
        rawCandidatePool = (rawCandidatePool + pool).distinctBy { it.dedupKey }
      }
      val appPrefs = prefs.getCurrentAppPreferences()
      val queue = collectionsRepo.readingQueue.first()
      val recent = searchRepo.recentSearches.first()
      val dismissed = collectionsRepo.dismissedRecommendations.first().map { it.bookId }.toSet()
      val profile =
        UserTasteProfile.fromLocalData(
          downloaded = localEntities,
          favorites = favEntities,
          queue = queue,
          recentSearches = recent,
          preferredCategories = appPrefs.preferredCategories,
          appLanguageCode = appPrefs.appLanguage.code,
          dismissedIds = dismissed,
        )
      cachedTasteProfile = profile

      val basis =
        appPrefs.preferredCategories.firstOrNull()
          ?: localBooks.flatMap { it.subjects }.firstOrNull { it.isNotBlank() }

      if (pool.isNotEmpty()) {
        container.rememberBooks(pool)
        val ranked = RecommendationEngine.rankRecommendations(pool, profile, limit = 16)
        val sections = buildOrderedSections(rawCandidatePool, ranked, localEntities)
        _uiState.update {
          it.copy(
            isLoading = false,
            lastDiscoveryAtMs = maxOf(it.lastDiscoveryAtMs, appPrefs.lastHomeDiscoveryAt),
            recommendationBasis = basis,
            recommendedEntries = ranked,
            popularBooks = rawCandidatePool.sortedByDescending { b -> b.downloadCount ?: 0 }.take(12),
            freeBooks = rawCandidatePool.filter { b -> HomeCategoryClassifier.isStrictlyFreeBook(b, providerAccessMap) }.take(12),
            premiumBooks = rawCandidatePool.filter { b -> !b.isFree || b.tier == ProviderTier.PREMIUM }.take(12),
            recentlyAddedBooks = rawCandidatePool.take(12),
            sections = sections,
            errorMessage = null,
          )
        }
        true
      } else {
        _uiState.update {
          it.copy(
            isLoading = false,
            lastDiscoveryAtMs = maxOf(it.lastDiscoveryAtMs, appPrefs.lastHomeDiscoveryAt),
            sections = buildOrderedSections(emptyList(), emptyList(), localEntities),
            errorMessage = null,
          )
        }
        false
      }
    }

  private fun startWaveOneDiscoveryIfNeeded(hasLocal: Boolean, forceRefresh: Boolean) {
    val activeJob = waveDiscoveryJob
    if (!forceRefresh && activeJob != null && activeJob.isActive) return
    if (forceRefresh) {
      activeJob?.cancel()
    }
    waveDiscoveryJob =
      viewModelScope.launch(Dispatchers.Default) {
        discoveryMutex.withLock {
          val appPrefs = prefs.getCurrentAppPreferences()
          val lastAt =
            if (appPrefs.lastHomeDiscoveryAt > 0L) appPrefs.lastHomeDiscoveryAt
            else _uiState.value.lastDiscoveryAtMs
          val effectiveStaleMs =
            minOf(staleThresholdMs, appPrefs.searchCacheTtlMinutes.coerceAtLeast(1) * 60_000L)
          val isStale = (System.currentTimeMillis() - lastAt) >= effectiveStaleMs
          val shouldFetch = forceRefresh || !hasLocal || isStale || arePriorityShelvesSparse()
          if (!shouldFetch) return@withLock

          _uiState.update {
            it.copy(
              isLoading = !hasLocal,
              isBackgroundRefreshing = hasLocal,
              isOfflineNotice = false,
              errorMessage = null,
            )
          }

          runAutomaticWaveOne(forceRefresh = forceRefresh || isStale)
        }
      }
  }

  private suspend fun runAutomaticWaveOne(forceRefresh: Boolean) {
    val appPrefs = prefs.getCurrentAppPreferences()
    val localBooks = downloadRepo.downloadedBooks.first()
    val seedSubject =
      appPrefs.preferredCategories.firstOrNull()
        ?: localBooks.flatMap { it.subjects.split("|") }.firstOrNull { it.isNotBlank() }
    val matchingTasteCategory =
      seedSubject?.let { subject ->
        HomeCategoryId.ordered.firstOrNull { cat ->
          cat.isTopicFilterable &&
            (cat.name.contains(subject, ignoreCase = true) || cat.queryTerm.contains(subject, ignoreCase = true))
        }
      }

    coroutineScope {
      val priorityCategories =
        listOf(
          HomeCategoryId.RECENTLY_ADDED,
          HomeCategoryId.FREE_BOOKS,
          HomeCategoryId.MATHEMATICS,
          HomeCategoryId.PSYCHOLOGY,
          HomeCategoryId.CS_PROGRAMMING,
        )
      priorityCategories.forEach { catId ->
        launch {
          fetchCategoryWithRetry(catId = catId, page = 1, forceRefresh = forceRefresh)
        }
      }

      if (matchingTasteCategory != null && matchingTasteCategory !in priorityCategories) {
        launch {
          fetchCategoryWithRetry(
            catId = matchingTasteCategory,
            page = 1,
            forceRefresh = forceRefresh,
            overrideQueryTerm = seedSubject,
          )
        }
      }
    }

    val now = System.currentTimeMillis()
    if (rawCandidatePool.isNotEmpty()) {
      prefs.updateLastHomeDiscoveryAt(now)
    }
    rebuildSectionsFromPool(immediate = true)
    _uiState.update {
      it.copy(
        isLoading = false,
        isBackgroundRefreshing = false,
        lastDiscoveryAtMs = if (rawCandidatePool.isNotEmpty()) now else it.lastDiscoveryAtMs,
        recommendationBasis = seedSubject ?: it.recommendationBasis,
        isOfflineNotice = !isOnline.value,
      )
    }
  }

  /**
   * Called automatically when returning to the foreground (`ON_RESUME`).
   * Refreshes stale discovery shelves in the background while keeping cached books visible.
   */
  fun onForegroundResumed(bypassDebounceForTest: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!bypassDebounceForTest && (now - lastForegroundCheckAtMs) < 2_500L) return
    lastForegroundCheckAtMs = now
    if (!isOnline.value) {
      _uiState.update { it.copy(isOfflineNotice = true) }
      return
    }
    viewModelScope.launch(Dispatchers.Default) {
      val appPrefs = prefs.getCurrentAppPreferences()
      val lastAt =
        if (appPrefs.lastHomeDiscoveryAt > 0L) appPrefs.lastHomeDiscoveryAt
        else _uiState.value.lastDiscoveryAtMs
      val effectiveStaleMs =
        minOf(staleThresholdMs, appPrefs.searchCacheTtlMinutes.coerceAtLeast(1) * 60_000L)
      val isStale = (now - lastAt) >= effectiveStaleMs
      if (isStale || arePriorityShelvesSparse()) {
        startWaveOneDiscoveryIfNeeded(hasLocal = rawCandidatePool.isNotEmpty(), forceRefresh = isStale)
      }
    }
  }

  /**
   * Called automatically when connectivity returns (`offline -> online`).
   */
  fun onConnectivityRestored() {
    if (!isOnline.value) return
    _uiState.update { it.copy(isOfflineNotice = false, errorMessage = null) }
    startWaveOneDiscoveryIfNeeded(hasLocal = rawCandidatePool.isNotEmpty(), forceRefresh = true)
  }

  /**
   * Cancels non-essential scroll-initiated prefetches when the user leaves HomeScreen so background
   * fetches never accumulate across repeated Home <-> Reader navigation.
   */
  fun cancelScrollPrefetches() {
    lazyPrefetchJobs.entries.removeAll { (catId, job) ->
      if (job.isActive) {
        job.cancel()
        lazyLoadedCategories.remove(catId)
        loadingCategories.remove(catId)
      }
      true
    }
  }

  /**
   * Lazy shelf loader invoked when a category scrolls near the viewport or its pill is selected.
   * Uses bounded concurrency + smart 5–7 provider routing.
   */
  fun onCategoryVisible(categoryId: HomeCategoryId) {
    if (categoryId == HomeCategoryId.CONTINUE_READING) return
    if (!isOnline.value) return
    if (categoryId in lazyLoadedCategories || categoryId in loadingCategories) return
    val existingSection = _uiState.value.sections.firstOrNull { it.id == categoryId }
    if (existingSection != null && existingSection.books.size >= 4) {
      lazyLoadedCategories.add(categoryId)
      return
    }
    lazyLoadedCategories.add(categoryId)
    val job =
      lazyPrefetchScope.launch {
        try {
          fetchCategoryWithRetry(catId = categoryId, page = 1, forceRefresh = false)
        } catch (c: CancellationException) {
          lazyLoadedCategories.remove(categoryId)
          throw c
        } catch (_: Throwable) {
          lazyLoadedCategories.remove(categoryId)
          if (!rawCandidatePoolHasMatch(categoryId)) {
            categoryErrors[categoryId] = "Temporary library error — tap to retry."
          }
          rebuildSectionsFromPool(immediate = true)
        } finally {
          lazyPrefetchJobs.remove(categoryId)
        }
      }
    lazyPrefetchJobs[categoryId] = job
  }

  /**
   * Loads the next page for a horizontal shelf or "See All" dialog when scrolled near its end.
   */
  fun loadMoreForCategory(categoryId: HomeCategoryId) {
    if (categoryId == HomeCategoryId.CONTINUE_READING) return
    if (!isOnline.value) return
    if (categoryHasMore[categoryId] == false) return
    if (!loadingMoreCategories.add(categoryId)) return

    viewModelScope.launch(Dispatchers.Default) {
      try {
        val nextPage = (categoryPages[categoryId] ?: 1) + 1
        rebuildSectionsFromPool(immediate = false)
        val addedCount =
          fetchCategoryPage(
            catId = categoryId,
            page = nextPage,
            forceRefresh = true,
          )
        if (addedCount > 0) {
          categoryPages[categoryId] = nextPage
        } else {
          categoryHasMore[categoryId] = false
        }
      } catch (c: CancellationException) {
        throw c
      } catch (_: Throwable) {
        categoryErrors[categoryId] = "Temporary library error — tap to retry."
      } finally {
        loadingMoreCategories.remove(categoryId)
        rebuildSectionsFromPool(immediate = true)
      }
    }
  }

  /**
   * Manual / retry refresh of homepage discovery using bounded smart-routed queries.
   */
  fun refreshHome(forceRefresh: Boolean = true) {
    if (!isOnline.value) {
      viewModelScope.launch(Dispatchers.Default) {
        loadLocalHomeSnapshotSync()
        _uiState.update {
          it.copy(
            isLoading = false,
            isBackgroundRefreshing = false,
            isOfflineNotice = true,
            errorMessage =
              if (rawCandidatePool.isEmpty()) {
                "Offline — Connect to load live shelves or browse your downloaded library."
              } else {
                null
              },
          )
        }
      }
      return
    }
    waveDiscoveryJob?.cancel()
    startWaveOneDiscoveryIfNeeded(hasLocal = rawCandidatePool.isNotEmpty(), forceRefresh = forceRefresh)
  }

  /**
   * Explicitly loads books for a specific homepage category via a focused 5–7 source search.
   */
  fun discoverCategoryBooks(categoryId: HomeCategoryId) {
    if (categoryId.queryTerm.isBlank()) return
    if (!isOnline.value) {
      categoryErrors[categoryId] = "Offline — Connect to load live books for this category."
      viewModelScope.launch(Dispatchers.Default) { rebuildSectionsFromPool(immediate = true) }
      return
    }
    viewModelScope.launch(Dispatchers.Default) {
      try {
        categoryErrors.remove(categoryId)
        fetchCategoryWithRetry(catId = categoryId, page = 1, forceRefresh = true)
      } catch (c: CancellationException) {
        throw c
      } catch (_: Throwable) {
        categoryErrors[categoryId] = "Temporary library error — tap to retry."
        rebuildSectionsFromPool(immediate = true)
      }
    }
  }

  private suspend fun fetchCategoryWithRetry(
    catId: HomeCategoryId,
    page: Int,
    forceRefresh: Boolean,
    overrideQueryTerm: String? = null,
  ) {
    if (!loadingCategories.add(catId)) return
    lazyLoadedCategories.add(catId)
    categoryErrors.remove(catId)
    rebuildSectionsFromPool(immediate = false)
    try {
      var attempt = 0
      var succeeded = false
      while (attempt < 3 && !succeeded) {
        val online = isOnline.value
        if (!online && attempt > 0) break

        val streamResult =
          streamCategoryOnce(
            catId = catId,
            page = page,
            forceRefresh = forceRefresh || attempt > 0,
            overrideQueryTerm = overrideQueryTerm,
          )
        val hasProviderError =
          streamResult.lastResponse?.providerStatuses?.any { it.state == ProviderStatusState.ERROR } == true
        val gotOnlineBooks = streamResult.collectedCount > 0
        val hasLocalFallback = rawCandidatePoolHasMatch(catId)

        if (gotOnlineBooks || !hasProviderError || !online) {
          succeeded = true
          if (!gotOnlineBooks && !hasLocalFallback && !online) {
            categoryErrors[catId] = "Offline — Connect to load live books for this category."
          } else if (!gotOnlineBooks && !hasLocalFallback && hasProviderError) {
            categoryErrors[catId] = "Temporary library error — tap to retry."
          }
        } else {
          attempt++
          if (attempt < 3) {
            // Bounded exponential backoff: 300ms then 600ms
            delay(300L * (1L shl (attempt - 1)))
          } else if (!hasLocalFallback) {
            categoryErrors[catId] = "Temporary library error — tap to retry."
          }
        }
      }
    } finally {
      loadingCategories.remove(catId)
      rebuildSectionsFromPool(immediate = true)
    }
  }

  private suspend fun fetchCategoryPage(
    catId: HomeCategoryId,
    page: Int,
    forceRefresh: Boolean,
  ): Int {
    val beforeSize = synchronized(stateLock) { rawCandidatePool.size }
    val result = streamCategoryOnce(catId = catId, page = page, forceRefresh = forceRefresh)
    val afterSize = synchronized(stateLock) { rawCandidatePool.size }
    if (result.lastResponse?.hasMore == false) {
      categoryHasMore[catId] = false
    }
    return (afterSize - beforeSize).coerceAtLeast(result.newlyMergedCount)
  }

  private data class CategoryStreamOutcome(
    val lastResponse: UnifiedSearchResponse?,
    val collectedCount: Int,
    val newlyMergedCount: Int,
  )

  private suspend fun streamCategoryOnce(
    catId: HomeCategoryId,
    page: Int,
    forceRefresh: Boolean,
    overrideQueryTerm: String? = null,
  ): CategoryStreamOutcome {
    val term = overrideQueryTerm?.takeIf { it.isNotBlank() } ?: catId.queryTerm
    if (term.isBlank()) return CategoryStreamOutcome(null, 0, 0)
    val field = if (catId.isTopicFilterable) SearchField.SUBJECT else SearchField.ALL
    val appPrefs = withContext(Dispatchers.IO) { prefs.getCurrentAppPreferences() }
    val query = SearchQuery(query = term, field = field, tierScope = ProviderTier.FREE, page = page)

    var lastResp: UnifiedSearchResponse? = null
    var newlyMergedTotal = 0

    discoverySemaphore.withPermit {
      withContext(Dispatchers.IO) {
        discoverySearchRepo.searchStream(
          query = query,
          isOnline = isOnline.value,
          forceRefresh = forceRefresh,
          ttlMinutes = appPrefs.searchCacheTtlMinutes,
          searchAllLibraries = false,
          recordRecentSearch = false,
        ).collect { resp ->
          lastResp = resp
          categoryHasMore[catId] = resp.hasMore
          if (resp.books.isNotEmpty()) {
            val added = mergeIntoCandidatePool(catId, resp.books)
            newlyMergedTotal += added
            rebuildSectionsFromPool(immediate = !resp.isPartial)
          }
        }
      }
    }

    return CategoryStreamOutcome(
      lastResponse = lastResp,
      collectedCount = lastResp?.books?.size ?: 0,
      newlyMergedCount = newlyMergedTotal,
    )
  }

  private fun mergeIntoCandidatePool(
    originCategory: HomeCategoryId?,
    incoming: List<BookItem>,
  ): Int {
    if (incoming.isEmpty()) return 0
    if (originCategory != null) {
      incoming.forEach { book ->
        categoryOrigins.getOrPut(book.dedupKey) { ConcurrentHashMap.newKeySet() }.add(originCategory)
      }
    }
    var added = 0
    val snapshot: List<BookItem>
    synchronized(stateLock) {
      val existingByKey = LinkedHashMap<String, BookItem>(rawCandidatePool.size + incoming.size)
      rawCandidatePool.forEach { existingByKey[it.dedupKey] = it }
      incoming.forEach { book ->
        val prev = existingByKey[book.dedupKey]
        if (prev == null) {
          existingByKey[book.dedupKey] = book
          added++
        } else {
          // Preserve richer metadata when a duplicate comes in from another provider
          val mergedSubjects = (prev.subjects + book.subjects).distinct()
          val richer =
            prev.copy(
              coverUrl = prev.coverUrl ?: book.coverUrl,
              description = prev.description ?: book.description,
              subjects = mergedSubjects,
              downloadCount = maxOf(prev.downloadCount ?: 0, book.downloadCount ?: 0).takeIf { it > 0 },
              additionalSources = (prev.additionalSources + book.providerName).distinct(),
            )
          existingByKey[book.dedupKey] = richer
        }
      }
      snapshot = existingByKey.values.toList()
      rawCandidatePool = snapshot
    }
    container.rememberBooks(incoming)
    return added
  }

  private fun rawCandidatePoolHasMatch(categoryId: HomeCategoryId): Boolean {
    val snapshot = synchronized(stateLock) { rawCandidatePool }
    return snapshot.any { book ->
      HomeCategoryClassifier.matchesCategory(book, categoryId, providerAccessMap) ||
        categoryId in (categoryOrigins[book.dedupKey].orEmpty())
    }
  }

  private fun arePriorityShelvesSparse(): Boolean {
    val sections = _uiState.value.sections
    val priorityIds =
      setOf(
        HomeCategoryId.RECENTLY_ADDED,
        HomeCategoryId.FREE_BOOKS,
        HomeCategoryId.MATHEMATICS,
        HomeCategoryId.PSYCHOLOGY,
        HomeCategoryId.CS_PROGRAMMING,
      )
    return sections.count { it.id in priorityIds && it.books.isEmpty() } >= 3
  }

  fun selectCategoryFilter(categoryId: HomeCategoryId?) {
    val next = if (_uiState.value.activeCategoryFilter == categoryId) null else categoryId
    _uiState.update { it.copy(activeCategoryFilter = next) }
    if (next != null) {
      onCategoryVisible(next)
    }
  }

  fun selectIslamicSubcategory(subcategory: IslamicSubcategory) {
    val next =
      if (_uiState.value.selectedIslamicSubcategory == subcategory) IslamicSubcategory.ALL
      else subcategory
    _uiState.update { it.copy(selectedIslamicSubcategory = next) }
    if (next != IslamicSubcategory.ALL && isOnline.value) {
      val currentIslamic =
        _uiState.value.sections.firstOrNull { it.id == HomeCategoryId.ISLAMIC_STUDIES }?.books.orEmpty()
      val hasMatching = currentIslamic.any { next in HomeCategoryClassifier.classifyIslamicSubcategories(it) }
      if (!hasMatching) {
        viewModelScope.launch(Dispatchers.Default) {
          fetchCategoryWithRetry(
            catId = HomeCategoryId.ISLAMIC_STUDIES,
            page = 1,
            forceRefresh = false,
            overrideQueryTerm = next.sampleQuery,
          )
        }
      }
    }
  }

  fun openSeeAll(categoryId: HomeCategoryId) {
    _uiState.update { it.copy(selectedSeeAllCategory = categoryId) }
    onCategoryVisible(categoryId)
  }

  fun closeSeeAll() {
    _uiState.update { it.copy(selectedSeeAllCategory = null) }
  }

  private suspend fun rebuildSectionsFromPool(immediate: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!immediate && (now - lastRebuildAtMs) < 90L) {
      rebuildPending.set(true)
      if (throttledRebuildJob?.isActive != true) {
        throttledRebuildJob =
          viewModelScope.launch(Dispatchers.Default) {
            delay(90L)
            if (rebuildPending.getAndSet(false)) {
              executeRebuildFromPool()
            }
          }
      }
      return
    }
    rebuildPending.set(false)
    executeRebuildFromPool()
  }

  private suspend fun executeRebuildFromPool() {
    withContext(Dispatchers.Default) {
      rebuildMutex.withLock {
        lastRebuildAtMs = System.currentTimeMillis()
        val pool = synchronized(stateLock) { rawCandidatePool }
        val localEntities = cachedLocalEntities
        val profile = cachedTasteProfile
        val updatedRecs = RecommendationEngine.rankRecommendations(pool, profile, limit = 16)
        val sections =
          buildOrderedSections(
            pool = pool,
            recommendedEntries = updatedRecs,
            localEntities = localEntities,
          )
        _uiState.update {
          it.copy(
            loadingCategoryId = loadingCategories.firstOrNull(),
            recommendedEntries = updatedRecs,
            freeBooks =
              pool.filter { b -> HomeCategoryClassifier.isStrictlyFreeBook(b, providerAccessMap) }
                .take(12),
            popularBooks = pool.sortedByDescending { b -> b.downloadCount ?: 0 }.take(12),
            recentlyAddedBooks = pool.take(12),
            sections = sections,
          )
        }
      }
    }
  }

  /**
   * Allocates unique books across the 14 discovery categories (`2..15`) so no book is duplicated
   * across different shelves on HomeScreen. `CONTINUE_READING` remains dedicated to local reading progress.
   */
  private fun buildOrderedSections(
    pool: List<BookItem>,
    recommendedEntries: List<RecommendedBookEntry>,
    localEntities: List<DownloadedBookEntity>,
  ): List<HomeCategorySection> {
    val readingBooks =
      localEntities
        .filter { book ->
          !book.hideFromReadingNow &&
            (book.lastReadAt > 0L || book.progressPercent > 0f || book.statusEnum == ReadingStatus.READING_NOW)
        }
        .sortedByDescending { maxOf(it.lastReadAt, it.downloadedAt) }
        .map { it.toBookItem() }

    // Pre-classify each book ONCE per rebuild to avoid O(N * Categories) normalizations & regex passes.
    val classificationByKey = HashMap<String, HomeCategoryClassifier.BookClassification>(pool.size)
    val strictlyFreeKeys = HashSet<String>(pool.size)
    for (book in pool) {
      val key = book.dedupKey
      classificationByKey[key] = HomeCategoryClassifier.classifyBook(book)
      if (HomeCategoryClassifier.isStrictlyFreeBook(book, providerAccessMap)) {
        strictlyFreeKeys.add(key)
      }
    }

    val claimedKeys = HashSet<String>(pool.size)
    val allocatedByCat = HashMap<HomeCategoryId, List<BookItem>>()

    // Pass 1: Topic/Subject categories (4..13) claim subject-matched books first
    val subjectCategories = HomeCategoryId.ordered.filter { it.isTopicFilterable }
    for (catId in subjectCategories) {
      val pageCap = (categoryPages[catId] ?: 1) * 20
      val directMatches =
        pool.filter { book ->
          val key = book.dedupKey
          if (key in claimedKeys) return@filter false
          val topics = classificationByKey[key]?.matchedTopics.orEmpty()
          val origins = categoryOrigins[key].orEmpty()
          catId in topics || catId in origins
        }.sortedByDescending { book ->
          val key = book.dedupKey
          var score = 0
          val origins = categoryOrigins[key].orEmpty()
          val topics = classificationByKey[key]?.matchedTopics.orEmpty()
          if (catId in origins) score += 20
          if (catId in topics) score += 10
          score += (book.downloadCount ?: 0).coerceAtMost(5)
          score
        }.distinctBy { it.dedupKey }.take(pageCap)

      directMatches.forEach { claimedKeys.add(it.dedupKey) }
      allocatedByCat[catId] = directMatches
    }

    // Pass 2: Discovery aggregate shelves (Free Books, Recently Added, Popular Academic, Recommended)
    val freeCap = (categoryPages[HomeCategoryId.FREE_BOOKS] ?: 1) * 20
    val freeBooks =
      pool.filter { book ->
        val key = book.dedupKey
        key !in claimedKeys && key in strictlyFreeKeys
      }.sortedByDescending { book ->
        val origins = categoryOrigins[book.dedupKey].orEmpty()
        (if (HomeCategoryId.FREE_BOOKS in origins) 100 else 0) + (book.downloadCount ?: 0).coerceAtMost(20)
      }.distinctBy { it.dedupKey }.take(freeCap)
    freeBooks.forEach { claimedKeys.add(it.dedupKey) }
    allocatedByCat[HomeCategoryId.FREE_BOOKS] = freeBooks

    val recentCap = (categoryPages[HomeCategoryId.RECENTLY_ADDED] ?: 1) * 20
    val recentBooks =
      pool.filter { book ->
        book.dedupKey !in claimedKeys
      }.sortedByDescending { book ->
        val origins = categoryOrigins[book.dedupKey].orEmpty()
        (if (HomeCategoryId.RECENTLY_ADDED in origins) 10_000 else 0) + (book.publishedYearInt ?: 0)
      }.distinctBy { it.dedupKey }.take(recentCap)
    recentBooks.forEach { claimedKeys.add(it.dedupKey) }
    allocatedByCat[HomeCategoryId.RECENTLY_ADDED] = recentBooks

    val academicCap = (categoryPages[HomeCategoryId.POPULAR_ACADEMIC] ?: 1) * 20
    val popularAcademic =
      pool.filter { book ->
        val key = book.dedupKey
        key !in claimedKeys && (classificationByKey[key]?.isAcademicPopular == true)
      }.sortedByDescending { it.downloadCount ?: 0 }
        .distinctBy { it.dedupKey }
        .take(academicCap)
    popularAcademic.forEach { claimedKeys.add(it.dedupKey) }
    allocatedByCat[HomeCategoryId.POPULAR_ACADEMIC] = popularAcademic

    val recCap = (categoryPages[HomeCategoryId.RECOMMENDED_BOOKS] ?: 1) * 20
    val uniqueRecEntries =
      recommendedEntries.filter { it.book.dedupKey !in claimedKeys }.take(recCap)
    val recBooks =
      if (uniqueRecEntries.isNotEmpty()) {
        uniqueRecEntries.map { it.book }
      } else {
        pool.filter { it.dedupKey !in claimedKeys }.take(recCap)
      }
    recBooks.forEach { claimedKeys.add(it.dedupKey) }
    allocatedByCat[HomeCategoryId.RECOMMENDED_BOOKS] = recBooks

    return HomeCategoryId.ordered.map { catId ->
      val sectionBooks =
        if (catId == HomeCategoryId.CONTINUE_READING) readingBooks
        else allocatedByCat[catId].orEmpty()

      HomeCategorySection(
        id = catId,
        books = sectionBooks,
        recommendedEntries =
          if (catId == HomeCategoryId.RECOMMENDED_BOOKS) uniqueRecEntries else emptyList(),
        isLoading = catId in loadingCategories,
        isLoadingMore = catId in loadingMoreCategories,
        hasMore = categoryHasMore[catId] ?: true,
        currentPage = categoryPages[catId] ?: 1,
        errorMessage = categoryErrors[catId],
      )
    }
  }

  fun removeFromReadingNow(bookId: String) {
    viewModelScope.launch(Dispatchers.Default) {
      readerRepo.removeFromReadingNow(bookId)
    }
  }

  fun dismissRecommendation(bookId: String) {
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.dismissRecommendation(bookId)
    }
  }

  fun toggleFavorite(book: BookItem) {
    viewModelScope.launch(Dispatchers.Default) { collectionsRepo.toggleFavorite(book) }
  }

  fun rememberBook(book: BookItem) = container.rememberBook(book)

  class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      HomeViewModel(container) as T
  }
}
