package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.filter.IslamicContentFilterConfig
import com.example.core.filter.IslamicFilterMode
import com.example.core.filter.RestrictedContentCategory
import com.example.core.i18n.AppLanguage
import com.example.core.model.BookItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aynox_prefs")

enum class AppearanceMode(val label: String) {
  SYSTEM("System"),
  LIGHT("Light"),
  DARK("Dark"),
}

enum class AccentTheme(
  val label: String,
  val defaultDark: Boolean = true,
) {
  AYNOX_VIOLET("AYNOX Midnight", defaultDark = true),
  AMOLED_BLACK("AMOLED Black", defaultDark = true),
  OCEAN_BLUE("Ocean Blue", defaultDark = true),
  EMERALD("Emerald Green", defaultDark = true),
  ROYAL_VIOLET("Royal Violet", defaultDark = true),
  SUNSET_GLOW("Sunset Glow", defaultDark = false),
  CRIMSON_PINK("Rose Pink", defaultDark = false),
  ARCTIC_ICE("Arctic Ice", defaultDark = false),
  FOREST_GREEN("Forest Green", defaultDark = true),
  DESERT_SAND("Desert Sand", defaultDark = false),
  LAVENDER_DREAM("Lavender Dream", defaultDark = false),
  GRAPHITE("Graphite", defaultDark = true),
  NORDIC_LIGHT("Nordic Light", defaultDark = false),
  CRIMSON_RED("Crimson Red", defaultDark = true),
  GOLDEN_LUXURY("Golden Luxury", defaultDark = true),
  CYBER_NEON("Cyber Neon", defaultDark = true),
  COFFEE_HOUSE("Coffee House", defaultDark = false),
  PAPER_WHITE("Paper White", defaultDark = false),
  INDIGO("Royal Indigo", defaultDark = true),
  AMBER("Warm Amber", defaultDark = false),
  TERRACOTTA("Terracotta", defaultDark = false),
}

enum class WallpaperPreset(val label: String) {
  NONE("None"),
  GALAXY_NEBULA("Galaxy Nebula"),
  SUNSET_PEAKS("Sunset Peaks"),
  FOREST_PATH("Forest Path"),
  OCEAN_HORIZON("Ocean Horizon"),
  SAKURA_BLOOM("Sakura Bloom"),
  AURORA_WAVES("Aurora Waves"),
}

enum class AppFontChoice(val label: String) {
  PLUS_JAKARTA("Plus Jakarta Sans"),
  AMIRI("Amiri (عربي)"),
  CAIRO("Cairo (عربي)"),
  NOTO_NASKH("Noto Naskh (عربي)"),
  PLAYFAIR("Playfair Display"),
  SYSTEM("System Default"),
}

enum class ReaderThemeMode(val label: String) {
  PAPER("Paper"),
  SEPIA("Sepia"),
  MIDNIGHT("Midnight"),
  EMERALD("Emerald"),
  CUSTOM("Custom"),
}

enum class ReaderFontChoice(val label: String) {
  SERIF("Playfair Serif"),
  SANS("Plus Jakarta Sans"),
  ARABIC_AMIRI("Amiri Arabic"),
  ARABIC_CAIRO("Cairo Arabic"),
  ARABIC_NOTO_NASKH("Noto Naskh Arabic"),
}

enum class PageTurnStyle(val label: String) {
  CURL("Page Curl"),
  SLIDE("Smooth Slide"),
  SCROLL("Vertical Scroll"),
}

enum class ReadingDirectionMode(val label: String) {
  AUTO("Auto"),
  LTR("LTR"),
  RTL("RTL"),
}

enum class TranslationDisplayMode(val label: String) {
  INLINE("Inline"),
  OVERLAY("Overlay"),
  BILINGUAL("Bilingual"),
}

enum class TranslationVisibilityMode(val label: String) {
  DUAL("Original + Translated"),
  ORIGINAL_ONLY("Original Only"),
  TRANSLATED_ONLY("Translated Only"),
}

data class ReaderSettings(
  val fontSizeSp: Float = 18f,
  val lineHeightMultiplier: Float = 1.55f,
  val marginDp: Float = 20f,
  val themeMode: ReaderThemeMode = ReaderThemeMode.MIDNIGHT,
  val fontChoice: ReaderFontChoice = ReaderFontChoice.SERIF,
  val forceRtl: Boolean = false,
  val isPagedMode: Boolean = true,
  val brightnessOverride: Float = -1f,
  val textAlignJustify: Boolean = false,
  val pageTurnStyle: PageTurnStyle = PageTurnStyle.CURL,
  val readingDirectionMode: ReadingDirectionMode = ReadingDirectionMode.AUTO,
  val translationDisplayMode: TranslationDisplayMode = TranslationDisplayMode.INLINE,
  val translationVisibilityMode: TranslationVisibilityMode = TranslationVisibilityMode.DUAL,
  val customBgColorHex: String = "#161B2E",
  val customTextColorHex: String = "#F3F5FC",
)

enum class PdfFitMode(val label: String) {
  FIT_PAGE("Fit Page"),
  FIT_WIDTH("Fit Width"),
}

/**
 * Isolated per-image / PDF zoom customization preferences.
 * Kept strictly independent from [ReaderSettings] typography/theme and [AppPreferences] themes.
 */
