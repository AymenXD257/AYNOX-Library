package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.filter.ContentClassificationKind
import com.example.core.filter.ContentClassificationResult
import com.example.core.filter.ContentFilterCandidate
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookIdentityHelper
import com.example.core.model.BookItem
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SortOption
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.network.NetworkModule
import com.example.core.recommendation.DynamicHomeShelf
import com.example.core.recommendation.DynamicHomeShelfType
import com.example.core.recommendation.RecommendationReasonType
import com.example.core.recommendation.RecommendedBookEntry
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.ReadingStatus
import com.example.data.provider.BookProvider
import com.example.data.provider.Dspace7BitstreamResolver
import com.example.data.provider.ExpansionJsonParsers
import com.example.data.repository.BookSearchRepository
import com.example.ui.components.FilteredBooksReviewDialog
import com.example.ui.screens.BookDetailScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.FilterDraft
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.PremiumViewModel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.toList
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-420dpi")
class DuplicateLazyKeyRegressionTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()

  private fun setNetworkOnline(context: Context, online: Boolean) {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val shadowCm = Shadows.shadowOf(cm)
    val activeNet = cm.activeNetwork
    val caps = ShadowNetworkCapabilities.newInstance()
    if (online) {
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
    if (activeNet != null) {
      shadowCm.setNetworkCapabilities(activeNet, caps)
      shadowCm.networkCallbacks.forEach { cb ->
        if (online) {
          cb.onAvailable(activeNet)
          cb.onCapabilitiesChanged(activeNet, caps)
        } else {
          cb.onCapabilitiesChanged(activeNet, caps)
          cb.onLost(activeNet)
        }
      }
    }
  }

  private fun pdfOpt(url: String): BookDownloadOption =
    BookDownloadOption(
      format = BookFormat.PDF,
      url = url,
      mimeType = "application/pdf",
      label = "PDF",
    )

  private fun epubOpt(url: String): BookDownloadOption =
    BookDownloadOption(
      format = BookFormat.EPUB,
      url = url,
      mimeType = "application/epub+zip",
      label = "EPUB",
    )

  private fun descriptor(
    id: String,
    name: String,
    category: LibraryCategory = LibraryCategory.ACADEMIC_RESEARCH,
  ): ProviderDescriptor =
    ProviderDescriptor(
      id = id,
      name = name,
      tier = ProviderTier.FREE,
      tagline = name,
      supportedLanguages = listOf("fr", "ar", "en"),
      supportsIsbn = false,
      requiresAuth = false,
      authNote = "Open Access",
      primaryCategory = category,
      categories = setOf(category),
      supportedFormats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.TXT, BookFormat.HTML),
      accessType = SourceAccessType.OPEN_ACCESS,
      functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
    )

  private fun sampleBook(
    id: String,
    providerId: String = "univ_usto_ds7",
    providerName: String = "USTO-MB DSpace Repository",
    title: String = "Analyse Mathématique I",
    authors: List<String> = listOf("Dr. A. Mansouri"),
    publishedDate: String? = "2023",
    downloadOptions: List<BookDownloadOption> =
      listOf(pdfOpt("https://ds7.univ-usto.dz/server/api/core/bitstreams/bs-1/content")),
  ): BookItem =
    BookItem(
      id = id,
      title = title,
      authors = authors,
      publishedDate = publishedDate,
      language = "fr",
      subjects = listOf("Mathematics", "Analysis"),
      providerId = providerId,
      providerName = providerName,
      tier = ProviderTier.FREE,
      downloadOptions = downloadOptions,
      previewUrl = "https://ds7.univ-usto.dz/items/test",
      isFree = true,
      accessLabel = "Free Open Access",
    )

  @Test
  fun `USTO DSpace 7 parser and resolver produce unique deterministic IDs and preserve separate editions and formats`() =
    runBlocking {
      val server = MockWebServer()
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse =
            MockResponse().setResponseCode(404)
        }
      server.start()
      try {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val desc = descriptor("univ_usto_ds7", "USTO-MB DSpace Repository")
        val rawSearchJson =
          """
          {
            "_embedded": {
              "searchResult": {
                "_embedded": {
                  "objects": [
                    {
                      "_embedded": {
                        "indexableObject": {
                          "uuid": "",
                          "handle": "123456789/2879",
                          "name": "Algèbre Linéaire — Tome 1",
                          "metadata": {
                            "dc.title": [{"value": "Algèbre Linéaire — Tome 1"}],
                            "dc.contributor.author": [{"value": "Prof. K. Benali"}],
                            "dc.date.issued": [{"value": "2022"}],
                            "dc.language.iso": [{"value": "fr"}]
                          },
                          "_embedded": {
                            "bundles": {
                              "_embedded": {
                                "bundles": [
                                  {
                                    "name": "ORIGINAL",
                                    "_embedded": {
                                      "bitstreams": {
                                        "_embedded": {
                                          "bitstreams": [
                                            {
                                              "uuid": "bs-pdf-1",
                                              "name": "algebre_tome1.pdf",
                                              "sizeBytes": 102400,
                                              "_links": {
                                                "content": {"href": "$baseUrl/server/api/core/bitstreams/bs-pdf-1/content"}
                                              },
                                              "_embedded": {"format": {"mimetype": "application/pdf", "shortDescription": "Adobe PDF"}}
                                            }
                                          ]
                                        }
                                      }
                                    }
                                  }
                                ]
                              }
                            }
                          }
                        }
                      }
                    },
                    {
                      "_embedded": {
                        "indexableObject": {
                          "uuid": "",
                          "handle": "123456789/2879",
                          "name": "Algèbre Linéaire — Tome 1",
                          "metadata": {
                            "dc.title": [{"value": "Algèbre Linéaire — Tome 1"}],
                            "dc.contributor.author": [{"value": "Prof. K. Benali"}],
                            "dc.date.issued": [{"value": "2022"}],
                            "dc.language.iso": [{"value": "fr"}]
                          },
                          "_embedded": {
                            "bundles": {
                              "_embedded": {
                                "bundles": [
                                  {
                                    "name": "ORIGINAL",
                                    "_embedded": {
                                      "bitstreams": {
                                        "_embedded": {
                                          "bitstreams": [
                                            {
                                              "uuid": "bs-epub-1",
                                              "name": "algebre_tome1.epub",
                                              "sizeBytes": 64000,
                                              "_links": {
                                                "content": {"href": "$baseUrl/server/api/core/bitstreams/bs-epub-1/content"}
                                              },
                                              "_embedded": {"format": {"mimetype": "application/epub+zip", "shortDescription": "EPUB"}}
                                            }
                                          ]
                                        }
                                      }
                                    }
                                  }
                                ]
                              }
                            }
                          }
                        }
                      }
                    },
                    {
                      "_embedded": {
                        "indexableObject": {
                          "uuid": "",
                          "handle": "123456789/2879",
                          "name": "Algèbre Linéaire — Tome 2 (Édition 2024)",
                          "metadata": {
                            "dc.title": [{"value": "Algèbre Linéaire — Tome 2 (Édition 2024)"}],
                            "dc.contributor.author": [{"value": "Prof. K. Benali"}],
                            "dc.date.issued": [{"value": "2024"}],
                            "dc.language.iso": [{"value": "fr"}]
                          },
                          "_embedded": {
                            "bundles": {
                              "_embedded": {
                                "bundles": [
                                  {
                                    "name": "ORIGINAL",
                                    "_embedded": {
                                      "bitstreams": {
                                        "_embedded": {
                                          "bitstreams": [
                                            {
                                              "uuid": "bs-pdf-2",
                                              "name": "algebre_tome2.pdf",
                                              "sizeBytes": 128000,
                                              "_links": {
                                                "content": {"href": "$baseUrl/server/api/core/bitstreams/bs-pdf-2/content"}
                                              },
                                              "_embedded": {"format": {"mimetype": "application/pdf", "shortDescription": "Adobe PDF"}}
                                            }
                                          ]
                                        }
                                      }
                                    }
                                  }
                                ]
                              }
                            }
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
          }
          """.trimIndent()

        val client = OkHttpClient.Builder().build()
        val resolved =
          Dspace7BitstreamResolver.resolveAndParseSearchResponse(
            raw = rawSearchJson,
            client = client,
            descriptor = desc,
            baseHostUrl = baseUrl,
            defaultSubject = "Theses",
            defaultLanguage = "fr",
          )

        assertEquals(2, resolved.size)
        assertEquals(resolved.map { it.id }.distinct().size, resolved.size)
        val tome1 = resolved.first { it.title.contains("Tome 1") }
        assertTrue(tome1.downloadOptions.any { it.format == BookFormat.PDF })
        assertTrue(tome1.downloadOptions.any { it.format == BookFormat.EPUB })

        val genericParsed =
          ExpansionJsonParsers.parseDspace7Search(
            raw = rawSearchJson,
            descriptor = desc,
            baseHostUrl = baseUrl,
            defaultSubject = "Theses",
            defaultLanguage = "fr",
          )
        assertEquals(genericParsed.map { it.id }.distinct().size, genericParsed.size)
        assertTrue(genericParsed.size >= 2)
      } finally {
        server.shutdown()
      }
    }

  @Test
  fun `BookSearchRepository searchStream and deduplicateBooks never emit duplicate IDs even with identical raw IDs across providers and editions`() =
    runBlocking {
      val app = ApplicationProvider.getApplicationContext<Application>()
      val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
      try {
        val ustoDesc = descriptor("univ_usto_ds7", "USTO-MB")
        val otherDesc = descriptor("archive_org", "Internet Archive", LibraryCategory.GENERAL_MULTIDISCIPLINARY)

        val collidingId = "univ_usto_ds7_2879199674"
        val p1 =
          object : BookProvider {
            override val descriptor: ProviderDescriptor = ustoDesc
            override suspend fun search(query: SearchQuery): ProviderSearchResult {
              val itemA =
                sampleBook(
                  id = collidingId,
                  title = "Thermodynamique Appliquée",
                  publishedDate = "2020",
                  downloadOptions = listOf(pdfOpt("https://usto.example/thermo2020.pdf")),
                )
              val itemB =
                sampleBook(
                  id = collidingId,
                  title = "Thermodynamique Statistique (2e éd.)",
                  publishedDate = "2023",
                  downloadOptions = listOf(epubOpt("https://usto.example/thermo2023.epub")),
                )
              return ProviderSearchResult(
                providerId = ustoDesc.id,
                providerName = ustoDesc.name,
                tier = ProviderTier.FREE,
                items = listOf(itemA, itemB),
                status = ProviderStatus(ustoDesc.id, ustoDesc.name, ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 2),
              )
            }
          }
        val p2 =
          object : BookProvider {
            override val descriptor: ProviderDescriptor = otherDesc
            override suspend fun search(query: SearchQuery): ProviderSearchResult {
              val itemC =
                sampleBook(
                  id = collidingId,
                  providerId = otherDesc.id,
                  providerName = otherDesc.name,
                  title = "Thermodynamique Appliquée",
                  publishedDate = "2020",
                  downloadOptions = listOf(epubOpt("https://ia.example/thermo2020.epub")),
                )
              val itemD =
                sampleBook(
                  id = collidingId,
                  providerId = otherDesc.id,
                  providerName = otherDesc.name,
                  title = "Thermodynamique Quantique",
                  publishedDate = "2021",
                  downloadOptions = listOf(pdfOpt("https://ia.example/fluides.pdf")),
                )
              return ProviderSearchResult(
                providerId = otherDesc.id,
                providerName = otherDesc.name,
                tier = ProviderTier.FREE,
                items = listOf(itemC, itemD),
                status = ProviderStatus(otherDesc.id, otherDesc.name, ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", 2),
              )
            }
          }

        val repo = BookSearchRepository(listOf(p1, p2), db.libraryDao(), moshi)
        val emissions =
          repo.searchStream(SearchQuery(query = "Thermodynamique", page = 1), forceRefresh = true).toList()
        val finalResp = emissions.last()

        val allIds = finalResp.books.map { it.id }
        assertEquals("Every streamed book ID must be unique", allIds.distinct().size, allIds.size)
        assertTrue("Distinct editions/titles must be preserved", finalResp.books.size >= 3)
        val thermo2020 = finalResp.books.first { it.title == "Thermodynamique Appliquée" }
        assertTrue(thermo2020.downloadOptions.any { it.format == BookFormat.PDF })
        assertTrue(thermo2020.downloadOptions.any { it.format == BookFormat.EPUB })

        val directDedup =
          repo.deduplicateBooks(
            listOf(
              sampleBook(id = collidingId, title = "Edition A", downloadOptions = listOf(pdfOpt("https://u/a.pdf"))),
              sampleBook(id = collidingId, title = "Edition B", downloadOptions = listOf(epubOpt("https://u/b.epub"))),
              sampleBook(id = collidingId, title = "Edition A", downloadOptions = listOf(epubOpt("https://u/a.epub"))),
            ),
          )
        assertEquals(2, directDedup.size)
        assertEquals(directDedup.map { it.id }.distinct().size, directDedup.size)
      } finally {
        db.close()
      }
    }

  @Test
  fun `DiscoverViewModel pagination and Compose DiscoverScreen render duplicate USTO IDs across pages without LazyColumn crash`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, true)
    val baseContainer = AppContainer(app)
    val ustoDesc = descriptor("univ_usto_ds7", "USTO-MB")
    val collidingId = "univ_usto_ds7_2879199674"
    val fakeProvider =
      object : BookProvider {
        override val descriptor: ProviderDescriptor = ustoDesc
        override suspend fun search(query: SearchQuery): ProviderSearchResult {
          val books =
            if (query.page <= 1) {
              listOf(
                sampleBook(
                  id = collidingId,
                  title = "Analyse Mathématique I",
                  publishedDate = "2021",
                  downloadOptions = listOf(pdfOpt("https://usto.example/p1_a.pdf")),
                ),
                sampleBook(
                  id = collidingId,
                  title = "Analyse Numérique — Cours",
                  publishedDate = "2022",
                  downloadOptions = listOf(epubOpt("https://usto.example/p1_b.epub")),
                ),
              )
            } else {
              listOf(
                sampleBook(
                  id = collidingId,
                  title = "Analyse Mathématique I",
                  publishedDate = "2021",
                  downloadOptions = listOf(epubOpt("https://usto.example/p1_a.epub")),
                ),
                sampleBook(
                  id = collidingId,
                  title = "Analyse Fonctionnelle Avancée",
                  publishedDate = "2024",
                  downloadOptions = listOf(pdfOpt("https://usto.example/p2_c.pdf")),
                ),
              )
            }
          return ProviderSearchResult(
            providerId = ustoDesc.id,
            providerName = ustoDesc.name,
            tier = ProviderTier.FREE,
            items = books,
            hasMore = query.page <= 1,
            status = ProviderStatus(ustoDesc.id, ustoDesc.name, ProviderTier.FREE, ProviderStatusState.ONLINE, "OK", books.size),
          )
        }
      }

    val testRepo = BookSearchRepository(listOf(fakeProvider), baseContainer.libraryDao, moshi)
    val discoverVm = DiscoverViewModel(baseContainer)
    val premiumVm = PremiumViewModel(baseContainer)

    val page1Books = runBlocking {
      testRepo.searchStream(SearchQuery(query = "Analyse", page = 1), forceRefresh = true).toList().last().books
    }
    val page2Books = runBlocking {
      testRepo.searchStream(SearchQuery(query = "Analyse", page = 2), forceRefresh = true).toList().last().books
    }
    val mergedPages = BookIdentityHelper.stabilizeBookList(page1Books + page2Books, mergeSameItems = true)
    assertEquals(3, mergedPages.size)
    assertEquals(mergedPages.map { it.id }.distinct().size, mergedPages.size)
    assertTrue(mergedPages.first { it.title == "Analyse Mathématique I" }.downloadOptions.size == 2)

    val collidingExact =
      listOf(
        sampleBook(id = collidingId, title = "Analyse 1", downloadOptions = listOf(pdfOpt("https://ds7.univ-usto.dz/server/api/core/bitstreams/bs-e1/content"))),
        sampleBook(id = collidingId, title = "Analyse 2 (Édition 2024)", downloadOptions = listOf(pdfOpt("https://ds7.univ-usto.dz/server/api/core/bitstreams/bs-e2/content"))),
      )
    val collidingBroader =
      listOf(
        sampleBook(id = collidingId, title = "Mathématiques Appliquées", downloadOptions = listOf(pdfOpt("https://ds7.univ-usto.dz/server/api/core/bitstreams/bs-b1/content"))),
        sampleBook(id = collidingId, title = "Mathématiques Discrètes", downloadOptions = listOf(pdfOpt("https://ds7.univ-usto.dz/server/api/core/bitstreams/bs-b2/content"))),
      )

    try {
      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(380.dp).height(760.dp)) {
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
        }
      }
      composeRule.waitForIdle()

      val stabilizedExact = BookIdentityHelper.stabilizeBookList(collidingExact, mergeSameItems = true)
      val stabilizedBroader =
        BookIdentityHelper.stabilizeBookList(
          collidingBroader,
          usedIdsSeed = stabilizedExact.mapTo(HashSet()) { it.id },
          mergeSameItems = true,
        )
      assertEquals(2, stabilizedExact.size)
      assertEquals(2, stabilizedBroader.size)
      assertEquals(4, (stabilizedExact + stabilizedBroader).map { it.id }.distinct().size)

      discoverVm.applyFilterDraft(FilterDraft(sortOption = SortOption.DATE_DESC))
      composeRule.waitForIdle()
    } finally {
      setNetworkOnline(app, true)
    }
  }

  @Test
  fun `HomeScreen BookDetailScreen and FilteredBooksReviewDialog compose without crash when duplicate univ_usto_ds7_2879199674 items exist`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, false)
    val container = AppContainer(app)
    val collidingId = "univ_usto_ds7_2879199674"

    val dupBook1 =
      sampleBook(
        id = collidingId,
        title = "Cours d'Algorithmique",
        publishedDate = "2022",
        downloadOptions = listOf(pdfOpt("https://usto.example/algo1.pdf")),
      )
    val dupBook2 =
      sampleBook(
        id = collidingId,
        title = "Structures de Données Avancées",
        publishedDate = "2024",
        downloadOptions = listOf(epubOpt("https://usto.example/algo2.epub")),
      )
    val dupLocalEntity =
      DownloadedBookEntity(
        bookId = collidingId,
        title = "Cours d'Algorithmique",
        authors = "Dr. A. Mansouri",
        language = "fr",
        providerId = "univ_usto_ds7",
        providerName = "USTO-MB DSpace Repository",
        tier = ProviderTier.FREE.name,
        format = "PDF",
        localFilePath = "/tmp/nonexistent_algo1.pdf",
        coverUrl = null,
        fileSizeBytes = 1024L,
        downloadedAt = 1_700_000_000_000L,
        lastReadAt = 1_700_000_100_000L,
        progressPercent = 0.25f,
        readingStatus = ReadingStatus.READING_NOW.name,
      )

    try {
      runBlocking {
        container.libraryDao.upsertDownloadedBook(dupLocalEntity)
      }
      val homeVm = HomeViewModel(container, autoDiscoverOnInit = false)

      homeVm.rememberBook(dupBook1)
      homeVm.rememberBook(dupBook2)

      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme {
            Box(modifier = Modifier.width(380.dp).height(760.dp)) {
              HomeScreen(
                viewModel = homeVm,
                onOpenSearch = {},
                onSelectCategory = {},
                onOpenBookDetail = {},
                onOpenReader = {},
                onOpenSettings = {},
                onOpenAiAssistant = {},
                onOpenDashboard = {},
              )
            }
          }
        }
      }
      composeRule.waitUntil(5_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
        composeRule.onAllNodesWithTag("home_feed_list").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.waitForIdle()

      val stateBooks = homeVm.uiState.value.sections.flatMap { it.books }
      homeVm.uiState.value.sections.forEach { section ->
        assertEquals(
          "Section ${section.id} must have unique book IDs",
          section.books.map { it.id }.distinct().size,
          section.books.size,
        )
      }
      assertFalse(stateBooks.any { it.id.isBlank() })
    } finally {
      runBlocking { container.libraryDao.deleteDownloadedBook(collidingId) }
      setNetworkOnline(app, true)
    }
  }

  @Test
  fun `BookDetailScreen and FilteredBooksReviewDialog compose without crash when duplicate univ_usto_ds7_2879199674 items exist`() {
    val collidingId = "univ_usto_ds7_2879199674"
    val dupBook1 =
      sampleBook(
        id = collidingId,
        title = "Cours d'Algorithmique",
        publishedDate = "2022",
        downloadOptions = listOf(pdfOpt("https://usto.example/algo1.pdf")),
      )
    val dupBook2 =
      sampleBook(
        id = collidingId,
        title = "Structures de Données Avancées",
        publishedDate = "2024",
        downloadOptions = listOf(epubOpt("https://usto.example/algo2.epub")),
      )

    composeRule.setContent {
      CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
        AynoxLibraryTheme {
          Box(modifier = Modifier.width(380.dp).height(760.dp)) {
            BookDetailScreen(
              book = dupBook1,
              isDownloaded = false,
              isFavorite = false,
              isInQueue = false,
              isInCompare = false,
              matchScore = 88,
              matchReasons = listOf("Exact topic match"),
              similarBooks =
                listOf(
                  dupBook1,
                  dupBook2,
                  dupBook1.copy(
                    publishedDate = "2025",
                    downloadOptions = listOf(epubOpt("https://usto.example/algo3.epub")),
                  ),
                ),
              downloadedIds = emptySet(),
              favoriteIds = emptySet(),
              downloadTask = null,
              collections = emptyList(),
              collectionIdsForBook = emptySet(),
              onBack = {},
              onToggleFavorite = {},
              onToggleQueue = {},
              onToggleCompare = {},
              onOpenCompare = {},
              onToggleBookInCollection = { _, _ -> },
              onCreateCollection = {},
              onShare = {},
              onDownload = {},
              onCancelDownload = {},
              onRetryDownload = {},
              onOpenReader = {},
              onOpenExternalUrl = {},
              onSelectSubject = {},
              onSearchAuthor = {},
              onOpenSimilarBook = {},
              onToggleSimilarFavorite = {},
            )
            FilteredBooksReviewDialog(
              candidates =
                listOf(
                  ContentFilterCandidate(dupBook1, ContentClassificationResult(ContentClassificationKind.UNCLASSIFIED)),
                  ContentFilterCandidate(dupBook2, ContentClassificationResult(ContentClassificationKind.UNCLASSIFIED)),
                ),
              onToggleOverride = { _, _ -> },
              onOpenBookDetails = {},
              onDismiss = {},
            )
          }
        }
      }
    }
    composeRule.waitForIdle()
  }

  @Test
  fun `stabilizeBookList preserves distinct formats and dynamic shelves never hold duplicate keys`() {
    val collidingId = "univ_usto_ds7_2879199674"
    val pdf = sampleBook(id = collidingId, title = "Book A", downloadOptions = listOf(pdfOpt("https://example.org/a.pdf")))
    val epub = sampleBook(id = collidingId, title = "Book A", downloadOptions = listOf(epubOpt("https://example.org/a.epub")))
    val otherEdition = sampleBook(id = collidingId, title = "Book B", publishedDate = "2025", downloadOptions = listOf(pdfOpt("https://example.org/b.pdf")))

    val stabilized = BookIdentityHelper.stabilizeBookList(listOf(pdf, epub, otherEdition), mergeSameItems = true)
    assertEquals(2, stabilized.size)
    assertEquals(stabilized.map { it.id }.distinct().size, stabilized.size)
    val mergedA = stabilized.first { it.title == "Book A" }
    assertTrue(mergedA.downloadOptions.any { it.format == BookFormat.PDF })
    assertTrue(mergedA.downloadOptions.any { it.format == BookFormat.EPUB })

    val shelfEntries =
      listOf(
        RecommendedBookEntry(pdf, 90, "Math", RecommendationReasonType.INTEREST_MATCH),
        RecommendedBookEntry(otherEdition, 80, "Math", RecommendationReasonType.BECAUSE_YOU_READ),
      )
    val shelf = DynamicHomeShelf(DynamicHomeShelfType.FOR_YOU, shelfEntries)
    val stableShelfEntries =
      BookIdentityHelper.stabilizeWrappedBooks(
        shelf.entries,
        extractBook = { it.book },
        replaceBook = { e, b -> e.copy(book = b) },
      )
    assertEquals(2, stableShelfEntries.size)
    assertEquals(2, stableShelfEntries.map { it.book.id }.distinct().size)
  }
}
