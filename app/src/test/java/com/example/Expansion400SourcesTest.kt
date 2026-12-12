package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.BookFormat
import com.example.core.model.LanguageFilter
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.DirectBookEntry
import com.example.data.provider.ExpansionJsonParsers
import com.example.data.provider.ExpansionRestConfig
import com.example.data.provider.ExpansionRestKind
import com.example.data.provider.ExpansionRestProvider
import com.example.data.provider.GitHubCatalogProvider
import com.example.data.provider.GitHubCatalogSourceConfig
import com.example.data.provider.OaiPmhProvider
import com.example.data.provider.OaiPmhSourceConfig
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.OpdsPublicProvider
import com.example.data.provider.OpdsPublicSourceConfig
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Expansion400SourcesTest {

  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(3, TimeUnit.SECONDS)
      .build()

  @Test
  fun `VerifiedSourceRegistry contains exactly 400 unique sources, 400 unique URLs, 0 overlap with excluded or duplicates`() {
    val providers =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )
    assertEquals(414, VerifiedSourceRegistry.TOTAL_SOURCE_COUNT)
    assertEquals(414, providers.size)

    val descriptors = providers.map { it.descriptor }
    val ids = descriptors.map { it.id }
    val uniqueIds = ids.toSet()
    val uniqueNormalizedUrls = descriptors.map { it.officialUrl.trimEnd('/').lowercase() }.toSet()

    assertEquals("All 414 provider IDs must be unique", 414, uniqueIds.size)
    assertEquals("All 414 normalized official URLs must be unique", 414, uniqueNormalizedUrls.size)

    val excludedAndRejectedIds =
      setOf(
        "warwick_wrap_oai", "ubc_circle_oai", "nist_gov_oai", "athabasca_up", "uottawa_press",
        "gh_awesome_philosophy", "gh_teach_yourself_cs", "internet_archive_opds", "shareok_oai",
        "gh_linear_algebra_j2kun", "gh_think_java2", "hadith_cdn_mirror", "fadedpage_ca",
        "open_oregonstate_wp", "milne_open_textbooks_wp", "uq_pressbooks_wp", "ecampusontario_wp",
        "uw_pressbooks_wp", "openbooks_umass_wp", "wikivoyage_en", "wikivoyage_fr", "wikivoyage_ar",
        "umc_constantine_oai", "guelma_dz_oai", "skikda_dz_oai", "bejaia_dz_oai", "constantine2_dz_oai",
        "qspace_qu_qa_oai", "sdl_drepo_sa_oai", "fada_birzeit_oai", "kaust_sa_oai", "iugaza_space_oai",
        "jordan_ju_oai", "ulaval_corpus_oai", "polymtl_pub_oai", "uclouvain_dial_oai", "curve_carleton_oai",
        "brock_dr_oai", "acadia_scholar_oai", "uiuc_ideals_oai", "umich_deepblue_oai", "ncsu_repo_oai",
        "tudelft_pure_oai", "kth_diva_oai", "utexas_scholarworks_oai", "tum_mediatum_oai", "qut_eprints_oai",
        "usyd_ses_oai", "uiowa_iro_oai", "si_smithsonian_oai", "ku_scholarworks_oai", "iu_scholarworks_oai",
        "rice_scholarship_oai", "umass_scholarworks_oai",
      )
    excludedAndRejectedIds.forEach { rejected ->
      assertFalse("Rejected/excluded ID $rejected must not appear in active registry", rejected in uniqueIds)
    }
    val excludedUrls = VerifiedSourceRegistry.droppedSourcesAudit.map { it.url.trimEnd('/').lowercase() }.toSet()
    descriptors.forEach { d ->
      assertFalse(
        "Active source ${d.id} URL ${d.officialUrl} must not match droppedSourcesAudit",
        d.officialUrl.trimEnd('/').lowercase() in excludedUrls,
      )
      assertTrue(d.officialUrl.startsWith("https://"))
    }
    assertEquals(71, VerifiedSourceRegistry.droppedSourcesAudit.size)
    assertEquals(1, VerifiedSourceRegistry.rejectedDuplicateRegistrationIds.size)

    val primaryCounts = LibraryCategory.entries.associateWith { cat -> descriptors.count { it.primaryCategory == cat } }
    val statusCounts = descriptors.groupingBy { it.functionalityStatus }.eachCount()
    val adapterCounts = descriptors.groupingBy { it.adapterType }.eachCount()

    println("COUNTS_400_PRIMARY=${primaryCounts.entries.joinToString { "${it.key.id}:${it.value}" }}")
    println("COUNTS_400_STATUS=${statusCounts.entries.joinToString { "${it.key.name}:${it.value}" }}")
    println("COUNTS_400_ADAPTERS=${adapterCounts.entries.joinToString { "${it.key}:${it.value}" }}")

    assertEquals(414, primaryCounts.values.sum())
    assertEquals(36, primaryCounts[LibraryCategory.MATH_STATS])
    assertEquals(54, primaryCounts[LibraryCategory.CS_PROGRAMMING])
    assertEquals(59, primaryCounts[LibraryCategory.SCIENCE_ENGINEERING])
    assertEquals(78, primaryCounts[LibraryCategory.ACADEMIC_RESEARCH])
    assertEquals(32, primaryCounts[LibraryCategory.OPEN_TEXTBOOKS])
    assertEquals(24, primaryCounts[LibraryCategory.ARABIC_LIBRARIES])
    assertEquals(29, primaryCounts[LibraryCategory.FRENCH_LIBRARIES])
    assertEquals(16, primaryCounts[LibraryCategory.ENGLISH_LIBRARIES])
    assertEquals(33, primaryCounts[LibraryCategory.HISTORY_HUMANITIES])
    assertEquals(23, primaryCounts[LibraryCategory.LITERATURE_PUBLIC_DOMAIN])
    assertEquals(18, primaryCounts[LibraryCategory.ISLAMIC_HERITAGE])
    assertEquals(12, primaryCounts[LibraryCategory.GENERAL_MULTIDISCIPLINARY])

    assertEquals(288, statusCounts[SourceFunctionalityStatus.FULLY_FUNCTIONAL])
    assertEquals(123, statusCounts[SourceFunctionalityStatus.SEARCH_ONLY])
    assertEquals(1, statusCounts[SourceFunctionalityStatus.RESTRICTED])
    assertEquals(2, statusCounts[SourceFunctionalityStatus.UNAVAILABLE] ?: 0)

    assertEquals(71, adapterCounts["GitHubCatalogProvider"])
    assertEquals(47, adapterCounts["MediaWikiBookProvider"])
    assertEquals(170, adapterCounts["OaiPmhProvider"])
    assertEquals(56, adapterCounts["ExpansionRestProvider"])
    assertEquals(3, adapterCounts["OpdsPublicProvider"])
    assertEquals(18, adapterCounts["RestCatalogProvider"])
    assertEquals(19, adapterCounts["AcademicRestProvider"])
    assertEquals(8, adapterCounts["HalArchiveProvider"])
    assertEquals(1, adapterCounts["BibMathProvider"])
    assertEquals(13, adapterCounts["MathCatalogProvider"])
  }

  @Test
  fun `smart router keeps 5-8 source cap across 400 sources and routes Arabic French English STEM and Islamic queries`() {
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )

    val queries =
      listOf(
        SearchQuery("Mathematics for Machine Learning", libraryCategoryId = LibraryCategory.MATH_STATS.id),
        SearchQuery("Rust systems programming", libraryCategoryId = LibraryCategory.CS_PROGRAMMING.id),
        SearchQuery("OERSI open textbooks", libraryCategoryId = LibraryCategory.OPEN_TEXTBOOKS.id),
        SearchQuery("USTHB Algérie thèses", language = LanguageFilter.FRENCH),
        SearchQuery("حصن المسلم أذكار", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
        SearchQuery("littérature française Zola", libraryCategoryId = LibraryCategory.LITERATURE_PUBLIC_DOMAIN.id, language = LanguageFilter.FRENCH),
        SearchQuery("medical humanities Wellcome", libraryCategoryId = LibraryCategory.HISTORY_HUMANITIES.id),
      )

    queries.forEach { q ->
      val routed = VerifiedSourceRegistry.selectRelevantProviders(allProviders, q, defaultMaxSources = 7)
      assertTrue("Expected 5..8 providers for '${q.query}', got ${routed.size}", routed.size in 5..8)
    }

    val maghrebIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("USTHB Boumerdes Oran theses", libraryCategoryId = LibraryCategory.SCIENCE_ENGINEERING.id),
      ).map { it.descriptor.id }
    assertTrue(maghrebIds.any { it in setOf("usthb_dz_oai", "boumerdes_dz_oai", "oran1_dz_oai", "enp_ds7", "chlef_ds7") })

    val mathMlIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("Mathematics for Machine Learning linear algebra", libraryCategoryId = LibraryCategory.MATH_STATS.id),
      ).map { it.descriptor.id }
    assertTrue(mathMlIds.any { it in setOf("gh_mml_book", "exo7_cours", "numdam_oai", "gh_ossu_math", "gh_book_of_proof") })

    val hisnIds =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("حصن المسلم أذكار", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
      ).map { it.descriptor.id }
    assertTrue("hisn_muslim_ar" in hisnIds || "hadith_bukhari_json" in hisnIds)

    val searchAllCount =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders,
        SearchQuery("algebra"),
        searchAllLibraries = true,
      ).size
    assertEquals(414, searchAllCount)
  }

  @Test
  fun `new 400-expansion adapters parse Wellcome OERSI Thoth LIBRIS QuranFawaz EQuran HisnMuslim Pressbooks and OPDS local cache`() {
    runBlocking {
      ExpansionRestProvider.clearSessionCache()
      OpdsPublicProvider.clearSessionCache()
      val opdsFetchCount = AtomicInteger(0)
      var lastOersiUserAgent: String? = null
      var lastThothMethod: String? = null
      var lastWellcomePage: String? = null
      var lastLibrisStart: String? = null

      val server = MockWebServer()
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
              path.startsWith("/wellcome") -> {
                lastWellcomePage = request.requestUrl?.queryParameter("page")
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "results": [
                      {
                        "id": "b18037939",
                        "title": "Treatise on Optics and Anatomy",
                        "description": "Historical illustrated medical treatise.",
                        "thumbnail": {"url": "http://iiif.wellcomecollection.org/image/opt1/full/200,/0/default.jpg"},
                        "contributors": [{"agent": {"label": "Dr. William Harvey"}}],
                        "subjects": [{"label": "Optics"}, {"label": "Medicine"}],
                        "languages": [{"id": "en"}]
                      }
                    ]
                  }
                  """.trimIndent(),
                )
              }
              path.startsWith("/oersi") -> {
                lastOersiUserAgent = request.getHeader("User-Agent")
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "hits": {
                      "hits": [
                        {
                          "_source": {
                            "id": "https://oersi.org/resources/aHR0cDovL29lcnNp",
                            "name": "Introduction to Linear Algebra OER",
                            "description": "Peer-reviewed open university mathematics textbook.",
                            "creator": [{"name": "Prof. Maria Weber"}],
                            "inLanguage": ["en"],
                            "image": "http://oersi.org/covers/linear-alg.png",
                            "keywords": ["Linear Algebra", "Mathematics"],
                            "encoding": [{"contentUrl": "https://oersi.org/files/linear-alg.pdf", "encodingFormat": "application/pdf"}]
                          }
                        }
                      ]
                    }
                  }
                  """.trimIndent(),
                )
              }
              path.startsWith("/thoth") -> {
                lastThothMethod = request.method
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "data": {
                      "books": [
                        {
                          "workId": "11111111-2222-3333-4444-555555555555",
                          "doi": "https://doi.org/10.11647/OBP.0350",
                          "coverUrl": "http://cdn.thoth.pub/covers/philosophy.jpg",
                          "landingPage": "https://www.openbookpublishers.com/books/10.11647/OBP.0350",
                          "titles": [{"fullTitle": "Open Science Monograph"}],
                          "contributions": [{"fullName": "Dr. Alice Open", "contributionType": "AUTHOR"}],
                          "publications": [{"publicationType": "PDF", "isbn": "9781800649000"}]
                        }
                      ]
                    }
                  }
                  """.trimIndent(),
                )
              }
              path.startsWith("/libris") -> {
                lastLibrisStart = request.requestUrl?.queryParameter("start")
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "xsearch": {
                      "list": [
                        {
                          "identifier": "https://libris.kb.se/bib/123456",
                          "title": "Nordic Mathematical Foundations",
                          "creator": "Sven Lindqvist; Astrid Berg",
                          "publisher": "Kungliga biblioteket",
                          "date": "2023",
                          "language": "swe",
                          "type": "book"
                        }
                      ]
                    }
                  }
                  """.trimIndent(),
                )
              }
              path.startsWith("/qfawaz") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "ara-quranindopak": {
                      "name": "القرآن الكريم برواية حفص",
                      "author": "King Fahd Complex",
                      "language": "Arabic",
                      "direction": "rtl",
                      "source": "Tanzil.net",
                      "link": "https://cdn.jsdelivr.net/gh/fawazahmed0/quran-api@1/editions/ara-quranindopak.json"
                    },
                    "fra-hamidullah": {
                      "name": "Le Saint Coran",
                      "author": "Muhammad Hamidullah",
                      "language": "French",
                      "direction": "ltr",
                      "link": "https://cdn.jsdelivr.net/gh/fawazahmed0/quran-api@1/editions/fra-hamidullah.json"
                    }
                  }
                  """.trimIndent(),
                )
              path.startsWith("/equran") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "code": 200,
                    "data": [
                      {
                        "nomor": 1,
                        "nama": "الفاتحة",
                        "namaLatin": "Al-Fatihah",
                        "jumlahAyat": 7,
                        "tempatTurun": "Mekah",
                        "arti": "Pembukaan",
                        "deskripsi": "<p>Surah pembuka Al-Quran.</p>"
                      }
                    ]
                  }
                  """.trimIndent(),
                )
              path.startsWith("/hisn") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "chapters": [
                      {"ID": 27, "title": "أذكار الصباح والمساء"},
                      {"ID": 1, "title": "أذكار الاستيقاظ من النوم"}
                    ]
                  }
                  """.trimIndent(),
                )
              path.startsWith("/ebooksgratuits_opds") -> {
                opdsFetchCount.incrementAndGet()
                MockResponse().setResponseCode(200).setBody(
                  """
                  <?xml version="1.0" encoding="utf-8"?>
                  <feed xmlns="http://www.w3.org/2005/Atom" xmlns:dc="http://purl.org/dc/terms/">
                    <title>Ebooks Libres et Gratuits</title>
                    <entry>
                      <id>urn:ebooksgratuits:101</id>
                      <title>Germinal</title>
                      <author><name>Émile Zola</name></author>
                      <summary>Roman naturaliste de la mine.</summary>
                      <dc:language>fr</dc:language>
                      <link rel="http://opds-spec.org/image" href="http://www.ebooksgratuits.com/covers/germinal.jpg" type="image/jpeg"/>
                      <link rel="http://opds-spec.org/acquisition" href="https://www.ebooksgratuits.com/ebooks/germinal.epub" type="application/epub+zip"/>
                    </entry>
                    <entry>
                      <id>urn:ebooksgratuits:102</id>
                      <title>Les Misérables</title>
                      <author><name>Victor Hugo</name></author>
                      <dc:language>fr</dc:language>
                      <link rel="http://opds-spec.org/acquisition" href="https://www.ebooksgratuits.com/ebooks/miserables.epub" type="application/epub+zip"/>
                    </entry>
                  </feed>
                  """.trimIndent(),
                )
              }
              path.startsWith("/pressbooks_wp") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  [
                    {
                      "id": 9,
                      "title": {"rendered": "Fundamentals of Calculus Open Textbook"},
                      "excerpt": {"rendered": "<p>Free Pressbooks college mathematics course.</p>"},
                      "link": "https://open.oregonstate.education/calculus/",
                      "date": "2024-09-01T12:00:00",
                      "_embedded": {
                        "author": [{"name": "Oregon State Math Faculty"}],
                        "wp:featuredmedia": [{"source_url": "http://open.oregonstate.education/wp-content/uploads/calc.jpg"}]
                      }
                    }
                  ]
                  """.trimIndent(),
                )
              path.startsWith("/rate_limited") -> MockResponse().setResponseCode(429)
              path.startsWith("/slow_cancel") -> MockResponse().setResponseCode(200).setBody("{}").setBodyDelay(5, TimeUnit.SECONDS)
              else -> MockResponse().setResponseCode(404)
            }
          }
        }
      server.start()

      try {
        suspend fun runRest(
          id: String,
          kind: ExpansionRestKind,
          path: String,
          query: SearchQuery,
          primaryCategory: LibraryCategory = LibraryCategory.GENERAL_MULTIDISCIPLINARY,
        ) =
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
                    supportedLanguages = listOf("en", "ar", "fr", "sv"),
                    supportsIsbn = false,
                    requiresAuth = false,
                    authNote = "",
                    primaryCategory = primaryCategory,
                  ),
                kind = kind,
                endpointUrl = server.url(path).toString(),
                defaultSubject = primaryCategory.titleEn,
              ),
          ).search(query)

        val wellcome = runRest("wellcome_collection", ExpansionRestKind.WELLCOME_V2, "/wellcome", SearchQuery("Optics", page = 2))
        assertEquals("2", lastWellcomePage)
        assertEquals("Treatise on Optics and Anatomy", wellcome.items.single().title)
        assertEquals("Dr. William Harvey", wellcome.items.single().primaryAuthor)
        assertEquals("https://iiif.wellcomecollection.org/image/opt1/full/200,/0/default.jpg", wellcome.items.single().coverUrl)

        val oersi = runRest("oersi_oer", ExpansionRestKind.OERSI_ELASTIC, "/oersi", SearchQuery("Linear Algebra"))
        assertTrue(lastOersiUserAgent?.contains("AYNOX-Library") == true)
        assertEquals("Introduction to Linear Algebra OER", oersi.items.single().title)
        assertEquals("https://oersi.org/covers/linear-alg.png", oersi.items.single().coverUrl)
        assertEquals(BookFormat.PDF, oersi.items.single().downloadOptions.single().format)

        val thoth = runRest("thoth_open_books", ExpansionRestKind.THOTH_GRAPHQL, "/thoth", SearchQuery("Open Science"))
        assertEquals("POST", lastThothMethod)
        assertEquals("Open Science Monograph", thoth.items.single().title)
        assertEquals("Dr. Alice Open", thoth.items.single().primaryAuthor)
        assertEquals("9781800649000", thoth.items.single().isbn13)
        assertEquals("https://cdn.thoth.pub/covers/philosophy.jpg", thoth.items.single().coverUrl)

        val libris = runRest("libris_sweden_xsearch", ExpansionRestKind.LIBRIS_XSEARCH, "/libris", SearchQuery("Nordic", page = 2))
        assertEquals("16", lastLibrisStart)
        assertEquals("Nordic Mathematical Foundations", libris.items.single().title)
        assertEquals("sv", libris.items.single().language)
        assertEquals(listOf("Sven Lindqvist", "Astrid Berg"), libris.items.single().authors)

        val qfawaz = runRest("quran_fawaz_editions", ExpansionRestKind.QURAN_FAWAZ_EDITIONS, "/qfawaz", SearchQuery("Hamidullah"))
        assertEquals("Le Saint Coran (French)", qfawaz.items.single().title)
        assertEquals("fr", qfawaz.items.single().language)

        val equran = runRest("equran_id_v2", ExpansionRestKind.EQURAN_V2, "/equran", SearchQuery("الفاتحة"))
        assertTrue(equran.items.single().title.contains("سورة الفاتحة"))

        val hisn = runRest("hisn_muslim_ar", ExpansionRestKind.HISN_MUSLIM_JSON, "/hisn", SearchQuery("الصباح"))
        assertTrue(hisn.items.single().title.contains("أذكار الصباح"))

        val wpJson =
          runRest(
            "wp_json_parser_test",
            ExpansionRestKind.WP_JSON_POSTS,
            "/pressbooks_wp",
            SearchQuery("Calculus"),
            LibraryCategory.OPEN_TEXTBOOKS,
          )
        assertEquals("https://open.oregonstate.education/wp-content/uploads/calc.jpg", wpJson.items.single().coverUrl)
        assertFalse("WP JSON parser must not carry hardcoded Philosophy subject", "Philosophy" in wpJson.items.single().subjects)
        assertTrue("Open Textbook" in wpJson.items.single().subjects)

        // OPDS local cache filtering for Ebooks Libres & Gratuits (fetches once across two queries)
        val opdsProvider =
          OpdsPublicProvider(
            client = client,
            config =
              OpdsPublicSourceConfig(
                descriptor =
                  ProviderDescriptor(
                    id = "ebooksgratuits_opds",
                    name = "Ebooks Libres & Gratuits (FR)",
                    tier = ProviderTier.FREE,
                    tagline = "OPDS FR",
                    supportedLanguages = listOf("fr"),
                    supportsIsbn = false,
                    requiresAuth = false,
                    authNote = "",
                    primaryCategory = LibraryCategory.LITERATURE_PUBLIC_DOMAIN,
                    supportedFormats = listOf(BookFormat.EPUB, BookFormat.PDF),
                    accessType = SourceAccessType.PUBLIC_DOMAIN,
                  ),
                baseUrl = server.url("/ebooksgratuits_opds").toString(),
                queryParamName = "",
                defaultLanguage = "fr",
              ),
          )
        val zolaRes = opdsProvider.search(SearchQuery("Germinal Zola"))
        assertEquals("Germinal", zolaRes.items.single().title)
        assertEquals("https://www.ebooksgratuits.com/covers/germinal.jpg", zolaRes.items.single().coverUrl)
        assertEquals(BookFormat.EPUB, zolaRes.items.single().downloadOptions.first().format)

        val hugoRes = opdsProvider.search(SearchQuery("Misérables"))
        assertEquals("Les Misérables", hugoRes.items.single().title)
        assertEquals("Static OPDS catalog must be fetched once per session", 1, opdsFetchCount.get())

        // Error & Rate Limit handling (429 -> RATE_LIMITED)
        val rateLimited = runRest("oersi_oer", ExpansionRestKind.OERSI_ELASTIC, "/rate_limited", SearchQuery("Calculus"))
        assertEquals(com.example.core.model.ProviderStatusState.RATE_LIMITED, rateLimited.status.state)
        assertTrue(rateLimited.items.isEmpty())

        // Duplicate removal across two new 400-era providers via BookSearchRepository
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
          val p1 =
            ExpansionRestProvider(
              client = client,
              config =
                ExpansionRestConfig(
                  descriptor =
                    ProviderDescriptor(
                      id = "oersi_oer",
                      name = "OERSI",
                      tier = ProviderTier.FREE,
                      tagline = "OERSI",
                      supportedLanguages = listOf("en"),
                      supportsIsbn = false,
                      requiresAuth = false,
                      authNote = "",
                      primaryCategory = LibraryCategory.OPEN_TEXTBOOKS,
                    ),
                  kind = ExpansionRestKind.OERSI_ELASTIC,
                  endpointUrl = server.url("/oersi").toString(),
                ),
            )
          val p2 =
            ExpansionRestProvider(
              client = client,
              config =
                ExpansionRestConfig(
                  descriptor =
                    ProviderDescriptor(
                      id = "oer_commons_mirror_test",
                      name = "OER Commons Mirror",
                      tier = ProviderTier.FREE,
                      tagline = "OER Mirror",
                      supportedLanguages = listOf("en"),
                      supportsIsbn = false,
                      requiresAuth = false,
                      authNote = "",
                      primaryCategory = LibraryCategory.OPEN_TEXTBOOKS,
                    ),
                  kind = ExpansionRestKind.OERSI_ELASTIC,
                  endpointUrl = server.url("/oersi").toString(),
                ),
            )
          val repo = BookSearchRepository(listOf(p1, p2), db.libraryDao(), moshi)
          val deduped = repo.search(SearchQuery("Introduction to Linear Algebra OER"), isOnline = true, forceRefresh = true)
          assertEquals("Duplicate normalized books across providers must merge cleanly", 1, deduped.books.size)
        } finally {
          db.close()
        }

        // Cancellation propagation
        val slowProvider =
          ExpansionRestProvider(
            client = client,
            config =
              ExpansionRestConfig(
                descriptor =
                  ProviderDescriptor(
                    id = "slow_test",
                    name = "Slow",
                    tier = ProviderTier.FREE,
                    tagline = "Slow",
                    supportedLanguages = listOf("en"),
                    supportsIsbn = false,
                    requiresAuth = false,
                    authNote = "",
                    primaryCategory = LibraryCategory.GENERAL_MULTIDISCIPLINARY,
                  ),
                kind = ExpansionRestKind.WELLCOME_V2,
                endpointUrl = server.url("/slow_cancel").toString(),
              ),
          )
        val job = async { slowProvider.search(SearchQuery("Optics")) }
        delay(50)
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        var cancellationPropagated = false
        try {
          job.await()
        } catch (_: CancellationException) {
          cancellationPropagated = true
        }
        assertTrue(cancellationPropagated)
      } finally {
        server.shutdown()
        ExpansionRestProvider.clearSessionCache()
        OpdsPublicProvider.clearSessionCache()
      }
    }
  }

  @Test
  fun `hisn_muslim_ar parses BOM and uppercase TITLE TEXT fields across all 132 chapters`() {
    runBlocking {
      ExpansionRestProvider.clearSessionCache()
      val itemsJson =
        (1..132).joinToString(",") { idx ->
          val title =
            when (idx) {
              27 -> "أذكار الصباح والمساء"
              1 -> "أذكار الاستيقاظ من النوم"
              else -> "باب الذكر رقم $idx"
            }
          """{"ID": $idx, "TITLE": "$title", "AUDIO_URL": "http://www.hisnmuslim.com/audio/ar/$idx.mp3", "TEXT": "http://www.hisnmuslim.com/api/ar/$idx.json"}"""
        }
      val bomJson = "\uFEFF{\"العربية\": [$itemsJson]}"

      val server = MockWebServer()
      server.enqueue(MockResponse().setResponseCode(200).setBody(bomJson))
      server.start()
      try {
        val descriptor =
          ProviderDescriptor(
            id = "hisn_muslim_ar",
            name = "Hisn al-Muslim",
            tier = ProviderTier.FREE,
            tagline = "Adhkar",
            supportedLanguages = listOf("ar"),
            supportsIsbn = false,
            requiresAuth = false,
            authNote = "",
            primaryCategory = LibraryCategory.ISLAMIC_HERITAGE,
          )
        val parsedAll = ExpansionJsonParsers.parseHisnMuslimChapters(bomJson, descriptor)
        assertEquals("All 132 Hisn al-Muslim chapters must parse", 132, parsedAll.size)
        val ch27 = parsedAll.first { it.id == "hisnmuslim_27" }
        assertTrue(ch27.title.contains("أذكار الصباح والمساء"))
        assertEquals("https://www.hisnmuslim.com/api/ar/27.json", ch27.previewUrl)

        val provider =
          ExpansionRestProvider(
            client = client,
            config =
              ExpansionRestConfig(
                descriptor = descriptor,
                kind = ExpansionRestKind.HISN_MUSLIM_JSON,
                endpointUrl = server.url("/hisn_bom").toString(),
              ),
          )
        val morning = provider.search(SearchQuery("الصباح"))
        assertEquals(1, morning.items.size)
        assertTrue(morning.items.single().title.contains("أذكار الصباح والمساء"))

        val page1 = provider.search(SearchQuery("حصن المسلم", page = 1))
        val page7 = provider.search(SearchQuery("حصن المسلم", page = 7))
        assertEquals(132, page1.status.resultCount)
        assertEquals(20, page1.items.size)
        assertEquals(12, page7.items.size)
      } finally {
        server.shutdown()
        ExpansionRestProvider.clearSessionCache()
      }
    }
  }

  @Test
  fun `GitHubCatalogProvider filters badges purchase links skips icon PDFs resolves reference links and loads release assets`() {
    runBlocking {
      GitHubCatalogProvider.clearSessionCache()
      val server = MockWebServer()
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
              path.startsWith("/summary_md") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  # The Rust Programming Language
                  [![CI](https://github.com/rust-lang/book/actions/workflows/ci.yml/badge.svg)](https://github.com/rust-lang/book/actions/workflows/ci.yml)
                  [Creative Commons](https://creativecommons.org/licenses/by/4.0/)
                  [Buy Print Edition](https://nostarch.com/rust-programming-language-2nd-edition)
                  [Open in Colab](https://colab.research.google.com/github/example/nb.ipynb)

                  # Getting Started
                  - [Installation](ch01-01-installation.md)
                  - [Ownership][ownership-ref]

                  [ownership-ref]: ch04-01-what-is-ownership.md
                  """.trimIndent(),
                )
              path.startsWith("/repos/hmemcpy/milewski-ctfp-pdf/git/trees/master") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "tree": [
                      {"path": "src/fig/icons/cc.pdf", "type": "blob", "size": 4500},
                      {"path": "src/fig/icons/by.pdf", "type": "blob", "size": 5200},
                      {"path": "book/category-theory-full.pdf", "type": "blob", "size": 8400000}
                    ]
                  }
                  """.trimIndent(),
                )
              path.startsWith("/repos/progit/progit2/releases/latest") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  {
                    "tag_name": "2.1.450",
                    "assets": [
                      {"name": "progit.pdf", "size": 14500000, "browser_download_url": "https://github.com/progit/progit2/releases/download/2.1.450/progit.pdf"},
                      {"name": "progit.epub", "size": 6200000, "browser_download_url": "https://github.com/progit/progit2/releases/download/2.1.450/progit.epub"},
                      {"name": "tiny-badge.pdf", "size": 1200, "browser_download_url": "https://github.com/progit/progit2/releases/download/2.1.450/tiny-badge.pdf"}
                    ]
                  }
                  """.trimIndent(),
                )
              else -> MockResponse().setResponseCode(404)
            }
          }
        }
      server.start()
      try {
        val rustDescriptor =
          ProviderDescriptor(
            id = "gh_rust_book",
            name = "The Rust Programming Language",
            tier = ProviderTier.FREE,
            tagline = "Rust Book",
            supportedLanguages = listOf("en"),
            supportsIsbn = false,
            requiresAuth = false,
            authNote = "",
            primaryCategory = LibraryCategory.CS_PROGRAMMING,
          )
        val rustProvider =
          GitHubCatalogProvider(
            client = client,
            config =
              GitHubCatalogSourceConfig.RawMarkdownLinks(
                descriptor = rustDescriptor,
                rawMarkdownUrl = server.url("/summary_md").toString(),
                authorLabel = "Rust Team",
                defaultSubject = "Rust",
                defaultLanguage = "en",
                webBaseUrl = "https://doc.rust-lang.org/book",
              ),
          )
        val rustChapters = rustProvider.search(SearchQuery(" "))
        assertEquals("Only real book chapters must remain after filtering junk links", 2, rustChapters.items.size)
        assertTrue(rustChapters.items.any { it.previewUrl == "https://doc.rust-lang.org/book/ch01-01-installation.html" })
        assertTrue(rustChapters.items.any { it.previewUrl == "https://doc.rust-lang.org/book/ch04-01-what-is-ownership.html" })

        val treeProvider =
          GitHubCatalogProvider(
            client = client,
            config =
              GitHubCatalogSourceConfig.GitHubTreePdfs(
                descriptor = rustDescriptor.copy(id = "gh_ctfp_tree_test", name = "CTFP"),
                owner = "hmemcpy",
                repo = "milewski-ctfp-pdf",
                branch = "master",
                authorLabel = "Bartosz Milewski",
                defaultSubject = "Category Theory",
                defaultLanguage = "en",
                baseUrl = server.url("").toString(),
              ),
          )
        val treeRes = treeProvider.search(SearchQuery(" "))
        assertEquals("Icon PDFs under /icons/ or <40KB must be skipped", 1, treeRes.items.size)
        assertTrue(treeRes.items.single().title.contains("category theory full"))

        val releaseProvider =
          GitHubCatalogProvider(
            client = client,
            config =
              GitHubCatalogSourceConfig.GitHubReleaseAndBooks(
                descriptor = rustDescriptor.copy(id = "gh_pro_git_test", name = "Pro Git"),
                owner = "progit",
                repo = "progit2",
                branch = "main",
                authorLabel = "Scott Chacon",
                defaultSubject = "Git",
                defaultLanguage = "en",
                fallbackEntries = listOf(DirectBookEntry("Pro Git Web", "https://git-scm.com/book", BookFormat.HTML)),
                baseUrl = server.url("").toString(),
              ),
          )
        val releaseRes = releaseProvider.search(SearchQuery(" "))
        assertEquals(3, releaseRes.items.size)
        assertTrue(releaseRes.items.any { it.downloadOptions.firstOrNull()?.format == BookFormat.PDF })
        assertTrue(releaseRes.items.any { it.downloadOptions.firstOrNull()?.format == BookFormat.EPUB })
      } finally {
        server.shutdown()
        GitHubCatalogProvider.clearSessionCache()
      }
    }
  }

  @Test
  fun `OaiPmhProvider skips deleted records paginates up to 2 resumptionTokens and avoids false PDFs on landing pages`() {
    runBlocking {
      OaiPmhProvider.clearSessionCache()
      val requestedUrls = mutableListOf<String>()
      val server = MockWebServer()
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            requestedUrls += path
            return when {
              "resumptionToken=tok2" in path ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <?xml version="1.0" encoding="UTF-8"?>
                  <OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/" xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <ListRecords>
                      <record>
                        <header><identifier>oai:test:4</identifier></header>
                        <metadata><oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/">
                          <dc:title>Book Four DigitalCommons</dc:title>
                          <dc:identifier>https://digitalcommons.example.edu/cgi/viewcontent.cgi?article=4&amp;context=books</dc:identifier>
                        </oai_dc:dc></metadata>
                      </record>
                      <resumptionToken>tok3_should_not_fetch</resumptionToken>
                    </ListRecords>
                  </OAI-PMH>
                  """.trimIndent(),
                )
              "resumptionToken=tok1" in path ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <?xml version="1.0" encoding="UTF-8"?>
                  <OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/" xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <ListRecords>
                      <record>
                        <header status="deleted"><identifier>oai:test:del2</identifier></header>
                      </record>
                      <record>
                        <header><identifier>oai:test:3</identifier></header>
                        <metadata><oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/">
                          <dc:title>Book Three Open PDF</dc:title>
                          <dc:identifier>https://repo.example.edu/files/book3.pdf</dc:identifier>
                        </oai_dc:dc></metadata>
                      </record>
                      <resumptionToken>tok2</resumptionToken>
                    </ListRecords>
                  </OAI-PMH>
                  """.trimIndent(),
                )
              else ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <?xml version="1.0" encoding="UTF-8"?>
                  <OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/" xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <ListRecords>
                      <record>
                        <header status="deleted"><identifier>oai:test:del1</identifier></header>
                        <metadata><oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/"><dc:title>Deleted Book Should Skip</dc:title></oai_dc:dc></metadata>
                      </record>
                      <record>
                        <header><identifier>oai:test:1</identifier></header>
                        <metadata><oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/">
                          <dc:title>Book One Landing Only</dc:title>
                          <dc:identifier>https://dspace.example.edu/handle/123456789/101</dc:identifier>
                          <dc:identifier>https://dspace.example.edu/download/landing.html</dc:identifier>
                        </oai_dc:dc></metadata>
                      </record>
                      <resumptionToken>tok1</resumptionToken>
                    </ListRecords>
                  </OAI-PMH>
                  """.trimIndent(),
                )
            }
          }
        }
      server.start()
      try {
        val provider =
          OaiPmhProvider(
            client = client,
            config =
              OaiPmhSourceConfig(
                descriptor =
                  ProviderDescriptor(
                    id = "oai_resumption_test",
                    name = "Test OAI",
                    tier = ProviderTier.FREE,
                    tagline = "OAI",
                    supportedLanguages = listOf("en"),
                    supportsIsbn = false,
                    requiresAuth = false,
                    authNote = "",
                    primaryCategory = LibraryCategory.ACADEMIC_RESEARCH,
                  ),
                endpointUrl = server.url("/oai/request").toString(),
              ),
          )
        val result = provider.search(SearchQuery("Book"))
        assertEquals("Should fetch initial page + max 2 resumptionToken follow-up pages = 3 requests", 3, requestedUrls.size)
        assertFalse(requestedUrls.any { "tok3_should_not_fetch" in it })
        assertEquals(3, result.items.size)
        assertFalse(result.items.any { it.title.contains("Deleted") })

        val landingOnly = result.items.first { it.title == "Book One Landing Only" }
        assertTrue("Landing page URLs must never become PDF downloadOptions", landingOnly.downloadOptions.isEmpty())
        assertEquals("https://dspace.example.edu/handle/123456789/101", landingOnly.previewUrl)

        val dcBook = result.items.first { it.title == "Book Four DigitalCommons" }
        assertEquals(BookFormat.PDF, dcBook.downloadOptions.single().format)
      } finally {
        server.shutdown()
        OaiPmhProvider.clearSessionCache()
      }
    }
  }

  @Test
  fun `parseUgentBiblioJson omits restricted files and parses open files and metadata accurately`() {
    val descriptor =
      ProviderDescriptor(
        id = "ugent_biblio_oai",
        name = "Ghent Univ. Biblio",
        tier = ProviderTier.FREE,
        tagline = "Biblio",
        supportedLanguages = listOf("en"),
        supportsIsbn = false,
        requiresAuth = false,
        authNote = "",
        primaryCategory = LibraryCategory.ACADEMIC_RESEARCH,
      )
    val raw =
      """
      {
        "hits": [
          {
            "_id": "01AAA",
            "title": "Restricted Monograph",
            "author": [{"name": "Ada Lovelace"}],
            "year": "2025",
            "language": ["eng"],
            "handle": "http://hdl.handle.net/1854/LU-01AAA",
            "file": [{"_id": "f1", "access": "restricted", "content_type": "application/pdf", "name": "paper.pdf", "thumbnail_url": "https://biblio.ugent.be/thumb1.png"}]
          },
          {
            "_id": "01BBB",
            "title": "Open Access Thesis",
            "author": [{"name": "Alan Turing"}],
            "year": "2024",
            "language": ["eng"],
            "handle": "http://hdl.handle.net/1854/LU-01BBB",
            "file": [{"_id": "f2", "access": "open", "content_type": "application/pdf", "name": "thesis.pdf", "size": 250000}]
          }
        ]
      }
      """.trimIndent()
    val parsed = ExpansionJsonParsers.parseUgentBiblioJson(raw, descriptor)
    assertEquals(2, parsed.size)
    assertTrue("Restricted files must not become PDF downloads", parsed[0].downloadOptions.isEmpty())
    assertEquals("https://hdl.handle.net/1854/LU-01AAA", parsed[0].previewUrl)
    assertEquals(BookFormat.PDF, parsed[1].downloadOptions.single().format)
    assertEquals("https://biblio.ugent.be/publication/01BBB/file/f2", parsed[1].downloadOptions.single().url)
  }
}