data class ReaderImageZoomSettings(
  val fitMode: PdfFitMode = PdfFitMode.FIT_PAGE,
  val maxZoomScale: Float = 5.0f,
  val doubleTapZoomScale: Float = 2.4f,
  val rotationDegrees: Int = 0,
)

data class AppPreferences(
  val appearanceMode: AppearanceMode = AppearanceMode.DARK,
  val accentTheme: AccentTheme = AccentTheme.AYNOX_VIOLET,
  val customAccentColorHex: String? = null,
  val appLanguage: AppLanguage = AppLanguage.ENGLISH,
  val appFontChoice: AppFontChoice = AppFontChoice.PLUS_JAKARTA,
  val wallpaperPreset: WallpaperPreset = WallpaperPreset.NONE,
  val customWallpaperPath: String? = null,
  val profileName: String = "Reader",
  val profileAvatarPath: String? = null,
  val selectedLocalAiModelId: String? = null,
  val searchCacheTtlMinutes: Int = 720,
  val dailyGoalMinutes: Int = 20,
  val dailyGoalPages: Int = 15,
  val monthlyGoalBooks: Int = 2,
  val preferredCategories: Set<String> = emptySet(),
  val cloudSyncEnabled: Boolean = true,
  val lastCloudSyncAt: Long = 0L,
  val translationTargetLangCode: String = "ar",
  val disabledProviderIds: Set<String> = emptySet(),
  val lastHomeDiscoveryAt: Long = 0L,
  val islamicFilterMode: IslamicFilterMode = IslamicFilterMode.SHOW_ALL,
  val enabledRestrictedCategories: Set<RestrictedContentCategory> = RestrictedContentCategory.entries.toSet(),
  val customRestrictedTopics: Set<String> = emptySet(),
  val approvedRestrictedBookIds: Set<String> = emptySet(),
) {
  fun toIslamicFilterConfig(): IslamicContentFilterConfig =
    IslamicContentFilterConfig(
      mode = islamicFilterMode,
      enabledCategories = enabledRestrictedCategories,
      customTopics = customRestrictedTopics,
      approvedOverrideBookIds = approvedRestrictedBookIds,
    )
}

data class OpdsServerConfig(
  val isEnabled: Boolean = false,
  val serverName: String = "My OPDS Catalog",
  val catalogUrl: String = "",
  val username: String = "",
  val password: String = "",
  val bearerToken: String = "",
)

data class BookViewSignal(
  val bookId: String,
  val dedupKey: String,
  val title: String,
  val authors: String,
  val subjects: String,
  val language: String,
  val openCount: Int,
  val lastOpenedAt: Long,
)

data class CategoryExploreSignal(
  val categoryId: String,
  val count: Int,
  val lastExploredAt: Long,
)

data class PersonalizationSignalsSnapshot(
  val bookViews: List<BookViewSignal> = emptyList(),
  val exploredCategories: List<CategoryExploreSignal> = emptyList(),
  val sessionSeed: Long = 0L,
  val recentlyShownKeys: Set<String> = emptySet(),
)

class PreferencesStore(private val context: Context) {
  private object Keys {
    val FONT_SIZE = floatPreferencesKey("reader_font_size")
    val LINE_HEIGHT = floatPreferencesKey("reader_line_height")
    val READER_MARGIN = floatPreferencesKey("reader_margin_dp")
    val READER_THEME = stringPreferencesKey("reader_theme")
    val READER_FONT = stringPreferencesKey("reader_font")
    val FORCE_RTL = booleanPreferencesKey("reader_force_rtl")
    val PAGED_MODE = booleanPreferencesKey("reader_paged_mode")
    val BRIGHTNESS = floatPreferencesKey("reader_brightness")
    val TEXT_JUSTIFY = booleanPreferencesKey("reader_text_justify")
    val PAGE_TURN_STYLE = stringPreferencesKey("reader_page_turn_style")
    val READING_DIRECTION_MODE = stringPreferencesKey("reader_direction_mode")
    val TRANSLATION_DISPLAY_MODE = stringPreferencesKey("reader_translation_display_mode")
    val TRANSLATION_VISIBILITY_MODE = stringPreferencesKey("reader_translation_visibility_mode")

    val READER_CUSTOM_BG = stringPreferencesKey("reader_custom_bg_hex")
    val READER_CUSTOM_TEXT = stringPreferencesKey("reader_custom_text_hex")

    val APPEARANCE_MODE = stringPreferencesKey("app_appearance_mode")
    val ACCENT_THEME = stringPreferencesKey("app_accent_theme")
    val CUSTOM_ACCENT_COLOR_HEX = stringPreferencesKey("app_custom_accent_color_hex")
    val APP_LANGUAGE = stringPreferencesKey("app_language")
    val APP_FONT = stringPreferencesKey("app_font_choice")
    val WALLPAPER_PRESET = stringPreferencesKey("app_wallpaper_preset")
    val CUSTOM_WALLPAPER_PATH = stringPreferencesKey("app_custom_wallpaper_path")
    val PROFILE_NAME = stringPreferencesKey("profile_name")
    val PROFILE_AVATAR_PATH = stringPreferencesKey("profile_avatar_path")
    val SELECTED_LOCAL_AI_MODEL_ID = stringPreferencesKey("selected_local_ai_model_id")
    val CACHE_TTL_MINUTES = intPreferencesKey("search_cache_ttl_minutes")
    val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
    val DAILY_GOAL_PAGES = intPreferencesKey("daily_goal_pages")
    val MONTHLY_GOAL_BOOKS = intPreferencesKey("monthly_goal_books")
    val PREFERRED_CATEGORIES = stringSetPreferencesKey("preferred_categories")
    val CLOUD_SYNC_ENABLED = booleanPreferencesKey("cloud_sync_enabled")
    val LAST_CLOUD_SYNC_AT = longPreferencesKey("last_cloud_sync_at")
    val TRANSLATION_TARGET_LANG = stringPreferencesKey("translation_target_lang")
    val DISABLED_PROVIDER_IDS = stringSetPreferencesKey("disabled_provider_ids")
    val LAST_HOME_DISCOVERY_AT = longPreferencesKey("last_home_discovery_at")

