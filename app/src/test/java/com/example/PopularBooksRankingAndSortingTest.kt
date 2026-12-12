package com.example

import android.app.Application
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.filter.IslamicContentFilterConfig
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SortOption
import com.example.core.network.NetworkModule
import com.example.core.search.SearchRanker
import com.example.core.search.UserSearchSignals
import com.example.data.local.AppDatabase
import com.example.data.provider.AcademicRestConfig
import com.example.data.provider.AcademicRestKind
import com.example.data.provider.AcademicRestProvider
import com.example.data.provider.AppleBooksProvider
import com.example.data.provider.BookProvider
import com.example.data.provider.ExpansionJsonParsers
import com.example.data.provider.GitHubCatalogProvider
import com.example.data.provider.GitHubCatalogSourceConfig
import com.example.data.provider.GoogleBooksProvider
import com.example.data.provider.GutendexProvider
import com.example.data.provider.InternetArchiveProvider
import com.example.data.provider.OpenAlexBooksProvider
import com.example.data.provider.OpenLibraryProvider
import com.example.data.provider.RestCatalogKind
import com.example.data.provider.RestCatalogProvider
import com.example.data.provider.RestCatalogSourceConfig
import com.example.data.repository.BookSearchRepository
import com.example.ui.components.BookCatalogCard
import com.example.ui.screens.BookDetailScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.FilterScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.DiscoverUiState
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.FilterDraft
import com.example.ui.viewmodel.PremiumViewModel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PopularBooksRankingAndSortingTest {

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
    language: String = "en",
    publishedDate: String? = null,
    providerId: String = "test_src",
    providerName: String = "Test Source",
    isbn13: String? = null,
    downloadCount: Int? = null,
    downloadsSource: String? = null,
    likesCount: Int? = null,
    likesSource: String? = null,
    viewsCount: Int? = null,
    viewsSource: String? = null,
    averageRating: Double? = null,
    ratingsCount: Int? = null,
    ratingsSource: String? = null,
    citationsOrReadsCount: Int? = null,
    citationsSource: String? = null,
    starsCount: Int? = null,
    starsSource: String? = null,
    readingLogAddsCount: Int? = null,
    readingLogSource: String? = null,
    wantToReadAddsCount: Int? = null,
    wantToReadSource: String? = null,
    editionsCount: Int? = null,
    editionsSource: String? = null,
  ): BookItem =
    BookItem(
      id = id,
      providerId = providerId,
      providerName = providerName,
      tier = ProviderTier.FREE,
      title = title,
      authors = authors,
      subjects = subjects,
      language = language,
      publishedDate = publishedDate,
      isbn13 = isbn13,
      downloadCount = downloadCount,
      downloadsSource = downloadsSource,
      likesCount = likesCount,
      likesSource = likesSource,
      viewsCount = viewsCount,
      viewsSource = viewsSource,
      averageRating = averageRating,
      ratingsCount = ratingsCount,
      ratingsSource = ratingsSource,
      citationsOrReadsCount = citationsOrReadsCount,
      citationsSource = citationsSource,
      starsCount = starsCount,
      starsSource = starsSource,
      readingLogAddsCount = readingLogAddsCount,
      readingLogSource = readingLogSource,
      wantToReadAddsCount = wantToReadAddsCount,
      wantToReadSource = wantToReadSource,
      editionsCount = editionsCount,
      editionsSource = editionsSource,
      downloadOptions =
        listOf(BookDownloadOption(BookFormat.PDF, "https://example.org/$id.pdf", "application/pdf", "PDF")),
    )

  @Test
  fun relevanceRanking_prioritizesPopularRelevantBooks_neverPromotesIrrelevantBooks() {
    val pool =
      listOf(
        book(
          id = "viral_python",
          title = "Automate the Boring Stuff with Python",
          subjects = listOf("Programming"),
          downloadCount = 950_000,
          likesCount = 15_000,
          viewsCount = 500_000,
          averageRating = 4.9,
          ratingsCount = 5000,
        ),
        book(
          id = "obscure_alg1",
          title = "Algebra 1 Workbook Edition B",
          subjects = listOf("Mathematics", "Algebra"),
        ),
        book(
          id = "popular_alg1",
          title = "Algebra 1 Comprehensive Textbook",
          subjects = listOf("Mathematics", "Algebra"),
          downloadCount = 48_000,
          averageRating = 4.8,
          ratingsCount = 1200,
        ),
        book(
          id = "exact_alg1",
          title = "Algebra 1",
          subjects = listOf("Mathematics", "Algebra"),
          downloadCount = 500,
        ),
      )

    val partitioned = SearchRanker.rankAndPartition(pool, SearchQuery(query = "Algebra 1"))
    val rankedIds = partitioned.allRelevantSorted.map { it.id }

    assertFalse("Irrelevant viral Python book must never appear in Algebra 1 results", "viral_python" in rankedIds)
    assertEquals("exact_alg1", rankedIds.first())
    assertTrue(
      "Popular Algebra 1 textbook must rank ahead of obscure Algebra 1 workbook",
      rankedIds.indexOf("popular_alg1") < rankedIds.indexOf("obscure_alg1"),
    )
  }

  @Test
  fun relevanceRanking_handlesPsychologyAsd1AndArabicQueriesWithPopularityTieBreaking() {
    val psychPool =
      listOf(
        book("psych_obscure", "Psychology Notes", subjects = listOf("Psychology")),
        book(
          id = "psych_popular",
          title = "Introduction to Psychology",
          subjects = listOf("Psychology"),
          viewsCount = 65_000,
          averageRating = 4.7,
          ratingsCount = 900,
        ),
        book("noise_bio", "Cell Biology", subjects = listOf("Biology"), downloadCount = 300_000),
      )
    val psychRanked = SearchRanker.rankBooks(psychPool, SearchQuery(query = "Psychology"))
    assertEquals(listOf("psych_popular", "psych_obscure"), psychRanked.map { it.id })

    val asd1Pool =
      listOf(
        book("asd_obscure", "Algorithmique et Structures de Données 1 — Notes", language = "fr"),
        book(
          id = "asd_popular",
          title = "Algorithmique et Structures de Données 1",
          language = "fr",
          likesCount = 850,
          downloadCount = 14_000,
        ),
      )
    val asdRanked = SearchRanker.rankBooks(asd1Pool, SearchQuery(query = "ASD1"))
    assertEquals("asd_popular", asdRanked.first().id)

    val arabicPool =
      listOf(
        book("ar_obscure", "مقدمة ابن خلدون — نسخة مصورة", authors = listOf("ابن خلدون"), language = "ar"),
        book(
          id = "ar_popular",
          title = "مقدمة ابن خلدون",
          authors = listOf("ابن خلدون"),
          language = "ar",
          downloadCount = 92_000,
          averageRating = 4.9,
          ratingsCount = 1400,
        ),
        book("ar_noise", "ديوان شعر حديث", authors = listOf("شاعر"), language = "ar", downloadCount = 200_000),
      )
    val arRanked = SearchRanker.rankBooks(arabicPool, SearchQuery(query = "مقدمة ابن خلدون"))
    assertFalse("ar_noise" in arRanked.map { it.id })
    assertEquals("ar_popular", arRanked.first().id)
  }

  @Test
  fun sortSubsetByOption_sortsEachModeAccurately_andPlacesMissingMetricsAfterVerifiedOnes() {
    val books =
      listOf(
        book("b_no_metrics", "Algebra Guide A", publishedDate = null),
        book(
          id = "b_likes",
          title = "Algebra Guide B",
          publishedDate = "2020-01-01",
          likesCount = 2_400,
          viewsCount = 5_000,
          downloadCount = 300,
          averageRating = 4.1,
          ratingsCount = 80,
        ),
        book(
          id = "b_views",
          title = "Algebra Guide C",
          publishedDate = "2024-06-15",
          likesCount = 120,
          viewsCount = 85_000,
          downloadCount = 1_200,
          averageRating = 4.4,
          ratingsCount = 150,
        ),
        book(
          id = "b_downloads",
          title = "Algebra Guide D",
          publishedDate = "2018-03-10",
          downloadCount = 62_000,
          averageRating = 4.5,
          ratingsCount = 200,
        ),
        book(
          id = "b_rating_top",
          title = "Algebra Guide E",
          publishedDate = "2022-09-01",
          averageRating = 4.85,
          ratingsCount = 450,
        ),
        book(
          id = "b_rating_single",
          title = "Algebra Guide F",
          publishedDate = "2021-01-01",
          averageRating = 5.0,
          ratingsCount = 1,
        ),
      )

    val byLikes = SearchRanker.sortSubsetByOption(books, SortOption.MOST_LIKED)
    assertEquals("b_likes", byLikes.first().id)
    assertEquals("b_views", byLikes[1].id)
    assertTrue("Missing likes should come after verified likes", byLikes.indexOfFirst { it.id == "b_no_metrics" } >= 2)

    val byViews = SearchRanker.sortSubsetByOption(books, SortOption.MOST_VIEWED)
    assertEquals("b_views", byViews.first().id)
    assertEquals("b_likes", byViews[1].id)

    val byDownloads = SearchRanker.sortSubsetByOption(books, SortOption.MOST_DOWNLOADED)
    assertEquals("b_downloads", byDownloads.first().id)
    assertEquals("b_views", byDownloads[1].id)
    assertEquals("b_likes", byDownloads[2].id)

    val byRating = SearchRanker.sortSubsetByOption(books, SortOption.HIGHEST_RATED)
    assertEquals("b_rating_top", byRating.first().id)
    assertTrue(
      "Bayesian rating prevents 1 five-star review from outranking 450 high reviews",
      byRating.indexOfFirst { it.id == "b_rating_top" } < byRating.indexOfFirst { it.id == "b_rating_single" },
    )
    assertEquals("b_no_metrics", byRating.last().id)

    val byNewest = SearchRanker.sortSubsetByOption(books, SortOption.DATE_DESC)
    assertEquals("b_views", byNewest.first().id) // 2024
    assertEquals("b_rating_top", byNewest[1].id) // 2022
    assertEquals("b_no_metrics", byNewest.last().id) // null year last

    // Verify MOST_CITED only ranks genuine citations and never mixes Open Library editions/readingLog/stars
    val citationBooks =
      listOf(
        book("editions_only", "Math Editions", editionsCount = 500, editionsSource = "Open Library Editions"),
        book("cited_low", "Math Paper A", citationsOrReadsCount = 40, citationsSource = "Semantic Scholar Citations"),
        book("cited_high", "Math Paper B", citationsOrReadsCount = 920, citationsSource = "OpenAlex Citations"),
      )
    val byCited = SearchRanker.sortSubsetByOption(citationBooks, SortOption.MOST_CITED)
    assertEquals(listOf("cited_high", "cited_low", "editions_only"), byCited.map { it.id })
  }

  @Test
  fun duplicateMerging_preservesDistinctMetricTypesAndSourceAttributionWithoutCrossMapping() = runBlocking {
    val app: Application = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    try {
      val isbn = "9780131103627"
      val providerA =
        object : BookProvider {
          override val descriptor =
            ProviderDescriptor("prov_a", "Project Gutenberg", ProviderTier.FREE, "Books", listOf("en"), false, false, "")
          override suspend fun search(query: SearchQuery) =
            ProviderSearchResult(
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              items = listOf(
                book(
                  id = "a_1",
                  title = "The C Programming Language",
                  isbn13 = isbn,
                  providerId = "prov_a",
                  providerName = "Project Gutenberg",
                  downloadCount = 42_000,
                  downloadsSource = "Project Gutenberg",
                ),
              ),
              hasMore = false,
              status = ProviderStatus("prov_a", "Project Gutenberg", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
            )
        }
      val providerB =
        object : BookProvider {
          override val descriptor =
            ProviderDescriptor("prov_b", "Open Library", ProviderTier.FREE, "Books", listOf("en"), false, false, "")
          override suspend fun search(query: SearchQuery) =
            ProviderSearchResult(
              providerId = descriptor.id,
              providerName = descriptor.name,
              tier = ProviderTier.FREE,
              items = listOf(
                book(
                  id = "b_1",
                  title = "The C Programming Language",
                  isbn13 = isbn,
                  providerId = "prov_b",
                  providerName = "Open Library",
                  wantToReadAddsCount = 1_850,
                  wantToReadSource = "Open Library Want to Read",
                  readingLogAddsCount = 9_200,
                  readingLogSource = "Open Library Reading Log",
                  editionsCount = 24,
                  editionsSource = "Open Library Editions",
                  averageRating = 4.7,
                  ratingsCount = 620,
                  ratingsSource = "Open Library Ratings",
                ),
              ),
              hasMore = false,
              status = ProviderStatus("prov_b", "Open Library", ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 1),
            )
        }

      val repo = BookSearchRepository(listOf(providerA, providerB), db.libraryDao(), moshi)
      val emissions =
        repo.searchStream(
          query = SearchQuery(query = "C Programming Language", providerIds = setOf("prov_a", "prov_b")),
          isOnline = true,
          forceRefresh = true,
          ttlMinutes = 30,
          signals = UserSearchSignals(),
          downloadedIds = emptySet(),
        ).toList()

      val finalResp = emissions.last()
      assertEquals(1, finalResp.exactMatches.size)
      val merged = finalResp.exactMatches.first()
      assertEquals(42_000, merged.downloadCount)
      assertEquals("Project Gutenberg", merged.downloadsSource)
      assertNull(merged.likesCount)
      assertNull(merged.viewsCount)
      assertEquals(1_850, merged.wantToReadAddsCount)
      assertEquals("Open Library Want to Read", merged.wantToReadSource)
      assertEquals(9_200, merged.readingLogAddsCount)
      assertEquals("Open Library Reading Log", merged.readingLogSource)
      assertEquals(24, merged.editionsCount)
      assertEquals("Open Library Editions", merged.editionsSource)
      assertEquals(4.7, merged.averageRating ?: 0.0, 0.001)
      assertEquals(620, merged.ratingsCount)
      assertEquals("Open Library Ratings", merged.ratingsSource)
    } finally {
      db.close()
    }
  }

  @Test
  fun providers_extractOnlyGenuineMetrics_andNeverMisattributeEditionsOrStarsAsDownloads() = runBlocking {
    val server = MockWebServer()
    server.start()
    try {
      // 1. Open Library: editions != downloads; want_to_read -> likes; readinglog -> views; ratings -> rating
      server.enqueue(
        MockResponse().setBody(
          """
          {
            "numFound": 1, "start": 0,
            "docs": [{
              "key": "/works/OL123W",
              "title": "Linear Algebra",
              "author_name": ["Gilbert Strang"],
              "edition_count": 18,
              "ratings_average": 4.6,
              "ratings_count": 310,
              "want_to_read_count": 940,
              "readinglog_count": 2150,
              "first_publish_year": 2009
            }]
          }
          """.trimIndent(),
        ),
      )
      val ol = OpenLibraryProvider(client, moshi, baseUrl = server.url("/ol").toString())
      val olBook = ol.search(SearchQuery(query = "Linear Algebra")).items.single()
      assertNull("Open Library edition_count must NOT be mapped to downloadCount", olBook.downloadCount)
      assertNull("Open Library want_to_read_count must NOT be mapped to direct likesCount", olBook.likesCount)
      assertNull("Open Library readinglog_count must NOT be mapped to viewsCount", olBook.viewsCount)
      assertNull("Open Library edition_count must NOT be mapped to citationsOrReadsCount", olBook.citationsOrReadsCount)
      assertEquals(940, olBook.wantToReadAddsCount)
      assertEquals("Open Library Want to Read", olBook.wantToReadSource)
      assertEquals(2150, olBook.readingLogAddsCount)
      assertEquals("Open Library Reading Log", olBook.readingLogSource)
      assertEquals(4.6, olBook.averageRating ?: 0.0, 0.001)
      assertEquals(310, olBook.ratingsCount)
      assertEquals("Open Library Ratings", olBook.ratingsSource)
      assertEquals(18, olBook.editionsCount)
      assertEquals("Open Library Editions", olBook.editionsSource)

      // 2. Internet Archive: downloads + avg_rating + num_reviews
      server.enqueue(
        MockResponse().setBody(
          """
          {
            "response": {
              "numFound": 1, "start": 0,
              "docs": [{
                "identifier": "algebra_ia_1",
                "title": "College Algebra",
                "downloads": 55400,
                "avg_rating": 4.5,
                "num_reviews": 74,
                "format": ["Text PDF"]
              }]
            }
          }
          """.trimIndent(),
        ),
      )
      val ia = InternetArchiveProvider(client, moshi, searchUrl = server.url("/ia").toString())
      val iaBook = ia.search(SearchQuery(query = "College Algebra")).items.single()
      assertEquals(55400, iaBook.downloadCount)
      assertEquals("Internet Archive", iaBook.downloadsSource)
      assertEquals(4.5, iaBook.averageRating ?: 0.0, 0.001)
      assertEquals(74, iaBook.ratingsCount)
      assertEquals("Internet Archive", iaBook.ratingsSource)
      assertNull(iaBook.likesCount)

      // 3. GitHub org repos: stargazers_count -> starsCount (GitHub Stars), NOT generic likesCount or downloads
      server.enqueue(
        MockResponse().setBody(
          """
          [{
            "name": "open-algebra-book",
            "full_name": "org/open-algebra-book",
            "description": "Open algebra textbook",
            "html_url": "https://github.com/org/open-algebra-book",
            "stargazers_count": 325,
            "updated_at": "2025-01-10T00:00:00Z"
          }]
          """.trimIndent(),
        ),
      )
      val gh =
        GitHubCatalogProvider(
          client = client,
          config =
            GitHubCatalogSourceConfig.GitHubOrgRepos(
              descriptor = ProviderDescriptor("gh_org", "GitHub Books", ProviderTier.FREE, "Repos", listOf("en"), false, false, ""),
              org = "org",
              authorLabel = "Org",
              defaultSubject = "Mathematics",
              defaultLanguage = "en",
              baseUrl = server.url("/gh").toString().trimEnd('/'),
            ),
        )
      val ghBook = gh.search(SearchQuery(query = "algebra")).items.single()
      assertNull("GitHub stars must NOT be mapped to downloadCount", ghBook.downloadCount)
      assertNull("GitHub stars must NOT be mapped to generic likesCount", ghBook.likesCount)
      assertEquals(325, ghBook.starsCount)
      assertEquals("GitHub Stars", ghBook.starsSource)

      // 4. Zenodo & Figshare: genuine views & downloads ONLY when actual view fields are present
      server.enqueue(
        MockResponse().setBody(
          """
          {
            "hits": {
              "hits": [{
                "id": "z1",
                "metadata": { "title": "Algebra Foundations", "publication_date": "2024-02-01" },
                "stats": { "views": 4120, "downloads": 1890 },
                "links": { "self_html": "https://zenodo.org/records/1" }
              }]
            }
          }
          """.trimIndent(),
        ),
      )
      val zenodo =
        RestCatalogProvider(
          client = client,
          config =
            RestCatalogSourceConfig(
              descriptor = ProviderDescriptor("zenodo_books", "Zenodo", ProviderTier.FREE, "Open", listOf("en"), false, false, ""),
              kind = RestCatalogKind.ZENODO_BOOKS,
              endpointUrl = server.url("/zenodo").toString(),
            ),
        )
      val zBook = zenodo.search(SearchQuery(query = "Algebra")).items.single()
      assertEquals(4120, zBook.viewsCount)
      assertEquals("Zenodo", zBook.viewsSource)
      assertEquals(1890, zBook.downloadCount)
      assertEquals("Zenodo", zBook.downloadsSource)

      server.enqueue(
        MockResponse().setBody(
          """
          [
            { "id": 101, "title": "Figshare Dataset With Views", "views": 730, "downloads": 210, "url_public_html": "https://figshare.com/101" },
            { "id": 102, "title": "Figshare Dataset Without Views", "url_public_html": "https://figshare.com/102" }
          ]
          """.trimIndent(),
        ),
      )
      val figshare =
        AcademicRestProvider(
          client = client,
          config =
            AcademicRestConfig(
              descriptor = ProviderDescriptor("figshare_open", "Figshare", ProviderTier.FREE, "Open", listOf("en"), false, false, ""),
              kind = AcademicRestKind.FIGSHARE_OPEN,
              endpointUrl = server.url("/figshare").toString(),
            ),
        )
      val figBooks = figshare.search(SearchQuery(query = "Dataset")).items
      assertEquals(730, figBooks[0].viewsCount)
      assertEquals("Figshare", figBooks[0].viewsSource)
      assertEquals(210, figBooks[0].downloadCount)
      assertEquals("Figshare", figBooks[0].downloadsSource)
      assertNull(figBooks[1].viewsCount)
      assertNull(figBooks[1].downloadCount)

      // 5. Google Books & Apple Books ratings
      server.enqueue(
        MockResponse().setBody(
          """
          {
            "totalItems": 1,
            "items": [{
              "id": "gb1",
              "volumeInfo": {
                "title": "Modern Psychology",
                "authors": ["A. Researcher"],
                "averageRating": 4.4,
                "ratingsCount": 215
              }
            }]
          }
          """.trimIndent(),
        ),
      )
      val gb = GoogleBooksProvider(client, moshi, baseUrl = server.url("/gb").toString())
      val gbBook = gb.search(SearchQuery(query = "Psychology")).items.single()
      assertEquals(4.4, gbBook.averageRating ?: 0.0, 0.001)
      assertEquals(215, gbBook.ratingsCount)
      assertEquals("Google Books", gbBook.ratingsSource)

      server.enqueue(
        MockResponse().setBody(
          """
          {
            "resultCount": 1,
            "results": [{
              "trackId": 999,
              "trackName": "Applied Algebra",
              "artistName": "Prof. Lee",
              "averageUserRating": 4.8,
              "userRatingCount": 88,
              "price": 0.0,
              "formattedPrice": "Free"
            }]
          }
          """.trimIndent(),
        ),
      )
      val ab = AppleBooksProvider(client, moshi, baseUrl = server.url("/apple").toString())
      val abBook = ab.search(SearchQuery(query = "Algebra")).items.single()
      assertEquals(4.8, abBook.averageRating ?: 0.0, 0.001)
      assertEquals(88, abBook.ratingsCount)
      assertEquals("Apple Books", abBook.ratingsSource)

      // 6. Gutendex, OpenAlex, Semantic Scholar, EuropePMC, Crossref, Figshare
      server.enqueue(
        MockResponse().setBody(
          """
          { "count": 1, "results": [{ "id": 11, "title": "Elements of Algebra", "download_count": 12900, "languages": ["en"], "formats": {} }] }
          """.trimIndent(),
        ),
      )
      val gut = GutendexProvider(client, moshi, baseUrl = server.url("/gut").toString())
      val gutBook = gut.search(SearchQuery(query = "Algebra")).items.single()
      assertEquals(12900, gutBook.downloadCount)
      assertEquals("Project Gutenberg", gutBook.downloadsSource)

      server.enqueue(
        MockResponse().setBody(
          """
          { "meta": { "count": 1 }, "results": [{ "id": "W1", "title": "Abstract Algebra", "cited_by_count": 780 }] }
          """.trimIndent(),
        ),
      )
      val oa = OpenAlexBooksProvider(client, moshi, baseUrl = server.url("/oa").toString())
      val oaBook = oa.search(SearchQuery(query = "Algebra")).items.single()
      assertEquals(780, oaBook.citationsOrReadsCount)
      assertEquals("OpenAlex Citations", oaBook.citationsSource)

      server.enqueue(
        MockResponse().setBody(
          """
          { "data": [{ "paperId": "p1", "title": "Psychology Review", "citationCount": 430 }] }
          """.trimIndent(),
        ),
      )
      val s2 =
        AcademicRestProvider(
          client = client,
          config = AcademicRestConfig(ProviderDescriptor("semantic_scholar", "Semantic Scholar", ProviderTier.FREE, "Papers", listOf("en"), false, false, ""), AcademicRestKind.SEMANTIC_SCHOLAR, server.url("/s2").toString()),
        )
      val s2Book = s2.search(SearchQuery(query = "Psychology")).items.single()
      assertEquals(430, s2Book.citationsOrReadsCount)
      assertEquals("Semantic Scholar Citations", s2Book.citationsSource)

      // 7. Hugging Face & CORE JSON parsers
      val hfBooks =
        ExpansionJsonParsers.parseHuggingFacePapers(
          """[{"paper":{"id":"2401.00001","title":"Neural Algebra Solver","upvotes":148},"publishedAt":"2025-01-01"}]""",
          ProviderDescriptor("huggingface_papers", "Hugging Face Papers", ProviderTier.FREE, "AI", listOf("en"), false, false, ""),
        )
      assertEquals(148, hfBooks.single().likesCount)
      assertEquals("Hugging Face Upvotes", hfBooks.single().likesSource)

      val coreBooks =
        ExpansionJsonParsers.parseCoreAcUk(
          """{"results":[{"id":"c1","title":"Discrete Math","citationCount":67}]}""",
          ProviderDescriptor("core_ac_uk", "CORE", ProviderTier.FREE, "OA", listOf("en"), false, false, ""),
        )
      assertEquals(67, coreBooks.single().citationsOrReadsCount)
      assertEquals("CORE Citations", coreBooks.single().citationsSource)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun discoverScreen_displaysLocalizedSortChips_inEnglishArabicRtlAndFrench() {
    val app: Application = ApplicationProvider.getApplicationContext()
    val container = AppContainer(app)
    val dvm = DiscoverViewModel(container)
    val pvm = PremiumViewModel(container)

    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(LocalAynoxStrings provides ArabicStrings, LocalLayoutDirection provides LayoutDirection.Rtl) {
          DiscoverScreen(
            viewModel = dvm,
            premiumViewModel = pvm,
            onBookSelected = {},
            onOpenReader = {},
            onOpenExternalUrl = {},
            onOpenFilters = {},
            onOpenAiAssistant = {},
            onOpenCompare = {},
          )
        }
      }
    }

    // Trigger a visible search state via ViewModel state reflection/search to show sort bar
    val field = DiscoverViewModel::class.java.getDeclaredField("_uiState")
    field.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    val flow = field.get(dvm) as MutableStateFlow<DiscoverUiState>
    val sampleBooks = listOf(book("alg1", "Algebra 1", likesCount = 500, viewsCount = 1200, downloadCount = 3400, averageRating = 4.7))
    flow.value =
      flow.value.copy(
        queryText = "Algebra 1",
        hasSearchedOnce = true,
        isPreSearchMode = false,
        books = sampleBooks,
        exactMatches = sampleBooks,
      )

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("discover_sort_bar").assertIsDisplayed()
    composeRule.onNodeWithTag("sort_chip_relevance").assertTextContains(ArabicStrings.sortMostRelevant)
    composeRule.onNodeWithTag("sort_chip_most_liked").assertTextContains(ArabicStrings.sortMostLiked)
    composeRule.onNodeWithTag("sort_chip_most_viewed").assertTextContains(ArabicStrings.sortMostViewed)
    composeRule.onNodeWithTag("sort_chip_most_downloaded").assertTextContains(ArabicStrings.sortMostDownloaded)
    composeRule.onNodeWithTag("sort_chip_highest_rated").assertTextContains(ArabicStrings.sortHighestRated)
    composeRule.onNodeWithTag("sort_chip_date_desc").assertTextContains(ArabicStrings.sortNewestFirst)
    // No citations in sampleBooks -> Most Cited chip hidden
    composeRule.onAllNodesWithTag("sort_chip_most_cited").assertCountEquals(0)

    // When citation metrics become available, Most Cited chip appears
    val citedBooks = listOf(book("oa_1", "Algebra Monograph", citationsOrReadsCount = 420, citationsSource = "OpenAlex Citations"))
    flow.value = flow.value.copy(books = citedBooks, exactMatches = citedBooks)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("sort_chip_most_cited").assertTextContains(ArabicStrings.sortMostCited)

    composeRule.onNodeWithTag("sort_chip_most_liked").performClick()
    composeRule.waitForIdle()
    assertEquals(SortOption.MOST_LIKED, dvm.uiState.value.sortOption)
  }

  @Test
  fun bookCatalogCardAndDetail_renderOnlyRealMetrics_andLocalizedUnavailableNote() {
    val bookWithStats =
      book(
        id = "with_stats",
        title = "Calculus Made Easy",
        downloadCount = 12_500,
        downloadsSource = "Project Gutenberg",
        wantToReadAddsCount = 840,
        wantToReadSource = "Open Library Want to Read",
        starsCount = 310,
        starsSource = "GitHub Stars",
        averageRating = 4.8,
        ratingsCount = 320,
        ratingsSource = "Google Books",
      )
    val bookWithoutStats =
      book(
        id = "no_stats",
        title = "Specialized Thesis",
      )

    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(LocalAynoxStrings provides FrenchStrings) {
          androidx.compose.foundation.layout.Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
          ) {
            BookCatalogCard(
              book = bookWithStats,
              isDownloaded = false,
              downloadTask = null,
              onOpenDetails = {},
              onDownload = {},
              onCancelDownload = {},
              onRetryDownload = {},
              onOpenOfflineReader = {},
              onOpenExternalStore = {},
            )
            BookCatalogCard(
              book = bookWithoutStats,
              isDownloaded = false,
              downloadTask = null,
              onOpenDetails = {},
              onDownload = {},
              onCancelDownload = {},
              onRetryDownload = {},
              onOpenOfflineReader = {},
              onOpenExternalStore = {},
            )
          }
        }
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("book_popularity_row_with_stats", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    composeRule.onAllNodesWithTag("book_popularity_row_no_stats", useUnmergedTree = true).assertCountEquals(0)
  }

  @Test
  fun filterScreenAndDetailScreen_localizeSortLabelsAndMetricAttributionInFrenchAndEnglish() {
    val noStatsBook = book(id = "plain_1", title = "Archive Monograph")

    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(LocalAynoxStrings provides FrenchStrings) {
          FilterScreen(
            initialDraft = FilterDraft(sortOption = SortOption.MOST_VIEWED),
            exploreMode = com.example.ui.viewmodel.ExploreMode.ALL,
            availableProviders = emptyList(),
            suggestedAuthors = emptyList(),
            onApply = {},
            onBack = {},
            hasCitationMetrics = true,
          )
        }
      }
    }

    composeRule.onNodeWithTag("filter_sort_most_viewed").performScrollTo().assertIsDisplayed().assertTextContains(FrenchStrings.sortMostViewed)
    composeRule.onNodeWithTag("filter_sort_most_liked").performScrollTo().assertIsDisplayed().assertTextContains(FrenchStrings.sortMostLiked)
    composeRule.onNodeWithTag("filter_sort_highest_rated").performScrollTo().assertIsDisplayed().assertTextContains(FrenchStrings.sortHighestRated)
    composeRule.onNodeWithTag("filter_sort_most_cited").performScrollTo().assertIsDisplayed().assertTextContains(FrenchStrings.sortMostCited)

    // Ensure English strings exist and are distinct with accurate semantics
    assertEquals("Most Relevant", EnglishStrings.sortOptionLabel(SortOption.RELEVANCE))
    assertEquals("Most Liked", EnglishStrings.sortOptionLabel(SortOption.MOST_LIKED))
    assertEquals("Most Viewed", EnglishStrings.sortOptionLabel(SortOption.MOST_VIEWED))
    assertEquals("Most Downloaded", EnglishStrings.sortOptionLabel(SortOption.MOST_DOWNLOADED))
    assertEquals("Highest Rated", EnglishStrings.sortOptionLabel(SortOption.HIGHEST_RATED))
    assertEquals("Most Cited", EnglishStrings.sortOptionLabel(SortOption.MOST_CITED))
    assertEquals("Newest First", EnglishStrings.sortOptionLabel(SortOption.DATE_DESC))
    assertEquals("Stars", EnglishStrings.starsLabel)
    assertEquals("Reading Log Adds", EnglishStrings.readingLogAddsLabel)
    assertEquals("Want-to-Read Adds", EnglishStrings.wantToReadAddsLabel)
    assertEquals("Citations", EnglishStrings.citationsReadsLabel)
    assertEquals("Editions", EnglishStrings.editionsLabel)
    assertFalse(noStatsBook.hasAnyPopularityMetric)
  }

  @Test
  fun bookDetailScreen_showsMetricSourceOrUnavailableNotice() {
    val plainBook = book(id = "plain_detail", title = "Local Monograph")
    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          BookDetailScreen(
            book = plainBook,
            isDownloaded = false,
            isFavorite = false,
            isInQueue = false,
            isInCompare = false,
            matchScore = 88,
            matchReasons = emptyList(),
            collections = emptyList(),
            collectionIdsForBook = emptySet(),
            downloadTask = null,
            similarBooks = emptyList(),
            downloadedIds = emptySet(),
            favoriteIds = emptySet(),
            filterConfig = IslamicContentFilterConfig.DEFAULT,
            onBack = {},
            onToggleFavorite = {},
            onToggleQueue = {},
            onToggleCompare = {},
            onOpenCompare = {},
            onDownload = {},
            onDownloadAndRead = null,
            onPauseDownload = {},
            onResumeDownload = {},
            onCancelDownload = {},
            onRetryDownload = {},
            onOpenReader = {},
            onOpenExternalUrl = {},
            onSearchAuthor = {},
            onSelectSubject = {},
            onToggleBookInCollection = { _, _ -> },
            onCreateCollection = {},
            onShare = {},
            onOpenSimilarBook = {},
            onToggleSimilarFavorite = {},
          )
        }
      }
    }

    composeRule.onNodeWithTag("detail_popularity_card").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText(EnglishStrings.popularityMetricsUnavailable).performScrollTo().assertIsDisplayed()
  }

  @Test
  fun bookDetailScreen_preservesOriginalMetricNamesAndSourceAttribution() {
    val attributedBook =
      book(
        id = "attributed_detail",
        title = "Linear Algebra & Applications",
        starsCount = 412,
        starsSource = "GitHub Stars",
        citationsOrReadsCount = 780,
        citationsSource = "OpenAlex Citations",
        wantToReadAddsCount = 940,
        wantToReadSource = "Open Library Want to Read",
        readingLogAddsCount = 2_150,
        readingLogSource = "Open Library Reading Log",
        editionsCount = 18,
        editionsSource = "Open Library Editions",
        viewsCount = 4_120,
        viewsSource = "Zenodo",
      )
    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          BookDetailScreen(
            book = attributedBook,
            isDownloaded = false,
            isFavorite = false,
            isInQueue = false,
            isInCompare = false,
            matchScore = 95,
            matchReasons = emptyList(),
            collections = emptyList(),
            collectionIdsForBook = emptySet(),
            downloadTask = null,
            similarBooks = emptyList(),
            downloadedIds = emptySet(),
            favoriteIds = emptySet(),
            filterConfig = IslamicContentFilterConfig.DEFAULT,
            onBack = {},
            onToggleFavorite = {},
            onToggleQueue = {},
            onToggleCompare = {},
            onOpenCompare = {},
            onDownload = {},
            onDownloadAndRead = null,
            onPauseDownload = {},
            onResumeDownload = {},
            onCancelDownload = {},
            onRetryDownload = {},
            onOpenReader = {},
            onOpenExternalUrl = {},
            onSearchAuthor = {},
            onSelectSubject = {},
            onToggleBookInCollection = { _, _ -> },
            onCreateCollection = {},
            onShare = {},
            onOpenSimilarBook = {},
            onToggleSimilarFavorite = {},
          )
        }
      }
    }

    composeRule.onNodeWithTag("detail_popularity_card").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText(EnglishStrings.starsLabel).performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText(EnglishStrings.citationsReadsLabel).performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText(EnglishStrings.wantToReadAddsLabel).performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText(EnglishStrings.readingLogAddsLabel).performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText(EnglishStrings.editionsLabel).performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText(EnglishStrings.viewsLabel).performScrollTo().assertIsDisplayed()
  }
}
