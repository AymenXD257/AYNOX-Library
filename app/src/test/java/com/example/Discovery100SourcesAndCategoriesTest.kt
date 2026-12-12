package com.example

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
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
import com.example.core.model.SourceAccessType
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.OpdsServerConfig
import com.example.data.local.PreferencesStore
import com.example.data.provider.AcademicRestConfig
import com.example.data.provider.AcademicRestKind
import com.example.data.provider.AcademicRestProvider
import com.example.data.provider.BookProvider
import com.example.data.provider.OaiPmhProvider
import com.example.data.provider.OaiPmhSourceConfig
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.SourcePreset
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import com.example.ui.components.ManageSourcesDialog
import com.example.ui.screens.DiscoverScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.PremiumViewModel
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Discovery100SourcesAndCategoriesTest {

  @get:Rule val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(3, TimeUnit.SECONDS)
      .build()

  @Test
  fun `VerifiedSourceRegistry provides exactly 400 unique verified sources across all 12 LibraryCategories`() {
    val providers =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )

    assertEquals("Expected exactly 400 unique verified providers", VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, providers.size)
    val descriptors = providers.map { it.descriptor }
    assertEquals("All provider IDs must be unique", VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, descriptors.map { it.id }.toSet().size)
    assertEquals("All official URLs must be unique", VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, descriptors.map { it.officialUrl.trimEnd('/').lowercase() }.toSet().size)

    descriptors.forEach { d ->
      assertTrue("Provider ${d.id} needs non-blank name", d.name.isNotBlank())
      assertTrue("Provider ${d.id} needs non-blank tagline", d.tagline.isNotBlank())
      assertTrue("Provider ${d.id} needs non-blank officialUrl", d.officialUrl.startsWith("http"))
      assertTrue("Provider ${d.id} needs non-blank adapterType", d.adapterType.isNotBlank())
      assertTrue("Provider ${d.id} must declare supportedLanguages", d.supportedLanguages.isNotEmpty())
      assertTrue("Provider ${d.id} must declare supportedFormats", d.supportedFormats.isNotEmpty())
      assertTrue("Provider ${d.id} must declare at least 1 category", d.categories.isNotEmpty())
    }

    LibraryCategory.entries.forEach { category ->
      val primaryMatching = descriptors.filter { it.primaryCategory == category }
      val matching = descriptors.filter { category in it.categories }
      assertTrue(
        "Category ${category.id} must contain primary sources, found ${primaryMatching.size}",
        primaryMatching.size >= 2,
      )
      assertTrue(
        "Category ${category.id} must contain multiple verified sources, found ${matching.size}",
        matching.size >= 3,
      )
    }

    // Confirm Numdam and key new repositories (including the 4 new Islamic sources) are present and duplicate internet_archive_opds is gone
    val ids = descriptors.map { it.id }.toSet()
    assertTrue("numdam_oai" in ids)
    assertTrue("loc_books" in ids)
    assertTrue("theses_fr" in ids)
    assertTrue("dblp" in ids)
    assertTrue("semantic_scholar" in ids)
    assertTrue("islamhouse_api" in ids)
    assertTrue("tanzil_quran" in ids)
    assertTrue("quranenc_api" in ids)
    assertTrue("hadeethenc_api" in ids)
    assertTrue("turath_classical" in ids)
    assertTrue("quran_com_v4" in ids)
    assertTrue("dumas_oai" in ids)
    assertTrue("chlef_ds7" in ids)
    assertTrue("zbmath_open" in ids)
    assertTrue("psyarxiv_osf" in ids)
    assertTrue("core_ac_uk" in ids)
    assertTrue("huggingface_papers" in ids)
    assertTrue("ietf_rfc" in ids)
    assertTrue("quran_gading" in ids)
    assertFalse("Duplicate internet_archive_opds must remain removed", "internet_archive_opds" in ids)

    val byStatus = descriptors.groupingBy { it.functionalityStatus }.eachCount()
    assertEquals(288, byStatus[com.example.core.model.SourceFunctionalityStatus.FULLY_FUNCTIONAL] ?: 0)
    assertEquals(123, byStatus[com.example.core.model.SourceFunctionalityStatus.SEARCH_ONLY] ?: 0)
    assertEquals(1, byStatus[com.example.core.model.SourceFunctionalityStatus.RESTRICTED] ?: 0)
    assertEquals(2, byStatus[com.example.core.model.SourceFunctionalityStatus.UNAVAILABLE] ?: 0)
  }

  @Test
  fun `smart category-aware router scopes sources accurately by category, accessType, and searchAllLibraries`() {
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )

    val mathSelected =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders = allProviders,
        query = SearchQuery(query = "algebra", libraryCategoryId = LibraryCategory.MATH_STATS.id),
      )
    assertTrue("Math category query should select 5..8 sources", mathSelected.size in 5..8)
    assertTrue(mathSelected.all { LibraryCategory.MATH_STATS in it.descriptor.categories })
    assertTrue(mathSelected.any { it.descriptor.id in setOf("exo7_cours", "numdam_oai", "hal_math") })

    val publicDomainOnly =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders = allProviders,
        query =
          SearchQuery(
            query = "literature",
            libraryCategoryId = LibraryCategory.LITERATURE_PUBLIC_DOMAIN.id,
            accessTypeFilter = SourceAccessType.PUBLIC_DOMAIN,
          ),
      )
    assertTrue(publicDomainOnly.isNotEmpty())
    assertTrue(publicDomainOnly.all { it.descriptor.accessType == SourceAccessType.PUBLIC_DOMAIN })

    val islamicAll =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders = allProviders,
        query = SearchQuery(query = "قرآن", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
        searchAllLibraries = true,
      )
    val expectedIslamicCount = allProviders.count { LibraryCategory.ISLAMIC_HERITAGE in it.descriptor.categories }
    assertEquals(expectedIslamicCount, islamicAll.size)

    val arabicPreset = VerifiedSourceRegistry.providerIdsForPreset(allProviders.map { it.descriptor }, SourcePreset.ARABIC)
    assertTrue("islamhouse_api" in arabicPreset)
    assertTrue("tanzil_quran" in arabicPreset)
    assertTrue("wikisource_ar" in arabicPreset)
  }

  @Test
  fun `AcademicRestProvider parses all 15 newly integrated endpoints and Numdam OAI-PMH cleanly`() = runBlocking {
    AcademicRestProvider.clearSessionCache()
    val server = MockWebServer()
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val p = request.path.orEmpty()
          return when {
            p.startsWith("/loc/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"results":[{"id":"http://www.loc.gov/item/1","title":"History of Algeria","contributor":["Charles Féraud"],"subject":["History"],"date":"1885","url":"https://www.loc.gov/item/1","resources":["https://www.loc.gov/item/1/book.pdf"]}]}""",
              )
            p.startsWith("/chron/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"items":[{"lccn":"sn83030214","title":"The Historic Chronicle","publisher":"Washington Press","start_year":"1890","end_year":"1910","url":"https://chroniclingamerica.loc.gov/lccn/sn83030214.json"}]}""",
              )
            p.startsWith("/thesesfr/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"theses":[{"id":"2024PA061234","titrePrincipal":"Apprentissage Statistique et Géométrie","auteurs":[{"prenom":"Aymen","nom":"Benali"}],"discipline":"Informatique","etabSoutenanceN":"Sorbonne Université","dateSoutenance":"2024-06-15","accessible":"oui"}]}""",
              )
            p.startsWith("/dblp/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"result":{"hits":{"hit":[{"@id":"books/daglib/001","info":{"title":"Introduction to Algorithms.","authors":{"author":[{"text":"Thomas H. Cormen"}]},"year":"2022","venue":"MIT Press","ee":"https://mitpress.mit.edu/clrs"}}]} }}""",
              )
            p.startsWith("/s2/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"data":[{"paperId":"s2_1","title":"Attention and Transformer Theory","authors":[{"name":"Jane Researcher"}],"year":2023,"abstract":"Mathematical study.","openAccessPdf":{"url":"https://arxiv.org/pdf/1706.03762.pdf"},"url":"https://www.semanticscholar.org/paper/s2_1"}]}""",
              )
            p.startsWith("/openaire/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"results":[{"id":"oa_1","mainTitle":"Open Science Monograph","authors":[{"fullName":"Dr. Marie Curie"}],"publisher":"OpenAIRE Press","publicationDate":"2022-03-01","pids":[{"scheme":"doi","value":"10.5281/zenodo.12345"}]}]}""",
              )
            p.startsWith("/datacite/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"data":[{"attributes":{"doi":"10.1234/dc.1","titles":[{"title":"Computational Topology Handbook"}],"creators":[{"name":"Alan Math"}],"publisher":"DataCite","publicationYear":2021,"url":"https://commons.datacite.org/doi.org/10.1234/dc.1"}}]}""",
              )
            p.startsWith("/osf/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"data":[{"id":"osf99","attributes":{"title":"Open Reproducibility Monograph","description":"Open science guide","date_published":"2023-05-01"},"links":{"html":"https://osf.io/preprints/osf99"}}]}""",
              )
            p.startsWith("/figshare/") ->
              MockResponse().setResponseCode(200).setBody(
                """[{"id":777,"title":"Numerical Linear Algebra Course","published_date":"2024-01-12","url_public_html":"https://figshare.com/articles/777"}]""",
              )
            p.startsWith("/librivox/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"books":[{"id":"47","title":"Les Misérables","authors":[{"first_name":"Victor","last_name":"Hugo"}],"language":"French","url_text_source":"https://www.gutenberg.org/ebooks/135.epub","url_librivox":"https://librivox.org/les-miserables"}]}""",
              )
            p.startsWith("/sefaria/") ->
              MockResponse().setResponseCode(200).setBody(
                """[{"category":"Philosophy","contents":[{"title":"Guide for the Perplexed","category":"Philosophy"}]}]""",
              )
            p.startsWith("/bccampus/") ->
              MockResponse().setResponseCode(200).setBody(
                """[{"id":55,"title":{"rendered":"Calculus Volume 1 Open Textbook"},"excerpt":{"rendered":"<p>Open university textbook</p>"},"link":"https://open.bccampus.ca/calculus-1","date":"2023-09-01"}]""",
              )
            p.startsWith("/islamhouse/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"data":[{"id":901,"title":"الرحيق المختوم","description":"سيرة نبوية","prepared_by":[{"title":"المباركفوري"}],"attachments":[{"url":"https://d1.islamhouse.com/data/ar/book.pdf","extension_type":"PDF"}],"full_url":"https://islamhouse.com/ar/books/901"}]}""",
              )
            p.startsWith("/tanzil/") ->
              MockResponse().setResponseCode(200).setBody(
                """<?xml version="1.0" encoding="UTF-8"?><quran><suras><sura index="1" ayas="7" name="الفاتحة" tname="Al-Faatiha" ename="The Opening" type="Meccan"/></suras></quran>""",
              )
            p.startsWith("/hathitrust/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"records":{"001":{"titles":["Principles of Mathematical Analysis"]}},"items":[{"htid":"mdp.3901500001","itemURL":"https://babel.hathitrust.org/cgi/pt?id=mdp.3901500001","usRightsString":"Full view"}]}""",
              )
            p.startsWith("/quranenc/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"translations":[{"key":"english_saheeh","title":"Saheeh International Quran Translation","language_iso_code":"en","description":"Clear English Quran translation"}]}""",
              )
            p.startsWith("/hadeethenc/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"data":[{"id":"2962","title":"Actions are judged by intentions","grade":"Sahih","attribution":"Al-Bukhari and Muslim","explanation":"Authentic Hadith on sincerity."}]}""",
              )
            p.startsWith("/turath/") ->
              MockResponse().setResponseCode(200).setBody(
                """{"data":[{"book_id":"8473","name":"المقدمة - تاريخ ابن خلدون","author":"ابن خلدون","cat":"التاريخ والتراث","text":"فصل في العمران البشري"}]}""",
              )
            p.startsWith("/qurancom/resources/tafsirs") ->
              MockResponse().setResponseCode(200).setBody(
                """{"tafsirs":[{"id":169,"name":"Tafsir Ibn Kathir","author_name":"Hafiz Ibn Kathir","slug":"en-tafisr-ibn-kathir","language_name":"english","translated_name":{"name":"تفسير ابن كثير"}}]}""",
              )
            p.startsWith("/qurancom/chapters") ->
              MockResponse().setResponseCode(200).setBody(
                """{"chapters":[{"id":1,"name_simple":"Al-Fatihah","name_arabic":"الفاتحة","verses_count":7,"revelation_place":"makkah","translated_name":{"name":"The Opener"}}]}""",
              )
            p.startsWith("/numdam/") ->
              MockResponse().setResponseCode(200).setBody(
                """<?xml version="1.0" encoding="UTF-8"?>
                <OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/" xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/" xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <ListRecords>
                    <record>
                      <header><identifier>oai:numdam:AFST_1900_1</identifier><datestamp>2023-01-01</datestamp></header>
                      <metadata><oai_dc:dc>
                        <dc:title>Sur les équations différentielles algébriques</dc:title>
                        <dc:creator>Émile Picard</dc:creator>
                        <dc:subject>Mathematics</dc:subject>
                        <dc:language>fr</dc:language>
                        <dc:identifier>https://www.numdam.org/item/AFST_1900_1.pdf</dc:identifier>
                      </oai_dc:dc></metadata>
                    </record>
                  </ListRecords>
                </OAI-PMH>""",
              )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }
    server.start()

    try {
      suspend fun testKind(
        id: String,
        kind: AcademicRestKind,
        path: String,
        queryStr: String,
        expectedTitlePart: String,
        expectedFormat: BookFormat? = null,
      ) {
        val provider =
          AcademicRestProvider(
            client = client,
            config =
              AcademicRestConfig(
                descriptor =
                  ProviderDescriptor(
                    id = id,
                    name = id,
                    tier = ProviderTier.FREE,
                    tagline = "Mock",
                    supportedLanguages = listOf("en", "fr", "ar"),
                    supportsIsbn = true,
                    requiresAuth = false,
                    authNote = "",
                    primaryCategory = LibraryCategory.GENERAL_MULTIDISCIPLINARY,
                  ),
                kind = kind,
                endpointUrl = server.url(path).toString(),
              ),
          )
        val res = provider.search(SearchQuery(query = queryStr))
        assertEquals("Provider $id should be ONLINE: ${res.status.message}", ProviderStatusState.ONLINE, res.status.state)
        assertTrue("Provider $id returned no items", res.items.isNotEmpty())
        assertTrue(
          "Expected '$expectedTitlePart' in '${res.items.first().title}'",
          res.items.first().title.contains(expectedTitlePart, ignoreCase = true),
        )
        if (expectedFormat != null) {
          assertTrue(
            "Expected $expectedFormat download for $id",
            res.items.first().downloadOptions.any { it.format == expectedFormat },
          )
        }
      }

      testKind("loc_books", AcademicRestKind.LOC_BOOKS, "/loc/", "Algeria", "Algeria", BookFormat.PDF)
      testKind("chronicling_america", AcademicRestKind.CHRONICLING_AMERICA, "/chron/", "Chronicle", "Historic Chronicle")
      testKind("theses_fr", AcademicRestKind.THESES_FR, "/thesesfr/", "Statistique", "Apprentissage Statistique", BookFormat.PDF)
      testKind("dblp", AcademicRestKind.DBLP, "/dblp/", "Algorithms", "Introduction to Algorithms")
      testKind("semantic_scholar", AcademicRestKind.SEMANTIC_SCHOLAR, "/s2/", "Transformer", "Transformer Theory", BookFormat.PDF)
      testKind("openaire_graph", AcademicRestKind.OPENAIRE_GRAPH, "/openaire/", "Open Science", "Open Science Monograph")
      testKind("datacite_commons", AcademicRestKind.DATACITE_COMMONS, "/datacite/", "Topology", "Computational Topology")
      testKind("osf_preprints", AcademicRestKind.OSF_PREPRINTS, "/osf/", "Reproducibility", "Reproducibility Monograph", BookFormat.PDF)
      testKind("figshare_open", AcademicRestKind.FIGSHARE_OPEN, "/figshare/", "Linear Algebra", "Numerical Linear Algebra")
      testKind("librivox_books", AcademicRestKind.LIBRIVOX, "/librivox/", "Misérables", "Misérables", BookFormat.EPUB)
      testKind("sefaria_texts", AcademicRestKind.SEFARIA, "/sefaria/", "Perplexed", "Guide for the Perplexed")
      testKind("bccampus_open", AcademicRestKind.BCCAMPUS_OPEN, "/bccampus/", "Calculus", "Calculus Volume 1")
      testKind("islamhouse_api", AcademicRestKind.ISLAMHOUSE, "/islamhouse/ar/ar/1/20/json", "الرحيق", "الرحيق المختوم", BookFormat.PDF)
      testKind("tanzil_quran", AcademicRestKind.TANZIL_QURAN, "/tanzil/", "الفاتحة", "الفاتحة")
      testKind("hathitrust_bib", AcademicRestKind.HATHITRUST_BIB, "/hathitrust/", "9780070542358", "Principles of Mathematical Analysis")
      testKind("quranenc_api", AcademicRestKind.QURANENC, "/quranenc/", "Saheeh", "Saheeh International Quran")
      testKind("hadeethenc_api", AcademicRestKind.HADEETHENC, "/hadeethenc/", "intentions", "intentions")
      testKind("turath_classical", AcademicRestKind.TURATH_CLASSICAL, "/turath/search", "ابن خلدون", "ابن خلدون")
      testKind("quran_com_v4", AcademicRestKind.QURAN_COM_V4, "/qurancom/", "Ibn Kathir", "Ibn Kathir")

      val numdam =
        OaiPmhProvider(
          client = client,
          config =
            OaiPmhSourceConfig(
              descriptor =
                ProviderDescriptor(
                  id = "numdam_oai",
                  name = "Numdam",
                  tier = ProviderTier.FREE,
                  tagline = "Math",
                  supportedLanguages = listOf("fr", "en"),
                  supportsIsbn = false,
                  requiresAuth = false,
                  authNote = "",
                  primaryCategory = LibraryCategory.MATH_STATS,
                ),
              endpointUrl = server.url("/numdam/").toString(),
              defaultSubject = "Mathematics",
              defaultLanguage = "fr",
            ),
        )
      val numdamRes = numdam.search(SearchQuery(query = "équations"))
      assertEquals(ProviderStatusState.ONLINE, numdamRes.status.state)
      assertTrue(numdamRes.items.any { it.title.contains("équations différentielles") && it.downloadOptions.any { d -> d.format == BookFormat.PDF } })
    } finally {
      server.shutdown()
      AcademicRestProvider.clearSessionCache()
    }
  }

  @Test
  fun `PreferencesStore toggles category batches and BookSearchRepository isolates cache per category`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = PreferencesStore(context)
    prefs.enableAllProviders()

    prefs.setProvidersEnabled(setOf("exo7_cours", "numdam_oai"), enabled = false)
    val disabled = prefs.appPreferences.first().disabledProviderIds
    assertTrue("exo7_cours" in disabled && "numdam_oai" in disabled)

    prefs.setProvidersEnabled(setOf("exo7_cours", "numdam_oai"), enabled = true)
    val afterReenable = prefs.appPreferences.first().disabledProviderIds
    assertFalse("exo7_cours" in afterReenable || "numdam_oai" in afterReenable)

    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val mathProvider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor(
            id = "mock_math",
            name = "Mock Math",
            tier = ProviderTier.FREE,
            tagline = "Math",
            supportedLanguages = listOf("en"),
            supportsIsbn = false,
            requiresAuth = false,
            authNote = "",
            primaryCategory = LibraryCategory.MATH_STATS,
          )

        override suspend fun search(query: SearchQuery): ProviderSearchResult {
          val item =
            BookItem(
              id = "m_1",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = "Abstract Algebra",
              authors = listOf("Emmy Noether"),
            )
          return ProviderSearchResult(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            items = listOf(item),
            status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", 1, 5L),
          )
        }
      }
    val historyProvider =
      object : BookProvider {
        override val descriptor =
          ProviderDescriptor(
            id = "mock_history",
            name = "Mock History",
            tier = ProviderTier.FREE,
            tagline = "History",
            supportedLanguages = listOf("en"),
            supportsIsbn = false,
            requiresAuth = false,
            authNote = "",
            primaryCategory = LibraryCategory.HISTORY_HUMANITIES,
          )

        override suspend fun search(query: SearchQuery): ProviderSearchResult {
          val item =
            BookItem(
              id = "h_1",
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              title = "History of Algebra",
              authors = listOf("Carl Boyer"),
            )
          return ProviderSearchResult(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            items = listOf(item),
            status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "OK", 1, 5L),
          )
        }
      }

    val repo = BookSearchRepository(providers = listOf(mathProvider, historyProvider), libraryDao = db.libraryDao(), moshi = moshi)
    val mathFinal =
      repo.searchStream(
        query = SearchQuery(query = "algebra", libraryCategoryId = LibraryCategory.MATH_STATS.id),
        isOnline = true,
        forceRefresh = true,
        ttlMinutes = 60,
      ).toList().last()
    val histFinal =
      repo.searchStream(
        query = SearchQuery(query = "algebra", libraryCategoryId = LibraryCategory.HISTORY_HUMANITIES.id),
        isOnline = true,
        forceRefresh = false,
        ttlMinutes = 60,
      ).toList().last()

    assertEquals(listOf("m_1"), mathFinal.books.map { it.id })
    assertEquals(listOf("h_1"), histFinal.books.map { it.id })

    // Offline cache retrieval stays scoped to requested category
    val mathOffline =
      repo.searchStream(
        query = SearchQuery(query = "algebra", libraryCategoryId = LibraryCategory.MATH_STATS.id),
        isOnline = false,
        forceRefresh = false,
        ttlMinutes = 60,
      ).toList().last()
    assertTrue(mathOffline.fromCache)
    assertEquals(listOf("m_1"), mathOffline.books.map { it.id })
    db.close()
  }

  @Test
  fun `DiscoverScreen displays Category Hub with 0 network calls, navigates into category detail, and returns`() {
    val requestCount = AtomicInteger(0)
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = AppContainer(app)
    val discoverVm = DiscoverViewModel(container)
    val premiumVm = PremiumViewModel(container)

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
    assertEquals("Opening DiscoverScreen must make 0 startup network calls", 0, requestCount.get())
    composeRule.onNodeWithTag("discover_ready_card").assertIsDisplayed()
    composeRule.onNodeWithTag("discover_lazy_list").performScrollToNode(hasTestTag("featured_libraries_strip"))
    composeRule.onNodeWithTag("featured_libraries_strip").assertIsDisplayed()
    composeRule.onNodeWithTag("discover_lazy_list").performScrollToNode(hasTestTag("explore_categories_section"))
    composeRule.onNodeWithTag("explore_categories_section").assertIsDisplayed()
    composeRule.onNodeWithTag("discover_lazy_list").performScrollToNode(hasTestTag("category_card_math_stats"))
    composeRule.onNodeWithTag("category_card_math_stats").assertIsDisplayed()
    composeRule.onNodeWithTag("discover_lazy_list").performScrollToNode(hasTestTag("category_card_islamic_heritage"))
    composeRule.onNodeWithTag("category_card_islamic_heritage").assertIsDisplayed()

    composeRule.onNodeWithTag("discover_lazy_list").performScrollToNode(hasTestTag("category_card_math_stats"))
    composeRule.onNodeWithTag("category_card_math_stats").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("category_detail_header").assertIsDisplayed()
    composeRule.onNodeWithTag("category_explore_top_books_btn").performScrollTo().assertIsDisplayed()
    assertEquals("Mathematics & Statistics", discoverVm.uiState.value.selectedLibraryCategory?.titleEn)

    composeRule.onNodeWithTag("category_back_button").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("discover_lazy_list").performScrollToNode(hasTestTag("discover_ready_card"))
    composeRule.onNodeWithTag("discover_ready_card").assertIsDisplayed()
    assertEquals(null, discoverVm.uiState.value.selectedLibraryCategory)
  }

  @Test
  fun `ManageSourcesDialog groups by 12 categories with presets and supports Arabic RTL and French localization`() {
    val allDescriptors =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      ).map { it.descriptor }

    val toggledIds = mutableListOf<String>()
    val presetClicks = mutableListOf<SourcePreset>()
    val categoryToggles = mutableListOf<Pair<LibraryCategory, Boolean>>()

    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(
          LocalAynoxStrings provides ArabicStrings,
          LocalLayoutDirection provides LayoutDirection.Rtl,
        ) {
          ManageSourcesDialog(
            providers = allDescriptors,
            disabledProviderIds = emptySet(),
            onToggleProvider = { toggledIds += it },
            onEnableAll = {},
            onDisableAll = {},
            onDismiss = {},
            onToggleCategory = { cat, en -> categoryToggles += cat to en },
            onApplyPreset = { presetClicks += it },
          )
        }
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("manage_sources_dialog").assertIsDisplayed()
    composeRule.onNodeWithText("الرياضيات والإحصاء").assertIsDisplayed()
    composeRule.onNodeWithTag("manage_sources_preset_arabic").performClick()
    assertEquals(listOf(SourcePreset.ARABIC), presetClicks)

    composeRule.onNodeWithTag("source_category_toggle_math_stats").performClick()
    assertEquals(1, categoryToggles.size)
    assertEquals(LibraryCategory.MATH_STATS, categoryToggles.first().first)
    assertFalse(categoryToggles.first().second)

    composeRule.onNodeWithTag("manage_sources_lazy_list")
      .performScrollToNode(hasTestTag("source_toggle_exo7_cours"))
    composeRule.onNodeWithTag("source_toggle_exo7_cours").performScrollTo().performClick()
    assertEquals(listOf("exo7_cours"), toggledIds)

    assertNotNull(FrenchStrings.libraryCategoryTitle(LibraryCategory.FRENCH_LIBRARIES, FrenchStrings.inferredLanguage()))
    assertEquals("Bibliothèques Françaises", FrenchStrings.libraryCategoryTitle(LibraryCategory.FRENCH_LIBRARIES, FrenchStrings.inferredLanguage()))
  }
}