    // Strictly local Islamic content filter controls (never synced to cloud)
    val ISLAMIC_FILTER_MODE = stringPreferencesKey("islamic_filter_mode")
    val RESTRICTED_CATEGORIES = stringSetPreferencesKey("islamic_restricted_categories")
    val CUSTOM_RESTRICTED_TOPICS = stringSetPreferencesKey("islamic_custom_restricted_topics")
    val APPROVED_RESTRICTED_BOOK_IDS = stringSetPreferencesKey("islamic_approved_override_ids")

    val OPDS_ENABLED = booleanPreferencesKey("opds_enabled")
    val OPDS_NAME = stringPreferencesKey("opds_name")
    val OPDS_URL = stringPreferencesKey("opds_url")
    val OPDS_USER = stringPreferencesKey("opds_user")
    val OPDS_PASS = stringPreferencesKey("opds_pass")
    val OPDS_TOKEN = stringPreferencesKey("opds_token")

    val PDF_IMAGE_FIT_MODE = stringPreferencesKey("pdf_image_fit_mode")
    val PDF_IMAGE_MAX_ZOOM = floatPreferencesKey("pdf_image_max_zoom")
    val PDF_IMAGE_DOUBLE_TAP_ZOOM = floatPreferencesKey("pdf_image_double_tap_zoom")
    val PDF_IMAGE_ROTATION_DEG = intPreferencesKey("pdf_image_rotation_deg")

    // On-device recommendation behavioral signals & session rotation (never leaves device)
    val BOOK_VIEW_SIGNALS = stringPreferencesKey("rec_book_view_signals")
    val CATEGORY_EXPLORE_SIGNALS = stringPreferencesKey("rec_category_explore_signals")
    val HOME_SESSION_SEED = longPreferencesKey("rec_home_session_seed")
    val RECENTLY_SHOWN_BOOK_KEYS = stringSetPreferencesKey("rec_recently_shown_keys")

    fun pdfZoomKey(bookId: String) = floatPreferencesKey("pdf_book_zoom_${bookId.hashCode()}_${bookId.take(24)}")
  }

  val readerSettings: Flow<ReaderSettings> =
    context.dataStore.data.map { prefs ->
      val savedPaged = prefs[Keys.PAGED_MODE] ?: true
      val savedForceRtl = prefs[Keys.FORCE_RTL] ?: false
      val savedTurnStyle =
        runCatching { PageTurnStyle.valueOf(prefs[Keys.PAGE_TURN_STYLE] ?: "") }
          .getOrElse { if (savedPaged) PageTurnStyle.CURL else PageTurnStyle.SCROLL }
      val savedDirMode =
        runCatching { ReadingDirectionMode.valueOf(prefs[Keys.READING_DIRECTION_MODE] ?: "") }
          .getOrElse { if (savedForceRtl) ReadingDirectionMode.RTL else ReadingDirectionMode.AUTO }

      ReaderSettings(
        fontSizeSp = prefs[Keys.FONT_SIZE] ?: 18f,
        lineHeightMultiplier = prefs[Keys.LINE_HEIGHT] ?: 1.55f,
        marginDp = prefs[Keys.READER_MARGIN] ?: 20f,
        themeMode =
          runCatching { ReaderThemeMode.valueOf(prefs[Keys.READER_THEME] ?: "") }
            .getOrDefault(ReaderThemeMode.MIDNIGHT),
        fontChoice =
          runCatching { ReaderFontChoice.valueOf(prefs[Keys.READER_FONT] ?: "") }
            .getOrDefault(ReaderFontChoice.SERIF),
        forceRtl = savedDirMode == ReadingDirectionMode.RTL || savedForceRtl,
        isPagedMode = savedTurnStyle != PageTurnStyle.SCROLL,
        brightnessOverride = prefs[Keys.BRIGHTNESS] ?: -1f,
        textAlignJustify = prefs[Keys.TEXT_JUSTIFY] ?: false,
        pageTurnStyle = savedTurnStyle,
        readingDirectionMode = savedDirMode,
        translationDisplayMode =
          runCatching { TranslationDisplayMode.valueOf(prefs[Keys.TRANSLATION_DISPLAY_MODE] ?: "") }
            .getOrDefault(TranslationDisplayMode.INLINE),
        translationVisibilityMode =
          runCatching { TranslationVisibilityMode.valueOf(prefs[Keys.TRANSLATION_VISIBILITY_MODE] ?: "") }
            .getOrDefault(TranslationVisibilityMode.DUAL),
        customBgColorHex = prefs[Keys.READER_CUSTOM_BG]?.takeIf { it.startsWith("#") } ?: "#161B2E",
        customTextColorHex = prefs[Keys.READER_CUSTOM_TEXT]?.takeIf { it.startsWith("#") } ?: "#F3F5FC",
      )
    }

