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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderTier
import com.example.core.model.SortOption
import com.example.core.network.NetworkModule
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.AccentTheme
import com.example.data.local.AppearanceMode
import com.example.data.local.CachedBookEntity
import com.example.ui.screens.DiscoverScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.theme.contrastRatio
import com.example.ui.theme.resolveColorScheme
import com.example.ui.viewmodel.DiscoverUiState
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.PremiumViewModel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiscoverGrayThemeAndPerfTest {

  @get:Rule
  val composeRule = createComposeRule()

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

  private fun sampleBooks(count: Int): List<BookItem> {
    val pool =
      listOf(
        "Mathematics" to "exo7_cours",
        "Computer Science" to "hal_inria",
        "Physics" to "arxiv",
        "Literature" to "gutendex",
        "Islamic Studies" to "turath_classical",
        "History" to "open_library",
      )
    return (0 until count).map { idx ->
      val (subj, pid) = pool[idx % pool.size]
      BookItem(
        id = "disc_bench_$idx",
        providerId = pid,
        providerName = pid.uppercase(),
        tier = ProviderTier.FREE,
        title = "$subj Foundations and Practice Vol ${idx + 1}",
        subtitle = "Edition ${idx + 1}",
        authors = listOf("Author ${idx % 20}"),
        subjects = listOf(subj, "Open Access"),
        language = if (idx % 5 == 0) "ar" else if (idx % 3 == 0) "fr" else "en",
        publishedDate = "${2000 + (idx % 25)}",
        isFree = true,
        downloadCount = 100 + (idx % 500),
        citationsOrReadsCount = 50 + (idx % 200),
        downloadOptions =
          listOf(
            BookDownloadOption(
              format = BookFormat.PDF,
              url = "https://example.org/disc_$idx.pdf",
              mimeType = "application/pdf",
              label = "PDF",
            ),
          ),
      )
    }
  }

  @Test
  fun `benchmark_discover_screen_category_open_manage_sources_and_result_sort_scroll`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setNetworkOnline(app, false)
    val container = (app as AynoxApplication).container
    val moshi = NetworkModule.createMoshi()
    val bookAdapter = moshi.adapter(BookItem::class.java)
    val cachedSample = sampleBooks(220)

    try {
      runBlocking {
        container.libraryDao.clearCachedBooks()
        container.libraryDao.upsertCachedBooks(
          cachedSample.map { b ->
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
      }

      val vmInitNs = System.nanoTime()
      val discoverVm = DiscoverViewModel(container)
      val premiumVm = PremiumViewModel(container)
      val vmInitMs = (System.nanoTime() - vmInitNs) / 1_000_000.0

      val composeStartNs = System.nanoTime()
      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme(
            appearanceMode = AppearanceMode.DARK,
            accentTheme = AccentTheme.GRAPHITE,
          ) {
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
      composeRule.waitUntil(5_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
        discoverVm.providersByCategoryState.value.isNotEmpty() &&
          composeRule.onAllNodesWithTag("discover_lazy_list").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.waitForIdle()
      val discoverFirstFrameMs = (System.nanoTime() - composeStartNs) / 1_000_000.0

      // Scroll category grid to bottom (12 categories across 6 rows)
      val catScrollNs = System.nanoTime()
      composeRule.onNodeWithTag("discover_lazy_list")
        .performScrollToNode(hasTestTag("category_card_${LibraryCategory.GENERAL_MULTIDISCIPLINARY.id}"))
      composeRule.waitForIdle()
      val categoryGridScrollMs = (System.nanoTime() - catScrollNs) / 1_000_000.0

      println("STEP_OK discoverFirstFrameMs=%.2f categoryGridScrollMs=%.2f".format(discoverFirstFrameMs, categoryGridScrollMs))

      // Open Manage Sources dialog (414 sources)
      val openManageNs = System.nanoTime()
      composeRule.onNodeWithTag("discover_manage_sources_btn").performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("manage_sources_dialog").assertIsDisplayed()
      val openManageSourcesMs = (System.nanoTime() - openManageNs) / 1_000_000.0
      println("STEP_OK openManageSourcesMs=%.2f".format(openManageSourcesMs))
      composeRule.onNodeWithTag("manage_sources_done_btn").performClick()
      composeRule.waitForIdle()

      // Open largest category (GENERAL_MULTIDISCIPLINARY / ACADEMIC_RESEARCH with 100+ providers in header)
      val largeCat =
        LibraryCategory.entries.maxByOrNull { cat ->
          discoverVm.providersByCategory[cat]?.size ?: 0
        } ?: LibraryCategory.GENERAL_MULTIDISCIPLINARY
      composeRule.onNodeWithTag("discover_lazy_list")
        .performScrollToNode(hasTestTag("category_card_${largeCat.id}"))
      composeRule.waitForIdle()
      val openLargeCatNs = System.nanoTime()
      composeRule.onNodeWithTag("category_card_${largeCat.id}").performClick()
      composeRule.waitUntil(5_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
        composeRule.onAllNodesWithTag("category_detail_header").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.waitForIdle()
      val openLargeCategoryMs = (System.nanoTime() - openLargeCatNs) / 1_000_000.0
      println("STEP_OK openLargeCategoryMs=%.2f".format(openLargeCategoryMs))

      // Inject 140 search results, scroll & sort
      val uiStateField = DiscoverViewModel::class.java.getDeclaredField("_uiState")
      uiStateField.isAccessible = true
      @Suppress("UNCHECKED_CAST")
      val uiMutable = uiStateField.get(discoverVm) as MutableStateFlow<DiscoverUiState>
      val rawExactField = DiscoverViewModel::class.java.getDeclaredField("rawCombinedExact")
      rawExactField.isAccessible = true
      val results = sampleBooks(140)
      rawExactField.set(discoverVm, results)

      val renderResultsNs = System.nanoTime()
      composeRule.runOnUiThread {
        uiMutable.value =
          discoverVm.uiState.value.copy(
            selectedLibraryCategory = null,
            hasSearchedOnce = true,
            isPreSearchMode = false,
            books = results,
            exactMatches = results,
            broaderResults = emptyList(),
          )
      }
      composeRule.waitForIdle()
      val render140ResultsMs = (System.nanoTime() - renderResultsNs) / 1_000_000.0
      println("STEP_OK render140ResultsMs=%.2f exactNodes=%d".format(render140ResultsMs, composeRule.onAllNodesWithTag("book_card_disc_bench_0").fetchSemanticsNodes().size))

      val sortResultsNs = System.nanoTime()
      composeRule.onNodeWithTag("sort_chip_most_downloaded").performClick()
      composeRule.waitUntil(5_000L) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(10L, TimeUnit.MILLISECONDS)
        val first = discoverVm.uiState.value.books.firstOrNull()
        discoverVm.uiState.value.sortOption == SortOption.MOST_DOWNLOADED &&
          first != null &&
          (first.downloadCount ?: 0) >= 239
      }
      composeRule.waitForIdle()
      val sortResultsMs = (System.nanoTime() - sortResultsNs) / 1_000_000.0

      val resultScrollNs = System.nanoTime()
      composeRule.onNodeWithTag("discover_lazy_list")
        .performScrollToNode(hasTestTag("book_card_disc_bench_35"))
      composeRule.waitForIdle()
      val scroll35ResultsMs = (System.nanoTime() - resultScrollNs) / 1_000_000.0

      assertTrue(vmInitMs >= 0.0)
      println(
        "BENCH_DISCOVER vmInitMs=%.2f firstFrameMs=%.2f categoryScrollMs=%.2f openLargeCat(%s,%d)Ms=%.2f manageSourcesMs=%.2f render140Ms=%.2f sort140Ms=%.2f scroll35ResultsMs=%.2f"
          .format(
            vmInitMs,
            discoverFirstFrameMs,
            categoryGridScrollMs,
            largeCat.id,
            discoverVm.providersByCategory[largeCat]?.size ?: 0,
            openLargeCategoryMs,
            openManageSourcesMs,
            render140ResultsMs,
            sortResultsMs,
            scroll35ResultsMs,
          ),
      )
    } finally {
      runBlocking { container.libraryDao.clearCachedBooks() }
      setNetworkOnline(app, true)
    }
  }

  @Test
  fun `graphite_gray_theme_is_genuine_high_contrast_gray_and_preserves_all_21_themes`() {
    assertEquals(21, AccentTheme.entries.size)

    val graphiteDark = resolveColorScheme(AccentTheme.GRAPHITE, darkTheme = true)
    // Dark Graphite must be unmistakably gray (not near-black ~0.006 luminance)
    assertTrue(
      "Graphite dark background luminance too dark (${graphiteDark.background.luminance()})",
      graphiteDark.background.luminance() >= 0.025f,
    )
    // Progressive tonal elevation from background -> surfaceContainer -> surfaceContainerHigh -> card
    assertTrue(graphiteDark.surfaceContainer.luminance() > graphiteDark.background.luminance())
    assertTrue(graphiteDark.surfaceContainerHigh.luminance() > graphiteDark.surfaceContainer.luminance())
    assertTrue(graphiteDark.surfaceVariant.luminance() > graphiteDark.surface.luminance())
    assertTrue(graphiteDark.outline.luminance() > graphiteDark.surfaceVariant.luminance())

    // WCAG AA (>= 4.5:1) contrast checks for text, icons, buttons across backgrounds, nav bar, and cards
    assertTrue(contrastRatio(graphiteDark.onBackground, graphiteDark.background) >= 4.5f)
    assertTrue(contrastRatio(graphiteDark.onSurface, graphiteDark.surfaceContainer) >= 4.5f)
    assertTrue(contrastRatio(graphiteDark.onSurface, graphiteDark.surfaceVariant) >= 4.5f)
    assertTrue(contrastRatio(graphiteDark.onSurfaceVariant, graphiteDark.surfaceVariant) >= 4.5f)
    assertTrue(contrastRatio(graphiteDark.onSurfaceVariant, graphiteDark.surfaceContainer) >= 4.5f)
    assertTrue(contrastRatio(graphiteDark.onPrimary, graphiteDark.primary) >= 4.5f)
    assertTrue(contrastRatio(graphiteDark.primary, graphiteDark.surfaceVariant) >= 4.5f)
    assertTrue(contrastRatio(graphiteDark.onSecondaryContainer, graphiteDark.secondaryContainer) >= 4.5f)

    // Graphite light mode stays cool-gray with high contrast
    val graphiteLight = resolveColorScheme(AccentTheme.GRAPHITE, darkTheme = false)
    assertTrue(graphiteLight.background.luminance() < 0.90f)
    assertTrue(contrastRatio(graphiteLight.onBackground, graphiteLight.background) >= 4.5f)
    assertTrue(contrastRatio(graphiteLight.onSurface, graphiteLight.surfaceVariant) >= 4.5f)
    assertTrue(contrastRatio(graphiteLight.onSurfaceVariant, graphiteLight.surfaceContainer) >= 4.5f)

    // AMOLED_BLACK remains pure OLED black & other themes preserve contrast
    val amoled = resolveColorScheme(AccentTheme.AMOLED_BLACK, darkTheme = true)
    assertEquals(Color(0xFF000000), amoled.background)
    AccentTheme.entries.forEach { accent ->
      val dark = resolveColorScheme(accent, darkTheme = true)
      val light = resolveColorScheme(accent, darkTheme = false)
      assertTrue("${accent.name} dark onBackground contrast failed", contrastRatio(dark.onBackground, dark.background) >= 4.5f)
      assertTrue("${accent.name} dark onPrimary contrast failed", contrastRatio(dark.onPrimary, dark.primary) >= 4.5f)
      assertTrue("${accent.name} light onBackground contrast failed", contrastRatio(light.onBackground, light.background) >= 4.5f)
      assertTrue("${accent.name} light onPrimary contrast failed", contrastRatio(light.onPrimary, light.primary) >= 4.5f)
    }

    composeRule.setContent {
      CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
        AynoxLibraryTheme(appearanceMode = AppearanceMode.DARK, accentTheme = AccentTheme.GRAPHITE) {
          Box(modifier = Modifier.width(380.dp).height(760.dp)) {
            val vm = DiscoverViewModel((ApplicationProvider.getApplicationContext<Application>() as AynoxApplication).container)
            val premVm = PremiumViewModel((ApplicationProvider.getApplicationContext<Application>() as AynoxApplication).container)
            DiscoverScreen(
              viewModel = vm,
              premiumViewModel = premVm,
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
    composeRule.onNodeWithTag("discover_ready_card").assertIsDisplayed()
  }
}
