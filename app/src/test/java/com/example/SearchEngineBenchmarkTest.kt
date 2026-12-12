package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkModule
import com.example.core.search.QueryUnderstandingEngine
import com.example.core.search.SearchRanker
import com.example.data.local.AppDatabase
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.BookProvider
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchEngineBenchmarkTest {

  private fun usedHeapKb(): Long {
    val rt = Runtime.getRuntime()
    return (rt.totalMemory() - rt.freeMemory()) / 1024L
  }

  private fun buildHeterogeneousPool(size: Int): List<BookItem> {
    val templates =
      listOf(
        Triple("Linear Algebra and Its Applications", listOf("Mathematics", "Linear Algebra"), "en"),
        Triple("Algèbre 1 : Cours et Exercices Corrigés", listOf("Algèbre", "Mathématiques"), "fr"),
        Triple("Analyse 1 : Suites, Limites et Continuité", listOf("Analyse", "Mathématiques"), "fr"),
        Triple("Algorithmique et Structures de Données ASD1", listOf("Algorithms", "Informatique"), "fr"),
        Triple("Calculus: Early Transcendentals", listOf("Calculus", "Mathematics"), "en"),
        Triple("الجبر الخطي وتطبيقاته", listOf("الجبر", "الرياضيات"), "ar"),
        Triple("مقدمة ابن خلدون في التاريخ والاجتماع", listOf("التاريخ", "التراث العربي"), "ar"),
        Triple("حصن المسلم من أذكار الكتاب والسنة", listOf("أذكار", "الحديث"), "ar"),
        Triple("Introduction to Algorithms and Data Structures", listOf("Algorithms", "Computer Science"), "en"),
        Triple("Mediterranean Cooking Recipes Popular Edition", listOf("Cooking", "Food"), "en"),
        Triple("Victorian Gardening & Roses", listOf("Gardening", "Botany"), "en"),
        Triple("The Rust Programming Language", listOf("Rust", "Programming"), "en"),
      )
    return (0 until size).map { i ->
      val (title, subj, lang) = templates[i % templates.size]
      val suffix = if (i < templates.size) "" else " Vol ${(i / templates.size) + 1}"
      BookItem(
        id = "bench_src_${i % 15}_$i",
        providerId = if (i % 3 == 0) "exo7_cours" else if (i % 3 == 1) "open_library" else "gh_mml_book",
        providerName = if (i % 3 == 0) "Exo7 Math" else if (i % 3 == 1) "Open Library" else "Mathematics for ML",
        tier = ProviderTier.FREE,
        title = "$title$suffix",
        authors = listOf("Prof. Author ${i % 11}"),
        description = "Academic treatise covering ${subj.joinToString(", ")} with proofs and exercises.",
        subjects = subj,
        language = lang,
        publishedDate = "${1998 + (i % 27)}",
        coverUrl = if (i % 2 == 0) "https://covers.example.org/$i.jpg" else null,
        downloadCount = if (i >= 9 && i % 12 in 9..10) 900_000 else (i % 120) + 10,
        downloadOptions =
          listOf(
            BookDownloadOption(BookFormat.PDF, "https://example.org/b_$i.pdf", "application/pdf", "PDF"),
          ),
      )
    }
  }

  @Test
  fun `benchmark search engine query understanding routing ranking and streaming latency`() = runBlocking {
    val queries =
      listOf(
        "Algebra 1",
        "Analyse 1",
        "ASD1",
        "Linear Algebra",
        "Calculus",
        "algebr linere",
        "fisics 1",
        "algoritm data structur",
        "الجبر الخطي",
        "التحليل 1",
        "ابن خلدون",
        "hisn al muslim",
        "muqaddimah ibn khaldun",
        "Rust programming",
        "quantum mechanics",
      )

    // 1. QueryUnderstandingEngine cold + warm benchmark
    val quColdStart = System.nanoTime()
    queries.forEach { q -> QueryUnderstandingEngine.analyze(SearchQuery(q)) }
    val quColdMs = (System.nanoTime() - quColdStart) / 1_000_000.0

    val quWarmStart = System.nanoTime()
    repeat(100) {
      queries.forEach { q -> QueryUnderstandingEngine.analyze(SearchQuery(q)) }
    }
    val quWarmMs = (System.nanoTime() - quWarmStart) / 1_000_000.0

    // 2. Registry creation + 400-source routing benchmark
    val client = OkHttpClient.Builder().connectTimeout(2, TimeUnit.SECONDS).build()
    val moshi = NetworkModule.createMoshi()
    val regStart = System.nanoTime()
    val providers =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )
    val regCreateMs = (System.nanoTime() - regStart) / 1_000_000.0

    val routingQueries =
      listOf(
        SearchQuery("Linear Algebra", libraryCategoryId = LibraryCategory.MATH_STATS.id),
        SearchQuery("Analyse 1", language = LanguageFilter.FRENCH),
        SearchQuery("ASD1", language = LanguageFilter.FRENCH),
        SearchQuery("Rust Programming", libraryCategoryId = LibraryCategory.CS_PROGRAMMING.id),
        SearchQuery("الجبر 1", libraryCategoryId = LibraryCategory.ARABIC_LIBRARIES.id),
        SearchQuery("ابن خلدون", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
        SearchQuery("USTHB Algérie", libraryCategoryId = LibraryCategory.ACADEMIC_RESEARCH.id),
        SearchQuery("Calculus", libraryCategoryId = LibraryCategory.OPEN_TEXTBOOKS.id),
      )
    val routeStart = System.nanoTime()
    var routedTotal = 0
    repeat(25) {
      routingQueries.forEach { rq ->
        routedTotal += VerifiedSourceRegistry.selectRelevantProviders(providers, rq, defaultMaxSources = 7).size
      }
    }
    val routeMs = (System.nanoTime() - routeStart) / 1_000_000.0
    assertTrue(routedTotal > 0)

    // 3. SearchRanker + partition benchmark over 240-book pool
    val pool = buildHeterogeneousPool(240)
    System.gc()
    val heapBeforeRank = usedHeapKb()
    val rankStart = System.nanoTime()
    var rankedCount = 0
    repeat(10) {
      queries.forEach { q ->
        val p = SearchRanker.rankAndPartition(pool, SearchQuery(q))
        rankedCount += p.exactMatches.size + p.broaderResults.size
      }
    }
    val rankMs = (System.nanoTime() - rankStart) / 1_000_000.0
    val heapAfterRank = usedHeapKb()
    assertTrue(rankedCount > 0)

    // 4. Repository searchStream (cold + warm cache)
    val app = ApplicationProvider.getApplicationContext<Application>()
    val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    try {
      val fakeProviders =
        (0 until 7).map { idx ->
          val desc =
            ProviderDescriptor(
              id = "bench_p_$idx",
              name = "Bench Library $idx",
              tier = ProviderTier.FREE,
              tagline = "Bench",
              supportedLanguages = listOf("en", "fr", "ar"),
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "",
            )
          object : BookProvider {
            override val descriptor: ProviderDescriptor = desc
            override suspend fun search(query: SearchQuery): ProviderSearchResult {
              delay(if (idx < 3) 5L else 25L)
              return ProviderSearchResult(
                providerId = desc.id,
                providerName = desc.name,
                tier = desc.tier,
                items = pool.subList(idx * 10, idx * 10 + 10),
                hasMore = false,
                status = ProviderStatus(desc.id, desc.name, desc.tier, ProviderStatusState.ONLINE, "OK", 10, 5L),
              )
            }
          }
        }
      val repo = BookSearchRepository(fakeProviders, db.libraryDao(), moshi)
      val coldStreamStart = System.nanoTime()
      val coldResponses = repo.searchStream(SearchQuery("Linear Algebra"), isOnline = true, forceRefresh = true).toList()
      val coldStreamMs = (System.nanoTime() - coldStreamStart) / 1_000_000.0
      assertTrue(coldResponses.isNotEmpty())

      val warmStreamStart = System.nanoTime()
      val warmResponses = repo.searchStream(SearchQuery("Linear Algebra"), isOnline = true, forceRefresh = false).toList()
      val warmStreamMs = (System.nanoTime() - warmStreamStart) / 1_000_000.0
      assertTrue(warmResponses.isNotEmpty())

      println(
        "SEARCH_BENCH quColdMs=%.2f quWarmMs=%.2f regCreateMs=%.2f route200Ms=%.2f rank150x240Ms=%.2f rankHeapDeltaKb=%d streamColdMs=%.2f streamWarmMs=%.2f"
          .format(
            quColdMs,
            quWarmMs,
            regCreateMs,
            routeMs,
            rankMs,
            heapAfterRank - heapBeforeRank,
            coldStreamMs,
            warmStreamMs,
          ),
      )
    } finally {
      db.close()
    }
  }
}