  private fun mapImageZoomSettings(prefs: Preferences): ReaderImageZoomSettings {
    val maxZoom = (prefs[Keys.PDF_IMAGE_MAX_ZOOM] ?: 5.0f).coerceIn(2.0f, 8.0f)
    val doubleTapZoom = (prefs[Keys.PDF_IMAGE_DOUBLE_TAP_ZOOM] ?: 2.4f).coerceIn(1.5f, maxZoom)
    val rawRotation = (prefs[Keys.PDF_IMAGE_ROTATION_DEG] ?: 0) % 360
    val normalizedRotation = if (rawRotation in setOf(0, 90, 180, 270)) rawRotation else 0
    return ReaderImageZoomSettings(
      fitMode =
        runCatching { PdfFitMode.valueOf(prefs[Keys.PDF_IMAGE_FIT_MODE] ?: "") }
          .getOrDefault(PdfFitMode.FIT_PAGE),
      maxZoomScale = maxZoom,
      doubleTapZoomScale = doubleTapZoom,
      rotationDegrees = normalizedRotation,
    )
  }

  val imageZoomSettings: Flow<ReaderImageZoomSettings> =
    context.dataStore.data.map(::mapImageZoomSettings)

  val appPreferences: Flow<AppPreferences> =
    context.dataStore.data.map { prefs ->
      AppPreferences(
        appearanceMode =
          runCatching { AppearanceMode.valueOf(prefs[Keys.APPEARANCE_MODE] ?: "") }
            .getOrDefault(AppearanceMode.DARK),
        accentTheme =
          runCatching { AccentTheme.valueOf(prefs[Keys.ACCENT_THEME] ?: "") }
            .getOrDefault(AccentTheme.AYNOX_VIOLET),
        customAccentColorHex = prefs[Keys.CUSTOM_ACCENT_COLOR_HEX]?.trim()?.takeIf { it.startsWith("#") && (it.length == 7 || it.length == 9) },
        appLanguage =
          runCatching { AppLanguage.valueOf(prefs[Keys.APP_LANGUAGE] ?: "") }
            .getOrDefault(AppLanguage.ENGLISH),
        appFontChoice =
          runCatching { AppFontChoice.valueOf(prefs[Keys.APP_FONT] ?: "") }
            .getOrDefault(AppFontChoice.PLUS_JAKARTA),
        wallpaperPreset =
          runCatching { WallpaperPreset.valueOf(prefs[Keys.WALLPAPER_PRESET] ?: "") }
            .getOrDefault(WallpaperPreset.NONE),
        customWallpaperPath = prefs[Keys.CUSTOM_WALLPAPER_PATH]?.takeIf { it.isNotBlank() },
        profileName = prefs[Keys.PROFILE_NAME]?.takeIf { it.isNotBlank() } ?: "Reader",
        profileAvatarPath = prefs[Keys.PROFILE_AVATAR_PATH]?.takeIf { it.isNotBlank() },
        selectedLocalAiModelId = prefs[Keys.SELECTED_LOCAL_AI_MODEL_ID]?.takeIf { it.isNotBlank() },
        searchCacheTtlMinutes = (prefs[Keys.CACHE_TTL_MINUTES] ?: 720).coerceIn(5, 10080),
        dailyGoalMinutes = (prefs[Keys.DAILY_GOAL_MINUTES] ?: 20).coerceIn(5, 600),
        dailyGoalPages = (prefs[Keys.DAILY_GOAL_PAGES] ?: 15).coerceIn(1, 500),
        monthlyGoalBooks = (prefs[Keys.MONTHLY_GOAL_BOOKS] ?: 2).coerceIn(1, 50),
        preferredCategories = prefs[Keys.PREFERRED_CATEGORIES] ?: emptySet(),
        cloudSyncEnabled = prefs[Keys.CLOUD_SYNC_ENABLED] ?: true,
        lastCloudSyncAt = prefs[Keys.LAST_CLOUD_SYNC_AT] ?: 0L,
        translationTargetLangCode = prefs[Keys.TRANSLATION_TARGET_LANG] ?: "ar",
        disabledProviderIds = prefs[Keys.DISABLED_PROVIDER_IDS] ?: emptySet(),
        lastHomeDiscoveryAt = prefs[Keys.LAST_HOME_DISCOVERY_AT] ?: 0L,
        islamicFilterMode =
          runCatching { IslamicFilterMode.valueOf(prefs[Keys.ISLAMIC_FILTER_MODE] ?: "") }
            .getOrDefault(IslamicFilterMode.SHOW_ALL),
        enabledRestrictedCategories =
          prefs[Keys.RESTRICTED_CATEGORIES]?.let { saved ->
            if (NONE_SENTINEL in saved) emptySet()
            else saved.mapNotNull { runCatching { RestrictedContentCategory.valueOf(it) }.getOrNull() }.toSet()
          } ?: RestrictedContentCategory.entries.toSet(),
        customRestrictedTopics = prefs[Keys.CUSTOM_RESTRICTED_TOPICS] ?: emptySet(),
        approvedRestrictedBookIds = prefs[Keys.APPROVED_RESTRICTED_BOOK_IDS] ?: emptySet(),
      )
    }

