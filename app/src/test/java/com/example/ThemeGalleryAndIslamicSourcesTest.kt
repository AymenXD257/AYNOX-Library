package com.example

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookItem
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkModule
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.HomeCategoryId
import com.example.core.recommendation.IslamicSubcategory
import com.example.data.local.AccentTheme
import com.example.data.local.AppearanceMode
import com.example.data.local.OpdsServerConfig
import com.example.data.local.PreferencesStore
import com.example.data.local.ReaderSettings
import com.example.data.local.ReaderThemeMode
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ThemeGalleryScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.theme.accentPreviewSwatchColor
import com.example.ui.theme.contrastRatio
import com.example.ui.theme.isValidHexColor
import com.example.ui.theme.resolveColorScheme
import com.example.ui.viewmodel.DiscoverUiState
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.HomeCategorySection
import com.example.ui.viewmodel.HomeUiState
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.PremiumViewModel
import com.example.ui.viewmodel.SettingsViewModel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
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
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeGalleryAndIslamicSourcesTest {

  @get:Rule val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(3, TimeUnit.SECONDS)
      .build()

  @Test
  fun `all 21 preset themes have distinct palettes and WCAG contrast in both Light and Dark modes`() {
    assertTrue("Must have at least 18 themes, found ${AccentTheme.entries.size}", AccentTheme.entries.size >= 18)
    assertEquals(21, AccentTheme.entries.size)

    val seenSignatures = mutableSetOf<String>()
    AccentTheme.entries.forEach { theme ->
      val light = resolveColorScheme(theme, darkTheme = false)
      val dark = resolveColorScheme(theme, darkTheme = true)

      // Check Light WCAG AA contrast (>= 4.5f for readable text on surfaces and primary CTAs)
      assertTrue(
        "Light background/onBackground contrast too low for $theme",
        contrastRatio(light.onBackground, light.background) >= 4.5f,
      )
      assertTrue(
        "Light surface/onSurface contrast too low for $theme",
        contrastRatio(light.onSurface, light.surface) >= 4.5f,
      )
      assertTrue(
        "Light primary/onPrimary contrast too low for $theme",
        contrastRatio(light.onPrimary, light.primary) >= 4.5f,
      )

      // Check Dark WCAG AA contrast
      assertTrue(
        "Dark background/onBackground contrast too low for $theme",
        contrastRatio(dark.onBackground, dark.background) >= 4.5f,
      )
      assertTrue(
        "Dark surface/onSurface contrast too low for $theme",
        contrastRatio(dark.onSurface, dark.surface) >= 4.5f,
      )
      assertTrue(
        "Dark primary/onPrimary contrast too low for $theme",
        contrastRatio(dark.onPrimary, dark.primary) >= 4.5f,
      )

      // Verify translations exist across EN / AR / FR
      assertTrue(EnglishStrings.accentTitle(theme).isNotBlank())
      assertTrue(ArabicStrings.accentTitle(theme).isNotBlank())
      assertTrue(FrenchStrings.accentTitle(theme).isNotBlank())

      val sig = "${accentPreviewSwatchColor(theme).value}_${dark.background.value}_${dark.primary.value}_${light.primary.value}"
      assertTrue("Duplicate visual signature for $theme", seenSignatures.add(sig))
    }

    // AMOLED Black has pure black dark background
    val amoled = resolveColorScheme(AccentTheme.AMOLED_BLACK, darkTheme = true)
    assertEquals(Color(0xFF000000), amoled.background)

    // Custom accent override enforces high contrast even for extreme bright/dark hex values
    assertTrue(isValidHexColor("#FFE600"))
    assertFalse(isValidHexColor("not_a_hex"))
    val brightOnDark = resolveColorScheme(AccentTheme.AMOLED_BLACK, darkTheme = true, customAccentColorHex = "#FFE600")
    assertTrue(contrastRatio(brightOnDark.onPrimary, brightOnDark.primary) >= 4.5f)
    val darkOnLight = resolveColorScheme(AccentTheme.PAPER_WHITE, darkTheme = false, customAccentColorHex = "#1A0B2E")
    assertTrue(contrastRatio(darkOnLight.onPrimary, darkOnLight.primary) >= 4.5f)
  }

  @Test
  fun `PreferencesStore persists custom accent and restoreDefaultAppTheme preserves independent ReaderSettings`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = PreferencesStore(context)

    store.updateReaderSettings {
      ReaderSettings(
        fontSizeSp = 24f,
        themeMode = ReaderThemeMode.CUSTOM,
        customBgColorHex = "#112233",
        customTextColorHex = "#FAF0E6",
      )
    }
    store.updateAppPreferences { prefs ->
      prefs.copy(
        accentTheme = AccentTheme.CYBER_NEON,
        appearanceMode = AppearanceMode.LIGHT,
        customAccentColorHex = "#00E5FF",
      )
    }

    val updatedApp = store.appPreferences.first()
    assertEquals(AccentTheme.CYBER_NEON, updatedApp.accentTheme)
    assertEquals(AppearanceMode.LIGHT, updatedApp.appearanceMode)
    assertEquals("#00E5FF", updatedApp.customAccentColorHex)

    // Restore Default App Theme ONLY -> must NOT wipe custom ReaderSettings!
    store.restoreDefaultAppTheme()

    val restoredApp = store.appPreferences.first()
    val preservedReader = store.readerSettings.first()
    assertEquals(AccentTheme.AYNOX_VIOLET, restoredApp.accentTheme)
    assertEquals(AppearanceMode.DARK, restoredApp.appearanceMode)
    assertNull(restoredApp.customAccentColorHex)

    assertEquals(ReaderThemeMode.CUSTOM, preservedReader.themeMode)
    assertEquals("#112233", preservedReader.customBgColorHex)
    assertEquals(24f, preservedReader.fontSizeSp, 0.01f)
  }

  @Test
  fun `ThemeGalleryScreen supports Live Preview, Apply, Cancel Preview, Custom Hex Accent, Restore Defaults, and Arabic RTL`() {
    val app = ApplicationProvider.getApplicationContext<AynoxApplication>()
    val container = app.container
    runBlocking { container.preferencesStore.restoreDefaultAppTheme() }
    val settingsVm = SettingsViewModel(container)

    composeRule.setContent {
      AynoxLibraryTheme {
        CompositionLocalProvider(
          LocalAynoxStrings provides ArabicStrings,
          LocalLayoutDirection provides LayoutDirection.Rtl,
        ) {
          ThemeGalleryScreen(
            viewModel = settingsVm,
            onBack = {},
          )
        }
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("theme_gallery_screen").assertIsDisplayed()
    composeRule.onNodeWithTag("theme_live_preview_card").assertIsDisplayed()

    // Scroll to Golden Luxury card and tap it -> opens Live Preview bottom action bar WITHOUT saving yet
    composeRule.onNodeWithTag("theme_gallery_list").performScrollToNode(hasTestTag("theme_card_golden_luxury"))
    composeRule.onNodeWithTag("theme_card_golden_luxury").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("theme_preview_action_bar").assertIsDisplayed()
    assertEquals(AccentTheme.GOLDEN_LUXURY, settingsVm.liveThemePreview.value?.accentTheme)
    assertEquals(AccentTheme.AYNOX_VIOLET, settingsVm.appPreferences.value.accentTheme)

    // Cancel preview -> reverts cleanly
    composeRule.onNodeWithTag("theme_cancel_preview_btn").performClick()
    composeRule.waitForIdle()
    assertNull(settingsVm.liveThemePreview.value)
    assertEquals(0, composeRule.onAllNodesWithTag("theme_preview_action_bar").fetchSemanticsNodes().size)

    // Preview Emerald Green, switch variant to Light, and Apply
    composeRule.onNodeWithTag("theme_gallery_list").performScrollToNode(hasTestTag("theme_card_emerald"))
    composeRule.onNodeWithTag("theme_card_emerald").performClick()
    composeRule.waitForIdle()
    assertEquals(AccentTheme.EMERALD, settingsVm.liveThemePreview.value?.accentTheme)

    composeRule.onNodeWithTag("theme_gallery_list").performScrollToNode(hasTestTag("theme_live_preview_card"))
    composeRule.onNodeWithTag("gallery_variant_light").performScrollTo().performClick()
    composeRule.waitForIdle()
    assertEquals(AppearanceMode.LIGHT, settingsVm.liveThemePreview.value?.appearanceMode)

    composeRule.onNodeWithTag("theme_apply_preview_btn").performClick()
    composeRule.waitForIdle()
    assertNull("liveThemePreview should be cleared after clicking Apply", settingsVm.liveThemePreview.value)
    composeRule.waitUntil(timeoutMillis = 5000) {
      ShadowLooper.idleMainLooper()
      settingsVm.appPreferences.value.accentTheme == AccentTheme.EMERALD &&
        settingsVm.appPreferences.value.appearanceMode == AppearanceMode.LIGHT
    }

    // Apply custom hex accent #FF5500
    composeRule.onNodeWithTag("theme_gallery_list").performScrollToNode(hasTestTag("custom_accent_hex_input"))
    composeRule.onNodeWithTag("custom_accent_hex_input").performTextReplacement("#FF5500")
    composeRule.onNodeWithTag("apply_custom_accent_btn").performClick()
    composeRule.waitUntil(timeoutMillis = 5000) {
      ShadowLooper.idleMainLooper()
      settingsVm.appPreferences.value.customAccentColorHex == "#FF5500"
    }

    // Restore Defaults resets back to AYNOX_VIOLET + null custom accent
    composeRule.onNodeWithTag("theme_gallery_restore_defaults_btn").performClick()
    composeRule.waitUntil(timeoutMillis = 5000) {
      ShadowLooper.idleMainLooper()
      settingsVm.appPreferences.value.accentTheme == AccentTheme.AYNOX_VIOLET &&
        settingsVm.appPreferences.value.customAccentColorHex == null
    }
  }

  @Test
  fun `4 new Islamic sources are integrated, zero duplicates, routed cleanly, and IslamicSubcategory classifies EN AR FR`() {
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = client,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
      )
    assertEquals(VerifiedSourceRegistry.TOTAL_SOURCE_COUNT, allProviders.size)

    val islamicProviders = allProviders.filter { LibraryCategory.ISLAMIC_HERITAGE in it.descriptor.categories }
    val islamicIds = islamicProviders.map { it.descriptor.id }.toSet()
    assertTrue("quranenc_api" in islamicIds)
    assertTrue("hadeethenc_api" in islamicIds)
    assertTrue("turath_classical" in islamicIds)
    assertTrue("quran_com_v4" in islamicIds)
    assertEquals(islamicProviders.size, islamicIds.size)

    // Dropped closed Islamic platforms must be transparently documented
    assertTrue(VerifiedSourceRegistry.droppedSourcesAudit.any { it.name.contains("Sunnah", ignoreCase = true) })
    assertTrue(VerifiedSourceRegistry.droppedSourcesAudit.any { it.name.contains("Shamela", ignoreCase = true) })

    // Smart router includes new sources on Islamic queries
    val routedTafsir =
      VerifiedSourceRegistry.selectRelevantProviders(
        allProviders = allProviders,
        query = SearchQuery(query = "تفسير القرآن", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
      ).map { it.descriptor.id }
    assertTrue(routedTafsir.size in 5..8)
    assertTrue(routedTafsir.any { it in setOf("quranenc_api", "quran_com_v4", "tanzil_quran", "alquran_cloud") })

    // Subcategory multi-label classification works across EN / AR / FR and provider hints
    val quranBook =
      BookItem(
        id = "q_1",
        providerId = "quranenc_api",
        providerName = "QuranEnc",
        tier = ProviderTier.FREE,
        title = "Tafsir Ibn Kathir — القرآن والتفسير",
        authors = listOf("Ibn Kathir"),
      )
    assertTrue(IslamicSubcategory.QURAN_TAFSIR in HomeCategoryClassifier.classifyIslamicSubcategories(quranBook))

    val hadithBook =
      BookItem(
        id = "h_1",
        providerId = "hadeethenc_api",
        providerName = "HadeethEnc",
        tier = ProviderTier.FREE,
        title = "Sahih Hadith Collection",
        authors = listOf("Al-Bukhari"),
      )
    assertTrue(IslamicSubcategory.HADITH_SUNNAH in HomeCategoryClassifier.classifyIslamicSubcategories(hadithBook))

    val fiqhBook =
      BookItem(
        id = "f_1",
        providerId = "islamhouse_api",
        providerName = "IslamHouse",
        tier = ProviderTier.FREE,
        title = "أصول الفقه الإسلامي — Fiqh",
        authors = listOf("Classical Jurists"),
      )
    assertTrue(IslamicSubcategory.FIQH in HomeCategoryClassifier.classifyIslamicSubcategories(fiqhBook))

    val turathBook =
      BookItem(
        id = "t_1",
        providerId = "turath_classical",
        providerName = "Turath",
        tier = ProviderTier.FREE,
        title = "مقدمة في التراث",
        authors = listOf("Turath Scholars"),
      )
    assertTrue(IslamicSubcategory.ARABIC_CLASSICAL_HERITAGE in HomeCategoryClassifier.classifyIslamicSubcategories(turathBook))

    // Localized subcategory titles are populated for EN / AR / FR
    IslamicSubcategory.entries.forEach { sub ->
      assertTrue(sub.localizedTitle(EnglishStrings).isNotBlank())
      assertTrue(sub.localizedTitle(ArabicStrings).isNotBlank())
      assertTrue(sub.localizedTitle(FrenchStrings).isNotBlank())
    }
  }

  @Test
  fun `DiscoverScreen and HomeScreen display Islamic Studies subcategories and filter cleanly`() {
    val container = ApplicationProvider.getApplicationContext<AynoxApplication>().container
    val discoverVm = DiscoverViewModel(container)
    val premiumVm = PremiumViewModel(container)

    val quranItem =
      BookItem(
        id = "qc_1",
        providerId = "quran_com_v4",
        providerName = "Quran.com",
        tier = ProviderTier.FREE,
        title = "Tafsir Al-Tabari",
        authors = listOf("Imam Tabari"),
        subjects = listOf("Tafsir", "Quran"),
      )
    val hadithItem =
      BookItem(
        id = "he_1",
        providerId = "hadeethenc_api",
        providerName = "HadeethEnc",
        tier = ProviderTier.FREE,
        title = "Riyad as-Salihin Hadith",
        authors = listOf("Imam Nawawi"),
        subjects = listOf("Hadith", "Sunnah"),
      )

    val discoverField = DiscoverViewModel::class.java.getDeclaredField("_uiState")
    discoverField.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    val discoverMutable = discoverField.get(discoverVm) as MutableStateFlow<DiscoverUiState>
    discoverMutable.value =
      DiscoverUiState(
        selectedLibraryCategory = LibraryCategory.ISLAMIC_HERITAGE,
        hasSearchedOnce = true,
        books = listOf(quranItem, hadithItem),
        exactMatches = listOf(quranItem, hadithItem),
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
    composeRule.onNodeWithTag("discover_lazy_list").performScrollToNode(hasTestTag("discover_islamic_subcategories"))
    composeRule.onNodeWithTag("discover_islamic_subcategories").performScrollTo().performScrollToNode(hasTestTag("islamic_subcat_hadith_sunnah"))
    composeRule.onNodeWithTag("islamic_subcat_hadith_sunnah").performScrollTo().assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertEquals(IslamicSubcategory.HADITH_SUNNAH, discoverVm.uiState.value.selectedIslamicSubcategory)
    composeRule.onNodeWithTag("discover_lazy_list").performScrollToNode(hasText("Riyad as-Salihin Hadith"))
    composeRule.onNodeWithText("Riyad as-Salihin Hadith").performScrollTo().assertIsDisplayed()
    assertEquals(0, composeRule.onAllNodesWithText("Tafsir Al-Tabari").fetchSemanticsNodes().size)
  }

  @Test
  fun `HomeScreen renders Islamic Studies subcategory chips and filters displayed shelf`() {
    val container = ApplicationProvider.getApplicationContext<AynoxApplication>().container
    runBlocking { container.preferencesStore.updateLastHomeDiscoveryAt(System.currentTimeMillis()) }
    val homeVm = HomeViewModel(container = container, autoDiscoverOnInit = false)

    val readyField = HomeViewModel::class.java.getDeclaredField("initialSnapshotReady")
    readyField.isAccessible = true
    val readyFlag = readyField.get(homeVm) as java.util.concurrent.atomic.AtomicBoolean
    val readyDeadline = System.currentTimeMillis() + 3_000L
    while (System.currentTimeMillis() < readyDeadline && !readyFlag.get()) {
      ShadowLooper.idleMainLooper()
      Thread.sleep(20L)
    }
    ShadowLooper.idleMainLooper()

    val quranItem =
      BookItem(
        id = "home_q_1",
        providerId = "quranenc_api",
        providerName = "QuranEnc",
        tier = ProviderTier.FREE,
        title = "Clear Quran Tafsir",
        authors = listOf("QuranEnc"),
      )
    val fiqhItem =
      BookItem(
        id = "home_f_1",
        providerId = "islamhouse_api",
        providerName = "IslamHouse",
        tier = ProviderTier.FREE,
        title = "Principles of Fiqh",
        authors = listOf("Scholars"),
        subjects = listOf("Fiqh"),
      )

    val mergeMethod =
      HomeViewModel::class.java.getDeclaredMethod(
        "mergeIntoCandidatePool",
        HomeCategoryId::class.java,
        List::class.java,
      )
    mergeMethod.isAccessible = true
    mergeMethod.invoke(homeVm, HomeCategoryId.ISLAMIC_STUDIES, listOf(quranItem, fiqhItem))

    val lazyField = HomeViewModel::class.java.getDeclaredField("lazyLoadedCategories")
    lazyField.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    val lazySet = lazyField.get(homeVm) as MutableSet<HomeCategoryId>
    lazySet.add(HomeCategoryId.ISLAMIC_STUDIES)

    val field = HomeViewModel::class.java.getDeclaredField("_uiState")
    field.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    val mutable = field.get(homeVm) as MutableStateFlow<HomeUiState>
    mutable.value =
      HomeUiState(
        activeCategoryFilter = HomeCategoryId.ISLAMIC_STUDIES,
        sections =
          HomeCategoryId.ordered.map { cat ->
            if (cat == HomeCategoryId.ISLAMIC_STUDIES) {
              HomeCategorySection(id = cat, books = listOf(quranItem, fiqhItem))
            } else {
              HomeCategorySection(id = cat)
            }
          },
      )

    composeRule.setContent {
      AynoxLibraryTheme {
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

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasTestTag("home_islamic_subcategories"))
    composeRule.onNodeWithTag("home_islamic_subcategories").assertIsDisplayed()
    composeRule.onNodeWithTag("home_islamic_subcategories").performScrollToNode(hasTestTag("home_islamic_subcat_fiqh"))
    composeRule.onNodeWithTag("home_islamic_subcat_fiqh").performClick()
    composeRule.waitUntil(timeoutMillis = 5000) {
      ShadowLooper.idleMainLooper()
      homeVm.uiState.value.selectedIslamicSubcategory == IslamicSubcategory.FIQH
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("home_feed_list").performScrollToNode(hasText("Principles of Fiqh"))
    composeRule.onNodeWithText("Principles of Fiqh").assertIsDisplayed()
    assertEquals(0, composeRule.onAllNodesWithText("Clear Quran Tafsir").fetchSemanticsNodes().size)
  }

  @Test
  fun `4 new Islamic sources return live search responses and usable content links`() = runBlocking {
    val liveClient =
      OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
    val allProviders =
      VerifiedSourceRegistry.createAllProviders(
        client = liveClient,
        moshi = moshi,
        opdsPremiumProvider = OpdsPremiumProvider(liveClient) { OpdsServerConfig() },
      )
    val queries =
      mapOf(
        "quranenc_api" to SearchQuery(query = "Quran", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
        "hadeethenc_api" to SearchQuery(query = "Hadith", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
        "turath_classical" to SearchQuery(query = "تفسير", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
        "quran_com_v4" to SearchQuery(query = "Tafsir", libraryCategoryId = LibraryCategory.ISLAMIC_HERITAGE.id),
      )

    queries.forEach { (providerId, query) ->
      val provider = allProviders.first { it.descriptor.id == providerId }
      val result = provider.search(query)
      val firstItem = result.items.firstOrNull()
      val link = firstItem?.downloadOptions?.firstOrNull()?.url ?: firstItem?.previewUrl
      println(
        "ISLAMIC_LIVE_CHECK id=$providerId state=${result.status.state} msg=${result.status.message} " +
          "count=${result.items.size} firstTitle=${firstItem?.title} link=$link",
      )
      assertEquals("Provider $providerId failed: ${result.status.message}", com.example.core.model.ProviderStatusState.ONLINE, result.status.state)
      assertTrue("Provider $providerId returned empty items", result.items.isNotEmpty())
      assertTrue(
        "Provider $providerId missing usable http link",
        result.items.any { item ->
          item.previewUrl?.startsWith("http") == true || item.downloadOptions.any { it.url.startsWith("http") }
        },
      )
    }
  }
}
