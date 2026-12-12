package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.filter.ContentClassificationResult
import com.example.core.filter.ContentFilterCandidate
import com.example.core.filter.IslamicContentFilter
import com.example.core.filter.IslamicContentFilterConfig
import com.example.core.model.BookCategories
import com.example.core.model.BookCategory
import com.example.core.model.BookIdentityHelper
import com.example.core.model.BookItem
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchField
import com.example.core.model.SearchQuery
import com.example.core.model.SourceAccessType
import com.example.core.model.UnifiedSearchResponse
import com.example.core.network.CoverUrlHelper
import com.example.core.recommendation.DynamicHomeShelf
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.HomeCategoryId
import com.example.core.recommendation.HomeDiscoveryBundle
import com.example.core.recommendation.IslamicSubcategory
import com.example.core.recommendation.RecommendationEngine
import com.example.core.recommendation.RecommendedBookEntry
import com.example.core.recommendation.UserTasteProfile
import com.example.data.local.AppPreferences
import com.example.data.local.DismissedRecommendationEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FavoriteBookEntity
import com.example.data.local.PersonalizationSignalsSnapshot
import com.example.data.local.ReadingQueueEntity
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.ReadingStatus
import com.example.data.local.RecentSearchEntity
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.toBookItem
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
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
  val topInterestLabel: String? = null,
  val recommendedEntries: List<RecommendedBookEntry> = emptyList(),
  val dynamicDiscoveryShelves: List<DynamicHomeShelf> = emptyList(),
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
  val filterConfig: IslamicContentFilterConfig = IslamicContentFilterConfig.DEFAULT,
  val hiddenFilteredBooks: List<ContentFilterCandidate> = emptyList(),
  val hiddenFilteredCount: Int = 0,
  val markedRestrictedBookIds: Set<String> = emptySet(),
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
    VerifiedSourceRegistry.restrictedAccessOverrides

  private val _uiState = MutableStateFlow(HomeUiState())
  val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

  private val stateLock = Any()
  private val maxCandidatePoolSize = 600
  private val dedupKeyByBookId = HashMap<String, String>(256)
  private val candidatePoolByKey: LinkedHashMap<String, BookItem> =
    object : LinkedHashMap<String, BookItem>(256, 0.75f, false) {
      override fun removeEldestEntry(
        eldest: MutableMap.MutableEntry<String, BookItem>,
      ): Boolean {
        val shouldRemove = size > maxCandidatePoolSize
        if (shouldRemove) {
          dedupKeyByBookId.remove(eldest.value.id, eldest.key)
        }
        return shouldRemove
      }
    }
  @Volatile private var poolSnapshotList: List<BookItem> = emptyList()
  private val poolVersion = AtomicLong(0L)
  private val categoryOrigins = ConcurrentHashMap<String, MutableSet<HomeCategoryId>>()
  private val categoryPages = ConcurrentHashMap<HomeCategoryId, Int>()
  private val categoryHasMore = ConcurrentHashMap<HomeCategoryId, Boolean>()
  private val categoryErrors = ConcurrentHashMap<HomeCategoryId, String>()
  private val loadingCategories = ConcurrentHashMap.newKeySet<HomeCategoryId>()
  private val loadingMoreCategories = ConcurrentHashMap.newKeySet<HomeCategoryId>()
  private val lazyLoadedCategories = ConcurrentHashMap.newKeySet<HomeCategoryId>()

  // Bound concurrent category queries so Home never blasts all sources at once.
  private val discoverySemaphore = Semaphore(2)
  private val discoveryMutex = Mutex()
  private val rebuildMutex = Mutex()
  private val initialSnapshotReady = AtomicBoolean(false)
  private val rebuildPending = AtomicBoolean(false)
  private var lastRebuildAtMs: Long = 0L
  private var lastRebuildSignature: RebuildSignature? = null
  private var throttledRebuildJob: Job? = null
  private var waveDiscoveryJob: Job? = null
  private val lazyPrefetchParentJob = SupervisorJob(viewModelScope.coroutineContext[Job])
  private val lazyPrefetchScope = CoroutineScope(lazyPrefetchParentJob + Dispatchers.Default)
  private val lazyPrefetchJobs = ConcurrentHashMap<HomeCategoryId, Job>()
  private var lastForegroundCheckAtMs: Long = 0L

  @Volatile private var cachedLocalEntities: List<DownloadedBookEntity> = emptyList()
  @Volatile private var cachedTasteProfile: UserTasteProfile = UserTasteProfile()
  @Volatile private var cachedFilterConfig: IslamicContentFilterConfig = IslamicContentFilterConfig.DEFAULT
  @Volatile private var preparedNextLaunchSeed: Long? = null
  private val dismissedBooksById = ConcurrentHashMap<String, BookItem>()

  private data class RebuildSignature(
    val poolVersion: Long,
    val localEntitiesCount: Int,
    val localProgressSig: Long,
    val profile: UserTasteProfile,
    val filterConfig: IslamicContentFilterConfig,
    val loadingCategoriesSnapshot: Set<HomeCategoryId>,
    val loadingMoreSnapshot: Set<HomeCategoryId>,
    val errorsHash: Int,
    val pagesHash: Int,
    val hasMoreHash: Int,
  )

  private data class FeaturedShelves(
    val popular: List<BookItem>,
    val free: List<BookItem>,
    val premium: List<BookItem>,
    val recent: List<BookItem>,
  )

  val isOnline: StateFlow<Boolean> = container.connectivityObserver.isOnline
  val appPreferences: StateFlow<AppPreferences> =
    prefs.appPreferences.stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

  val readingNowBooks: StateFlow<List<DownloadedBookEntity>> =
    combine(
      downloadRepo.downloadedBooks,
      prefs.appPreferences.map { it.toIslamicFilterConfig() }.distinctUntilChanged(),
    ) { list, filterConfig ->
      list
        .filter { book ->
          !book.hideFromReadingNow &&
            (book.lastReadAt > 0L || book.progressPercent > 0f || book.statusEnum == ReadingStatus.READING_NOW) &&
            !IslamicContentFilter.classifyDownloaded(book, filterConfig).shouldHideInDiscovery(filterConfig)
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
        if (sessions.isEmpty()) return@map 0
        val startOfDay =
          java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
          }.timeInMillis
        (sessions.filter { it.startedAt >= startOfDay }.sumOf { it.durationSeconds } / 60)
      }
      .distinctUntilChanged()
      .stateIn(stateFlowScope, SharingStarted.WhileSubscribed(5000), 0)

  val categories: List<BookCategory> = BookCategories.defaults

  init {
    observeConnectivityRestoration()
    viewModelScope.launch(Dispatchers.Default) {
      val hasLocal = loadLocalHomeSnapshotSync()
      initialSnapshotReady.set(true)
      observeRecommendationRebuilds()
      if (autoDiscoverOnInit) {
        delay(120L)
        if (isOnline.value) {
          startWaveOneDiscoveryIfNeeded(hasLocal = hasLocal, forceRefresh = false)
        } else {
          _uiState.update { it.copy(isOfflineNotice = true) }
        }
      }
    }
  }

  private data class CoreHomeSignals(
    val dismissed: List<DismissedRecommendationEntity>,
    val favs: List<FavoriteBookEntity>,
    val appPrefs: AppPreferences,
    val downloaded: List<DownloadedBookEntity>,
    val queue: List<ReadingQueueEntity>,
  )

  private data class BehaviorHomeSignals(
    val sessions: List<ReadingSessionEntity>,
    val searches: List<RecentSearchEntity>,
    val personalization: PersonalizationSignalsSnapshot,
  )

  private fun buildKnownBooksLookup(extraBooks: List<BookItem> = emptyList()): Map<String, BookItem> {
    val poolSnap = poolSnapshotList
    val map = HashMap<String, BookItem>(poolSnap.size + dismissedBooksById.size + extraBooks.size + 16)
    container.getAllRememberedBooks().forEach { map[it.id] = it }
    poolSnap.forEach { map[it.id] = it }
    dismissedBooksById.forEach { (id, book) -> map[id] = book }
    extraBooks.forEach { map[it.id] = it }
    return map
  }

  @OptIn(FlowPreview::class)
  private fun observeRecommendationRebuilds() {
    viewModelScope.launch(Dispatchers.Default) {
      val coreFlow =
        combine(
          collectionsRepo.dismissedRecommendations,
          collectionsRepo.favorites,
          prefs.appPreferences,
          downloadRepo.downloadedBooks,
          collectionsRepo.readingQueue,
        ) { dismissed, favs, appPrefs, downloaded, queue ->
          CoreHomeSignals(dismissed, favs, appPrefs, downloaded, queue)
        }
      val behaviorFlow =
        combine(
          collectionsRepo.readingSessions,
          searchRepo.recentSearches,
          prefs.personalizationSignals,
        ) { sessions, searches, personalization ->
          BehaviorHomeSignals(sessions, searches, personalization)
        }

      combine(coreFlow, behaviorFlow) { core, behavior ->
        val nextSeed = preparedNextLaunchSeed
        val effectiveSeed =
          if (nextSeed != null && behavior.personalization.sessionSeed == nextSeed) {
            cachedTasteProfile.sessionSeed
          } else {
            behavior.personalization.sessionSeed
          }
        val profile =
          UserTasteProfile.fromLocalData(
            downloaded = core.downloaded,
            favorites = core.favs,
            queue = core.queue,
            recentSearches = behavior.searches,
            preferredCategories = core.appPrefs.preferredCategories,
            appLanguageCode = core.appPrefs.appLanguage.code,
            dismissedIds = core.dismissed.map { it.bookId }.toSet(),
            readingSessions = behavior.sessions,
            bookViews = behavior.personalization.bookViews,
            exploredCategories = behavior.personalization.exploredCategories,
            dismissedEntries = core.dismissed,
            knownBooksById = buildKnownBooksLookup(core.downloaded.map { it.toBookItem() }),
            sessionSeed = effectiveSeed,
            recentlyShownKeys = behavior.personalization.recentlyShownKeys,
          )
        Triple(profile, core.downloaded, core.appPrefs)
      }
        .debounce(80L)
        .collect { (profile, downloaded, appPrefs) ->
          val nextFilterConfig = appPrefs.toIslamicFilterConfig()
          val filterChanged = nextFilterConfig != cachedFilterConfig
          val unchanged =
            downloaded == cachedLocalEntities &&
              profile == cachedTasteProfile &&
              !filterChanged
          cachedLocalEntities = downloaded
          cachedTasteProfile = profile
          cachedFilterConfig = nextFilterConfig
          if (!initialSnapshotReady.get()) return@collect
          if (unchanged) return@collect
          if (poolSnapshotList.isNotEmpty() || downloaded.isNotEmpty()) {
            val localBooks = downloaded.map { it.toBookItem() }
            if (localBooks.isNotEmpty()) {
              mergeIntoCandidatePool(null, localBooks)
            }
            rebuildSectionsFromPool(immediate = filterChanged)
          } else if (filterChanged) {
            _uiState.update { it.copy(filterConfig = nextFilterConfig) }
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
   * and favorites) concurrently on Dispatchers.IO with zero network wait and zero lock contention.
   */
  private suspend fun loadLocalHomeSnapshotSync(): Boolean =
    withContext(Dispatchers.Default) {
      val snapshotInputs =
        coroutineScope {
          val cachedDeferred = async(Dispatchers.IO) { runCatching { libraryDao.getCachedBooksOnce() }.getOrDefault(emptyList()) }
          val localDeferred = async(Dispatchers.IO) { downloadRepo.downloadedBooks.first() }
          val favDeferred = async(Dispatchers.IO) { collectionsRepo.favorites.first() }
          val prefsDeferred = async(Dispatchers.IO) { prefs.getCurrentAppPreferences() }
          val queueDeferred = async(Dispatchers.IO) { collectionsRepo.readingQueue.first() }
          val recentDeferred = async(Dispatchers.IO) { searchRepo.recentSearches.first() }
          val sessionsDeferred = async(Dispatchers.IO) { collectionsRepo.readingSessions.first() }
          val dismissedDeferred = async(Dispatchers.IO) { collectionsRepo.dismissedRecommendations.first() }
          val signalsDeferred = async(Dispatchers.IO) { prefs.getCurrentPersonalizationSignals() }

          SnapshotInputs(
            cachedEntities = cachedDeferred.await(),
            localEntities = localDeferred.await(),
            favEntities = favDeferred.await(),
            appPrefs = prefsDeferred.await(),
            queue = queueDeferred.await(),
            recent = recentDeferred.await(),
            sessions = sessionsDeferred.await(),
            dismissedEntries = dismissedDeferred.await(),
            signals = signalsDeferred.await(),
          )
        }

      val localEntities = snapshotInputs.localEntities
      cachedLocalEntities = localEntities
      val localBooks = localEntities.map { it.toBookItem() }
      val favBooks =
        snapshotInputs.favEntities.mapNotNull { fav ->
          runCatching { bookAdapter.fromJson(fav.bookJson) }.getOrNull()
        }
      val cachedBooks =
        snapshotInputs.cachedEntities.mapNotNull {
          runCatching { bookAdapter.fromJson(it.bookJson) }.getOrNull()
        }

      val preparedIncoming =
        buildList(localBooks.size + favBooks.size + cachedBooks.size) {
          addAll(prepareBooksForPool(localBooks))
          addAll(prepareBooksForPool(favBooks))
          addAll(prepareBooksForPool(cachedBooks))
        }

      val pool: List<BookItem>
      synchronized(stateLock) {
        preparedIncoming.forEach { mergePreparedBookIntoPoolLocked(it) }
        pool = candidatePoolByKey.values.toList()
        poolSnapshotList = pool
        poolVersion.incrementAndGet()
      }

      val dismissed = snapshotInputs.dismissedEntries.map { it.bookId }.toSet()
      val profile =
        UserTasteProfile.fromLocalData(
          downloaded = localEntities,
          favorites = snapshotInputs.favEntities,
          queue = snapshotInputs.queue,
          recentSearches = snapshotInputs.recent,
          preferredCategories = snapshotInputs.appPrefs.preferredCategories,
          appLanguageCode = snapshotInputs.appPrefs.appLanguage.code,
          dismissedIds = dismissed,
          readingSessions = snapshotInputs.sessions,
          bookViews = snapshotInputs.signals.bookViews,
          exploredCategories = snapshotInputs.signals.exploredCategories,
          dismissedEntries = snapshotInputs.dismissedEntries,
          knownBooksById = buildKnownBooksLookup(localBooks + favBooks),
          sessionSeed = snapshotInputs.signals.sessionSeed,
          recentlyShownKeys = snapshotInputs.signals.recentlyShownKeys,
        )
      val filterConfig = snapshotInputs.appPrefs.toIslamicFilterConfig()
      cachedTasteProfile = profile
      cachedFilterConfig = filterConfig

      val basis =
        snapshotInputs.appPrefs.preferredCategories.firstOrNull()
          ?: localBooks.flatMap { it.subjects }.firstOrNull { it.isNotBlank() }

      if (pool.isNotEmpty()) {
        val allocation =
          rebuildMutex.withLock {
            val filtered = applyHomeContentFilter(pool, localEntities, filterConfig)
            val builtAllocation = buildHomeAllocation(filtered.visiblePool, profile, filtered.visibleLocalEntities)
            val featured = computeFeaturedShelves(filtered.visiblePool)
            _uiState.update {
              it.copy(
                isLoading = false,
                lastDiscoveryAtMs = maxOf(it.lastDiscoveryAtMs, snapshotInputs.appPrefs.lastHomeDiscoveryAt),
                recommendationBasis = basis ?: builtAllocation.topInterestLabel,
                topInterestLabel = builtAllocation.topInterestLabel,
                recommendedEntries = builtAllocation.recommendedEntries,
                dynamicDiscoveryShelves = builtAllocation.dynamicShelves,
                popularBooks = featured.popular,
                freeBooks = featured.free,
                premiumBooks = featured.premium,
                recentlyAddedBooks = featured.recent,
                sections = builtAllocation.sections,
                filterConfig = filterConfig,
                hiddenFilteredBooks = filtered.reviewCandidates,
                hiddenFilteredCount = filtered.hiddenCount,
                markedRestrictedBookIds = filtered.markedBookIds,
                errorMessage = null,
              )
            }
            lastRebuildAtMs = System.currentTimeMillis()
            lastRebuildSignature = currentRebuildSignature(localEntities, profile, filterConfig)
            builtAllocation
          }
        container.rememberBooks(pool)
        if (autoDiscoverOnInit) {
          val shownKeys =
            allocation.dynamicShelves
              .flatMap { shelf -> shelf.entries.map { entry -> RecommendationEngine.canonicalWorkKey(entry.book) } }
              .toSet()
          viewModelScope.launch(Dispatchers.IO) {
            preparedNextLaunchSeed = snapshotInputs.signals.sessionSeed + 1L
            prefs.advanceHomeSessionSeed()
            if (shownKeys.isNotEmpty()) {
              prefs.updateRecentlyShownBookKeys(shownKeys)
            }
          }
        }
        true
      } else {
        rebuildMutex.withLock {
          val emptyAllocation = buildHomeAllocation(emptyList(), profile, localEntities)
          _uiState.update {
            it.copy(
              isLoading = false,
              lastDiscoveryAtMs = maxOf(it.lastDiscoveryAtMs, snapshotInputs.appPrefs.lastHomeDiscoveryAt),
              dynamicDiscoveryShelves = emptyList(),
              sections = emptyAllocation.sections,
              filterConfig = filterConfig,
              errorMessage = null,
            )
          }
          lastRebuildAtMs = System.currentTimeMillis()
          lastRebuildSignature = currentRebuildSignature(localEntities, profile, filterConfig)
        }
        false
      }
    }

  private data class SnapshotInputs(
    val cachedEntities: List<com.example.data.local.CachedBookEntity>,
    val localEntities: List<DownloadedBookEntity>,
    val favEntities: List<FavoriteBookEntity>,
    val appPrefs: AppPreferences,
    val queue: List<ReadingQueueEntity>,
    val recent: List<RecentSearchEntity>,
    val sessions: List<ReadingSessionEntity>,
    val dismissedEntries: List<DismissedRecommendationEntity>,
    val signals: PersonalizationSignalsSnapshot,
  )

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
        HomeCategoryId.topicFilterable.firstOrNull { cat ->
          cat.name.contains(subject, ignoreCase = true) || cat.queryTerm.contains(subject, ignoreCase = true)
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
    if (poolSnapshotList.isNotEmpty()) {
      prefs.updateLastHomeDiscoveryAt(now)
    }
    rebuildSectionsFromPool(immediate = true)
    _uiState.update {
      it.copy(
        isLoading = false,
        isBackgroundRefreshing = false,
        lastDiscoveryAtMs = if (poolSnapshotList.isNotEmpty()) now else it.lastDiscoveryAtMs,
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
        startWaveOneDiscoveryIfNeeded(hasLocal = poolSnapshotList.isNotEmpty(), forceRefresh = isStale)
      }
    }
  }

  /**
   * Called automatically when connectivity returns (`offline -> online`).
   */
  fun onConnectivityRestored() {
    if (!isOnline.value) return
    _uiState.update { it.copy(isOfflineNotice = false, errorMessage = null) }
    startWaveOneDiscoveryIfNeeded(hasLocal = poolSnapshotList.isNotEmpty(), forceRefresh = true)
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
          container.awaitIfUserSearchActive(maxWaitMs = 300L)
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
    if (forceRefresh) {
      viewModelScope.launch(Dispatchers.IO) {
        preparedNextLaunchSeed = null
        prefs.advanceHomeSessionSeed()
      }
    }
    if (!isOnline.value) {
      viewModelScope.launch(Dispatchers.Default) {
        loadLocalHomeSnapshotSync()
        _uiState.update {
          it.copy(
            isLoading = false,
            isBackgroundRefreshing = false,
            isOfflineNotice = true,
            errorMessage =
              if (poolSnapshotList.isEmpty()) {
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
    startWaveOneDiscoveryIfNeeded(hasLocal = poolSnapshotList.isNotEmpty(), forceRefresh = forceRefresh)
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
    val beforeSize = poolSnapshotList.size
    val result = streamCategoryOnce(catId = catId, page = page, forceRefresh = forceRefresh)
    val afterSize = poolSnapshotList.size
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
    container.awaitIfUserSearchActive(maxWaitMs = 300L)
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

  private fun prepareBooksForPool(incoming: List<BookItem>): List<BookItem> {
    if (incoming.isEmpty()) return emptyList()
    val prepared = ArrayList<BookItem>(incoming.size)
    for (book in incoming) {
      // Touch dedupKey once outside lock and normalize cover URL before acquiring stateLock.
      book.dedupKey
      val normalizedCover = CoverUrlHelper.normalizeCoverUrl(book.coverUrl)
      prepared.add(if (normalizedCover == book.coverUrl) book else book.copy(coverUrl = normalizedCover))
    }
    return prepared
  }

  private fun mergeIntoCandidatePool(
    originCategory: HomeCategoryId?,
    incoming: List<BookItem>,
  ): Int {
    if (incoming.isEmpty()) return 0
    val prepared = prepareBooksForPool(incoming)
    if (originCategory != null) {
      prepared.forEach { book ->
        categoryOrigins.getOrPut(book.dedupKey) { ConcurrentHashMap.newKeySet() }.add(originCategory)
      }
    }
    var added = 0
    var changed = false
    synchronized(stateLock) {
      for (book in prepared) {
        val result = mergePreparedBookIntoPoolLocked(book)
        if (result == PoolMergeOutcome.ADDED) {
          added++
          changed = true
        } else if (result == PoolMergeOutcome.UPDATED) {
          changed = true
        }
      }
      if (changed) {
        poolSnapshotList = candidatePoolByKey.values.toList()
        poolVersion.incrementAndGet()
      }
    }
    container.rememberBooks(prepared)
    return added
  }

  private enum class PoolMergeOutcome {
    UNCHANGED,
    ADDED,
    UPDATED,
  }

  private fun mergePreparedBookIntoPoolLocked(incomingBook: BookItem): PoolMergeOutcome {
    var book = incomingBook
    var key = book.dedupKey
    val existingDedupForId = dedupKeyByBookId[book.id]
    if (existingDedupForId != null && existingDedupForId != key) {
      val existingById = candidatePoolByKey[existingDedupForId]
      if (existingById != null) {
        val sameItemOrLocalRefresh =
          existingById.providerId == book.providerId &&
            (BookIdentityHelper.areSameSourceItem(existingById, book) ||
              BookItem.normalizeForDedup(existingById.title) == BookItem.normalizeForDedup(book.title))
        if (sameItemOrLocalRefresh) {
          key = existingDedupForId
          categoryOrigins[existingDedupForId]?.let { existingOrigins ->
            categoryOrigins[book.dedupKey]?.let { existingOrigins.addAll(it) }
          }
        } else {
          // Different work/edition colliding on book.id — assign deterministic composite edition ID
          val disambiguated = BookIdentityHelper.disambiguateId(book, dedupKeyByBookId.keys)
          book = book.copy(id = disambiguated)
        }
      } else {
        dedupKeyByBookId.remove(book.id)
      }
    }

    val prev = candidatePoolByKey[key]
    if (prev == null) {
      candidatePoolByKey[key] = book
      dedupKeyByBookId[book.id] = key
      return PoolMergeOutcome.ADDED
    }

    val bestCoverUrl = CoverUrlHelper.selectBestCoverUrl(listOf(prev.coverUrl, book.coverUrl))
    val mergedDownloads =
      if (book.downloadOptions.isEmpty()) prev.downloadOptions
      else (prev.downloadOptions + book.downloadOptions).distinctBy { "${it.format.name}:${it.url}" }
    val needDownloads = mergedDownloads.size != prev.downloadOptions.size
    val needCover = bestCoverUrl != prev.coverUrl
    val needDesc = prev.description == null && book.description != null
    val needDl = (book.downloadCount ?: 0) > (prev.downloadCount ?: 0)
    val needLikes = (book.likesCount ?: 0) > (prev.likesCount ?: 0)
    val needViews = (book.viewsCount ?: 0) > (prev.viewsCount ?: 0)
    val needRating = book.weightedRatingScore() > prev.weightedRatingScore()
    val needCitations = (book.citationsOrReadsCount ?: 0) > (prev.citationsOrReadsCount ?: 0)
    val needStars = (book.starsCount ?: 0) > (prev.starsCount ?: 0)
    val needReadingLog = (book.readingLogAddsCount ?: 0) > (prev.readingLogAddsCount ?: 0)
    val needWantToRead = (book.wantToReadAddsCount ?: 0) > (prev.wantToReadAddsCount ?: 0)
    val needEditions = (book.editionsCount ?: 0) > (prev.editionsCount ?: 0)
    val newSource = book.providerName !in prev.additionalSources
    val hasNewSubject = book.subjects.any { it !in prev.subjects }
    if (!needDownloads && !needCover && !needDesc && !needDl && !needLikes && !needViews && !needRating &&
      !needCitations && !needStars && !needReadingLog && !needWantToRead && !needEditions &&
      !newSource && !hasNewSubject
    ) {
      dedupKeyByBookId[prev.id] = key
      return PoolMergeOutcome.UNCHANGED
    }

    val mergedSubjects = if (hasNewSubject) (prev.subjects + book.subjects).distinct() else prev.subjects
    val bestDlBook = if (needDl) book else prev
    val bestLikesBook = if (needLikes) book else prev
    val bestViewsBook = if (needViews) book else prev
    val bestRatingBook = if (needRating) book else prev
    val bestCitBook = if (needCitations) book else prev
    val bestStarsBook = if (needStars) book else prev
    val bestReadingLogBook = if (needReadingLog) book else prev
    val bestWantToReadBook = if (needWantToRead) book else prev
    val bestEditionsBook = if (needEditions) book else prev
    candidatePoolByKey[key] =
      prev.copy(
        coverUrl = bestCoverUrl,
        description = prev.description ?: book.description,
        subjects = mergedSubjects,
        downloadOptions = mergedDownloads,
        downloadCount = bestDlBook.downloadCount?.takeIf { it > 0 },
        downloadsSource = bestDlBook.downloadsSource ?: prev.downloadsSource ?: book.downloadsSource,
        likesCount = bestLikesBook.likesCount?.takeIf { it > 0 },
        likesSource = bestLikesBook.likesSource ?: prev.likesSource ?: book.likesSource,
        viewsCount = bestViewsBook.viewsCount?.takeIf { it > 0 },
        viewsSource = bestViewsBook.viewsSource ?: prev.viewsSource ?: book.viewsSource,
        averageRating = bestRatingBook.averageRating?.takeIf { it > 0.0 },
        ratingsCount = bestRatingBook.ratingsCount?.takeIf { it > 0 },
        ratingsSource = bestRatingBook.ratingsSource ?: prev.ratingsSource ?: book.ratingsSource,
        citationsOrReadsCount = bestCitBook.citationsOrReadsCount?.takeIf { it > 0 },
        citationsSource = bestCitBook.citationsSource ?: prev.citationsSource ?: book.citationsSource,
        starsCount = bestStarsBook.starsCount?.takeIf { it > 0 },
        starsSource = bestStarsBook.starsSource ?: prev.starsSource ?: book.starsSource,
        readingLogAddsCount = bestReadingLogBook.readingLogAddsCount?.takeIf { it > 0 },
        readingLogSource = bestReadingLogBook.readingLogSource ?: prev.readingLogSource ?: book.readingLogSource,
        wantToReadAddsCount = bestWantToReadBook.wantToReadAddsCount?.takeIf { it > 0 },
        wantToReadSource = bestWantToReadBook.wantToReadSource ?: prev.wantToReadSource ?: book.wantToReadSource,
        editionsCount = bestEditionsBook.editionsCount?.takeIf { it > 0 },
        editionsSource = bestEditionsBook.editionsSource ?: prev.editionsSource ?: book.editionsSource,
        additionalSources = if (newSource) prev.additionalSources + book.providerName else prev.additionalSources,
      )
    dedupKeyByBookId[prev.id] = key
    return PoolMergeOutcome.UPDATED
  }

  private fun rawCandidatePoolHasMatch(categoryId: HomeCategoryId): Boolean {
    val snapshot = poolSnapshotList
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
      viewModelScope.launch(Dispatchers.IO) {
        prefs.recordCategoryExploreSignal(next.name)
      }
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
    viewModelScope.launch(Dispatchers.IO) {
      prefs.recordCategoryExploreSignal(categoryId.name)
    }
    onCategoryVisible(categoryId)
  }

  fun closeSeeAll() {
    _uiState.update { it.copy(selectedSeeAllCategory = null) }
  }

  private fun currentRebuildSignature(
    localEntities: List<DownloadedBookEntity>,
    profile: UserTasteProfile,
    filterConfig: IslamicContentFilterConfig,
  ): RebuildSignature {
    var progressSig = 17L
    for (dl in localEntities) {
      progressSig =
        progressSig * 31L +
          dl.bookId.hashCode() +
          dl.lastReadAt +
          dl.progressPercent.toBits() +
          (if (dl.hideFromReadingNow) 1L else 0L) +
          dl.readingStatus.hashCode()
    }
    return RebuildSignature(
      poolVersion = poolVersion.get(),
      localEntitiesCount = localEntities.size,
      localProgressSig = progressSig,
      profile = profile,
      filterConfig = filterConfig,
      loadingCategoriesSnapshot = loadingCategories.toSet(),
      loadingMoreSnapshot = loadingMoreCategories.toSet(),
      errorsHash = categoryErrors.hashCode(),
      pagesHash = categoryPages.hashCode(),
      hasMoreHash = categoryHasMore.hashCode(),
    )
  }

  private fun BookItem.coverConfidenceTier(): Int {
    val url = coverUrl?.trim().orEmpty()
    if (url.isEmpty()) return 0
    val lower = url.lowercase()
    return if ("covers.openlibrary.org/b/isbn/" in lower || "covers.openlibrary.org/b/olid/" in lower) 1 else 2
  }

  private fun BookItem.hasVisualCover(): Boolean = coverConfidenceTier() > 0

  private fun BookItem.isWikiSubpageChapter(): Boolean =
    providerId.startsWith("wikisource_") && '/' in title

  private fun computeFeaturedShelves(visiblePool: List<BookItem>): FeaturedShelves {
    if (visiblePool.isEmpty()) {
      return FeaturedShelves(emptyList(), emptyList(), emptyList(), emptyList())
    }
    val uniquePool = BookIdentityHelper.stabilizeBookList(visiblePool, mergeSameItems = true)
    val coverPreferredPool =
      uniquePool.sortedByDescending {
        (it.coverConfidenceTier() * 2.0) +
          (if (it.isWikiSubpageChapter()) -1.0 else 0.0) +
          it.comparablePopularityScore()
      }
    val freeList = ArrayList<BookItem>(12)
    val premiumList = ArrayList<BookItem>(12)
    val recentList = ArrayList<BookItem>(12)
    for (book in coverPreferredPool) {
      if (recentList.size < 12) recentList.add(book)
      if (freeList.size < 12 && HomeCategoryClassifier.isStrictlyFreeBook(book, providerAccessMap)) {
        freeList.add(book)
      }
      if (premiumList.size < 12 && (!book.isFree || book.tier == ProviderTier.PREMIUM)) {
        premiumList.add(book)
      }
    }
    val popularList =
      if (coverPreferredPool.size <= 12) {
        coverPreferredPool
      } else {
        coverPreferredPool.take(12)
      }
    return FeaturedShelves(
      popular = popularList,
      free = freeList,
      premium = premiumList,
      recent = recentList,
    )
  }

  private suspend fun rebuildSectionsFromPool(immediate: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!immediate && (now - lastRebuildAtMs) < 90L) {
      rebuildPending.set(true)
      if (throttledRebuildJob?.isActive != true) {
        throttledRebuildJob =
          viewModelScope.launch(Dispatchers.Default) {
            delay(90L)
            container.awaitIfUserSearchActive(maxWaitMs = 250L)
            if (rebuildPending.getAndSet(false)) {
              executeRebuildFromPool()
            }
          }
      }
      return
    }
    rebuildPending.set(false)
    if (!immediate) {
      container.awaitIfUserSearchActive(maxWaitMs = 250L)
    }
    executeRebuildFromPool()
  }

  private suspend fun executeRebuildFromPool() {
    withContext(Dispatchers.Default) {
      rebuildMutex.withLock {
        val pool = poolSnapshotList
        val localEntities = cachedLocalEntities
        val profile = cachedTasteProfile
        val filterConfig = cachedFilterConfig
        val signature = currentRebuildSignature(localEntities, profile, filterConfig)
        if (signature == lastRebuildSignature) return@withLock

        lastRebuildAtMs = System.currentTimeMillis()
        val filtered = applyHomeContentFilter(pool, localEntities, filterConfig)
        val allocation =
          buildHomeAllocation(
            pool = filtered.visiblePool,
            profile = profile,
            localEntities = filtered.visibleLocalEntities,
          )
        val featured = computeFeaturedShelves(filtered.visiblePool)
        _uiState.update {
          it.copy(
            loadingCategoryId = loadingCategories.firstOrNull(),
            topInterestLabel = allocation.topInterestLabel,
            recommendedEntries = allocation.recommendedEntries,
            dynamicDiscoveryShelves = allocation.dynamicShelves,
            freeBooks = featured.free,
            popularBooks = featured.popular,
            premiumBooks = featured.premium,
            recentlyAddedBooks = featured.recent,
            sections = allocation.sections,
            filterConfig = filterConfig,
            hiddenFilteredBooks = filtered.reviewCandidates,
            hiddenFilteredCount = filtered.hiddenCount,
            markedRestrictedBookIds = filtered.markedBookIds,
          )
        }
        lastRebuildSignature = signature
      }
    }
  }

  private data class HomeFilterOutcome(
    val visiblePool: List<BookItem>,
    val visibleLocalEntities: List<DownloadedBookEntity>,
    val reviewCandidates: List<ContentFilterCandidate>,
    val hiddenCount: Int,
    val markedBookIds: Set<String>,
  )

  private fun applyHomeContentFilter(
    pool: List<BookItem>,
    localEntities: List<DownloadedBookEntity>,
    config: IslamicContentFilterConfig,
  ): HomeFilterOutcome {
    val dlMap = localEntities.associateBy { it.bookId }
    val reviewMap = LinkedHashMap<String, ContentFilterCandidate>()
    val markedIds = LinkedHashSet<String>()
    val clsByBookId = HashMap<String, ContentClassificationResult>(pool.size)

    val visiblePool =
      ArrayList<BookItem>(pool.size).apply {
        for (book in pool) {
          val cls = IslamicContentFilter.classify(book, config)
          clsByBookId[book.id] = cls
          if (cls.shouldShowMarkedBadge(config)) {
            markedIds.add(book.id)
          }
          if (cls.isFlaggedByConfig || cls.isOverridden) {
            reviewMap.putIfAbsent(
              book.id,
              ContentFilterCandidate(book = book, classification = cls, downloadedEntity = dlMap[book.id]),
            )
          }
          if (!cls.shouldHideInDiscovery(config)) {
            add(book)
          }
        }
      }

    val visibleLocal =
      localEntities.filter { dl ->
        val cls = clsByBookId[dl.bookId] ?: IslamicContentFilter.classifyDownloaded(dl, config)
        if (cls.shouldShowMarkedBadge(config)) {
          markedIds.add(dl.bookId)
        }
        if (cls.isFlaggedByConfig || cls.isOverridden) {
          reviewMap.putIfAbsent(
            dl.bookId,
            ContentFilterCandidate(book = dl.toBookItem(), classification = cls, downloadedEntity = dl),
          )
        }
        !cls.shouldHideInDiscovery(config)
      }

    val reviewList = reviewMap.values.toList()
    val hiddenCount = reviewList.count { it.classification.shouldHideInDiscovery(config) }
    return HomeFilterOutcome(
      visiblePool = visiblePool,
      visibleLocalEntities = visibleLocal,
      reviewCandidates = reviewList,
      hiddenCount = hiddenCount,
      markedBookIds = markedIds,
    )
  }

  private data class HomeAllocationResult(
    val recommendedEntries: List<RecommendedBookEntry>,
    val dynamicShelves: List<DynamicHomeShelf>,
    val topInterestLabel: String?,
    val sections: List<HomeCategorySection>,
  )

  /**
   * Allocates unique works across YouTube-style dynamic discovery shelves AND the 14 discovery
   * categories (`2..15`) so no book/work repeats across sections.
   * For sparse startup pools (< 16 books), subject shelves are preserved first so small test/seed
   * caches still populate matching category sections cleanly.
   */
  private fun buildHomeAllocation(
    pool: List<BookItem>,
    profile: UserTasteProfile,
    localEntities: List<DownloadedBookEntity>,
  ): HomeAllocationResult {
    val readingBooks =
      localEntities
        .filter { book ->
          !book.hideFromReadingNow &&
            (book.lastReadAt > 0L || book.progressPercent > 0f || book.statusEnum == ReadingStatus.READING_NOW)
        }
        .sortedByDescending { maxOf(it.lastReadAt, it.downloadedAt) }
        .map { it.toBookItem() }

    val classificationByKey = HashMap<String, HomeCategoryClassifier.BookClassification>(pool.size)
    val strictlyFreeKeys = HashSet<String>(pool.size)
    val workKeyByDedupKey = HashMap<String, String>(pool.size)
    for (book in pool) {
      val key = book.dedupKey
      classificationByKey[key] = HomeCategoryClassifier.classifyBook(book)
      workKeyByDedupKey[key] = RecommendationEngine.canonicalWorkKey(book)
      if (HomeCategoryClassifier.isStrictlyFreeBook(book, providerAccessMap)) {
        strictlyFreeKeys.add(key)
      }
    }

    val claimedDedupKeys = HashSet<String>(pool.size)
    val claimedWorkKeys = HashSet<String>(pool.size)
    val claimedBookIds = HashSet<String>(pool.size)
    claimedWorkKeys.addAll(profile.dismissedWorkKeys)
    val isRichPool = pool.size >= 16

    // Single O(N) grouping pass for topic categories (avoids 20 full-pool scans across sparse check & Pass 1)
    val topicBuckets = EnumMap<HomeCategoryId, ArrayList<BookItem>>(HomeCategoryId::class.java)
    for (catId in HomeCategoryId.topicFilterable) {
      topicBuckets[catId] = ArrayList()
    }
    for (book in pool) {
      if (book.id in profile.dismissedIds) continue
      val dKey = book.dedupKey
      val wKey = workKeyByDedupKey[dKey] ?: continue
      if (wKey in profile.dismissedWorkKeys) continue
      val topics = classificationByKey[dKey]?.matchedTopics.orEmpty()
      val origins = categoryOrigins[dKey].orEmpty()
      for (catId in HomeCategoryId.topicFilterable) {
        if (catId in topics || catId in origins) {
          topicBuckets[catId]?.add(book)
        }
      }
    }

    // Preserve 1 representative book for any populated topic category that only has 1-2 works
    // in the pool so dynamic discovery shelves never starve an entire topic shelf down to 0.
    val reservedForSparseTopics = HashSet<String>()
    if (isRichPool) {
      for (catId in HomeCategoryId.topicFilterable) {
        val bucket = topicBuckets[catId].orEmpty()
        if (bucket.isEmpty()) continue
        val seenSparse = HashSet<String>(4)
        var firstCandidateWKey: String? = null
        var overflowed = false
        for (book in bucket) {
          val wKey = workKeyByDedupKey[book.dedupKey] ?: book.dedupKey
          if (seenSparse.add(wKey)) {
            if (firstCandidateWKey == null && wKey !in reservedForSparseTopics) {
              firstCandidateWKey = wKey
            }
            if (seenSparse.size > 2) {
              overflowed = true
              break
            }
          }
        }
        if (!overflowed && seenSparse.size in 1..2 && firstCandidateWKey != null) {
          reservedForSparseTopics.add(firstCandidateWKey)
        }
      }
    }

    // Protect a small set of cover-bearing works for top-of-Home shelves (Recently Added & Free Books)
    // in rich pools so dynamic/topic shelves never starve top discovery rows down to 0 covers.
    val reservedForPass2 = HashSet<String>()
    if (pool.size >= 24) {
      var recentReserved = 0
      for (book in pool) {
        if (recentReserved >= 5) break
        if (book.id in profile.dismissedIds || book.coverConfidenceTier() < 2 || book.isWikiSubpageChapter()) continue
        val dKey = book.dedupKey
        val wKey = workKeyByDedupKey[dKey] ?: continue
        if (wKey in profile.dismissedWorkKeys || wKey in reservedForSparseTopics || wKey in reservedForPass2) continue
        val origins = categoryOrigins[dKey].orEmpty()
        if (HomeCategoryId.RECENTLY_ADDED in origins) {
          reservedForPass2.add(wKey)
          recentReserved++
        }
      }
      var freeReserved = 0
      for (book in pool) {
        if (freeReserved >= 5) break
        if (book.id in profile.dismissedIds || book.coverConfidenceTier() < 2 || book.isWikiSubpageChapter()) continue
        val dKey = book.dedupKey
        if (dKey !in strictlyFreeKeys) continue
        val wKey = workKeyByDedupKey[dKey] ?: continue
        if (wKey in profile.dismissedWorkKeys || wKey in reservedForSparseTopics || wKey in reservedForPass2) continue
        val origins = categoryOrigins[dKey].orEmpty()
        if (HomeCategoryId.FREE_BOOKS in origins) {
          reservedForPass2.add(wKey)
          freeReserved++
        }
      }
    }

    val primaryBundle: HomeDiscoveryBundle =
      if (isRichPool) {
        val bundleWorkKeys =
          HashSet<String>(claimedWorkKeys.size + reservedForSparseTopics.size + reservedForPass2.size + pool.size)
        bundleWorkKeys.addAll(claimedWorkKeys)
        bundleWorkKeys.addAll(reservedForSparseTopics)
        bundleWorkKeys.addAll(reservedForPass2)
        val bundle =
          RecommendationEngine.buildHomeDiscoveryBundle(
            pool = pool,
            profile = profile,
            claimedWorkKeys = bundleWorkKeys,
            maxForYou = 10,
            maxPerSecondaryShelf = 8,
          )
        bundleWorkKeys.removeAll(reservedForSparseTopics)
        bundleWorkKeys.removeAll(reservedForPass2)
        claimedWorkKeys.addAll(bundleWorkKeys)
        bundle
      } else {
        HomeDiscoveryBundle()
      }

    // Also mirror claimed works & IDs from dynamic shelves into claimedDedupKeys/claimedBookIds
    if (isRichPool) {
      primaryBundle.shelves.forEach { shelf ->
        shelf.entries.forEach {
          claimedDedupKeys.add(it.book.dedupKey)
          claimedBookIds.add(it.book.id)
        }
      }
    }

    fun isAvailable(book: BookItem): Boolean {
      if (book.id in profile.dismissedIds || book.id in claimedBookIds) return false
      val dKey = book.dedupKey
      if (dKey in claimedDedupKeys) return false
      val wKey = workKeyByDedupKey[dKey] ?: RecommendationEngine.canonicalWorkKey(book)
      return wKey !in claimedWorkKeys
    }

    fun markClaimed(book: BookItem) {
      claimedBookIds.add(book.id)
      val dKey = book.dedupKey
      claimedDedupKeys.add(dKey)
      val wKey = workKeyByDedupKey[dKey] ?: RecommendationEngine.canonicalWorkKey(book)
      claimedWorkKeys.add(wKey)
    }

    val allocatedByCat = HashMap<HomeCategoryId, List<BookItem>>()

    // Pass 1: Topic/Subject categories (4..13) using pre-grouped buckets
    for (catId in HomeCategoryId.topicFilterable) {
      val pageCap = (categoryPages[catId] ?: 1) * 20
      val bucket = topicBuckets[catId].orEmpty()
      val availableAll = bucket.filter(::isAvailable)
      val availableNonReserved =
        if (reservedForPass2.isEmpty()) availableAll
        else {
          availableAll.filter { book ->
            val wKey = workKeyByDedupKey[book.dedupKey] ?: RecommendationEngine.canonicalWorkKey(book)
            wKey !in reservedForPass2
          }.ifEmpty { availableAll }
        }
      val directMatches =
        availableNonReserved.sortedByDescending { book ->
          val key = book.dedupKey
          var score = 0
          val origins = categoryOrigins[key].orEmpty()
          val topics = classificationByKey[key]?.matchedTopics.orEmpty()
          score += book.coverConfidenceTier() * 40
          if (catId in origins) score += 20
          if (catId in topics) score += 10
          score += (book.comparablePopularityScore() * 5.0).toInt()
          score
        }.distinctBy { workKeyByDedupKey[it.dedupKey] ?: it.dedupKey }
          .distinctBy { it.id }
          .take(pageCap)

      directMatches.forEach(::markClaimed)
      allocatedByCat[catId] = directMatches
    }

    // Pass 2: Discovery aggregate shelves (Free Books, Recently Added, Popular Academic, Recommended)
    val freeCap = (categoryPages[HomeCategoryId.FREE_BOOKS] ?: 1) * 20
    val freeBooks =
      pool.filter { book ->
        isAvailable(book) && book.dedupKey in strictlyFreeKeys
      }.sortedByDescending { book ->
        val origins = categoryOrigins[book.dedupKey].orEmpty()
        (book.coverConfidenceTier() * 200) +
          (if (HomeCategoryId.FREE_BOOKS in origins) 100 else 0) +
          (book.comparablePopularityScore() * 20.0).toInt()
      }.distinctBy { workKeyByDedupKey[it.dedupKey] ?: it.dedupKey }
        .distinctBy { it.id }
        .take(freeCap)
    freeBooks.forEach(::markClaimed)
    allocatedByCat[HomeCategoryId.FREE_BOOKS] = freeBooks

    val recentCap = (categoryPages[HomeCategoryId.RECENTLY_ADDED] ?: 1) * 20
    val recentBooks =
      pool.filter(::isAvailable).sortedByDescending { book ->
        val origins = categoryOrigins[book.dedupKey].orEmpty()
        (book.coverConfidenceTier() * 20_000) +
          (if (HomeCategoryId.RECENTLY_ADDED in origins) 10_000 else 0) -
          (if (book.isWikiSubpageChapter()) 5_000 else 0) +
          (book.publishedYearInt ?: 0)
      }.distinctBy { workKeyByDedupKey[it.dedupKey] ?: it.dedupKey }
        .distinctBy { it.id }
        .take(recentCap)
    recentBooks.forEach(::markClaimed)
    allocatedByCat[HomeCategoryId.RECENTLY_ADDED] = recentBooks

    val academicCap = (categoryPages[HomeCategoryId.POPULAR_ACADEMIC] ?: 1) * 20
    val popularAcademic =
      pool.filter { book ->
        isAvailable(book) && (classificationByKey[book.dedupKey]?.isAcademicPopular == true)
      }.sortedByDescending {
        (it.coverConfidenceTier() * 2.0) + it.comparablePopularityScore()
      }.distinctBy { workKeyByDedupKey[it.dedupKey] ?: it.dedupKey }
        .distinctBy { it.id }
        .take(academicCap)
    popularAcademic.forEach(::markClaimed)
    allocatedByCat[HomeCategoryId.POPULAR_ACADEMIC] = popularAcademic

    val recCap = (categoryPages[HomeCategoryId.RECOMMENDED_BOOKS] ?: 1) * 20
    val unclaimedPool = pool.filter(::isAvailable)
    val remainingRecEntries =
      if (unclaimedPool.isNotEmpty()) {
        RecommendationEngine.rankRecommendations(
          candidates = unclaimedPool,
          profile = profile,
          limit = recCap,
          excludedWorkKeys = claimedWorkKeys,
        ).distinctBy { it.book.id }
      } else {
        emptyList()
      }
    val recBooks = remainingRecEntries.map { it.book }
    recBooks.forEach(::markClaimed)
    allocatedByCat[HomeCategoryId.RECOMMENDED_BOOKS] = recBooks

    val finalBundle =
      if (isRichPool) {
        primaryBundle
      } else if (pool.isNotEmpty()) {
        RecommendationEngine.buildHomeDiscoveryBundle(
          pool = pool,
          profile = profile,
          claimedWorkKeys = HashSet(profile.dismissedWorkKeys),
          maxForYou = minOf(8, pool.size),
          maxPerSecondaryShelf = 6,
        )
      } else {
        HomeDiscoveryBundle()
      }

    val stableReadingBooks = BookIdentityHelper.stabilizeBookList(readingBooks, mergeSameItems = true)
    val sections =
      HomeCategoryId.ordered.map { catId ->
        val sectionBooks =
          if (catId == HomeCategoryId.CONTINUE_READING) stableReadingBooks
          else BookIdentityHelper.stabilizeBookList(allocatedByCat[catId].orEmpty(), mergeSameItems = true)

        HomeCategorySection(
          id = catId,
          books = sectionBooks,
          recommendedEntries =
            if (catId == HomeCategoryId.RECOMMENDED_BOOKS) {
              BookIdentityHelper.stabilizeWrappedBooks(remainingRecEntries, { it.book }) { e, b -> e.copy(book = b) }
            } else {
              emptyList()
            },
          isLoading = catId in loadingCategories,
          isLoadingMore = catId in loadingMoreCategories,
          hasMore = categoryHasMore[catId] ?: true,
          currentPage = categoryPages[catId] ?: 1,
          errorMessage = categoryErrors[catId],
        )
      }

    val allRecommended =
      (finalBundle.recommendedEntries + remainingRecEntries)
        .distinctBy { RecommendationEngine.canonicalWorkKey(it.book) }
        .distinctBy { it.book.id }
        .take(16)

    return HomeAllocationResult(
      recommendedEntries = allRecommended,
      dynamicShelves = finalBundle.shelves,
      topInterestLabel = finalBundle.topInterestLabel,
      sections = sections,
    )
  }

  fun removeFromReadingNow(bookId: String) {
    viewModelScope.launch(Dispatchers.Default) {
      readerRepo.removeFromReadingNow(bookId)
    }
  }

  fun recordBookOpened(book: BookItem) {
    container.rememberBook(book)
    viewModelScope.launch(Dispatchers.IO) {
      prefs.recordBookViewSignal(book)
    }
  }

  fun dismissRecommendation(bookId: String) {
    val known =
      poolSnapshotList.firstOrNull { it.id == bookId }
        ?: container.getBook(bookId)
    if (known != null) {
      dismissedBooksById[bookId] = known
    }
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.dismissRecommendation(bookId)
    }
  }

  fun dismissRecommendation(book: BookItem) {
    dismissedBooksById[book.id] = book
    container.rememberBook(book)
    viewModelScope.launch(Dispatchers.Default) {
      collectionsRepo.dismissRecommendation(book.id)
    }
  }

  fun toggleFavorite(book: BookItem) {
    container.rememberBook(book)
    viewModelScope.launch(Dispatchers.Default) { collectionsRepo.toggleFavorite(book) }
  }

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

  fun rememberBook(book: BookItem) = container.rememberBook(book)

  class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      HomeViewModel(container) as T
  }
}