  val opdsConfig: Flow<OpdsServerConfig> =
    context.dataStore.data.map { prefs ->
      OpdsServerConfig(
        isEnabled = prefs[Keys.OPDS_ENABLED] ?: false,
        serverName = prefs[Keys.OPDS_NAME] ?: "My OPDS Catalog",
        catalogUrl = prefs[Keys.OPDS_URL] ?: "",
        username = prefs[Keys.OPDS_USER] ?: "",
        password = prefs[Keys.OPDS_PASS] ?: "",
        bearerToken = prefs[Keys.OPDS_TOKEN] ?: "",
      )
    }

  val personalizationSignals: Flow<PersonalizationSignalsSnapshot> =
    context.dataStore.data.map { prefs ->
      PersonalizationSignalsSnapshot(
        bookViews = decodeBookViews(prefs[Keys.BOOK_VIEW_SIGNALS]),
        exploredCategories = decodeCategoryExplores(prefs[Keys.CATEGORY_EXPLORE_SIGNALS]),
        sessionSeed = prefs[Keys.HOME_SESSION_SEED] ?: 0L,
        recentlyShownKeys = prefs[Keys.RECENTLY_SHOWN_BOOK_KEYS] ?: emptySet(),
      )
    }

  suspend fun getCurrentOpdsConfig(): OpdsServerConfig = opdsConfig.first()

  suspend fun getCurrentAppPreferences(): AppPreferences = appPreferences.first()

  suspend fun getCurrentPersonalizationSignals(): PersonalizationSignalsSnapshot = personalizationSignals.first()

  suspend fun updateReaderSettings(transform: (ReaderSettings) -> ReaderSettings) {
    val current = readerSettings.first()
    val updated = transform(current)
    context.dataStore.edit { prefs ->
      prefs[Keys.FONT_SIZE] = updated.fontSizeSp.coerceIn(12f, 48f)
      prefs[Keys.LINE_HEIGHT] = updated.lineHeightMultiplier.coerceIn(1.2f, 2.1f)
      prefs[Keys.READER_MARGIN] = updated.marginDp.coerceIn(8f, 44f)
      prefs[Keys.READER_THEME] = updated.themeMode.name
      prefs[Keys.READER_FONT] = updated.fontChoice.name
      prefs[Keys.FORCE_RTL] = updated.readingDirectionMode == ReadingDirectionMode.RTL || updated.forceRtl
      prefs[Keys.PAGED_MODE] = updated.pageTurnStyle != PageTurnStyle.SCROLL && updated.isPagedMode
      prefs[Keys.BRIGHTNESS] = if (updated.brightnessOverride < 0f) -1f else updated.brightnessOverride.coerceIn(0.05f, 1f)
      prefs[Keys.TEXT_JUSTIFY] = updated.textAlignJustify
      prefs[Keys.PAGE_TURN_STYLE] = updated.pageTurnStyle.name
      prefs[Keys.READING_DIRECTION_MODE] = updated.readingDirectionMode.name
      prefs[Keys.TRANSLATION_DISPLAY_MODE] = updated.translationDisplayMode.name
      prefs[Keys.TRANSLATION_VISIBILITY_MODE] = updated.translationVisibilityMode.name
      prefs[Keys.READER_CUSTOM_BG] = updated.customBgColorHex
      prefs[Keys.READER_CUSTOM_TEXT] = updated.customTextColorHex
    }
  }

  suspend fun updateAppPreferences(transform: (AppPreferences) -> AppPreferences) {
    val current = appPreferences.first()
    val updated = transform(current)
    context.dataStore.edit { prefs ->
      prefs[Keys.APPEARANCE_MODE] = updated.appearanceMode.name
      prefs[Keys.ACCENT_THEME] = updated.accentTheme.name
      val normalizedHex = updated.customAccentColorHex?.trim()?.takeIf { it.startsWith("#") && (it.length == 7 || it.length == 9) }
      if (normalizedHex == null) {
        prefs.remove(Keys.CUSTOM_ACCENT_COLOR_HEX)
      } else {
        prefs[Keys.CUSTOM_ACCENT_COLOR_HEX] = normalizedHex.uppercase()
      }
      prefs[Keys.APP_LANGUAGE] = updated.appLanguage.name
      prefs[Keys.APP_FONT] = updated.appFontChoice.name
      prefs[Keys.WALLPAPER_PRESET] = updated.wallpaperPreset.name
      if (updated.customWallpaperPath.isNullOrBlank()) {
        prefs.remove(Keys.CUSTOM_WALLPAPER_PATH)
      } else {
        prefs[Keys.CUSTOM_WALLPAPER_PATH] = updated.customWallpaperPath
      }
      prefs[Keys.PROFILE_NAME] = updated.profileName.trim().ifBlank { "Reader" }
      if (updated.profileAvatarPath.isNullOrBlank()) {
        prefs.remove(Keys.PROFILE_AVATAR_PATH)
      } else {
        prefs[Keys.PROFILE_AVATAR_PATH] = updated.profileAvatarPath
      }
      if (updated.selectedLocalAiModelId.isNullOrBlank()) {
        prefs.remove(Keys.SELECTED_LOCAL_AI_MODEL_ID)
      } else {
        prefs[Keys.SELECTED_LOCAL_AI_MODEL_ID] = updated.selectedLocalAiModelId
      }
      prefs[Keys.CACHE_TTL_MINUTES] = updated.searchCacheTtlMinutes.coerceIn(5, 10080)
      prefs[Keys.DAILY_GOAL_MINUTES] = updated.dailyGoalMinutes.coerceIn(5, 600)
      prefs[Keys.DAILY_GOAL_PAGES] = updated.dailyGoalPages.coerceIn(1, 500)
      prefs[Keys.MONTHLY_GOAL_BOOKS] = updated.monthlyGoalBooks.coerceIn(1, 50)
      prefs[Keys.PREFERRED_CATEGORIES] = updated.preferredCategories
      prefs[Keys.CLOUD_SYNC_ENABLED] = updated.cloudSyncEnabled
      prefs[Keys.LAST_CLOUD_SYNC_AT] = updated.lastCloudSyncAt
      prefs[Keys.TRANSLATION_TARGET_LANG] = updated.translationTargetLangCode
      prefs[Keys.DISABLED_PROVIDER_IDS] = updated.disabledProviderIds
      prefs[Keys.LAST_HOME_DISCOVERY_AT] = updated.lastHomeDiscoveryAt
      prefs[Keys.ISLAMIC_FILTER_MODE] = updated.islamicFilterMode.name
      prefs[Keys.RESTRICTED_CATEGORIES] =
        if (updated.enabledRestrictedCategories.isEmpty()) setOf(NONE_SENTINEL)
        else updated.enabledRestrictedCategories.map { it.name }.toSet()
      prefs[Keys.CUSTOM_RESTRICTED_TOPICS] = updated.customRestrictedTopics
      prefs[Keys.APPROVED_RESTRICTED_BOOK_IDS] = updated.approvedRestrictedBookIds
    }
  }

