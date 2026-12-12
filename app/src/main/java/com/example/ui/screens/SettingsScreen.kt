package com.example.ui.screens

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.filter.IslamicFilterMode
import com.example.core.filter.RestrictedContentCategory
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.translation.LanguagePackStatus
import com.example.data.local.AccentTheme
import com.example.data.local.AppearanceMode
import com.example.data.local.PageTurnStyle
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderThemeMode
import com.example.data.local.ReadingDirectionMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.SyncStatusBadge
import com.example.ui.components.FilteredBooksReviewDialog
import com.example.ui.components.ManageSourcesDialog
import com.example.ui.components.ProfilePhotoCropDialog
import com.example.ui.components.UserProfileAvatar
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import com.example.ui.viewmodel.SettingsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  viewModel: SettingsViewModel,
  onOpenDownloads: () -> Unit,
  onOpenDashboard: () -> Unit,
  onOpenExternalUrl: (String) -> Unit,
  onOpenTranslationLanguages: () -> Unit = {},
  onOpenThemeGallery: () -> Unit = {},
  onOpenAbout: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val appPrefs by viewModel.appPreferences.collectAsStateWithLifecycle()
  val readerSettings by viewModel.readerSettings.collectAsStateWithLifecycle()
  val storageUsage by viewModel.storageUsage.collectAsStateWithLifecycle()
  val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
  val authUser by viewModel.authUser.collectAsStateWithLifecycle()
  val syncState by viewModel.syncState.collectAsStateWithLifecycle()
  val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
  val translationPacks by viewModel.translationPacks.collectAsStateWithLifecycle()
  val translationCacheBytes by viewModel.translationCacheBytes.collectAsStateWithLifecycle()
  val translationCacheCount by viewModel.translationCacheCount.collectAsStateWithLifecycle()
  val filteredBookCandidates by viewModel.filteredBookCandidates.collectAsStateWithLifecycle()

  androidx.compose.runtime.LaunchedEffect(Unit) {
    viewModel.ensureCloudServicesObserved()
    viewModel.refreshStorageUsage()
  }

  val context = LocalContext.current
  val downloadedPackCount = translationPacks.count { it.status == LanguagePackStatus.DOWNLOADED }
  val installedPackMb =
    translationPacks.filter { it.status == LanguagePackStatus.DOWNLOADED }.sumOf { it.option.estimatedSizeMb }

  var showNameDialog by remember { mutableStateOf(false) }
  var showLicensesDialog by remember { mutableStateOf(false) }
  var confirmClearHistory by remember { mutableStateOf(false) }
  var confirmResetPersonalization by remember { mutableStateOf(false) }
  var showManageSources by remember { mutableStateOf(false) }
  var showReviewFilteredDialog by remember { mutableStateOf(false) }
  var customTopicInput by remember { mutableStateOf("") }
  var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
  val totalSourcesCount = VerifiedSourceRegistry.TOTAL_SOURCE_COUNT
  val enabledSourcesCount =
    remember(appPrefs.disabledProviderIds) {
      (totalSourcesCount - appPrefs.disabledProviderIds.size).coerceAtLeast(0)
    }

  val photoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        pendingCropUri = uri
      }
    }

  val exportLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
      if (uri != null) {
        viewModel.exportAnnotations(uri)
      }
    }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).testTag("settings_screen"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Text(strings.settingsTitle, style = MaterialTheme.typography.headlineMedium)
      }

      statusMessage?.let { msg ->
        item {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
              TextButton(onClick = viewModel::clearMessage) { Text(strings.close) }
            }
          }
        }
      }

      // Reader Profile & Shortcuts Card
      item {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              UserProfileAvatar(
                avatarPath = appPrefs.profileAvatarPath,
                displayName = authUser?.displayName ?: appPrefs.profileName,
                size = 62.dp,
                showCameraBadge = true,
                onClick = {
                  photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                  )
                },
                modifier = Modifier.testTag("settings_profile_avatar"),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(authUser?.displayName ?: appPrefs.profileName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                  text = authUser?.email ?: strings.localReaderProfile,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              OutlinedButton(onClick = { showNameDialog = true }, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text(strings.editLabel)
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = {
                  photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                  )
                },
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("settings_change_photo_btn"),
              ) {
                Text(strings.changePhotoLabel, maxLines = 1)
              }
              if (!appPrefs.profileAvatarPath.isNullOrBlank()) {
                TextButton(
                  onClick = { viewModel.removeProfilePhoto(strings.photoRemovedMsg) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_remove_photo_btn"),
                ) {
                  Text(strings.removePhotoLabel, maxLines = 1)
                }
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = onOpenDashboard,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("settings_open_dashboard_btn"),
              ) {
                Text(strings.dashboardTitle, maxLines = 1)
              }
              OutlinedButton(
                onClick = onOpenDownloads,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("settings_open_downloads_btn"),
              ) {
                Icon(Icons.Filled.DownloadForOffline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.tabDownloads, maxLines = 1)
              }
            }
          }
        }
      }

      // Cloud Sync & Google Account Card
      item {
        SettingsSectionCard(title = strings.cloudSyncTitle) {
          val badgeColor =
            when (syncState.status) {
              SyncStatusBadge.SYNCED -> StatusOnline
              SyncStatusBadge.OFFLINE_QUEUED, SyncStatusBadge.SYNCING -> StatusWarning
              SyncStatusBadge.ERROR -> MaterialTheme.colorScheme.error
              else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(
                imageVector = if (syncState.status == SyncStatusBadge.SYNCED) Icons.Filled.CloudDone else Icons.Filled.CloudSync,
                contentDescription = null,
                tint = badgeColor,
              )
              Text(
                text = strings.syncStatusLabel(syncState.status),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = badgeColor,
              )
            }
            if (syncState.pendingOpsCount > 0) {
              Text(
                text = strings.pendingOpsFormat.format(syncState.pendingOpsCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
          }

          if (syncState.lastSyncAtMs > 0L) {
            val formatted = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(syncState.lastSyncAtMs))
            Text(
              text = strings.lastSyncedFormat.format(formatted, syncState.syncedBooksCount),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          if (authUser == null) {
            Text(
              text = strings.googleSyncBenefit,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
              onClick = { (context as? Activity)?.let { viewModel.signInWithGoogle(it) } },
              enabled = isOnline,
              modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("settings_google_signin_btn"),
            ) {
              Text(strings.signInGoogle)
            }
          } else {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(strings.autoCloudSync, style = MaterialTheme.typography.bodyMedium)
              Switch(
                checked = appPrefs.cloudSyncEnabled,
                onCheckedChange = viewModel::setCloudSyncEnabled,
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = viewModel::syncNow,
                enabled = isOnline && appPrefs.cloudSyncEnabled,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("settings_sync_now_btn"),
              ) {
                Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.syncNow)
              }
              OutlinedButton(
                onClick = viewModel::signOut,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_signout_btn"),
              ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.signOut)
              }
            }
          }
          if (!isOnline) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Filled.CloudOff, contentDescription = null, modifier = Modifier.size(15.dp))
              Text(strings.offlineSyncQueueHint, style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }

      // Offline Multilingual Translation Card
      item {
        SettingsSectionCard(title = strings.offlineLanguagesTitle) {
          Text(
            text = strings.translationPackSummaryFormat.format(
              strings.offlineTranslationSubtitle,
              downloadedPackCount,
              installedPackMb,
              appPrefs.translationTargetLangCode.uppercase(),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = strings.cachedTranslationsFormat.format(translationCacheCount, formatBytesSettings(translationCacheBytes)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(strings.defaultTranslationDisplay, style = MaterialTheme.typography.labelMedium)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            TranslationDisplayMode.entries.forEach { mode ->
              FilterChip(
                selected = readerSettings.translationDisplayMode == mode,
                onClick = { viewModel.setDefaultTranslationDisplayMode(mode) },
                label = { Text(strings.translationDisplayLabel(mode)) },
              )
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = onOpenTranslationLanguages,
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("settings_open_translation_languages_btn"),
            ) {
              Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text(strings.offlineLanguagesTitle)
            }
            OutlinedButton(
              onClick = viewModel::clearAllTranslationCache,
              enabled = translationCacheCount > 0,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_clear_translation_cache_btn"),
            ) {
              Text(strings.clearShortCache)
            }
          }
        }
      }

      // Appearance
      item {
        SettingsSectionCard(title = strings.appearanceSection) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = strings.accentTitle(appPrefs.accentTheme),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
              )
              if (!appPrefs.customAccentColorHex.isNullOrBlank()) {
                Text(
                  text = "${strings.customAccentTitle}: ${appPrefs.customAccentColorHex}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
            TextButton(
              onClick = { viewModel.restoreDefaultAppTheme(strings.appThemeDefaultsRestoredMsg) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_restore_theme_btn"),
            ) {
              Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(strings.restoreDefaultsLabel, maxLines = 1)
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppearanceMode.entries.forEach { mode ->
              val label =
                when (mode) {
                  AppearanceMode.SYSTEM -> strings.themeSystem
                  AppearanceMode.LIGHT -> strings.themeLight
                  AppearanceMode.DARK -> strings.themeDark
                }
              FilterChip(
                selected = appPrefs.appearanceMode == mode,
                onClick = { viewModel.setAppearanceMode(mode) },
                label = { Text(label) },
                modifier = Modifier.testTag("theme_${mode.name.lowercase()}"),
              )
            }
          }
          Spacer(Modifier.height(6.dp))
          Text(strings.accentColor, style = MaterialTheme.typography.labelLarge)
          Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AccentTheme.entries.forEach { accent ->
              val swatch = com.example.ui.theme.accentPreviewSwatchColor(accent)
              val selected = appPrefs.accentTheme == accent
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable { viewModel.setAccentTheme(accent) },
              ) {
                Box(
                  modifier =
                    Modifier
                      .size(38.dp)
                      .clip(CircleShape)
                      .background(swatch)
                      .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                        shape = CircleShape,
                      ),
                )
                Spacer(Modifier.height(4.dp))
                Text(strings.accentShortLabel(accent), style = MaterialTheme.typography.labelSmall)
              }
            }
          }
          Button(
            onClick = onOpenThemeGallery,
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("settings_open_theme_gallery_btn"),
          ) {
            Icon(Icons.Filled.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.openThemeGalleryCta.format(AccentTheme.entries.size), maxLines = 1)
          }
        }
      }

      // Interface Language (AR / EN / FR)
      item {
        SettingsSectionCard(title = strings.languageSection) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLanguage.entries.forEach { lang ->
              FilterChip(
                selected = appPrefs.appLanguage == lang,
                onClick = { viewModel.setAppLanguage(lang) },
                label = { Text(lang.nativeLabel) },
                modifier = Modifier.testTag("lang_${lang.code}"),
              )
            }
          }
        }
      }

      // Reading Defaults
      item {
        SettingsSectionCard(title = strings.readingPrefsSection) {
          Text("${strings.fontSizeLabel}: ${readerSettings.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.bodySmall)
          Slider(
            value = readerSettings.fontSizeSp,
            onValueChange = viewModel::updateDefaultFontSize,
            valueRange = 12f..48f,
          )
          Text("${strings.lineSpacingLabel}: ${String.format(Locale.US, "%.2fx", readerSettings.lineHeightMultiplier)}", style = MaterialTheme.typography.bodySmall)
          Slider(
            value = readerSettings.lineHeightMultiplier,
            onValueChange = viewModel::updateDefaultLineSpacing,
            valueRange = 1.2f..2.1f,
          )
          Text("${strings.marginsLabel}: ${readerSettings.marginDp.toInt()} dp", style = MaterialTheme.typography.bodySmall)
          Slider(
            value = readerSettings.marginDp,
            onValueChange = viewModel::updateDefaultMargins,
            valueRange = 8f..44f,
          )
          Text(strings.defaultFontLabel, style = MaterialTheme.typography.labelMedium)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ReaderFontChoice.entries.forEach { font ->
              FilterChip(
                selected = readerSettings.fontChoice == font,
                onClick = { viewModel.updateDefaultFont(font) },
                label = { Text(strings.readerFontLabel(font)) },
              )
            }
          }
          Text(strings.defaultBackgroundLabel, style = MaterialTheme.typography.labelMedium)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ReaderThemeMode.entries.forEach { mode ->
              FilterChip(
                selected = readerSettings.themeMode == mode,
                onClick = { viewModel.updateDefaultReaderTheme(mode) },
                label = { Text(strings.readerThemeLabel(mode)) },
              )
            }
          }
          Text(strings.defaultPageTurnLabel, style = MaterialTheme.typography.labelMedium)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            PageTurnStyle.entries.forEach { style ->
              FilterChip(
                selected = readerSettings.pageTurnStyle == style,
                onClick = { viewModel.setDefaultPageTurnStyle(style) },
                label = { Text(strings.pageTurnStyleLabel(style)) },
              )
            }
          }
          Text(strings.defaultReadingDirectionLabel, style = MaterialTheme.typography.labelMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReadingDirectionMode.entries.forEach { dir ->
              FilterChip(
                selected = readerSettings.readingDirectionMode == dir,
                onClick = { viewModel.setDefaultReadingDirection(dir) },
                label = { Text(strings.readingDirectionLabel(dir)) },
              )
            }
          }
        }
      }

      // Storage & Cache
      item {
        SettingsSectionCard(title = strings.storageSection) {
          Text(
            text = strings.storageBreakdownFormat.format(
              formatBytesSettings(storageUsage.booksBytes),
              formatBytesSettings(storageUsage.coversBytes),
              formatBytesSettings(storageUsage.cacheDbBytes),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(strings.cacheExpiration, style = MaterialTheme.typography.labelMedium)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf(15 to "15m", 60 to "1h", 720 to "12h", 1440 to "24h").forEach { (mins, label) ->
              FilterChip(
                selected = appPrefs.searchCacheTtlMinutes == mins,
                onClick = { viewModel.setCacheTtlMinutes(mins) },
                label = { Text(label) },
              )
            }
          }
          OutlinedButton(
            onClick = viewModel::clearSearchCache,
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(strings.clearCache, maxLines = 1)
          }
          HorizontalDivider()
          Text(
            text = "${strings.manageSources}: $enabledSourcesCount / $totalSourcesCount",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedButton(
            onClick = { showManageSources = true },
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("settings_manage_sources_btn"),
          ) {
            Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("${strings.manageSources} ($enabledSourcesCount/$totalSourcesCount)", maxLines = 1)
          }
        }
      }

      // Islamic Content Filtering & Restricted Books (100% Local & Private)
      item {
        SettingsSectionCard(
          title = strings.islamicFilterSectionTitle,
          modifier = Modifier.testTag("settings_islamic_filter_section"),
        ) {
          Text(
            text = strings.islamicFilterPrivacySubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(strings.islamicFilterModeLabel, style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            IslamicFilterMode.entries.forEach { mode ->
              FilterChip(
                selected = appPrefs.islamicFilterMode == mode,
                onClick = { viewModel.setIslamicFilterMode(mode) },
                label = { Text(strings.islamicFilterModeLabelFor(mode), maxLines = 1) },
                modifier = Modifier.testTag("islamic_filter_mode_${mode.name.lowercase()}"),
              )
            }
          }

          HorizontalDivider()
          Text(strings.islamicFilterCategoriesTitle, style = MaterialTheme.typography.labelLarge)
          RestrictedContentCategory.entries.forEach { category ->
            val enabled = category in appPrefs.enabledRestrictedCategories
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = strings.restrictedCategoryLabel(category),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
              )
              Switch(
                checked = enabled,
                onCheckedChange = { viewModel.toggleRestrictedCategory(category, it) },
                modifier = Modifier.testTag("islamic_cat_${category.name.lowercase()}"),
              )
            }
          }

          HorizontalDivider()
          Text(strings.customRestrictedTopicsTitle, style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = customTopicInput,
              onValueChange = { customTopicInput = it },
              label = { Text(strings.customRestrictedTopicsHint, maxLines = 1) },
              singleLine = true,
              modifier = Modifier.weight(1f).testTag("custom_topic_input"),
            )
            Button(
              onClick = {
                viewModel.addCustomRestrictedTopic(customTopicInput)
                customTopicInput = ""
              },
              enabled = customTopicInput.trim().length >= 2,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("add_custom_topic_btn"),
            ) {
              Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(strings.addTopicLabel, maxLines = 1)
            }
          }
          if (appPrefs.customRestrictedTopics.isNotEmpty()) {
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              appPrefs.customRestrictedTopics.sorted().forEach { topic ->
                AssistChip(
                  onClick = { viewModel.removeCustomRestrictedTopic(topic) },
                  label = { Text(topic, maxLines = 1) },
                  trailingIcon = {
                    Icon(
                      imageVector = Icons.Filled.Close,
                      contentDescription = strings.delete,
                      modifier = Modifier.size(15.dp),
                    )
                  },
                  modifier = Modifier.testTag("remove_custom_topic_$topic"),
                )
              }
            }
          }

          HorizontalDivider()
          OutlinedButton(
            onClick = { showReviewFilteredDialog = true },
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("review_filtered_books_settings_btn"),
          ) {
            Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("${strings.reviewFilteredBooksLabel} (${filteredBookCandidates.size})", maxLines = 1)
          }
          TextButton(
            onClick = { viewModel.restoreDefaultIslamicFilter(strings.filterDefaultsRestoredMsg) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("restore_islamic_filter_defaults_btn"),
          ) {
            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(strings.restoreFilterDefaultsLabel, maxLines = 1)
          }
        }
      }

      // Privacy & Annotations
      item {
        SettingsSectionCard(title = strings.privacySection) {
          OutlinedButton(
            onClick = { confirmClearHistory = true },
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.clearSearchHistory)
          }
          OutlinedButton(
            onClick = { confirmResetPersonalization = true },
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("reset_personalization_btn"),
          ) {
            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.resetPersonalization)
          }
          Button(
            onClick = { exportLauncher.launch("aynox_annotations.json") },
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.exportAnnotations)
          }
        }
      }

      // About AYNOX-Library
      item {
        SettingsSectionCard(title = strings.aboutSection) {
          Text(
            text =
              String.format(
                Locale.US,
                strings.aboutVersionBuildFormat,
                com.example.BuildConfig.VERSION_NAME,
                com.example.BuildConfig.VERSION_CODE,
              ),
            style = MaterialTheme.typography.titleSmall,
          )
          Text(strings.developerBrandLine, style = MaterialTheme.typography.bodySmall)
          Button(
            onClick = onOpenAbout,
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("settings_open_about_btn"),
          ) {
            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.openAboutPage)
          }
          HorizontalDivider()
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { onOpenExternalUrl("https://github.com/AymenXD257") },
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("GitHub: AymenXD257")
            }
            OutlinedButton(
              onClick = { showLicensesDialog = true },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(strings.licensesLabel)
            }
          }
        }
      }
    }
  }

  if (showNameDialog) {
    var nameInput by remember { mutableStateOf(appPrefs.profileName) }
    AlertDialog(
      onDismissRequest = { showNameDialog = false },
      title = { Text(strings.profileNameLabel) },
      text = {
        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          label = { Text(strings.displayNameLabel) },
          singleLine = true,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.setProfileName(nameInput)
            showNameDialog = false
          },
        ) { Text(strings.save) }
      },
      dismissButton = {
        TextButton(onClick = { showNameDialog = false }) { Text(strings.cancel) }
      },
    )
  }

  pendingCropUri?.let { cropUri ->
    ProfilePhotoCropDialog(
      sourceUri = cropUri,
      onDismiss = { pendingCropUri = null },
      onConfirmSave = { scale, offsetXFraction, offsetYFraction ->
        viewModel.saveProfilePhoto(cropUri, scale, offsetXFraction, offsetYFraction, strings.photoUpdatedMsg)
        pendingCropUri = null
      },
    )
  }

  if (confirmClearHistory) {
    AlertDialog(
      onDismissRequest = { confirmClearHistory = false },
      title = { Text(strings.clearSearchHistory) },
      text = { Text(strings.confirmClearSearchHistoryMsg) },
      confirmButton = {
        Button(
          onClick = {
            viewModel.clearSearchHistory()
            confirmClearHistory = false
          },
        ) { Text(strings.delete) }
      },
      dismissButton = {
        TextButton(onClick = { confirmClearHistory = false }) { Text(strings.cancel) }
      },
    )
  }

  if (confirmResetPersonalization) {
    AlertDialog(
      onDismissRequest = { confirmResetPersonalization = false },
      title = { Text(strings.resetPersonalization) },
      text = { Text(strings.confirmResetPersonalizationMsg) },
      confirmButton = {
        Button(
          onClick = {
            viewModel.resetPersonalizationData()
            confirmResetPersonalization = false
          },
        ) { Text(strings.resetAll) }
      },
      dismissButton = {
        TextButton(onClick = { confirmResetPersonalization = false }) { Text(strings.cancel) }
      },
    )
  }

  if (showLicensesDialog) {
    AlertDialog(
      onDismissRequest = { showLicensesDialog = false },
      title = { Text(strings.openSourceAttributionsTitle) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("• Jetpack Compose, Material 3, Room, DataStore, Navigation (Apache 2.0)")
          Text("• Firebase Auth, Firestore, App Check, Firebase AI Logic")
          Text("• Google ML Kit On-Device Translation & Apache PDFBox Android")
          Text("• Project Gutenberg (Gutendex Public Domain Catalog)")
          Text("• Open Library & Internet Archive Open Texts")
          Text("• OpenAlex Open-Access Scholarly Books (CC0)")
          Text("• Google Books Volumes API & Apple Books Search API")
        }
      },
      confirmButton = {
        Button(onClick = { showLicensesDialog = false }) { Text(strings.close) }
      },
    )
  }

  if (showReviewFilteredDialog) {
    FilteredBooksReviewDialog(
      candidates = filteredBookCandidates,
      onToggleOverride = viewModel::setBookFilterOverride,
      onDeleteDownloadedBook = viewModel::deleteDownloadedBookSafe,
      onClearOverrides = viewModel::clearBookFilterOverrides,
      onDismiss = { showReviewFilteredDialog = false },
    )
  }

  if (showManageSources) {
    ManageSourcesDialog(
      providers = viewModel.availableProviders,
      disabledProviderIds = appPrefs.disabledProviderIds,
      onToggleProvider = viewModel::toggleProviderEnabled,
      onEnableAll = viewModel::enableAllProviders,
      onDisableAll = viewModel::disableAllProviders,
      onDismiss = { showManageSources = false },
      onToggleCategory = viewModel::toggleCategoryProviders,
      onApplyPreset = viewModel::applySourcePreset,
    )
  }
}

@Composable
private fun SettingsSectionCard(
  title: String,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      content()
    }
  }
}

private fun formatBytesSettings(bytes: Long): String =
  when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
  }
