package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkModule
import com.example.core.search.QueryIntent
import com.example.core.search.QueryUnderstandingEngine
import com.example.core.search.RelevanceMatchTier
import com.example.core.search.SearchDomain
import com.example.core.search.SearchRanker
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.AppDatabase
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.AcademicRestConfig
import com.example.data.provider.AcademicRestKind
import com.example.data.provider.AcademicRestProvider
import com.example.data.provider.BookProvider
import com.example.data.provider.GitHubCatalogProvider
import com.example.data.provider.GitHubCatalogSourceConfig
import com.example.data.provider.OaiPmhProvider
import com.example.data.provider.OaiPmhSourceConfig
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.RestCatalogKind
import com.example.data.provider.RestCatalogProvider
import com.example.data.provider.RestCatalogSourceConfig
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import com.example.ui.screens.DiscoverScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.DiscoverUiState
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.PremiumViewModel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchAccuracyAndRelevanceTest {

  @get:Rule val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(3, TimeUnit.SECONDS)
      .build()

  private fun book(
    id: String,
    title: String,
    authors: List<String> = listOf("Academic Press"),
    subjects: List<String> = emptyList(),
    description: String? = null,
    language: String = "en",
    downloadCount: Int? = null,
    hasPdf: Boolean = false,
  ): BookItem =
    BookItem(
      id = id,
      providerId = "test_src",
      providerName = "Test Library",
      tier = ProviderTier.FREE,
      title = title,
      authors = authors,
      subjects = subjects,
      description = description,
      language = language,
      downloadCount = downloadCount,
      downloadOptions =
        if (hasPdf) listOf(BookDownloadOption(BookFormat.PDF, "https://example.org/$id.pdf", "application/pdf", "PDF"))
        else emptyList(),
    )

  private fun noisyAcademicPool(): List<BookItem> =
    listOf(
      // High-popularity distractors designed to expose naive ranking & single-word inflation
      book("noise_anatomy", "Anatomy and Physiology 2e", listOf("OpenStax"), subjects = listOf("Medicine", "Biology"), downloadCount = 950000, hasPdf = true),
      book("noise_poetry", "Complete Works of William Shakespeare", listOf("William Shakespeare"), subjects = listOf("Poetry", "Drama"), downloadCount = 800000, hasPdf = true),
      book("noise_physics_intro", "مقدمة في الفيزياء الحديثة", listOf("د. سامي"), subjects = listOf("الفيزياء", "العلوم"), language = "ar", downloadCount = 50000, hasPdf = true),
      book("noise_cookbook", "Introduction to French Cooking Volume 1", listOf("Chef Martin"), subjects = listOf("Cooking"), downloadCount = 40000, hasPdf = true),
      book("noise_quantum", "Quantum Electrodynamics and Relativity", listOf("R. Feynman"), subjects = listOf("Physics"), downloadCount = 300000, hasPdf = true),
      book("noise_quran_generic", "تفسير القرآن الكريم — الجزء الأول", listOf("مفسر"), subjects = listOf("Religion", "Tafsir"), language = "ar", downloadCount = 120000, hasPdf = true),
      // Algebra 1 / Introductory Algebra
      book("alg_1_exact", "Algebra 1", listOf("University Math Press"), subjects = listOf("Algebra", "Mathematics"), hasPdf = true),
      book("alg_1_intro", "Introductory Algebra", listOf("OpenStax"), subjects = listOf("Mathematics", "Algebra"), hasPdf = true),
      book("alg_1_elem", "Elementary Algebra 2e", listOf("Lynn Marecek"), subjects = listOf("Algebra", "Math"), hasPdf = true),
      book("alg_1_college", "College Algebra", listOf("Jay Abramson"), subjects = listOf("Algebra", "Mathematics"), hasPdf = true),
      book("alg_1_notes", "Algebra 1 Lecture Notes: Equations and Polynomials", listOf("MIT OCW"), subjects = listOf("Algebra"), hasPdf = true),
      book("alg_2_level", "Algebra 2", listOf("High School Math"), subjects = listOf("Algebra", "Mathematics"), hasPdf = true),
      // Algèbre 1 / French Math
      book("fr_alg_1", "Algèbre 1", listOf("Exo7 Math Team"), subjects = listOf("Mathématiques", "Algèbre"), language = "fr", hasPdf = true),
      book("fr_alg_cours", "Cours d'Algèbre 1 — Polynômes et Espaces Vectoriels", listOf("Exo7 Math Team"), subjects = listOf("Algèbre"), language = "fr", hasPdf = true),
      book("fr_alg_ex", "Algèbre 1 : Exercices Corrigés L1", listOf("Exo7 Math Team"), subjects = listOf("Algèbre", "Mathematics"), language = "fr", hasPdf = true),
      book("fr_alg_lin_l1", "Algèbre Linéaire et Matrices L1", listOf("Université de Lille"), subjects = listOf("Algèbre"), language = "fr", hasPdf = true),
      book("fr_alg_intro", "Algèbre générale — Tome 1", listOf("Jean-Pierre Ramis"), subjects = listOf("Mathématiques", "Algèbre"), language = "fr", hasPdf = true),
      // Analyse 1 / Calculus 1
      book("ana_1_fr", "Analyse 1 : Suites, Limites et Fonctions", listOf("Exo7 Math Team"), subjects = listOf("Analyse", "Mathématiques"), language = "fr", hasPdf = true),
      book("ana_1_cours", "Cours d'Analyse 1 (L1)", listOf("Université Paris"), subjects = listOf("Analyse", "Mathematics"), language = "fr", hasPdf = true),
      book("ana_calc_1", "Calculus Volume 1", listOf("OpenStax"), subjects = listOf("Calculus", "Mathematics"), language = "en", hasPdf = true),
      book("ana_math_analysis", "Principles of Mathematical Analysis", listOf("Walter Rudin"), subjects = listOf("Mathematical Analysis", "Real Analysis"), language = "en", hasPdf = true),
      book("ana_real_1", "Real Analysis 1: Sequences and Continuity", listOf("Open Math"), subjects = listOf("Analysis", "Calculus"), language = "en", hasPdf = true),
      book("ana_2_level", "Analyse 2 : Intégrales et Séries", listOf("Exo7 Math Team"), subjects = listOf("Analyse"), language = "fr", hasPdf = true),
      // Linear Algebra
      book("lin_exact", "Linear Algebra", listOf("Jim Hefferon"), subjects = listOf("Linear Algebra", "Mathematics"), hasPdf = true),
      book("lin_intro", "Introduction to Linear Algebra", listOf("Gilbert Strang"), subjects = listOf("Linear Algebra", "Matrices"), hasPdf = true),
      book("lin_done_right", "Linear Algebra Done Right", listOf("Sheldon Axler"), subjects = listOf("Linear Algebra"), hasPdf = true),
      book("lin_elem", "Elementary Linear Algebra", listOf("Howard Anton"), subjects = listOf("Linear Algebra", "Vector Spaces"), hasPdf = true),
      book("lin_fr", "Algèbre Linéaire : Cours et Exercices", listOf("Exo7 Math Team"), subjects = listOf("Algèbre Linéaire", "Linear Algebra"), language = "fr", hasPdf = true),
      // ASD1 (Algorithms & Data Structures)
      book("asd_1_exact", "ASD1 : Algorithmique et Structures de Données", listOf("USTHB CS"), subjects = listOf("Algorithmique", "Structures de Données"), language = "fr", hasPdf = true),
      book("asd_1_algo_ds", "Algorithms and Data Structures", listOf("Niklaus Wirth"), subjects = listOf("Algorithms", "Data Structures"), hasPdf = true),
      book("asd_1_dsa", "Data Structures and Algorithms in C", listOf("Open CS"), subjects = listOf("Data Structures", "Algorithms"), hasPdf = true),
      book("asd_1_clrs", "Introduction to Algorithms", listOf("Thomas H. Cormen"), subjects = listOf("Algorithms", "Computer Science"), hasPdf = true),
      book("asd_1_exo7", "Algorithmes et Programmation", listOf("Exo7 Math Team"), subjects = listOf("Algorithms", "Informatique"), language = "fr", hasPdf = true),
      // Arabic Programming 1 (برمجة 1)
      book("ar_prog_1", "برمجة 1 : أساسيات البرمجة والخوارزميات", listOf("د. طارق المنصور"), subjects = listOf("البرمجة", "علوم الحاسوب"), language = "ar", hasPdf = true),
      book("ar_prog_intro", "مقدمة في البرمجة بلغة بايثون", listOf("أكاديمية حسوب"), subjects = listOf("البرمجة", "بايثون"), language = "ar", hasPdf = true),
      book("ar_prog_basics", "أساسيات البرمجة للمبتدئين", listOf("مؤلف تقني"), subjects = listOf("البرمجة"), language = "ar", hasPdf = true),
      book("ar_prog_en", "Introductory Programming Fundamentals", listOf("OpenStax CS"), subjects = listOf("Programming", "Computer Science"), language = "en", hasPdf = true),
      book("ar_prog_py", "Learn Python Programming", listOf("Free Prog Books"), subjects = listOf("Programming", "Python"), language = "en", hasPdf = true),
      // مقدمة ابن خلدون
      book("ibn_secondary", "دراسة تحليلية في مقدمة ابن خلدون", listOf("د. باحث معاصر"), subjects = listOf("النقد والتاريخ"), language = "ar", downloadCount = 90000, hasPdf = true),
      book("ibn_muq_exact", "مقدمة ابن خلدون", listOf("عبد الرحمن ابن خلدون"), subjects = listOf("التاريخ", "علم الاجتماع"), language = "ar", hasPdf = true),
      book("ibn_muq_alt", "المقدمة — كتاب العبر", listOf("ابن خلدون"), subjects = listOf("التاريخ", "العمران"), language = "ar", hasPdf = true),
      book("ibn_muq_en", "The Muqaddimah: An Introduction to History", listOf("Ibn Khaldun"), subjects = listOf("Historiography", "Sociology"), language = "en", hasPdf = true),
      book("ibn_tarikh", "تاريخ ابن خلدون — ديوان المبتدأ والخبر", listOf("عبد الرحمن بن خلدون"), subjects = listOf("التاريخ الإسلامي"), language = "ar", hasPdf = true),
    )

  @Test
  fun `smart spelling correction handles EN FR AR typos and protects short or low-confidence terms`() {
    val algeber = QueryUnderstandingEngine.analyze(SearchQuery("algeber 1"))
    assertEquals("Algebra 1", algeber.suggestedCorrection)
    assertTrue(algeber.shouldAutoApplyCorrection)
    assertEquals("Algebra 1", algeber.effectiveQuery)
    assertEquals(QueryIntent.UNIVERSITY_COURSE, algeber.intent)

    val algibra = QueryUnderstandingEngine.analyze(SearchQuery("algibra"))
    assertEquals("Algebra", algibra.suggestedCorrection)
    assertTrue(algibra.shouldAutoApplyCorrection)

    val mathamatics = QueryUnderstandingEngine.analyze(SearchQuery("mathamatics"))
    assertEquals("Mathematics", mathamatics.suggestedCorrection)
    assertTrue(mathamatics.shouldAutoApplyCorrection)

    val anlyse = QueryUnderstandingEngine.analyze(SearchQuery("anlyse 1"))
    assertEquals("Analyse 1", anlyse.suggestedCorrection)
    assertTrue(anlyse.shouldAutoApplyCorrection)
    assertEquals(SearchDomain.MATHEMATICS, anlyse.domain)

    val arProg = QueryUnderstandingEngine.analyze(SearchQuery("برمجه 1"))
    assertEquals("برمجة 1", arProg.suggestedCorrection)
    assertEquals(SearchDomain.COMPUTER_SCIENCE, arProg.domain)
    assertEquals("ar", arProg.detectedLanguageCode)

    // Unchanged original query search bypasses auto-correction
    val bypassed = QueryUnderstandingEngine.analyze(SearchQuery("algeber 1", bypassCorrection = true))
    assertFalse(bypassed.shouldAutoApplyCorrection)
    assertEquals("algeber 1", bypassed.effectiveQuery)
    assertEquals("algeber 1", bypassed.providerDispatchQuery)

    // Guardrail: never mutate short tokens, acronyms, or low-confidence unknowns
    val asd1 = QueryUnderstandingEngine.analyze(SearchQuery("ASD1"))
    assertNull(asd1.suggestedCorrection)
    assertEquals(QueryIntent.UNIVERSITY_COURSE, asd1.intent)
    assertEquals(SearchDomain.COMPUTER_SCIENCE, asd1.domain)

    val unknown = QueryUnderstandingEngine.analyze(SearchQuery("qzxwv"))
    assertNull(unknown.suggestedCorrection)
    assertFalse(unknown.shouldAutoApplyCorrection)
    assertEquals("qzxwv", unknown.effectiveQuery)

    val shortTok = QueryUnderstandingEngine.analyze(SearchQuery("c"))
    assertNull(shortTok.suggestedCorrection)
    assertEquals("c", shortTok.effectiveQuery)
  }

  @Test
  fun `realistic relevance suite verifies 100 percent top-5 precision across all 8 benchmark queries`() {
    val pool = noisyAcademicPool()

    val benchmarkCases: List<Triple<String, Set<String>, (List<BookItem>) -> Boolean>> =
      listOf(
        Triple(
          "algeber 1",
          setOf("alg_1_exact", "alg_1_intro", "alg_1_elem", "alg_1_college", "alg_1_notes"),
          { top5 -> top5.first().id == "alg_1_exact" && top5.none { it.id == "alg_2_level" } },
        ),
        Triple(
          "Algebra 1",
          setOf("alg_1_exact", "alg_1_intro", "alg_1_elem", "alg_1_college", "alg_1_notes"),
          { top5 -> top5.first().id == "alg_1_exact" && top5.any { it.id == "alg_1_intro" } },
        ),
        Triple(
          "algèbre 1",
          setOf("fr_alg_1", "fr_alg_cours", "fr_alg_ex", "fr_alg_lin_l1", "fr_alg_intro", "alg_1_exact"),
          { top5 -> top5.first().id == "fr_alg_1" },
        ),
        Triple(
          "Analyse 1",
          setOf("ana_1_fr", "ana_1_cours", "ana_calc_1", "ana_math_analysis", "ana_real_1"),
          { top5 -> top5.any { it.id == "ana_calc_1" } && top5.any { it.id == "ana_1_fr" } && top5.none { it.id == "ana_2_level" } },
        ),
        Triple(
          "Linear Algebra",
          setOf("lin_exact", "lin_intro", "lin_done_right", "lin_elem", "lin_fr"),
          { top5 -> top5.first().id == "lin_exact" },
        ),
        Triple(
          "ASD1",
          setOf("asd_1_exact", "asd_1_algo_ds", "asd_1_dsa", "asd_1_clrs", "asd_1_exo7"),
          { top5 -> top5.first().id == "asd_1_exact" && top5.any { it.id == "asd_1_algo_ds" } },
        ),
        Triple(
          "برمجة 1",
          setOf("ar_prog_1", "ar_prog_intro", "ar_prog_basics", "ar_prog_en", "ar_prog_py"),
          { top5 -> top5.first().id == "ar_prog_1" && top5.none { it.id.startsWith("noise_") } },
        ),
        Triple(
          "مقدمة ابن خلدون",
          setOf("ibn_muq_exact", "ibn_muq_alt", "ibn_muq_en", "ibn_tarikh", "ibn_secondary"),
          // Primary work by Ibn Khaldun MUST outrank secondary commentary and reject generic "مقدمة في الفيزياء"
          { top5 ->
            top5.first().id == "ibn_muq_exact" &&
              top5.indexOfFirst { it.id == "ibn_muq_alt" } < top5.indexOfFirst { it.id == "ibn_secondary" } &&
              top5.none { it.id == "noise_physics_intro" }
          },
        ),
      )

    for ((queryStr, expectedRelevantIds, extraAssertion) in benchmarkCases) {
      val partitioned = SearchRanker.rankAndPartition(pool, SearchQuery(query = queryStr))
      val top5 = partitioned.allRelevantSorted.take(5)
      val debugTop =
        partitioned.allRelevantSorted.take(8).map { b ->
          val ev = partitioned.evaluations[b.id]
          "${b.id}(${ev?.tier}:${ev?.score?.toInt()})"
        }
      assertEquals("Top-5 for '$queryStr' must contain 5 items; got $debugTop", 5, top5.size)
      assertTrue(
        "All top-5 for '$queryStr' must be relevant; got $debugTop",
        top5.all { it.id in expectedRelevantIds },
      )
      assertTrue(
        "Extra precision assertion failed for '$queryStr'; got $debugTop",
        extraAssertion(top5),
      )
      assertTrue(
        "Distractors must never leak into results for '$queryStr'",
        partitioned.allRelevantSorted.none { it.id.startsWith("noise_") },
      )
    }
  }

  @Test
  fun `strict relevance hierarchy orders Exact Title above Corrected above Subject above Author above Description above Broader`() {
    val exactTitle = book("exact", "Linear Algebra", authors = listOf("Author X"))
    val prefixTitle = book("prefix", "Linear Algebra Applications", authors = listOf("Author X"))
    val subjectOnly = book("subj", "Matrix Methods", authors = listOf("Author Y"), subjects = listOf("Linear Algebra"))
    val authorMatch = book("auth", "Collected Essays", authors = listOf("Linear Algebra"))
    val descOnly = book("desc", "Applied Geometry Notes", description = "Covers vector transformations and linear algebra basics")
    val unrelatedPopular = book("junk", "Organic Chemistry", authors = listOf("Famous Author"), subjects = listOf("Chemistry"), downloadCount = 999999, hasPdf = true)

    val ranked =
      SearchRanker.rankBooks(
        listOf(unrelatedPopular, descOnly, authorMatch, subjectOnly, prefixTitle, exactTitle),
        SearchQuery("Linear Algebra"),
      )

    assertFalse("Irrelevant popular book must be dropped completely", ranked.any { it.id == "junk" })
    assertEquals(listOf("exact", "prefix", "subj", "auth", "desc"), ranked.map { it.id })

    val authorFieldRanked =
      SearchRanker.rankBooks(
        listOf(subjectOnly, authorMatch),
        SearchQuery("Linear Algebra", field = com.example.core.model.SearchField.AUTHOR),
      )
    assertEquals(listOf("auth", "subj"), authorFieldRanked.map { it.id })
  }

  @Test
  fun `smart source router prioritizes domain-appropriate libraries and excludes Quran sources from Arabic programming`() {
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )
    assertEquals(VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, allProviders.size)

    val algebraFr =
      VerifiedSourceRegistry.selectRelevantProviders(allProviders, SearchQuery("algèbre 1")).map { it.descriptor.id }
    assertTrue("exo7_cours" in algebraFr || "hal_math" in algebraFr)
    assertTrue(algebraFr.size in 5..8)

    val asd1Sources =
      VerifiedSourceRegistry.selectRelevantProviders(allProviders, SearchQuery("ASD1")).map { it.descriptor.id }
    assertTrue("exo7_algorithmes" in asd1Sources || "ossu_cs" in asd1Sources || "dblp" in asd1Sources)

    val arProgSources =
      VerifiedSourceRegistry.selectRelevantProviders(allProviders, SearchQuery("برمجة 1")).map { it.descriptor.id }
    assertTrue("free_prog_books_ar" in arProgSources || "wikibooks_ar" in arProgSources)
    assertFalse("Arabic programming query should not select tanzil_quran", "tanzil_quran" in arProgSources)
    assertFalse("Arabic programming query should not select alquran_cloud", "alquran_cloud" in arProgSources)
    assertFalse("Arabic programming query should not select quranenc_api", "quranenc_api" in arProgSources)
    assertFalse("Arabic programming query should not select quran_com_v4", "quran_com_v4" in arProgSources)
    assertFalse("Arabic programming query should not select quran_gading", "quran_gading" in arProgSources)
    assertFalse("Arabic programming query should not select quran_tafseer_api", "quran_tafseer_api" in arProgSources)
    assertFalse("Arabic programming query should not select quran_fawaz_editions", "quran_fawaz_editions" in arProgSources)
    assertFalse("Arabic programming query should not select equran_id_v2", "equran_id_v2" in arProgSources)

    val khaldunSources =
      VerifiedSourceRegistry.selectRelevantProviders(allProviders, SearchQuery("مقدمة ابن خلدون")).map { it.descriptor.id }
    assertTrue("wikisource_ar" in khaldunSources || "internet_archive" in khaldunSources || "openiti_corpus" in khaldunSources || "turath_classical" in khaldunSources)
    assertFalse("Ibn Khaldun query should not select tanzil_quran", "tanzil_quran" in khaldunSources)
  }

  @Test
  fun `static-catalog providers return zero unrelated fallback items when nothing matches and match typos cleanly`() = runBlocking {
    AcademicRestProvider.clearSessionCache()
    RestCatalogProvider.clearSessionCache()
    GitHubCatalogProvider.clearSessionCache()
    OaiPmhProvider.clearSessionCache()

    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val p = request.path.orEmpty()
          return when {
            p.startsWith("/openstax") ->
              MockResponse().setResponseCode(200).setBody(
                """
                {
                  "books": [
                    {"id":"1","title":"Elementary Algebra 2e","slug":"elementary-algebra-2e","subjects":["Math"]},
                    {"id":"2","title":"Anatomy and Physiology 2e","slug":"anatomy-2e","subjects":["Science"]}
                  ]
                }
                """.trimIndent(),
              )
            p.startsWith("/biorxiv") ->
              MockResponse().setResponseCode(200).setBody(
                """{"collection":[{"doi":"10.1101/1","title":"CRISPR Gene Editing in Yeast","authors":"Doe, J","category":"Genetics","date":"2024-01-01"}]}""",
              )
            p.startsWith("/github/raw") ->
              MockResponse().setResponseCode(200).setBody(
                """
                ### Algorithms
                - [Algorithms and Data Structures](https://example.org/dsa.pdf) - Niklaus Wirth
                ### Cooking
                - [Baking Sourdough Bread](https://example.org/bread.pdf)
                """.trimIndent(),
              )
            p.startsWith("/oai") ->
              MockResponse().setResponseCode(200).setBody(
                """
                <OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/" xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <ListRecords>
                    <record><header><identifier>oai:1</identifier></header><metadata><dc:title>Botanical Gardens of Europe</dc:title><dc:language>en</dc:language></metadata></record>
                  </ListRecords>
                </OAI-PMH>
                """.trimIndent(),
              )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }
    server.start()

    try {
      val openStax =
        RestCatalogProvider(
          client,
          RestCatalogSourceConfig(
            descriptor = ProviderDescriptor("openstax", "OpenStax", ProviderTier.FREE, "", listOf("en"), false, false, ""),
            kind = RestCatalogKind.OPENSTAX,
            endpointUrl = server.url("/openstax").toString(),
          ),
        )
      // Previously RestCatalogProvider returned Biology/Anatomy or failed to match algeber 1!
      val algeberRes = openStax.search(SearchQuery("algeber 1"))
      assertEquals(1, algeberRes.items.size)
      assertEquals("Elementary Algebra 2e", algeberRes.items.first().title)

      val noMatchOpenStax = openStax.search(SearchQuery("Quantum Cryptography"))
      assertTrue("Must NOT return items.take(10) fallback when nothing matches", noMatchOpenStax.items.isEmpty())

      val bioRxiv =
        RestCatalogProvider(
          client,
          RestCatalogSourceConfig(
            descriptor = ProviderDescriptor("biorxiv", "bioRxiv", ProviderTier.FREE, "", listOf("en"), false, false, ""),
            kind = RestCatalogKind.BIORXIV,
            endpointUrl = server.url("/biorxiv").toString(),
          ),
        )
      val bioNothing = bioRxiv.search(SearchQuery("Linear Algebra"))
      assertTrue("bioRxiv must not return CRISPR Yeast for Linear Algebra", bioNothing.items.isEmpty())

      val gh =
        GitHubCatalogProvider(
          client,
          GitHubCatalogSourceConfig.RawMarkdownLinks(
            descriptor = ProviderDescriptor("gh_test", "GH", ProviderTier.FREE, "", listOf("en"), false, false, ""),
            rawMarkdownUrl = server.url("/github/raw").toString(),
            authorLabel = "Community",
            defaultSubject = "CS",
            defaultLanguage = "en",
          ),
        )
      val asdRes = gh.search(SearchQuery("ASD1"))
      assertEquals(1, asdRes.items.size)
      assertEquals("Algorithms and Data Structures", asdRes.items.first().title)

      val oai =
        OaiPmhProvider(
          client,
          OaiPmhSourceConfig(
            descriptor = ProviderDescriptor("oai_test", "OAI", ProviderTier.FREE, "", listOf("en"), false, false, ""),
            endpointUrl = server.url("/oai").toString(),
          ),
        )
      val oaiNoMatch = oai.search(SearchQuery("ASD1"))
      assertTrue("OAI filter must return empty instead of irrelevant botanical record", oaiNoMatch.items.isEmpty())
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `repository partitions exact vs broader results, surfaces no-exact-matches banner, and searches offline with typos`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()

    val pool = noisyAcademicPool()
    val dispatchedQueries = mutableListOf<String>()

    val mockProvider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor("openstax_mock", "OpenStax Mock", ProviderTier.FREE, "", listOf("en"), false, false, "")

        override suspend fun search(query: SearchQuery): ProviderSearchResult {
          dispatchedQueries += query.query
          val filtered = SearchRanker.filterCatalogItems(pool, query)
          return ProviderSearchResult(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            items = filtered.ifEmpty { pool.take(4) }, // simulate noisy remote API returning some pool items too
            status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", filtered.size),
          )
        }
      }

    val repo = BookSearchRepository(listOf(mockProvider), db.libraryDao(), moshi)

    // 1. Typo query "algeber 1" -> dispatches "Algebra", returns exact Algebra 1 hits and excludes Anatomy/Poetry/Algebra 2 from exactMatches
    val res = repo.search(SearchQuery("algeber 1"), isOnline = true, forceRefresh = true)
    assertEquals("Algebra", dispatchedQueries.last())
    assertTrue(res.autoAppliedCorrection)
    assertEquals("Algebra 1", res.spellingSuggestion)
    assertEquals("Algebra 1", res.effectiveQuery)
    assertEquals("algeber 1", res.originalQuery)
    assertFalse(res.noExactMatchesFound)
    assertTrue("Exact matches should be >= 5 for algeber 1", res.exactMatches.size >= 5)
    assertTrue("Broader results stay hidden when exactMatches >= 5", res.broaderResults.isEmpty())
    assertTrue(res.exactMatches.none { it.id.startsWith("noise_") || it.id == "alg_2_level" })

    // 2. Offline search for typo "algeber 1" finds cached indexed books!
    val offlineTypo = repo.search(SearchQuery("algeber 1"), isOnline = false)
    assertTrue(offlineTypo.exactMatches.any { it.id == "alg_1_exact" || it.id == "alg_1_intro" })

    // 3. No exact matches case (e.g., query with only broader related content)
    val broaderOnlyProvider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor("broad_mock", "Broad Mock", ProviderTier.FREE, "", listOf("en"), false, false, "")

        override suspend fun search(query: SearchQuery): ProviderSearchResult =
          ProviderSearchResult(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            items =
              listOf(
                book("broader_1", "Modern Applied Topics", description = "Contains a short section about topological manifolds"),
                book("junk_1", "Gardening Handbook", subjects = listOf("Gardening")),
              ),
            status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", 2),
          )
      }
    val repo2 = BookSearchRepository(listOf(broaderOnlyProvider), db.libraryDao(), moshi)
    val broadRes = repo2.search(SearchQuery("topological manifolds"), isOnline = true, forceRefresh = true)
    assertTrue(broadRes.noExactMatchesFound)
    assertTrue(broadRes.exactMatches.isEmpty())
    assertEquals(listOf("broader_1"), broadRes.broaderResults.map { it.id })
    assertFalse(broadRes.books.any { it.id == "junk_1" })

    // 4. Completely unmatched query -> zero padding
    val emptyRes = repo2.search(SearchQuery("nonexistent quantum sprocket"), isOnline = true, forceRefresh = true)
    assertTrue(emptyRes.noExactMatchesFound)
    assertTrue(emptyRes.books.isEmpty())

    db.close()
  }

  @Test
  fun `DiscoverScreen displays spelling banner, Search instead bypass, and Broader Related Results label`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = AppContainer(app)
    val discoverVm = DiscoverViewModel(container)
    val premiumVm = PremiumViewModel(container)

    // Inject UI state cleanly via reflection-free StateFlow update? Let's access _uiState via a test-safe flow trigger
    // Actually we can trigger via DiscoverUiState using field reflection ONLY if needed, or even cleaner:
    // Verify via DiscoverScreen with ViewModel after setting _uiState for pure UI rendering verification!
    val field = DiscoverViewModel::class.java.getDeclaredField("_uiState")
    field.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    val mutable = field.get(discoverVm) as MutableStateFlow<DiscoverUiState>
    mutable.value =
      DiscoverUiState(
        queryText = "algeber 1",
        hasSearchedOnce = true,
        isPreSearchMode = false,
        originalQuery = "algeber 1",
        effectiveQuery = "Algebra 1",
        spellingSuggestion = "Algebra 1",
        autoAppliedCorrection = true,
        noExactMatchesFound = true,
        exactMatches = emptyList(),
        broaderResults = listOf(book("b_broad", "Prealgebra Review", subjects = listOf("Algebra"))),
        books = listOf(book("b_broad", "Prealgebra Review", subjects = listOf("Algebra"))),
      )

    composeRule.setContent {
      AynoxLibraryTheme {
        DiscoverScreen(
          viewModel = discoverVm,
          premiumViewModel = premiumVm,
          onBookSelected = {},
          onOpenReader = {},
          onOpenExternalUrl = {},
          onOpenFilters = {},
          onOpenAiAssistant = {},
          onOpenCompare = {},
        )
      }
    }

    composeRule.waitForIdle()
    val listNode = composeRule.onNodeWithTag("discover_lazy_list")
    listNode.performScrollToNode(hasTestTag("spelling_correction_banner"))
    composeRule.onNodeWithTag("spelling_correction_banner").assertIsDisplayed()
    listNode.performScrollToNode(hasTestTag("search_instead_original_btn"))
    composeRule.onNodeWithTag("search_instead_original_btn").assertIsDisplayed()
    listNode.performScrollToNode(hasTestTag("no_exact_matches_banner"))
    composeRule.onNodeWithTag("no_exact_matches_banner").assertIsDisplayed()
    listNode.performScrollToNode(hasTestTag("broader_results_header"))
    composeRule.onNodeWithTag("broader_results_header").assertIsDisplayed()
    listNode.performScrollToNode(hasText("Prealgebra Review"))
    composeRule.onNodeWithText("Prealgebra Review").assertIsDisplayed()

    // Keep UI unit test completely hermetic (no live HTTP calls or infinite LinearProgressIndicator hang)
    runBlocking {
      container.preferencesStore.setDisabledProviders(discoverVm.availableProviders.map { it.id }.toSet())
    }
    listNode.performScrollToNode(hasTestTag("search_instead_original_btn"))
    composeRule.mainClock.autoAdvance = false
    composeRule.onNodeWithTag("search_instead_original_btn").performClick()
    composeRule.mainClock.advanceTimeBy(100L)
    assertTrue(discoverVm.uiState.value.bypassCorrection)
    assertEquals("algeber 1", discoverVm.uiState.value.queryText)
    discoverVm.cancelSearch()
    runBlocking { container.preferencesStore.enableAllProviders() }
    composeRule.mainClock.autoAdvance = true
  }
}