  suspend fun setProviderEnabled(providerId: String, enabled: Boolean) {
    updateAppPreferences { current ->
      val next =
        if (enabled) current.disabledProviderIds - providerId
        else current.disabledProviderIds + providerId
      current.copy(disabledProviderIds = next)
    }
  }

  suspend fun setProvidersEnabled(providerIds: Set<String>, enabled: Boolean) {
    updateAppPreferences { current ->
      val next =
        if (enabled) current.disabledProviderIds - providerIds
        else current.disabledProviderIds + providerIds
      current.copy(disabledProviderIds = next)
    }
  }

  suspend fun setDisabledProviders(disabledIds: Set<String>) {
    updateAppPreferences { it.copy(disabledProviderIds = disabledIds) }
  }

  suspend fun enableAllProviders() {
    updateAppPreferences { it.copy(disabledProviderIds = emptySet()) }
  }

  suspend fun setSelectedLocalAiModelId(modelId: String?) {
    updateAppPreferences { it.copy(selectedLocalAiModelId = modelId) }
  }

  suspend fun savePersonalizationBundle(
    updatedApp: AppPreferences,
    updatedReader: ReaderSettings,
  ) {
    updateAppPreferences { updatedApp }
    updateReaderSettings { updatedReader }
  }

  suspend fun restoreDefaultAppTheme() {
    val defaultApp = AppPreferences()
    context.dataStore.edit { prefs ->
      prefs[Keys.APPEARANCE_MODE] = defaultApp.appearanceMode.name
      prefs[Keys.ACCENT_THEME] = defaultApp.accentTheme.name
      prefs[Keys.APP_FONT] = defaultApp.appFontChoice.name
      prefs[Keys.WALLPAPER_PRESET] = defaultApp.wallpaperPreset.name
      prefs.remove(Keys.CUSTOM_WALLPAPER_PATH)
      prefs.remove(Keys.CUSTOM_ACCENT_COLOR_HEX)
    }
  }

  suspend fun restoreDefaultAppearanceAndReaderSettings() {
    val defaultApp = AppPreferences()
    val defaultReader = ReaderSettings()
    context.dataStore.edit { prefs ->
      prefs[Keys.APPEARANCE_MODE] = defaultApp.appearanceMode.name
      prefs[Keys.ACCENT_THEME] = defaultApp.accentTheme.name
      prefs[Keys.APP_FONT] = defaultApp.appFontChoice.name
      prefs[Keys.WALLPAPER_PRESET] = defaultApp.wallpaperPreset.name
      prefs.remove(Keys.CUSTOM_WALLPAPER_PATH)
      prefs.remove(Keys.CUSTOM_ACCENT_COLOR_HEX)

      prefs[Keys.FONT_SIZE] = defaultReader.fontSizeSp
      prefs[Keys.LINE_HEIGHT] = defaultReader.lineHeightMultiplier
      prefs[Keys.READER_MARGIN] = defaultReader.marginDp
      prefs[Keys.READER_THEME] = defaultReader.themeMode.name
      prefs[Keys.READER_FONT] = defaultReader.fontChoice.name
      prefs[Keys.READER_CUSTOM_BG] = defaultReader.customBgColorHex
      prefs[Keys.READER_CUSTOM_TEXT] = defaultReader.customTextColorHex
    }
  }

  suspend fun resetPersonalizationPreferences() {
    context.dataStore.edit { prefs ->
      prefs.remove(Keys.PREFERRED_CATEGORIES)
      prefs.remove(Keys.BOOK_VIEW_SIGNALS)
      prefs.remove(Keys.CATEGORY_EXPLORE_SIGNALS)
      prefs.remove(Keys.HOME_SESSION_SEED)
      prefs.remove(Keys.RECENTLY_SHOWN_BOOK_KEYS)
    }
  }

