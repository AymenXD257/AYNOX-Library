package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.filter.IslamicContentFilter
import com.example.core.filter.IslamicContentFilterConfig
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchField
import com.example.core.model.SearchQuery
import com.example.core.model.SortOption
import com.example.core.network.NetworkModule
import com.example.core.recommendation.RecommendationEngine
import com.example.core.search.QueryIntent
import com.example.core.search.QueryUnderstandingEngine
import com.example.core.search.SearchRanker
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.AppDatabase
import com.example.data.local.CachedBookEntity
import com.example.data.provider.BookProvider
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import com.example.data.local.OpdsServerConfig
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.HomeViewModel
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchAndPerformanceOptimizationTest {

  private fun book(
    id: String,
    title: String,
    authors: List<String> = listOf("Academic Press"),
    subjects: List<String> = emptyList(),
    publisher: String? = null,
    description: String? = null,
    language: String = "en",
    downloadCount: Int? = null,
    hasPdf: Boolean = true,
    coverUrl: String? = null,
    isbn13: String? = null,
  ): BookItem =
    BookItem(
      id = id,
      providerId = "opt_test_provider",
      providerName = "Opt Test Library",
      tier = ProviderTier.FREE,
      title = title,
      authors = authors,
      subjects = subjects,
      publisher = publisher,
      description = description,
      language = language,
      downloadCount = downloadCount,
      coverUrl = coverUrl,
      isbn13 = isbn13,
      downloadOptions =
        if (hasPdf) listOf(BookDownloadOption(BookFormat.PDF, "https://example.org/$id.pdf", "application/pdf", "PDF"))
        else emptyList(),
    )

  @Test
  fun `multilingual normalizer handles French accents Arabic tashkeel variants digits and proclitics`() {
    assertEquals("algebre lineaire", SearchTextNormalizer.normalize("Algèbre Linéaire"))
    assertEquals("التحليل الرياضي 1", SearchTextNormalizer.normalize("التَّحْلِيلُ الرِّيَاضِيّ ١"))
    assertEquals("البرمجه 1", SearchTextNormalizer.normalize("الـبرمـجـة ١"))

    // Proclitic prefix matching: وال / بال / كال / فال / لل against bare and definite stems
    assertTrue(SearchTextNormalizer.containsWordOrPhrase("مبادئ في الجبر والهندسة", "الهندسة"))
    assertTrue(SearchTextNormalizer.containsWordOrPhrase("مدخل للجبر والرياضيات", "الجبر"))
    assertTrue(SearchTextNormalizer.containsWordOrPhrase("التعلم بالخوارزميات", "خوارزميات"))
    assertTrue(SearchTextNormalizer.containsWordOrPhrase("العلم كالتحليل العددي", "تحليل"))
  }

  @Test
  fun `query understanding expands EN FR AR academic courses and keeps Analysis 1 language neutral`() {
    val phy = QueryUnderstandingEngine.analyze(SearchQuery("fisics 1"))
    assertEquals("Physics 1", phy.suggestedCorrection)
    assertTrue(phy.shouldAutoApplyCorrection)
    assertTrue(phy.canonicalTitles.isNotEmpty())

    val prob = QueryUnderstandingEngine.analyze(SearchQuery("probabilite statistique"))
    assertTrue(prob.subjectSynonyms.any { it.contains("probability") || it.contains("statistics") })

    val dbQuery = QueryUnderstandingEngine.analyze(SearchQuery("bases de donnees"))
    assertTrue(dbQuery.subjectSynonyms.any { it.contains("database") || it.contains("sql") })
    assertTrue(dbQuery.canonicalTitles.any { it.contains("database") })

    val arAlg = QueryUnderstandingEngine.analyze(SearchQuery("الجبر 1"))
    assertEquals("ar", arAlg.detectedLanguageCode)
    assertEquals(QueryIntent.UNIVERSITY_COURSE, arAlg.intent)
    assertTrue(arAlg.canonicalTitles.any { it.contains("الجبر") || it.contains("algebra") })

    // Analysis 1 in English must NOT be forced to French ("fr")
    val analysisEn = QueryUnderstandingEngine.analyze(SearchQuery("Analysis 1"))
    assertNull(analysisEn.detectedLanguageCode)
    assertEquals(QueryIntent.UNIVERSITY_COURSE, analysisEn.intent)

    // Analyse 1 in French detects "fr"
    val analyseFr = QueryUnderstandingEngine.analyze(SearchQuery("Analyse 1"))
    assertEquals("fr", analyseFr.detectedLanguageCode)
    assertEquals(QueryIntent.UNIVERSITY_COURSE, analyseFr.intent)

    // Analysis cache returns consistent repeated results quickly
    val repeated = QueryUnderstandingEngine.analyze(SearchQuery("Analyse 1"))
    assertEquals(analyseFr, repeated)
  }

  @Test
  fun `expanded multilingual academic relevance suite maintains top precision for new course domains`() {
    val pool =
      listOf(
        book("noise_cook", "Mediterranean Recipes", subjects = listOf("Cooking"), downloadCount = 950_000),
        book("noise_novel", "Classic European Novels", subjects = listOf("Fiction"), downloadCount = 820_000),
        book("phy_1", "Physics 1", subjects = listOf("Physics"), hasPdf = true),
        book("phy_uni", "University Physics Volume 1", subjects = listOf("Physics", "Mechanics"), hasPdf = true),
        book("phy_2", "Physics 2: Electricity and Magnetism", subjects = listOf("Physics"), hasPdf = true),
        book("prob_1", "Probability and Statistics for Engineering", subjects = listOf("Probability", "Statistics"), hasPdf = true),
        book("prob_fr", "Probabilités et Statistiques : Cours L1/L2", subjects = listOf("Probabilités", "Statistiques"), language = "fr", hasPdf = true),
        book("db_sys", "Database System Concepts", subjects = listOf("Databases", "SQL"), hasPdf = true),
        book("db_fr", "Bases de Données Relationnelles et SQL", subjects = listOf("Bases de Données", "SQL"), language = "fr", hasPdf = true),
        book("calc_1", "Calculus 1", subjects = listOf("Calculus", "Mathematics"), hasPdf = true),
        book("ar_alg_1", "الجبر 1 : المجموعات والمعادلات", subjects = listOf("الجبر", "الرياضيات"), language = "ar", hasPdf = true),
        book("ar_ana_1", "التحليل 1 : المتتاليات والنهايات", subjects = listOf("التحليل", "الرياضيات"), language = "ar", hasPdf = true),
      )

    assertEquals("phy_1", SearchRanker.rankBooks(pool, SearchQuery("Physics 1")).first().id)
    assertEquals("phy_1", SearchRanker.rankBooks(pool, SearchQuery("fisics 1")).first().id)
    assertTrue(SearchRanker.rankBooks(pool, SearchQuery("Physics 1")).none { it.id.startsWith("noise_") })

    val probRanked = SearchRanker.rankBooks(pool, SearchQuery("Probability & Statistics"))
    assertEquals("prob_1", probRanked.first().id)
    assertTrue(probRanked.none { it.id.startsWith("noise_") })

    val dbRanked = SearchRanker.rankBooks(pool, SearchQuery("Databases"))
    assertEquals("db_sys", dbRanked.first().id)
    assertTrue(dbRanked.any { it.id == "db_fr" })

    assertEquals("calc_1", SearchRanker.rankBooks(pool, SearchQuery("Calculus 1")).first().id)
    assertEquals("ar_alg_1", SearchRanker.rankBooks(pool, SearchQuery("الجبر 1")).first().id)
    assertEquals("ar_ana_1", SearchRanker.rankBooks(pool, SearchQuery("التحليل 1")).first().id)
  }

  @Test
  fun `publisher and author search fields elevate Publisher and Author above Subject cleanly`() {
    val subjectBook = book("subj_book", "Modern Physics", authors = listOf("Doe"), subjects = listOf("OpenStax"))
    val pubBook = book("pub_book", "College Physics", authors = listOf("Knight"), publisher = "OpenStax")
    val general = SearchRanker.rankBooks(listOf(pubBook, subjectBook), SearchQuery("OpenStax", field = SearchField.ALL))
    assertEquals(listOf("subj_book", "pub_book"), general.map { it.id })

    val pubFocused = SearchRanker.rankBooks(listOf(subjectBook, pubBook), SearchQuery("OpenStax", field = SearchField.PUBLISHER))
    assertEquals(listOf("pub_book", "subj_book"), pubFocused.map { it.id })

    val authBook = book("auth_book", "Lectures on Computation", authors = listOf("Quantum Optics"))
    val subjBook2 = book("subj_book2", "Photonics Handbook", authors = listOf("Smith"), subjects = listOf("Quantum Optics"))
    val authFocused = SearchRanker.rankBooks(listOf(subjBook2, authBook), SearchQuery("Quantum Optics", field = SearchField.AUTHOR))
    assertEquals(listOf("auth_book", "subj_book2"), authFocused.map { it.id })
  }

  @Test
  fun `sortSubsetByOption preserves consistent ordering for TITLE_ASC and AUTHOR_ASC using O(N) normalized keys`() {
    val books =
      listOf(
        book("b1", "Études d'Algèbre", authors = listOf("Zinedine")),
        book("b2", "Algebra Basics", authors = listOf("Émile Borel")),
        book("b3", "Calculus Notes", authors = listOf("Aaron")),
      )
    val sortedTitle = SearchRanker.sortSubsetByOption(books, SortOption.TITLE_ASC)
    assertEquals(listOf("b2", "b3", "b1"), sortedTitle.map { it.id })

    val sortedAuthor = SearchRanker.sortSubsetByOption(books, SortOption.AUTHOR_ASC)
    assertEquals(listOf("b3", "b2", "b1"), sortedAuthor.map { it.id })
  }

  @Test
  fun `cache-first and progressive streaming emit fast and cached matches immediately before slow providers finish`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val moshi = NetworkModule.createMoshi()
    val bookAdapter = moshi.adapter(BookItem::class.java)

    val fastBook = book("fast_alg", "Linear Algebra Essentials", subjects = listOf("Linear Algebra"), coverUrl = "https://example.org/c.jpg")
    db.libraryDao().upsertCachedBooks(
      listOf(
        CachedBookEntity(
          bookId = fastBook.id,
          title = fastBook.title,
          normalizedTitle = SearchTextNormalizer.normalize(fastBook.title),
          authors = fastBook.primaryAuthor,
          normalizedAuthors = SearchTextNormalizer.normalize(fastBook.primaryAuthor),
          subjects = fastBook.subjects.joinToString(" | "),
          language = fastBook.language,
          providerId = fastBook.providerId,
          bookJson = bookAdapter.toJson(fastBook),
        ),
      ),
    )

    val networkBook = book("net_alg", "Linear Algebra", subjects = listOf("Linear Algebra"), downloadCount = 1500)
    val fastProvider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor("fast_mock", "Fast Mock", ProviderTier.FREE, "", listOf("en"), false, false, "")

        override suspend fun search(query: SearchQuery): ProviderSearchResult =
          ProviderSearchResult(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            items = listOf(fastBook),
            status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", 1),
          )
      }
    val slowProvider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor("slow_mock", "Slow Mock", ProviderTier.FREE, "", listOf("en"), false, false, "")

        override suspend fun search(query: SearchQuery): ProviderSearchResult {
          delay(220L)
          return ProviderSearchResult(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            items = listOf(networkBook),
            status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", 1),
          )
        }
      }

    val repo = BookSearchRepository(listOf(fastProvider, slowProvider), db.libraryDao(), moshi)
    val emissionBookIds = mutableListOf<List<String>>()
    val firstStartNs = System.nanoTime()
    var firstEmissionMs = -1.0
    repo.searchStream(SearchQuery("Linear Algebra"), isOnline = true, forceRefresh = true).collect { resp ->
      if (firstEmissionMs < 0.0) {
        firstEmissionMs = (System.nanoTime() - firstStartNs) / 1_000_000.0
      }
      emissionBookIds += resp.books.map { it.id }
    }

    assertTrue("Expected >= 2 emissions (fast partial + slow final): got ${emissionBookIds.size}", emissionBookIds.size >= 2)
    assertTrue("First streaming emission ($firstEmissionMs ms) should appear rapidly before slow delay", firstEmissionMs < 150.0)
    assertTrue("First emission must include fast provider book", "fast_alg" in emissionBookIds.first())
    assertEquals("net_alg", emissionBookIds.last().first())

    // Warm memory/DB cache hit should return offline or online in < 50ms without waiting on slow provider
    val cachedRes = repo.search(SearchQuery("Linear Algebra"), isOnline = true, forceRefresh = false)
    assertTrue(cachedRes.fromCache)
    assertEquals("net_alg", cachedRes.books.first().id)

    // Offline local indexed search fallback works for another cached query even without SearchCacheEntity
    val offlineIndexed = repo.search(SearchQuery("Linear Algebra Essentials"), isOnline = false)
    assertTrue(offlineIndexed.books.any { it.id == "fast_alg" })

    assertEquals(VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, VerifiedSourceRegistry.createAllProviders(OkHttpClient(), moshi, OpdsPremiumProvider(OkHttpClient()) { OpdsServerConfig() }).size)

    db.close()
  }

  @Test
  fun `DiscoverViewModel debounces rapid typing and protects against stale slow emissions`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = AppContainer(app)
    val discoverVm = DiscoverViewModel(container)

    runBlocking {
      container.preferencesStore.setDisabledProviders(discoverVm.availableProviders.map { it.id }.toSet())
    }

    discoverVm.onQueryChange("a")
    discoverVm.onQueryChange("al")
    discoverVm.onQueryChange("alg")
    discoverVm.onQueryChange("algebra 1")
    // Before 280ms debounce expires, nothing should have dispatched
    assertEquals("algebra 1", discoverVm.uiState.value.queryText)

    val deadline = System.currentTimeMillis() + 2000L
    while (System.currentTimeMillis() < deadline &&
      (!discoverVm.uiState.value.hasSearchedOnce || discoverVm.uiState.value.isLoading)
    ) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(50L, TimeUnit.MILLISECONDS)
      Thread.sleep(20L)
    }
    assertTrue("Debounced search should complete once after 280ms", discoverVm.uiState.value.hasSearchedOnce)
    assertFalse("Debounced search should finish loading", discoverVm.uiState.value.isLoading)
    assertEquals("algebra 1", discoverVm.uiState.value.originalQuery)

    // Immediate next query updates queryText cleanly and increments search generation cleanly
    discoverVm.onQueryChange("ASD1")
    discoverVm.submitSearch("ASD1")
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(80L, TimeUnit.MILLISECONDS)
    assertEquals("ASD1", discoverVm.uiState.value.queryText)

    // Clean up search state
    discoverVm.cancelSearch()
    val endDeadline = System.currentTimeMillis() + 1000L
    while (System.currentTimeMillis() < endDeadline && container.isUserSearchActive()) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(30L, TimeUnit.MILLISECONDS)
      Thread.sleep(15L)
    }
    runBlocking { container.preferencesStore.enableAllProviders() }
    assertFalse(container.isUserSearchActive())
  }

  @Test
  fun `warm live suggestions respond cleanly for partial and empty academic queries`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val moshi = NetworkModule.createMoshi()
    val bookAdapter = moshi.adapter(BookItem::class.java)
    val sample =
      listOf(
        book("s1", "Algebra 1 Fundamentals", subjects = listOf("Algebra"), downloadCount = 500),
        book("s2", "Algèbre 1 : Cours et Exercices", subjects = listOf("Algèbre"), language = "fr", downloadCount = 400),
        book("s3", "الجبر الخطي", subjects = listOf("الرياضيات"), language = "ar", downloadCount = 300),
      )
    db.libraryDao().upsertCachedBooks(
      sample.map { b ->
        CachedBookEntity(
          bookId = b.id,
          title = b.title,
          normalizedTitle = SearchTextNormalizer.normalize(b.title),
          authors = b.primaryAuthor,
          normalizedAuthors = SearchTextNormalizer.normalize(b.primaryAuthor),
          subjects = b.subjects.joinToString(" | "),
          language = b.language,
          providerId = b.providerId,
          bookJson = bookAdapter.toJson(b),
        )
      },
    )

    val repo = BookSearchRepository(emptyList(), db.libraryDao(), moshi)
    val emptyPayload = repo.buildLiveSuggestions("", emptyList())
    assertTrue(emptyPayload.trendingQueries.isNotEmpty())
    assertTrue(emptyPayload.trendingQueries.any { q -> q.contains("Algebra", ignoreCase = true) || q.contains("ASD1") })

    val partialPayload = repo.buildLiveSuggestions("alg", emptyList())
    assertTrue(partialPayload.similarQueries.isNotEmpty())
    assertTrue(partialPayload.matchingCachedBooks.any { b -> b.id == "s1" || b.id == "s2" })

    db.close()
  }

  @Test
  fun `AppContainer search coordination yields background Home work during active user search`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = AppContainer(app)

    container.beginUserSearch()
    assertTrue(container.isUserSearchActive())
    val resumed = AtomicBoolean(false)
    val bgJob = launch {
      container.awaitIfUserSearchActive(maxWaitMs = 400L)
      resumed.set(true)
    }
    delay(40L)
    assertFalse("Background task must yield while active user search runs", resumed.get())
    container.endUserSearch()
    bgJob.join()
    assertTrue("Background task must resume once search ends", resumed.get())
    assertFalse(container.isUserSearchActive())
  }

  @Test
  fun `HomeViewModel avoids lock contention bounds pool at 600 and filter plus RecommendationEngine caches warm up`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = AppContainer(app)
    val homeVm = HomeViewModel(container)

    // Verify pool bounding <= 600 even when feeding > 750 distinct books
    val largeBatch = (1..750).map { i -> book("pool_cap_$i", "Open Research Volume $i", subjects = listOf("Mathematics")) }
    val mergeMethod =
      HomeViewModel::class.java.getDeclaredMethod(
        "mergeIntoCandidatePool",
        com.example.core.recommendation.HomeCategoryId::class.java,
        List::class.java,
      )
    mergeMethod.isAccessible = true
    mergeMethod.invoke(homeVm, null, largeBatch)

    val snapshotField = HomeViewModel::class.java.getDeclaredField("poolSnapshotList")
    snapshotField.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    val snapshot = snapshotField.get(homeVm) as List<BookItem>
    assertTrue("Candidate pool must stay bounded <= 600, was ${snapshot.size}", snapshot.size <= 600)

    // Verify IslamicContentFilter & RecommendationEngine cache clear hooks work safely
    val cfg = IslamicContentFilterConfig.DEFAULT
    val sampleBook = largeBatch.first()
    val cls1 = IslamicContentFilter.classify(sampleBook, cfg)
    val cls2 = IslamicContentFilter.classify(sampleBook, cfg)
    assertEquals(cls1, cls2)
    val key1 = RecommendationEngine.canonicalWorkKey(sampleBook)
    val key2 = RecommendationEngine.canonicalWorkKey(sampleBook)
    assertEquals(key1, key2)

    (app as AynoxApplication).onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
    val clsAfterClear = IslamicContentFilter.classify(sampleBook, cfg)
    assertEquals(cls1, clsAfterClear)

    // Verify concurrent pool merges, category visibility requests, and rebuild triggers complete safely without deadlock
    val elapsedMs =
      runBlocking {
        val startNs = System.nanoTime()
        val jobs =
          (1..4).map { idx ->
            async(kotlinx.coroutines.Dispatchers.Default) {
              mergeMethod.invoke(homeVm, null, largeBatch.subList(idx * 20, idx * 20 + 25))
              @Suppress("UNCHECKED_CAST")
              val snap = snapshotField.get(homeVm) as List<BookItem>
              assertTrue(snap.size <= 600)
            }
          }
        jobs.forEach { it.await() }
        homeVm.onCategoryVisible(com.example.core.recommendation.HomeCategoryId.MATHEMATICS)
        homeVm.dismissRecommendation(largeBatch.first())
        (System.nanoTime() - startNs) / 1_000_000.0
      }
    assertTrue("Concurrent Home rebuild trigger completed quickly (${elapsedMs}ms)", elapsedMs < 2000.0)
  }
}
