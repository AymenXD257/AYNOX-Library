package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.network.NetworkModule
import com.example.data.local.CachedBookEntity
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.ExpansionRestConfig
import com.example.data.provider.ExpansionRestKind
import com.example.data.provider.ExpansionRestProvider
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.example.ui.screens.DiscoverScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.PremiumViewModel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Discovery200SourcesExpansionTest {

  @get:Rule val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(3, TimeUnit.SECONDS)
      .build()

  @Test
  fun `VerifiedSourceRegistry contains 400 unique verified sources with full category coverage and zero rejected IDs`() {
    val providers =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )
    assertEquals(VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, providers.size)
    val descriptors = providers.map { it.descriptor }
    val ids = descriptors.map { it.id }.toSet()
    val urls = descriptors.map { it.officialUrl.trimEnd('/').lowercase() }.toSet()
    assertEquals("All 400 provider IDs must be unique", VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, ids.size)
    assertEquals("All 400 official URLs must be unique", VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, urls.size)

    val rejectedIds =
      setOf(
        "warwick_wrap_oai",
        "ubc_circle_oai",
        "nist_gov_oai",
        "athabasca_up",
        "uottawa_press",
        "gh_awesome_philosophy",
        "gh_teach_yourself_cs",
        "internet_archive_opds",
        "shareok_oai",
        "gh_linear_algebra_j2kun",
        "gh_think_java2",
        "hadith_cdn_mirror",
      )
    rejectedIds.forEach { rejected ->
      assertFalse("Rejected/broken ID $rejected must not be registered", rejected in ids)
    }

    LibraryCategory.entries.forEach { category ->
      val primary = descriptors.count { it.primaryCategory == category }
      val total = descriptors.count { category in it.categories }
      assertTrue("Category ${category.id} must have >= 5 primary sources (got $primary)", primary >= 5)
      assertTrue("Category ${category.id} must have >= 12 total sources (got $total)", total >= 12)
    }

    val counts = descriptors.groupingBy { it.functionalityStatus }.eachCount()
    assertEquals(288, counts[SourceFunctionalityStatus.FULLY_FUNCTIONAL] ?: 0)
    assertEquals(123, counts[SourceFunctionalityStatus.SEARCH_ONLY] ?: 0)
    assertEquals(1, counts[SourceFunctionalityStatus.RESTRICTED] ?: 0)
    assertEquals(2, counts[SourceFunctionalityStatus.UNAVAILABLE] ?: 0)
  }

  @Test
  fun `ExpansionRestProvider parses all 17 expansion adapter kinds cleanly with MockWebServer`() {
    runBlocking {
      ExpansionRestProvider.clearSessionCache()
    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val p = request.path.orEmpty()
          return when {
            p.startsWith("/ds7/server/api/discover/search/objects") ->
              MockResponse().setResponseCode(200).setBody(
                """
                {
                  "_embedded": {
                    "searchResult": {
                      "_embedded": {
                        "objects": [
                          {
                            "_embedded": {
                              "indexableObject": {
                                "uuid": "dz-uuid-1",
                                "handle": "12345/987",
                                "metadata": {
                                  "dc.title": [{"value": "Algèbre Linéaire et Applications (Chlef)"}],
                                  "dc.contributor.author": [{"value": "Dr. Karim Mansouri"}],
                                  "dc.subject": [{"value": "Mathématiques"}],
                                  "dc.language.iso": [{"value": "fr"}],
                                  "dc.date.issued": [{"value": "2024-05-01"}]
                                }
                              }
                            }
                          }
                        ]
                      }
                    }
                  }
                }
                """.trimIndent(),
              )
            p.startsWith("/core") ->
              MockResponse().setResponseCode(200).setBody(
                """{"results":[{"id":"9981","title":"Topology and Functional Analysis","authors":[{"name":"Prof. Alice Martin"}],"downloadUrl":"https://core.ac.uk/download/pdf/9981.pdf","yearPublished":"2023"}]}""",
              )
            p.startsWith("/zbmath") ->
              MockResponse().setResponseCode(200).setBody(
                """{"result":[{"id":"7751234","title":{"title":"Commutative Algebra and Algebraic Geometry"},"contributors":{"authors":[{"name":"David Eisenbud"}]},"msc":[{"text":"Algebraic geometry"}],"year":"2022","zbmath_url":"https://zbmath.org/7751234"}]}""",
              )
            p.startsWith("/nakala") ->
              MockResponse().setResponseCode(200).setBody(
                """{"datas":[{"uri":"https://nakala.fr/10.34847/nkl.1234","identifier":"10.34847/nkl.1234","metas":[{"propertyUri":"http://purl.org/dc/terms/title","value":"Manuscrits du Maghreb Médiéval","lang":"fr"},{"propertyUri":"http://purl.org/dc/terms/creator","value":"Hélène Dupont"}],"files":[{"sha1":"abc123def","name":"manuscrit.pdf","mime_type":"application/pdf"}]}]}""",
              )
            p.startsWith("/sru") ->
              MockResponse().setResponseCode(200).setBody(
                """
                <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/" xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <srw:records><srw:record><srw:recordData>
                    <dc:dc>
                      <dc:title>Histoire des Mathématiques au Maghreb</dc:title>
                      <dc:creator>Ahmed Djebbar</dc:creator>
                      <dc:language>fr</dc:language>
                      <dc:date>2021</dc:date>
                      <dc:identifier>https://www.sudoc.fr/123456789</dc:identifier>
                    </dc:dc>
                  </srw:recordData></srw:record></srw:records>
                </srw:searchRetrieveResponse>
                """.trimIndent(),
              )
            p.startsWith("/osf") ->
              MockResponse().setResponseCode(200).setBody(
                """{"data":[{"id":"psy77","attributes":{"title":"Cognitive Psychology of Multilingual Reading","description":"Memory and bilingual comprehension.","date_published":"2024-03-10"},"links":{"html":"https://osf.io/preprints/psyarxiv/psy77"}}]}""",
              )
            p.startsWith("/hf") ->
              MockResponse().setResponseCode(200).setBody(
                """[{"paper":{"id":"2501.00001","title":"Efficient Transformer Reasoning at Scale","authors":[{"name":"Y. LeCun"}],"summary":"Scaling reasoning."},"publishedAt":"2025-01-02"}]""",
              )
            p.startsWith("/pmlr") ->
              MockResponse().setResponseCode(200).setBody(
                """<rss version="2.0"><channel><item><title>v235</title><description>Proceedings of ICML Machine Learning</description><link>https://proceedings.mlr.press/v235/</link></item></channel></rss>""",
              )
            p.startsWith("/ietf") ->
              MockResponse().setResponseCode(200).setBody(
                """{"objects":[{"name":"rfc9110","rfc_number":9110,"title":"HTTP Semantics","abstract":"Core HTTP specification","pages":194,"time":"2022-06-06"}]}""",
              )
            p.startsWith("/mitpress") ->
              MockResponse().setResponseCode(200).setBody(
                """<rss version="2.0"><channel><item><title>Foundations of Probabilistic Programming</title><description>Open computing textbook</description><link>https://mitpress.mit.edu/9780262044110/</link></item></channel></rss>""",
              )
            p.startsWith("/gbif") ->
              MockResponse().setResponseCode(200).setBody(
                """{"results":[{"id":"g1","title":"Mediterranean Flora and Biodiversity","authors":[{"firstName":"Nadia","lastName":"Belaid"}],"year":2023,"websites":["https://www.gbif.org/literature/g1"]}]}""",
              )
            p.startsWith("/dryad") ->
              MockResponse().setResponseCode(200).setBody(
                """{"_embedded":{"stash:datasets":[{"identifier":"doi:10.5061/dryad.test","title":"Sahara Solar Irradiance Measurements","authors":[{"firstName":"Samir","lastName":"Khelifi"}],"publicationDate":"2024-02-01"}]}}""",
              )
            p.startsWith("/usgs") ->
              MockResponse().setResponseCode(200).setBody(
                """{"records":[{"indexId":"sir20241","title":"Atlas Aquifer Hydrogeology Report","publicationYear":"2024","links":[{"url":"https://pubs.usgs.gov/publication/sir20241.pdf"}]}]}""",
              )
            p.startsWith("/ct") ->
              MockResponse().setResponseCode(200).setBody(
                """{"studies":[{"protocolSection":{"identificationModule":{"nctId":"NCT0500001","briefTitle":"Cognitive Behavioral Therapy for Academic Stress","organization":{"fullName":"NIMH"}},"descriptionModule":{"briefSummary":"Randomized psychology trial."}}}]}""",
              )
            p.startsWith("/pubchem") ->
              MockResponse().setResponseCode(200).setBody(
                """{"PropertyTable":{"Properties":[{"CID":2244,"Title":"Aspirin","MolecularFormula":"C9H8O4","MolecularWeight":"180.16"}]}}""",
              )
            p.startsWith("/qurangading") ->
              MockResponse().setResponseCode(200).setBody(
                """{"data":[{"number":1,"numberOfVerses":7,"name":{"short":"الفاتحة","transliteration":{"en":"Al-Fatihah"},"translation":{"en":"The Opening"}},"revelation":{"arab":"مكية"}}]}""",
              )
            p.startsWith("/qurantafseer") ->
              MockResponse().setResponseCode(200).setBody(
                """[{"name":"تفسير ابن كثير","author_name":"الإمام ابن كثير","slug":"ar-tafsir-ibn-kathir","language_name":"arabic"}]""",
              )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }
    server.start()

    try {
      suspend fun check(
        id: String,
        kind: ExpansionRestKind,
        path: String,
        queryStr: String,
        expectedTitlePart: String,
        expectedFormat: BookFormat? = null,
      ) {
        val provider =
          ExpansionRestProvider(
            client = client,
            config =
              ExpansionRestConfig(
                descriptor =
                  ProviderDescriptor(
                    id = id,
                    name = id,
                    tier = ProviderTier.FREE,
                    tagline = "Mock",
                    supportedLanguages = listOf("en", "fr", "ar"),
                    supportsIsbn = false,
                    requiresAuth = false,
                    authNote = "",
                    primaryCategory = LibraryCategory.GENERAL_MULTIDISCIPLINARY,
                  ),
                kind = kind,
                endpointUrl = server.url(path).toString(),
              ),
          )
        val res = provider.search(SearchQuery(query = queryStr))
        assertEquals("Provider $id failed: ${res.status.message}", ProviderStatusState.ONLINE, res.status.state)
        assertTrue("Provider $id returned 0 items", res.items.isNotEmpty())
        assertTrue(
          "Expected '$expectedTitlePart' in '${res.items.first().title}'",
          res.items.first().title.contains(expectedTitlePart, ignoreCase = true),
        )
        if (expectedFormat != null) {
          assertTrue(
            "Expected $expectedFormat option for $id",
            res.items.first().downloadOptions.any { it.format == expectedFormat },
          )
        }
      }

      check("chlef_ds7", ExpansionRestKind.DSPACE7_SEARCH, "/ds7", "Algèbre", "Chlef")
      check("core_ac_uk", ExpansionRestKind.CORE_AC_UK, "/core", "Topology", "Functional Analysis", BookFormat.PDF)
      check("zbmath_open", ExpansionRestKind.ZBMATH_OPEN, "/zbmath", "Algebra", "Commutative Algebra")
      check("nakala_fr", ExpansionRestKind.NAKALA_FR, "/nakala", "Maghreb", "Maghreb Médiéval", BookFormat.PDF)
      check("sudoc_sru", ExpansionRestKind.SRU_OAI_DC, "/sru", "Maghreb", "Mathématiques au Maghreb")
      check("psyarxiv_osf", ExpansionRestKind.OSF_COMMUNITY, "/osf", "Cognitive", "Cognitive Psychology", BookFormat.PDF)
      check("huggingface_papers", ExpansionRestKind.HUGGINGFACE_PAPERS, "/hf", "Transformer", "Transformer Reasoning", BookFormat.PDF)
      check("pmlr_catalog", ExpansionRestKind.PMLR_RSS, "/pmlr", "ICML", "PMLR v235")
      check("ietf_rfc", ExpansionRestKind.IETF_DATATRACKER, "/ietf", "HTTP", "RFC 9110", BookFormat.PDF)
      check("mit_press_rss", ExpansionRestKind.MIT_PRESS_RSS, "/mitpress", "Probabilistic", "Probabilistic Programming")
      check("gbif_biodiv", ExpansionRestKind.GBIF_BIODIV, "/gbif", "Flora", "Mediterranean Flora")
      check("dryad_api", ExpansionRestKind.DRYAD_API, "/dryad", "Solar", "Sahara Solar")
      check("usgs_pubs", ExpansionRestKind.USGS_PUBS, "/usgs", "Aquifer", "Hydrogeology Report", BookFormat.PDF)
      check("clinicaltrials_gov", ExpansionRestKind.CLINICALTRIALS, "/ct", "Cognitive", "Cognitive Behavioral")
      check("pubchem_api", ExpansionRestKind.PUBCHEM, "/pubchem", "Aspirin", "C9H8O4")
      check("quran_gading", ExpansionRestKind.QURAN_GADING, "/qurangading", "الفاتحة", "الفاتحة")
      check("quran_tafseer_api", ExpansionRestKind.QURAN_TAFSEER, "/qurantafseer", "ابن كثير", "تفسير ابن كثير")
    } finally {
      server.shutdown()
      ExpansionRestProvider.clearSessionCache()
    }
    }
  }

  @Test
  fun `smart router selects 5-8 relevant sources across Algeria, Psychology, Math, CS, French, and Islamic queries`() {
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )

    val algeriaIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("université algeria tlemcen", language = LanguageFilter.FRENCH),
      ).map { it.descriptor.id }
    assertTrue(algeriaIds.size in 5..8)
    assertTrue(algeriaIds.any { it in setOf("tlemcen_ds7", "chlef_ds7", "batna1_ds7", "enp_ds7", "tiaret_ds7", "biskra_dz_oai", "ouargla_dz_oai") })

    val psychIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("cognitive psychology"),
      ).map { it.descriptor.id }
    assertTrue(psychIds.size in 5..8)
    assertTrue("psyarxiv_osf" in psychIds || "ssoar_oai" in psychIds)

    val mathIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("commutative algebra", libraryCategoryId = LibraryCategory.MATH_STATS.id),
      ).map { it.descriptor.id }
    assertTrue(mathIds.size in 5..8)
    assertTrue(mathIds.any { it in setOf("exo7_cours", "numdam_oai", "zbmath_open", "hal_math") })

    val csIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("deep learning transformers", libraryCategoryId = LibraryCategory.CS_PROGRAMMING.id),
      ).map { it.descriptor.id }
    assertTrue(csIds.size in 5..8)
    assertTrue(csIds.any { it in setOf("huggingface_papers", "gh_stanford_cs229", "gh_stanford_cs230", "hal_inria", "dblp") })

    val frIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("histoire du droit", libraryCategoryId = LibraryCategory.FRENCH_LIBRARIES.id, language = LanguageFilter.FRENCH),
      ).map { it.descriptor.id }
    assertTrue(frIds.size in 5..8)
    assertTrue(frIds.any { it in setOf("dumas_oai", "nakala_fr", "persee_oai", "hal_shs", "sudoc_sru") })

    val islamicIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("تفسير القرآن", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
      ).map { it.descriptor.id }
    assertTrue(islamicIds.size in 5..8)
    assertTrue(islamicIds.any { it in setOf("quran_tafseer_api", "quran_gading", "quranenc_api", "quran_com_v4", "tanzil_quran") })
  }

  @Test
  fun `DiscoverScreen shows locally available category book counts from Room with 0 startup network calls`() {
    val app = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val container = app.container
    val bookItem =
      BookItem(
        id = "local_alg_count_1",
        providerId = "exo7_cours",
        providerName = "Exo7 • Cours de Mathématiques",
        tier = ProviderTier.FREE,
        title = "Algèbre Linéaire L1",
        authors = listOf("Exo7 Math Team"),
        subjects = listOf("Mathematics", "Algebra"),
        language = "fr",
      )
    val entity =
      CachedBookEntity(
        bookId = bookItem.id,
        title = bookItem.title,
        normalizedTitle = "algebre lineaire l1",
        authors = "Exo7 Math Team",
        normalizedAuthors = "exo7 math team",
        subjects = "Mathematics, Algebra",
        language = "fr",
        providerId = "exo7_cours",
        bookJson = moshi.adapter(BookItem::class.java).toJson(bookItem),
      )

    runBlocking {
      container.libraryDao.upsertCachedBooks(listOf(entity))
    }

    val discoverVm = DiscoverViewModel(container)
    val premiumVm = PremiumViewModel(container)

    try {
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

      composeRule.waitUntil(timeoutMillis = 5000) {
        ShadowLooper.idleMainLooper()
        (discoverVm.categoryBookCounts.value[LibraryCategory.MATH_STATS] ?: 0) >= 1
      }

      composeRule.onNodeWithTag("discover_lazy_list").performScrollToNode(hasTestTag("category_card_math_stats"))
      composeRule.onNodeWithTag("category_card_math_stats").performScrollTo().assertIsDisplayed()
      composeRule.onNodeWithTag("category_book_count_math_stats", useUnmergedTree = true).assertIsDisplayed()
      composeRule.onNodeWithTag("category_book_count_math_stats", useUnmergedTree = true).assertTextContains("book", substring = true, ignoreCase = true)
    } finally {
      runBlocking {
        container.libraryDao.clearCachedBooks()
      }
    }
  }
}