  suspend fun saveOpdsConfig(config: OpdsServerConfig) {
    context.dataStore.edit { prefs ->
      prefs[Keys.OPDS_ENABLED] = config.isEnabled
      prefs[Keys.OPDS_NAME] = config.serverName
      prefs[Keys.OPDS_URL] = config.catalogUrl
      prefs[Keys.OPDS_USER] = config.username
      prefs[Keys.OPDS_PASS] = config.password
      prefs[Keys.OPDS_TOKEN] = config.bearerToken
    }
  }

  suspend fun updateImageZoomSettings(transform: (ReaderImageZoomSettings) -> ReaderImageZoomSettings) {
    context.dataStore.edit { prefs ->
      val current = mapImageZoomSettings(prefs)
      val updated = transform(current)
      val safeMax = updated.maxZoomScale.coerceIn(2.0f, 8.0f)
      val safeDoubleTap = updated.doubleTapZoomScale.coerceIn(1.5f, safeMax)
      val safeRot = ((updated.rotationDegrees % 360) + 360) % 360
      val snappedRot =
        when {
          safeRot in 45..134 -> 90
          safeRot in 135..224 -> 180
          safeRot in 225..314 -> 270
          else -> 0
        }
      prefs[Keys.PDF_IMAGE_FIT_MODE] = updated.fitMode.name
      prefs[Keys.PDF_IMAGE_MAX_ZOOM] = safeMax
      prefs[Keys.PDF_IMAGE_DOUBLE_TAP_ZOOM] = safeDoubleTap
      prefs[Keys.PDF_IMAGE_ROTATION_DEG] = snappedRot
    }
  }

  suspend fun resetImageZoomSettings() {
    updateImageZoomSettings { ReaderImageZoomSettings() }
  }

  suspend fun getPdfBookZoom(bookId: String, maxZoomCeiling: Float = 8.0f): Float {
    val prefs = context.dataStore.data.first()
    val safeCeiling = maxZoomCeiling.coerceIn(2.0f, 8.0f)
    return (prefs[Keys.pdfZoomKey(bookId)] ?: 1.0f).coerceIn(1.0f, safeCeiling)
  }

  suspend fun savePdfBookZoom(bookId: String, zoomScale: Float, maxZoomCeiling: Float = 8.0f) {
    val safeCeiling = maxZoomCeiling.coerceIn(2.0f, 8.0f)
    val safeZoom = zoomScale.coerceIn(1.0f, safeCeiling)
    context.dataStore.edit { prefs ->
      prefs[Keys.pdfZoomKey(bookId)] = safeZoom
    }
  }

  suspend fun updateLastHomeDiscoveryAt(timestampMs: Long) {
    context.dataStore.edit { prefs ->
      prefs[Keys.LAST_HOME_DISCOVERY_AT] = timestampMs
    }
  }

  suspend fun setIslamicFilterMode(mode: IslamicFilterMode) {
    updateAppPreferences { it.copy(islamicFilterMode = mode) }
  }

  suspend fun setRestrictedCategoryEnabled(
    category: RestrictedContentCategory,
    enabled: Boolean,
  ) {
    updateAppPreferences { current ->
      val next =
        if (enabled) current.enabledRestrictedCategories + category
        else current.enabledRestrictedCategories - category
      current.copy(enabledRestrictedCategories = next)
    }
  }

  suspend fun addCustomRestrictedTopic(topic: String) {
    val clean = topic.trim()
    if (clean.length < 2) return
    updateAppPreferences { current ->
      if (current.customRestrictedTopics.any { it.equals(clean, ignoreCase = true) }) current
      else current.copy(customRestrictedTopics = current.customRestrictedTopics + clean)
    }
  }

  suspend fun removeCustomRestrictedTopic(topic: String) {
    updateAppPreferences { current ->
      current.copy(
        customRestrictedTopics = current.customRestrictedTopics.filterNot { it.equals(topic, ignoreCase = true) }.toSet(),
      )
    }
  }

  suspend fun setBookFilterOverride(
    bookId: String,
    allowed: Boolean,
  ) {
    updateAppPreferences { current ->
      val next =
        if (allowed) current.approvedRestrictedBookIds + bookId
        else current.approvedRestrictedBookIds - bookId
      current.copy(approvedRestrictedBookIds = next)
    }
  }

  suspend fun clearBookFilterOverrides() {
    updateAppPreferences { it.copy(approvedRestrictedBookIds = emptySet()) }
  }

  suspend fun restoreDefaultIslamicFilter() {
    updateAppPreferences { current ->
      current.copy(
        islamicFilterMode = IslamicFilterMode.SHOW_ALL,
        enabledRestrictedCategories = RestrictedContentCategory.entries.toSet(),
        customRestrictedTopics = emptySet(),
        approvedRestrictedBookIds = emptySet(),
      )
    }
  }

