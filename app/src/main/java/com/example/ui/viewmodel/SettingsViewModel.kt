package com.example.ui.viewmodel

import android.app.Activity
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.i18n.AppLanguage
import com.example.core.media.ProfilePhotoManager
import com.example.core.model.LibraryCategory
import com.example.core.translation.LanguagePackState
import com.example.data.local.AccentTheme
import com.example.data.local.AppPreferences
import com.example.data.local.AppearanceMode
import com.example.data.local.PageTurnStyle
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderSettings
import com.example.data.local.ReaderThemeMode
import com.example.data.local.ReadingDirectionMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.provider.SourcePreset
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.remote.AuthActionResult
import com.example.data.remote.AuthUserInfo
import com.example.data.repository.CloudSyncState
import com.example.data.repository.StorageUsageInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
  private val container: AppContainer,
) : ViewModel() {

  private val prefs = container.preferencesStore
  private val collectionsRepo = container.collectionsRepository
  private val readerRepo = container.readerRepository
  private val searchRepo = container.searchRepository
  private val translationManager = container.mlKitTranslationManager

  val appPreferences: StateFlow<AppPreferences> =
    prefs.appPreferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

  val availableProviders = searchRepo.getProviders()

  fun toggleProviderEnabled(providerId: String) {
    viewModelScope.launch {
      val currentlyDisabled = providerId in appPreferences.value.disabledProviderIds
      prefs.setProviderEnabled(providerId, enabled = currentlyDisabled)
    }
  }

  fun toggleCategoryProviders(category: LibraryCategory, enabled: Boolean) {
    viewModelScope.launch {
      val ids = availableProviders.filter { it.primaryCategory == category }.map { it.id }.toSet()
      prefs.setProvidersEnabled(ids, enabled = enabled)
    }
  }

  fun applySourcePreset(preset: SourcePreset) {
    viewModelScope.launch {
      val presetIds = VerifiedSourceRegistry.providerIdsForPreset(availableProviders, preset)
      val toDisable = availableProviders.map { it.id }.filter { it !in presetIds }.toSet()
      prefs.setDisabledProviders(toDisable)
    }
  }

  fun enableAllProviders() {
    viewModelScope.launch { prefs.enableAllProviders() }
  }

  fun disableAllProviders() {
    viewModelScope.launch { prefs.setDisabledProviders(availableProviders.map { it.id }.toSet()) }
  }

  val readerSettings: StateFlow<ReaderSettings> =
    prefs.readerSettings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReaderSettings())

  val isOnline: StateFlow<Boolean> = container.connectivityObserver.isOnline

  val translationPacks: StateFlow<List<LanguagePackState>> = translationManager.packStates

  val translationCacheBytes: StateFlow<Long> =
    readerRepo.observeTranslationCacheBytes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

  val translationCacheCount: StateFlow<Int> =
    readerRepo.observeTranslationCacheCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  private val _authUser = MutableStateFlow<AuthUserInfo?>(null)
  val authUser: StateFlow<AuthUserInfo?> = _authUser.asStateFlow()

  private val _syncState = MutableStateFlow(CloudSyncState())
  val syncState: StateFlow<CloudSyncState> = _syncState.asStateFlow()

  private val _storageUsage = MutableStateFlow(StorageUsageInfo(0L, 0L, 0L))
  val storageUsage: StateFlow<StorageUsageInfo> = _storageUsage.asStateFlow()

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  data class ThemePreviewState(
    val accentTheme: AccentTheme,
    val appearanceMode: AppearanceMode,
    val customAccentColorHex: String?,
  )

  private val _liveThemePreview = MutableStateFlow<ThemePreviewState?>(null)
  val liveThemePreview: StateFlow<ThemePreviewState?> = _liveThemePreview.asStateFlow()

  init {
    observeCloudServices()
  }

  private fun observeCloudServices() {
    viewModelScope.launch {
      runCatching {
        container.googleAuthManager.authUserFlow
          .catch { emit(null) }
          .collect { user ->
            _authUser.value = user
            runCatching { container.firestoreSyncRepository.refreshStatusBadge(isOnline.value) }
          }
      }
    }
    viewModelScope.launch {
      runCatching {
        container.firestoreSyncRepository.syncState.collect { state ->
          _syncState.value = state
        }
      }
    }
    viewModelScope.launch {
      runCatching { container.firestoreSyncRepository.refreshStatusBadge(isOnline.value) }
    }
  }

  fun refreshStorageUsage() {
    viewModelScope.launch {
      _storageUsage.value = collectionsRepo.computeStorageUsage()
    }
  }

  fun refreshTranslationPacks() {
    viewModelScope.launch {
      runCatching { translationManager.refreshDownloadedModels() }
    }
  }

  fun downloadTranslationPack(langCode: String) {
    viewModelScope.launch {
      val result = translationManager.downloadLanguagePack(langCode)
      result.onSuccess {
        _statusMessage.value = "Downloaded offline language pack (${langCode.uppercase()})."
      }.onFailure { err ->
        _statusMessage.value = err.localizedMessage ?: "Failed to download language pack."
      }
    }
  }

  fun deleteTranslationPack(langCode: String) {
    viewModelScope.launch {
      val result = translationManager.deleteLanguagePack(langCode)
      result.onSuccess {
        _statusMessage.value = "Removed offline language pack (${langCode.uppercase()})."
      }.onFailure { err ->
        _statusMessage.value = err.localizedMessage ?: "Failed to remove language pack."
      }
    }
  }

  fun setTranslationTargetLang(langCode: String) {
    viewModelScope.launch {
      prefs.updateAppPreferences { it.copy(translationTargetLangCode = langCode.lowercase()) }
    }
  }

  fun signInWithGoogle(activity: Activity) {
    viewModelScope.launch {
      when (val result = runCatching { container.googleAuthManager.signInWithGoogle(activity) }
        .getOrElse { AuthActionResult.Error(it.localizedMessage ?: "Sign-In failed") }) {
        is AuthActionResult.Success -> {
          _authUser.value = result.user
          prefs.updateAppPreferences { it.copy(profileName = result.user.displayName) }
          _statusMessage.value = "Signed in as ${result.user.displayName}."
          syncNow()
        }
        AuthActionResult.Cancelled -> Unit
        is AuthActionResult.Error -> {
          _statusMessage.value = result.message
        }
      }
    }
  }

  fun signOut() {
    viewModelScope.launch {
      runCatching { container.googleAuthManager.signOut() }
      _authUser.value = null
      runCatching { container.firestoreSyncRepository.refreshStatusBadge(isOnline.value) }
      _statusMessage.value = "Signed out. Local books and offline reading remain available."
    }
  }

  fun syncNow() {
    viewModelScope.launch {
      val result =
        runCatching { container.firestoreSyncRepository.syncAll(isOnline = isOnline.value) }
          .getOrElse { Result.failure(it) }
      result.onSuccess { count ->
        _statusMessage.value = "Cloud sync complete ($count items synced)."
      }.onFailure { err ->
        _statusMessage.value = err.localizedMessage ?: "Cloud sync could not complete."
      }
    }
  }

  fun setCloudSyncEnabled(enabled: Boolean) {
    viewModelScope.launch {
      prefs.updateAppPreferences { it.copy(cloudSyncEnabled = enabled) }
      runCatching { container.firestoreSyncRepository.refreshStatusBadge(isOnline.value) }
    }
  }

  fun setAppearanceMode(mode: AppearanceMode) {
    viewModelScope.launch { prefs.updateAppPreferences { it.copy(appearanceMode = mode) } }
  }

  fun setAccentTheme(accent: AccentTheme) {
    viewModelScope.launch { prefs.updateAppPreferences { it.copy(accentTheme = accent) } }
  }

  fun startThemePreview(
    accent: AccentTheme,
    appearanceMode: AppearanceMode = if (accent.defaultDark) AppearanceMode.DARK else AppearanceMode.LIGHT,
    customHex: String? = _liveThemePreview.value?.customAccentColorHex ?: appPreferences.value.customAccentColorHex,
  ) {
    _liveThemePreview.value =
      ThemePreviewState(
        accentTheme = accent,
        appearanceMode = appearanceMode,
        customAccentColorHex = customHex,
      )
  }

  fun setPreviewAppearanceMode(mode: AppearanceMode) {
    val active = _liveThemePreview.value
    if (active != null) {
      _liveThemePreview.value = active.copy(appearanceMode = mode)
    } else {
      setAppearanceMode(mode)
    }
  }

  fun setPreviewCustomAccentHex(hex: String?) {
    val normalized = hex?.trim()?.takeIf { it.isNotBlank() }?.uppercase()
    val current = _liveThemePreview.value
    _liveThemePreview.value =
      (current
        ?: ThemePreviewState(
          accentTheme = appPreferences.value.accentTheme,
          appearanceMode = appPreferences.value.appearanceMode,
          customAccentColorHex = appPreferences.value.customAccentColorHex,
        )).copy(customAccentColorHex = normalized)
  }

  fun cancelThemePreview() {
    _liveThemePreview.value = null
  }

  fun applyThemeNow(
    accent: AccentTheme,
    appearanceMode: AppearanceMode = if (accent.defaultDark) AppearanceMode.DARK else AppearanceMode.LIGHT,
    customHex: String? = _liveThemePreview.value?.customAccentColorHex ?: appPreferences.value.customAccentColorHex,
    appliedMessage: String? = null,
  ) {
    _liveThemePreview.value = null
    viewModelScope.launch {
      prefs.updateAppPreferences {
        it.copy(
          accentTheme = accent,
          appearanceMode = appearanceMode,
          customAccentColorHex = customHex,
        )
      }
      if (!appliedMessage.isNullOrBlank()) {
        _statusMessage.value = appliedMessage
      }
    }
  }

  fun applyCurrentThemePreview(appliedMessage: String? = null) {
    val preview = _liveThemePreview.value ?: return
    applyThemeNow(
      accent = preview.accentTheme,
      appearanceMode = preview.appearanceMode,
      customHex = preview.customAccentColorHex,
      appliedMessage = appliedMessage,
    )
  }

  fun setCustomAccentColor(hex: String?) {
    val normalized = hex?.trim()?.takeIf { it.isNotBlank() }?.uppercase()
    _liveThemePreview.value = _liveThemePreview.value?.copy(customAccentColorHex = normalized)
    viewModelScope.launch {
      prefs.updateAppPreferences { it.copy(customAccentColorHex = normalized) }
    }
  }

  fun restoreDefaultAppTheme(restoredMessage: String? = null) {
    _liveThemePreview.value = null
    viewModelScope.launch {
      prefs.restoreDefaultAppTheme()
      if (!restoredMessage.isNullOrBlank()) {
        _statusMessage.value = restoredMessage
      }
    }
  }

  fun setAppLanguage(language: AppLanguage) {
    viewModelScope.launch { prefs.updateAppPreferences { it.copy(appLanguage = language) } }
  }

  fun setProfileName(name: String) {
    viewModelScope.launch { prefs.updateAppPreferences { it.copy(profileName = name) } }
  }

  fun saveProfilePhoto(
    sourceUri: Uri,
    zoom: Float,
    offsetNormX: Float,
    offsetNormY: Float,
    successMessage: String,
  ) {
    viewModelScope.launch {
      val currentPath = prefs.getCurrentAppPreferences().profileAvatarPath
      val result =
        ProfilePhotoManager.cropAndSaveAvatar(
          context = container.appContext,
          sourceUri = sourceUri,
          zoom = zoom,
          offsetNormX = offsetNormX,
          offsetNormY = offsetNormY,
          previousPath = currentPath,
        )
      result.onSuccess { newPath ->
        prefs.updateAppPreferences { it.copy(profileAvatarPath = newPath) }
        _statusMessage.value = successMessage
      }.onFailure { err ->
        _statusMessage.value = err.localizedMessage ?: "Failed to update profile photo."
      }
    }
  }

  fun removeProfilePhoto(removedMessage: String) {
    viewModelScope.launch {
      val currentPath = prefs.getCurrentAppPreferences().profileAvatarPath
      ProfilePhotoManager.deleteSavedAvatar(container.appContext, currentPath)
      prefs.updateAppPreferences { it.copy(profileAvatarPath = null) }
      _statusMessage.value = removedMessage
    }
  }

  fun setCacheTtlMinutes(minutes: Int) {
    viewModelScope.launch {
      prefs.updateAppPreferences { it.copy(searchCacheTtlMinutes = minutes) }
      _statusMessage.value = "Search cache expiration set to ${minutes}m."
    }
  }

  fun updateDefaultFontSize(sizeSp: Float) {
    viewModelScope.launch { prefs.updateReaderSettings { it.copy(fontSizeSp = sizeSp) } }
  }

  fun updateDefaultFont(font: ReaderFontChoice) {
    viewModelScope.launch { prefs.updateReaderSettings { it.copy(fontChoice = font) } }
  }

  fun updateDefaultReaderTheme(theme: ReaderThemeMode) {
    viewModelScope.launch { prefs.updateReaderSettings { it.copy(themeMode = theme) } }
  }

  fun updateDefaultLineSpacing(mult: Float) {
    viewModelScope.launch { prefs.updateReaderSettings { it.copy(lineHeightMultiplier = mult) } }
  }

  fun updateDefaultMargins(marginDp: Float) {
    viewModelScope.launch { prefs.updateReaderSettings { it.copy(marginDp = marginDp) } }
  }

  fun toggleDefaultForceRtl() {
    viewModelScope.launch {
      prefs.updateReaderSettings {
        val nextRtl = !it.forceRtl
        it.copy(
          forceRtl = nextRtl,
          readingDirectionMode = if (nextRtl) ReadingDirectionMode.RTL else ReadingDirectionMode.AUTO,
        )
      }
    }
  }

  fun toggleDefaultPagedMode() {
    viewModelScope.launch {
      prefs.updateReaderSettings {
        val nextPaged = !it.isPagedMode
        it.copy(
          isPagedMode = nextPaged,
          pageTurnStyle = if (nextPaged) PageTurnStyle.CURL else PageTurnStyle.SCROLL,
        )
      }
    }
  }

  fun setDefaultPageTurnStyle(style: PageTurnStyle) {
    viewModelScope.launch {
      prefs.updateReaderSettings {
        it.copy(
          pageTurnStyle = style,
          isPagedMode = style != PageTurnStyle.SCROLL,
        )
      }
    }
  }

  fun setDefaultReadingDirection(mode: ReadingDirectionMode) {
    viewModelScope.launch {
      prefs.updateReaderSettings {
        it.copy(
          readingDirectionMode = mode,
          forceRtl = mode == ReadingDirectionMode.RTL,
        )
      }
    }
  }

  fun setDefaultTranslationDisplayMode(mode: TranslationDisplayMode) {
    viewModelScope.launch { prefs.updateReaderSettings { it.copy(translationDisplayMode = mode) } }
  }

  fun clearAllTranslationCache() {
    viewModelScope.launch {
      readerRepo.clearAllTranslationCache()
      refreshStorageUsage()
      _statusMessage.value = "Offline cached translations cleared."
    }
  }

  fun clearSearchCache() {
    viewModelScope.launch {
      searchRepo.clearInMemoryCaches()
      collectionsRepo.clearSearchCache()
      refreshStorageUsage()
      _statusMessage.value = "Temporary cache cleared."
    }
  }

  fun clearSearchHistory() {
    viewModelScope.launch {
      collectionsRepo.clearSearchHistory()
      _statusMessage.value = "Search history cleared."
    }
  }

  fun resetPersonalizationData() {
    viewModelScope.launch {
      collectionsRepo.resetPersonalizationData()
      _statusMessage.value = "Personalization signals & dismissed items reset."
    }
  }

  fun exportAnnotations(destUri: Uri) {
    viewModelScope.launch {
      val result = collectionsRepo.exportAnnotationsToUri(destUri)
      _statusMessage.value =
        result.fold(
          onSuccess = { count -> "Exported $count bookmarks & highlights." },
          onFailure = { err -> "Export failed: ${err.localizedMessage ?: "I/O error"}" },
        )
    }
  }

  fun clearMessage() {
    _statusMessage.value = null
  }

  class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      SettingsViewModel(container) as T
  }
}
