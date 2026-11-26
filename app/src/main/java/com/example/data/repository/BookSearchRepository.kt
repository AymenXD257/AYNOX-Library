package com.example.data.repository

import com.example.core.model.AvailabilityFilter
import com.example.core.model.BookCategories
import com.example.core.model.BookItem
import com.example.core.model.CachedSearchPayload
import com.example.core.model.FormatFilter
import com.example.core.model.LanguageFilter
import com.example.core.model.LiveSuggestionsPayload
import com.example.core.model.PriceFilter
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SortOption
import com.example.core.model.UnifiedSearchResponse
import com.example.core.model.YearFilter
import com.example.core.search.PartitionedRankedResults
import com.example.core.search.QueryUnderstanding
import com.example.core.search.QueryUnderstandingEngine
import com.example.core.search.RankedBookEvaluation
import com.example.core.search.SearchRanker
import com.example.core.search.SearchTextNormalizer
import com.example.core.search.UserSearchSignals
import com.example.data.local.CachedBookEntity
import com.example.data.local.LibraryDao
import com.example.data.local.RecentSearchEntity
import com.example.data.local.SearchCacheEntity
import com.example.data.provider.BookProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.squareup.moshi.Moshi
import java.security.MessageDigest
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

class BookSearchRepository(
  private val providers: List<BookProvider>,
  private val libraryDao: LibraryDao,
  private val moshi: Moshi,
  private val disabledProviderIdsProvider: suspend () -> Set<String> = { emptySet() },
) {
  private val cacheAdapter by lazy { moshi.adapter(CachedSearchPayload::class.java) }
  private val bookAdapter by lazy { moshi.adapter(BookItem::class.java) }

  private data class MemoryCacheEntry(
    val payload: CachedSearchPayload,
    val cachedAt: Long,
    val expiresAt: Long,
  )

  private class BoundedLruCache<K, V>(private val maxEntries: Int) {
    private val map =
      object : LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxEntries
      }

    @Synchronized fun get(key: K): V? = map[key]
    @Synchronized fun put(key: K, value: V) {
      map[key] = value
    }
    @Synchronized fun evictAll() = map.clear()
  }

  private val memoryCache = BoundedLruCache<String, MemoryCacheEntry>(48)
  private val providerResponseCache = BoundedLruCache<String, Pair<Long, ProviderSearchResult>>(120)
  private val inFlightProviderCalls = ConcurrentHashMap<String, Deferred<ProviderSearchResult>>()
  private val requestSemaphore = Semaphore(5)
  private val cacheWriteCount = AtomicInteger(0)
  private val lastCachePruneAtMs = AtomicLong(0L)
  private val bookIndexWriteCount = AtomicInteger(0)

  val recentSearches: Flow<List<RecentSearchEntity>> = libraryDao.observeRecentSearches()

  fun getProviders(tier: ProviderTier? = null): List<ProviderDescriptor> =
    providers
      .map { it.descriptor }
      .filter { tier == null || it.tier == tier }

  fun getProviderById(id: String): BookProvider? = providers.firstOrNull { it.descriptor.id == id }

  /**
   * Streams progressive search results:
   * 1. Emits local/in-memory cache immediately (stale-while-revalidate).
   * 2. Launches concurrent per-provider fetches with controlled concurrency, in-flight coalescing, and isolated failures.
   * 3. Progressively emits merged, deduplicated, ranked results as each provider responds.
   */
  fun searchStream(
    query: SearchQuery,
    isOnline: Boolean = true,
    forceRefresh: Boolean = false,
    ttlMinutes: Int = 720,
    signals: UserSearchSignals = UserSearchSignals(),
    downloadedIds: Set<String> = signals.downloadedBookIds,
    searchAllLibraries: Boolean = false,
    recordRecentSearch: Boolean = true,
  ): Flow<UnifiedSearchResponse> =
    channelFlow {
      val startMs = System.currentTimeMillis()
      val understanding = QueryUnderstandingEngine.analyze(query)
      val disabledIds = runCatching { disabledProviderIdsProvider() }.getOrDefault(emptySet())
      val activeProviders =
        VerifiedSourceRegistry.selectRelevantProviders(
          allProviders = providers,
          query = query,
          disabledProviderIds = disabledIds,
          searchAllLibraries = searchAllLibraries,
          defaultMaxSources = 7,
        )
      val cacheKey = buildCacheKey(query, searchAllLibraries)
      val now = System.currentTimeMillis()
      val effectiveTtlMs = ttlMinutes.coerceAtLeast(5) * 60_000L

      val cachedEntry = readAnyCache(cacheKey)
      val isCacheFresh = cachedEntry != null && cachedEntry.expiresAt >= now

      // Step 1: Immediate cache emission (stale-while-revalidate when online, offline fallback when offline)
      if (cachedEntry != null && (!isOnline || !forceRefresh)) {
        val partitioned = applyFiltersAndPartition(cachedEntry.payload.books, query, signals, downloadedIds)
        val cachedStatuses =
          activeProviders.map {
            ProviderStatus(
              providerId = it.descriptor.id,
              providerName = it.descriptor.name,
              tier = it.descriptor.tier,
              state = ProviderStatusState.CACHED,
              message = if (!isOnline) "Offline — loaded from local cache" else "Instant cache",
              resultCount = cachedEntry.payload.books.count { b -> b.providerId == it.descriptor.id },
            )
          }
        val shouldRevalidate = isOnline && !isCacheFresh
        send(
          buildSearchResponse(
            partitioned = partitioned,
            understanding = understanding,
            providerStatuses = cachedStatuses,
            totalRawResults = cachedEntry.payload.books.size,
            fromCache = true,
            hasMore = if (isOnline) cachedEntry.payload.hasMore else false,
            elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
            isPartial = shouldRevalidate,
            revalidating = shouldRevalidate,
            targetProviderCount = activeProviders.size,
          ),
        )
        if (!isOnline || isCacheFresh) return@channelFlow
      } else if (!isOnline) {
        // Offline and no cache hit: fall back to locally indexed cached books matching query
        val localMatches = queryLocalCachedBooks(query, understanding)
        val offlineStatuses =
          activeProviders.map {
            ProviderStatus(
              providerId = it.descriptor.id,
              providerName = it.descriptor.name,
              tier = it.descriptor.tier,
              state = ProviderStatusState.OFFLINE,
              message = "Offline",
              resultCount = localMatches.count { b -> b.providerId == it.descriptor.id },
            )
          }
        val partitionedOffline = applyFiltersAndPartition(localMatches, query, signals, downloadedIds)
        send(
          buildSearchResponse(
            partitioned = partitionedOffline,
            understanding = understanding,
            providerStatuses = offlineStatuses,
            totalRawResults = localMatches.size,
            fromCache = localMatches.isNotEmpty(),
            hasMore = false,
            elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
            isPartial = false,
            revalidating = false,
            targetProviderCount = activeProviders.size,
          ),
        )
        return@channelFlow
      }

      if (recordRecentSearch && query.query.isNotBlank() && query.page == 1) {
        libraryDao.upsertRecentSearch(
          RecentSearchEntity(
            query = query.query.trim(),
            fieldName = query.field.name,
            searchedAt = now,
          ),
        )
      }

      if (activeProviders.isEmpty()) {
        send(
          UnifiedSearchResponse(
            books = emptyList(),
            providerStatuses = emptyList(),
            totalRawResults = 0,
            fromCache = false,
            hasMore = false,
            elapsedMs = System.currentTimeMillis() - startMs,
            exactMatches = emptyList(),
            broaderResults = emptyList(),
            originalQuery = understanding.originalQuery,
            effectiveQuery = understanding.effectiveQuery,
            spellingSuggestion = understanding.suggestedCorrection,
            autoAppliedCorrection = understanding.shouldAutoApplyCorrection,
            detectedIntentLabel = understanding.intent.labelEn,
            noExactMatchesFound = understanding.normalizedOriginal.isNotBlank(),
          ),
        )
        return@channelFlow
      }

      // Step 2: Parallel provider streaming using a shared Channel
      val resultsChannel = Channel<ProviderSearchResult>(activeProviders.size)
      val providerQuery = expandEffectiveQuery(query, understanding)

      for (provider in activeProviders) {
        launch {
          val pKey = "${provider.descriptor.id}:$cacheKey"
          val res =
            try {
              val cachedProvider = providerResponseCache.get(pKey)
              if (!forceRefresh && cachedProvider != null && (now - cachedProvider.first) < effectiveTtlMs) {
                cachedProvider.second
              } else {
                val existing = inFlightProviderCalls[pKey]
                val deferred =
                  if (existing != null && existing.isActive) {
                    existing
                  } else {
                    val created =
                      async(Dispatchers.IO) {
                        try {
                          requestSemaphore.withPermit {
                            withTimeoutOrNull(4_500L) {
                              provider.search(providerQuery)
                            } ?: ProviderSearchResult(
                              providerId = provider.descriptor.id,
                              providerName = provider.descriptor.name,
                              tier = provider.descriptor.tier,
                              items = emptyList(),
                              hasMore = false,
                              status =
                                ProviderStatus(
                                  providerId = provider.descriptor.id,
                                  providerName = provider.descriptor.name,
                                  tier = provider.descriptor.tier,
                                  state = ProviderStatusState.ERROR,
                                  message = "Timed out after 4.5s",
                                  latencyMs = 4_500L,
                                ),
                            )
                          }
                        } catch (c: CancellationException) {
                          throw c
                        } catch (t: Throwable) {
                          ProviderSearchResult(
                            providerId = provider.descriptor.id,
                            providerName = provider.descriptor.name,
                            tier = provider.descriptor.tier,
                            items = emptyList(),
                            hasMore = false,
                            status =
                              ProviderStatus(
                                providerId = provider.descriptor.id,
                                providerName = provider.descriptor.name,
                                tier = provider.descriptor.tier,
                                state = ProviderStatusState.ERROR,
                                message = t.localizedMessage ?: "Provider search failed",
                              ),
                          )
                        }
                      }
                    inFlightProviderCalls[pKey] = created
                    created
                  }
                try {
                  val fetched = deferred.await()
                  if (fetched.status.state == ProviderStatusState.ONLINE) {
                    providerResponseCache.put(pKey, System.currentTimeMillis() to fetched)
                  }
                  fetched
                } finally {
                  inFlightProviderCalls.remove(pKey, deferred)
                }
              }
            } catch (c: CancellationException) {
              throw c
            } catch (t: Throwable) {
              ProviderSearchResult(
                providerId = provider.descriptor.id,
                providerName = provider.descriptor.name,
                tier = provider.descriptor.tier,
                items = emptyList(),
                hasMore = false,
                status =
                  ProviderStatus(
                    providerId = provider.descriptor.id,
                    providerName = provider.descriptor.name,
                    tier = provider.descriptor.tier,
                    state = ProviderStatusState.ERROR,
                    message = t.localizedMessage ?: "Provider search failed",
                  ),
              )
            }
          resultsChannel.send(res)
        }
      }

      val completedResults = mutableListOf<ProviderSearchResult>()
      val streamEvalCache = HashMap<String, RankedBookEvaluation>(128)
      val dedupKeyCache = HashMap<String, String>(128)
      repeat(activeProviders.size) {
        val nextResult = resultsChannel.receive()
        completedResults += nextResult

        val isFinal = completedResults.size == activeProviders.size
        val rawItems = completedResults.flatMap { it.items }
        val deduplicated = deduplicateBooks(rawItems, dedupKeyCache)
        val partitioned =
          applyFiltersAndPartition(
            items = deduplicated,
            query = query,
            signals = signals,
            downloadedIds = downloadedIds,
            precomputedUnderstanding = understanding,
            evaluationCache = streamEvalCache,
          )
        val anyOnlineSuccess = completedResults.any { it.status.state == ProviderStatusState.ONLINE }
        val anyHasMore = completedResults.any { it.hasMore }

        if (isFinal && anyOnlineSuccess && deduplicated.isNotEmpty()) {
          writeCache(
            cacheKey = cacheKey,
            payload = CachedSearchPayload(books = deduplicated, hasMore = anyHasMore),
            now = System.currentTimeMillis(),
            ttlMs = effectiveTtlMs,
          )
          indexCachedBooks(deduplicated)
        }

        // Preserve any stale cached results if every single provider failed at the very end
        if (isFinal && rawItems.isEmpty() && !anyOnlineSuccess && cachedEntry != null) {
          val cachedPartitioned = applyFiltersAndPartition(cachedEntry.payload.books, query, signals, downloadedIds)
          send(
            buildSearchResponse(
              partitioned = cachedPartitioned,
              understanding = understanding,
              providerStatuses = completedResults.map { it.status },
              totalRawResults = cachedEntry.payload.books.size,
              fromCache = true,
              hasMore = false,
              elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
              isPartial = false,
              revalidating = false,
              targetProviderCount = activeProviders.size,
            ),
          )
        } else {
          send(
            buildSearchResponse(
              partitioned = partitioned,
              understanding = understanding,
              providerStatuses = completedResults.map { it.status },
              totalRawResults = rawItems.size,
              fromCache = false,
              hasMore = anyHasMore,
              elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
              isPartial = !isFinal,
              revalidating = false,
              targetProviderCount = activeProviders.size,
            ),
          )
        }
      }
      resultsChannel.close()
    }

  suspend fun search(
    query: SearchQuery,
    isOnline: Boolean = true,
    forceRefresh: Boolean = false,
    ttlMinutes: Int = 720,
    signals: UserSearchSignals = UserSearchSignals(),
    searchAllLibraries: Boolean = false,
    recordRecentSearch: Boolean = true,
  ): UnifiedSearchResponse =
    searchStream(
      query = query,
      isOnline = isOnline,
      forceRefresh = forceRefresh,
      ttlMinutes = ttlMinutes,
      signals = signals,
      searchAllLibraries = searchAllLibraries,
      recordRecentSearch = recordRecentSearch,
    ).last()

  suspend fun clearRecentSearches() {
    libraryDao.clearRecentSearches()
  }

  fun clearInMemoryCaches() {
    memoryCache.evictAll()
    providerResponseCache.evictAll()
  }

  suspend fun buildLiveSuggestions(
    input: String,
    recent: List<RecentSearchEntity>,
  ): LiveSuggestionsPayload {
    val norm = SearchTextNormalizer.normalize(input)
    val cachedEntities =
      if (norm.length >= 2) libraryDao.searchCachedBooks(norm)
      else libraryDao.getCachedBooksOnce().take(12)
    val cachedBooks =
      cachedEntities.mapNotNull { runCatching { bookAdapter.fromJson(it.bookJson) }.getOrNull() }

    val matchingCachedBooks =
      if (norm.isEmpty()) cachedBooks.take(6)
      else cachedBooks.filter {
        SearchTextNormalizer.containsNormalized(it.title, input) ||
          SearchTextNormalizer.containsNormalized(it.authors.joinToString(" "), input) ||
          SearchTextNormalizer.containsNormalized(it.subjects.joinToString(" "), input)
      }.take(6)

    val matchingCategories =
      if (norm.isEmpty()) BookCategories.defaults.take(6)
      else BookCategories.defaults.filter { cat ->
        SearchTextNormalizer.containsNormalized(cat.labelEn, input) ||
          SearchTextNormalizer.containsNormalized(cat.labelAr, input) ||
          SearchTextNormalizer.containsNormalized(cat.labelFr, input) ||
          SearchTextNormalizer.containsNormalized(cat.queryTerm, input)
      }.take(5)

    val authorsPool =
      (cachedBooks.flatMap { it.authors } + curatedAuthors)
        .distinct()
    val matchingAuthors =
      if (norm.isEmpty()) authorsPool.take(6)
      else authorsPool.filter { SearchTextNormalizer.containsNormalized(it, input) }.take(5)

    val titlesPool = cachedBooks.map { it.title }.distinct()
    val matchingTitles =
      if (norm.isEmpty()) titlesPool.take(5)
      else titlesPool.filter { SearchTextNormalizer.containsNormalized(it, input) }.take(5)

    val trending = curatedTrendingQueries
    val similar =
      (recent.map { it.query } + curatedSuggestions)
        .distinct()
        .filter { norm.isEmpty() || SearchTextNormalizer.containsNormalized(it, input) }
        .take(8)

    return LiveSuggestionsPayload(
      matchingCachedBooks = matchingCachedBooks,
      matchingTitles = matchingTitles,
      matchingAuthors = matchingAuthors,
      matchingCategories = matchingCategories,
      similarQueries = similar,
      trendingQueries = trending,
    )
  }

  fun getSuggestions(input: String): List<String> {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return curatedSuggestions.take(8)
    return curatedSuggestions.filter { SearchTextNormalizer.containsNormalized(it, trimmed) }.take(6)
  }

  private fun expandEffectiveQuery(
    query: SearchQuery,
    understanding: QueryUnderstanding,
  ): SearchQuery {
    val base =
      if (query.bypassCorrection) {
        query.query.trim()
      } else {
        understanding.providerDispatchQuery.trim().ifBlank { query.query.trim() }
      }
    val parts = mutableListOf<String>()
    if (base.isNotEmpty()) parts += base
    if (query.categoryFilter.isNotBlank() && !base.contains(query.categoryFilter, ignoreCase = true)) {
      parts += query.categoryFilter
    }
    if (query.authorFilter.isNotBlank() && !base.contains(query.authorFilter, ignoreCase = true)) {
      parts += query.authorFilter
    }
    return if (parts.size <= 1) query.copy(query = base) else query.copy(query = parts.joinToString(" "))
  }

  private suspend fun queryLocalCachedBooks(
    query: SearchQuery,
    understanding: QueryUnderstanding,
  ): List<BookItem> {
    val searchTerms =
      buildSet {
        if (understanding.normalizedOriginal.isNotBlank()) add(understanding.normalizedOriginal)
        if (understanding.normalizedEffective.isNotBlank()) add(understanding.normalizedEffective)
        addAll(understanding.distinctiveTerms)
      }
    if (searchTerms.isEmpty()) {
      return libraryDao.getCachedBooksOnce()
        .mapNotNull { runCatching { bookAdapter.fromJson(it.bookJson) }.getOrNull() }
    }
    val collected = LinkedHashMap<String, CachedBookEntity>()
    for (term in searchTerms) {
      if (term.length < 2) continue
      libraryDao.searchCachedBooks(term).forEach { entity ->
        collected.putIfAbsent(entity.bookId, entity)
      }
    }
    if (collected.isEmpty()) {
      // Fall back to scanning local cached index directly in memory (up to 250 books) for synonyms/canonical titles
      libraryDao.getCachedBooksOnce().forEach { collected[it.bookId] = it }
    }
    return collected.values.mapNotNull { runCatching { bookAdapter.fromJson(it.bookJson) }.getOrNull() }
  }

  private fun buildSearchResponse(
    partitioned: PartitionedRankedResults,
    understanding: QueryUnderstanding,
    providerStatuses: List<ProviderStatus>,
    totalRawResults: Int,
    fromCache: Boolean,
    hasMore: Boolean,
    elapsedMs: Long,
    isPartial: Boolean,
    revalidating: Boolean,
    targetProviderCount: Int,
  ): UnifiedSearchResponse {
    // Only expand to broader related results when exact results are insufficient (< 5 exact matches)
    val visibleBroader =
      if (partitioned.exactMatches.size < EXACT_SUFFICIENCY_THRESHOLD) {
        partitioned.broaderResults.take(MAX_BROADER_RESULTS)
      } else {
        emptyList()
      }
    val combinedBooks = partitioned.exactMatches + visibleBroader
    val noExact =
      !isPartial &&
        partitioned.exactMatches.isEmpty() &&
        understanding.normalizedOriginal.isNotBlank()
    return UnifiedSearchResponse(
      books = combinedBooks,
      providerStatuses = providerStatuses,
      totalRawResults = totalRawResults,
      fromCache = fromCache,
      hasMore = hasMore,
      elapsedMs = elapsedMs,
      isPartial = isPartial,
      revalidating = revalidating,
      targetProviderCount = targetProviderCount,
      exactMatches = partitioned.exactMatches,
      broaderResults = visibleBroader,
      originalQuery = understanding.originalQuery,
      effectiveQuery = understanding.effectiveQuery,
      spellingSuggestion = understanding.suggestedCorrection,
      autoAppliedCorrection = understanding.shouldAutoApplyCorrection,
      detectedIntentLabel = understanding.intent.labelEn,
      noExactMatchesFound = noExact,
    )
  }

  internal fun deduplicateBooks(
    items: List<BookItem>,
    dedupKeyCache: MutableMap<String, String>? = null,
  ): List<BookItem> {
    if (items.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<BookItem>>()
    for (item in items) {
      val normKey =
        if (dedupKeyCache != null) dedupKeyCache.getOrPut(item.id) { normalizedDedupKey(item) }
        else normalizedDedupKey(item)
      grouped.getOrPut(normKey) { mutableListOf() }.add(item)
    }
    return grouped.values.map { duplicates ->
      if (duplicates.size == 1) {
        duplicates.first()
      } else {
        val primary =
          duplicates.maxByOrNull { candidate ->
            var score = 0
            if (candidate.hasDownloadableFile) score += 10
            if (!candidate.coverUrl.isNullOrBlank()) score += 4
            if (!candidate.description.isNullOrBlank()) score += 3
            if (!candidate.isbn13.isNullOrBlank() || !candidate.isbn10.isNullOrBlank()) score += 2
            if (candidate.isFree) score += 1
            score
          } ?: duplicates.first()

        val mergedDownloads =
          duplicates
            .flatMap { it.downloadOptions }
            .distinctBy { "${it.format.name}:${it.url}" }
        val otherSources =
          duplicates
            .map { it.providerName }
            .filter { it != primary.providerName }
            .distinct()

        primary.copy(
          subtitle = primary.subtitle ?: duplicates.firstNotNullOfOrNull { it.subtitle },
          publisher = primary.publisher ?: duplicates.firstNotNullOfOrNull { it.publisher },
          downloadOptions = mergedDownloads.ifEmpty { primary.downloadOptions },
          coverUrl = primary.coverUrl ?: duplicates.firstNotNullOfOrNull { it.coverUrl },
          description = primary.description ?: duplicates.firstNotNullOfOrNull { it.description },
          isbn13 = primary.isbn13 ?: duplicates.firstNotNullOfOrNull { it.isbn13 },
          isbn10 = primary.isbn10 ?: duplicates.firstNotNullOfOrNull { it.isbn10 },
          license = primary.license ?: duplicates.firstNotNullOfOrNull { it.license },
          downloadCount = primary.downloadCount ?: duplicates.firstNotNullOfOrNull { it.downloadCount },
          additionalSources = otherSources,
        )
      }
    }
  }

  private fun normalizedDedupKey(item: BookItem): String {
    val isbn = item.isbn13?.filter { it.isDigit() }?.takeIf { it.length >= 10 }
      ?: item.isbn10?.filter { it.isDigit() || it == 'X' || it == 'x' }?.takeIf { it.length >= 10 }
    if (isbn != null) return "isbn:$isbn"
    val normTitle = SearchTextNormalizer.normalize(item.title).replace(" ", "").take(60)
    val normAuthor = SearchTextNormalizer.normalize(item.primaryAuthor).replace(" ", "").take(40)
    return "ta:$normTitle|$normAuthor"
  }

  internal fun applyFiltersAndSort(
    items: List<BookItem>,
    query: SearchQuery,
  ): List<BookItem> =
    applyFiltersAndRank(items, query, UserSearchSignals(), emptySet())

  internal fun applyFiltersAndPartition(
    items: List<BookItem>,
    query: SearchQuery,
    signals: UserSearchSignals,
    downloadedIds: Set<String>,
    precomputedUnderstanding: QueryUnderstanding? = null,
    evaluationCache: MutableMap<String, RankedBookEvaluation>? = null,
  ): PartitionedRankedResults {
    val currentYear = Calendar.getInstance().get(Calendar.YEAR)
    val filtered =
      items.filter { book ->
        val priceOk =
          when (query.priceFilter) {
            PriceFilter.ALL -> true
            PriceFilter.FREE_ONLY -> book.isFree
            PriceFilter.PAID_ONLY -> !book.isFree
          }
        val langOk =
          query.language == LanguageFilter.ALL ||
            book.language.lowercase().startsWith(query.language.code) ||
            (query.language == LanguageFilter.ARABIC && book.isRtlLanguage)
        val formatOk =
          query.formatFilter == FormatFilter.ALL ||
            book.downloadOptions.any { it.format == query.formatFilter.format }
        val availabilityOk =
          when (query.availabilityFilter) {
            AvailabilityFilter.ALL -> true
            AvailabilityFilter.DOWNLOADABLE_ONLY -> book.hasDownloadableFile
            AvailabilityFilter.ONLINE_ONLY -> !book.hasDownloadableFile
            AvailabilityFilter.AVAILABLE_OFFLINE -> book.id in downloadedIds
            AvailabilityFilter.PROVIDER_RESTRICTED -> book.isDrmProtected || (!book.isFree && book.buyUrl != null)
          }
        val yearOk =
          when (query.yearFilter) {
            YearFilter.ALL -> true
            YearFilter.RECENT_5_YEARS -> (book.publishedYearInt ?: 0) >= currentYear - 5
            YearFilter.MODERN_2000_PLUS -> (book.publishedYearInt ?: 0) >= 2000
            YearFilter.CLASSIC_PRE_2000 -> (book.publishedYearInt ?: Int.MAX_VALUE) < 2000
          }
        val authorOk =
          query.authorFilter.isBlank() ||
            SearchTextNormalizer.containsNormalized(book.authors.joinToString(" "), query.authorFilter)
        val categoryOk =
          query.categoryFilter.isBlank() ||
            SearchTextNormalizer.containsNormalized(
              (book.subjects + book.title + (book.description ?: "")).joinToString(" "),
              query.categoryFilter,
            )
        priceOk && langOk && formatOk && availabilityOk && yearOk && authorOk && categoryOk
      }

    val partitioned =
      SearchRanker.rankAndPartition(
        books = filtered,
        query = query,
        signals = signals,
        precomputedUnderstanding = precomputedUnderstanding,
        evaluationCache = evaluationCache,
      )
    if (query.sortOption == SortOption.RELEVANCE) {
      return partitioned
    }

    fun sortSubset(subset: List<BookItem>): List<BookItem> =
      when (query.sortOption) {
        SortOption.RELEVANCE -> subset
        SortOption.POPULARITY -> subset.sortedByDescending { it.downloadCount ?: 0 }
        SortOption.TITLE_ASC -> subset.sortedBy { SearchTextNormalizer.normalize(it.title) }
        SortOption.AUTHOR_ASC -> subset.sortedBy { SearchTextNormalizer.normalize(it.primaryAuthor) }
        SortOption.DATE_DESC -> subset.sortedByDescending { it.publishedYearInt ?: 0 }
        SortOption.DATE_ASC -> subset.sortedBy { it.publishedYearInt ?: Int.MAX_VALUE }
      }

    val sortedExact = sortSubset(partitioned.exactMatches)
    val sortedBroader = sortSubset(partitioned.broaderResults)
    return partitioned.copy(
      exactMatches = sortedExact,
      broaderResults = sortedBroader,
      allRelevantSorted = sortedExact + sortedBroader,
    )
  }

  internal fun applyFiltersAndRank(
    items: List<BookItem>,
    query: SearchQuery,
    signals: UserSearchSignals,
    downloadedIds: Set<String>,
  ): List<BookItem> {
    val partitioned = applyFiltersAndPartition(items, query, signals, downloadedIds)
    val visibleBroader =
      if (partitioned.exactMatches.size < EXACT_SUFFICIENCY_THRESHOLD) {
        partitioned.broaderResults.take(MAX_BROADER_RESULTS)
      } else {
        emptyList()
      }
    return partitioned.exactMatches + visibleBroader
  }

  private fun buildCacheKey(
    query: SearchQuery,
    searchAllLibraries: Boolean = false,
  ): String {
    val raw =
      listOf(
        SearchTextNormalizer.normalize(query.query),
        query.field.name,
        query.language.code,
        query.formatFilter.name,
        query.availabilityFilter.name,
        query.yearFilter.name,
        query.providerIds.sorted().joinToString(","),
        query.priceFilter.name,
        query.sortOption.name,
        query.page.toString(),
        query.tierScope?.name ?: "ALL",
        SearchTextNormalizer.normalize(query.categoryFilter),
        SearchTextNormalizer.normalize(query.authorFilter),
        query.libraryCategoryId ?: "",
        query.accessTypeFilter?.name ?: "ALL",
        searchAllLibraries.toString(),
        query.bypassCorrection.toString(),
      ).joinToString("|")
    val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
    return digest.joinToString("") { "%02x".format(it) }
  }

  private suspend fun readAnyCache(key: String): MemoryCacheEntry? {
    memoryCache.get(key)?.let { return it }
    val entry = libraryDao.getSearchCache(key) ?: return null
    val payload = runCatching { cacheAdapter.fromJson(entry.payloadJson) }.getOrNull() ?: return null
    val mem = MemoryCacheEntry(payload, entry.cachedAt, entry.expiresAt)
    memoryCache.put(key, mem)
    return mem
  }

  private suspend fun writeCache(
    cacheKey: String,
    payload: CachedSearchPayload,
    now: Long,
    ttlMs: Long,
  ) {
    val expiresAt = now + ttlMs
    memoryCache.put(cacheKey, MemoryCacheEntry(payload, now, expiresAt))
    runCatching {
      val json = cacheAdapter.toJson(payload)
      libraryDao.upsertSearchCache(
        SearchCacheEntity(
          cacheKey = cacheKey,
          payloadJson = json,
          cachedAt = now,
          expiresAt = expiresAt,
        ),
      )
      val writes = cacheWriteCount.incrementAndGet()
      val lastPrune = lastCachePruneAtMs.get()
      if (writes % 5 == 0 || (now - lastPrune) >= 60_000L) {
        lastCachePruneAtMs.set(now)
        libraryDao.pruneExpiredCache(now - 7L * 24L * 60L * 60L * 1000L)
        libraryDao.pruneSearchCacheToLimit(60)
      }
    }
  }

  private suspend fun indexCachedBooks(books: List<BookItem>) {
    runCatching {
      val now = System.currentTimeMillis()
      val entities =
        books.take(40).mapNotNull { book ->
          val json = runCatching { bookAdapter.toJson(book) }.getOrNull() ?: return@mapNotNull null
          CachedBookEntity(
            bookId = book.id,
            title = book.title,
            normalizedTitle = SearchTextNormalizer.normalize(book.title),
            authors = book.authors.joinToString(", "),
            normalizedAuthors = SearchTextNormalizer.normalize(book.authors.joinToString(" ")),
            subjects = book.subjects.joinToString(" | "),
            language = book.language,
            providerId = book.providerId,
            bookJson = json,
            cachedAt = now,
          )
        }
      if (entities.isNotEmpty()) {
        libraryDao.upsertCachedBooks(entities)
        if (bookIndexWriteCount.incrementAndGet() % 5 == 0) {
          libraryDao.pruneCachedBooksToLimit(250)
        }
      }
    }
  }

  companion object {
    private const val EXACT_SUFFICIENCY_THRESHOLD = 5
    private const val MAX_BROADER_RESULTS = 6

    val curatedSuggestions =
      listOf(
        "ألف ليلة وليلة",
        "مقدمة ابن خلدون",
        "طوق الحمامة",
        "تاريخ العلوم",
        "Computer Science",
        "Philosophy",
        "Les Misérables",
        "Jane Austen",
        "Quantum Mechanics",
        "Data Structures",
        "World History",
        "Arabic Literature",
      )

    val curatedTrendingQueries =
      listOf(
        "Machine Learning",
        "ابن خلدون",
        "Clean Architecture",
        "Stoic Philosophy",
        "Python Programming",
        "الأدب العربي",
      )

    val curatedAuthors =
      listOf(
        "ابن خلدون",
        "طه حسين",
        "نجيب محفوظ",
        "Jane Austen",
        "Victor Hugo",
        "Martin Kleppmann",
        "Robert Martin",
        "Marcus Aurelius",
        "Niklaus Wirth",
      )
  }
}