  suspend fun recordBookViewSignal(
    book: BookItem,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    val bookId = sanitizeField(book.id, 100)
    if (bookId.isBlank()) return
    val dedupKey = sanitizeField(book.dedupKey, 120)
    val title = sanitizeField(book.title, 120)
    val authors = sanitizeField(book.authors.joinToString(", "), 120)
    val subjects = sanitizeField(book.subjects.joinToString("|"), 180)
    val language = sanitizeField(book.language, 16).ifBlank { "en" }

    context.dataStore.edit { prefs ->
      val current = decodeBookViews(prefs[Keys.BOOK_VIEW_SIGNALS]).toMutableList()
      val existingIdx = current.indexOfFirst { it.bookId == bookId || (dedupKey.isNotBlank() && it.dedupKey == dedupKey) }
      val nextEntry =
        if (existingIdx >= 0) {
          val prev = current.removeAt(existingIdx)
          prev.copy(
            title = title.ifBlank { prev.title },
            authors = authors.ifBlank { prev.authors },
            subjects = subjects.ifBlank { prev.subjects },
            language = language,
            openCount = (prev.openCount + 1).coerceAtMost(500),
            lastOpenedAt = maxOf(prev.lastOpenedAt, nowMs),
          )
        } else {
          BookViewSignal(
            bookId = bookId,
            dedupKey = dedupKey,
            title = title,
            authors = authors,
            subjects = subjects,
            language = language,
            openCount = 1,
            lastOpenedAt = nowMs,
          )
        }
      current.add(0, nextEntry)
      val bounded = current.sortedByDescending { it.lastOpenedAt }.take(MAX_BOOK_VIEW_SIGNALS)
      prefs[Keys.BOOK_VIEW_SIGNALS] = encodeBookViews(bounded)
    }
  }

  suspend fun recordCategoryExploreSignal(
    categoryId: String,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    val cleanId = sanitizeField(categoryId, 48)
    if (cleanId.isBlank()) return
    context.dataStore.edit { prefs ->
      val current = decodeCategoryExplores(prefs[Keys.CATEGORY_EXPLORE_SIGNALS]).toMutableList()
      val existingIdx = current.indexOfFirst { it.categoryId == cleanId }
      val nextEntry =
        if (existingIdx >= 0) {
          val prev = current.removeAt(existingIdx)
          prev.copy(
            count = (prev.count + 1).coerceAtMost(500),
            lastExploredAt = maxOf(prev.lastExploredAt, nowMs),
          )
        } else {
          CategoryExploreSignal(
            categoryId = cleanId,
            count = 1,
            lastExploredAt = nowMs,
          )
        }
      current.add(0, nextEntry)
      val bounded = current.sortedByDescending { it.lastExploredAt }.take(MAX_CATEGORY_SIGNALS)
      prefs[Keys.CATEGORY_EXPLORE_SIGNALS] = encodeCategoryExplores(bounded)
    }
  }

  suspend fun advanceHomeSessionSeed(): Long {
    var nextSeed = 1L
    context.dataStore.edit { prefs ->
      nextSeed = (prefs[Keys.HOME_SESSION_SEED] ?: 0L) + 1L
      prefs[Keys.HOME_SESSION_SEED] = nextSeed
    }
    return nextSeed
  }

  suspend fun updateRecentlyShownBookKeys(keys: Set<String>) {
    val bounded = keys.filter { it.isNotBlank() }.take(MAX_RECENTLY_SHOWN_KEYS).toSet()
    context.dataStore.edit { prefs ->
      prefs[Keys.RECENTLY_SHOWN_BOOK_KEYS] = bounded
    }
  }

  private fun sanitizeField(raw: String, maxLen: Int): String =
    raw.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim().take(maxLen)

  private fun encodeBookViews(items: List<BookViewSignal>): String =
    items.joinToString("\n") { s ->
      listOf(
        s.bookId,
        s.dedupKey,
        s.title,
        s.authors,
        s.subjects,
        s.language,
        s.openCount.toString(),
        s.lastOpenedAt.toString(),
      ).joinToString("\t")
    }

  private fun decodeBookViews(raw: String?): List<BookViewSignal> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
      val parts = line.split('\t')
      if (parts.size < 8) return@mapNotNull null
      val openCount = parts[6].toIntOrNull() ?: 1
      val lastOpenedAt = parts[7].toLongOrNull() ?: 0L
      if (parts[0].isBlank()) return@mapNotNull null
      BookViewSignal(
        bookId = parts[0],
        dedupKey = parts[1],
        title = parts[2],
        authors = parts[3],
        subjects = parts[4],
        language = parts[5].ifBlank { "en" },
        openCount = openCount.coerceAtLeast(1),
        lastOpenedAt = lastOpenedAt,
      )
    }.toList()
  }

  private fun encodeCategoryExplores(items: List<CategoryExploreSignal>): String =
    items.joinToString("\n") { c ->
      "${c.categoryId}\t${c.count}\t${c.lastExploredAt}"
    }

  private fun decodeCategoryExplores(raw: String?): List<CategoryExploreSignal> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
      val parts = line.split('\t')
      if (parts.size < 3 || parts[0].isBlank()) return@mapNotNull null
      CategoryExploreSignal(
        categoryId = parts[0],
        count = (parts[1].toIntOrNull() ?: 1).coerceAtLeast(1),
        lastExploredAt = parts[2].toLongOrNull() ?: 0L,
      )
    }.toList()
  }

  companion object {
    private const val NONE_SENTINEL = "__NONE__"
    private const val MAX_BOOK_VIEW_SIGNALS = 60
    private const val MAX_CATEGORY_SIGNALS = 25
    private const val MAX_RECENTLY_SHOWN_KEYS = 40
  }
}
