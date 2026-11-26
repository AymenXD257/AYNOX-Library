package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.i18n.LocalAynoxStrings
import com.example.data.local.AccentTheme
import com.example.data.local.AppearanceMode
import com.example.ui.theme.isValidHexColor
import com.example.ui.theme.parseHexColorOrDefault
import com.example.ui.theme.themePreviewPaletteFor
import com.example.ui.viewmodel.SettingsViewModel

private val CustomAccentPresets =
  listOf(
    "#7C4DFF",
    "#3B82F6",
    "#10B981",
    "#F59E0B",
    "#EC4899",
    "#EF4444",
    "#14B8A6",
    "#EAB308",
    "#00E5FF",
    "#8B5CF6",
  )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeGalleryScreen(
  viewModel: SettingsViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val appPrefs by viewModel.appPreferences.collectAsStateWithLifecycle()
  val livePreview by viewModel.liveThemePreview.collectAsStateWithLifecycle()
  val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
  val systemDark = isSystemInDarkTheme()

  val effectiveAccent = livePreview?.accentTheme ?: appPrefs.accentTheme
  val effectiveMode = livePreview?.appearanceMode ?: appPrefs.appearanceMode
  val effectiveCustomHex = livePreview?.customAccentColorHex ?: appPrefs.customAccentColorHex

  var hexInput by remember(appPrefs.customAccentColorHex, livePreview?.customAccentColorHex) {
    mutableStateOf(effectiveCustomHex ?: "#7C4DFF")
  }
  val normalizedInput = remember(hexInput) {
    val trimmed = hexInput.trim()
    if (trimmed.startsWith("#")) trimmed.uppercase() else "#${trimmed.uppercase()}"
  }
  val hexValid = remember(normalizedInput) { isValidHexColor(normalizedInput) }

  val handleBack: () -> Unit = {
    viewModel.cancelThemePreview()
    onBack()
  }

  BackHandler(onBack = handleBack)
  DisposableEffect(Unit) {
    onDispose { viewModel.cancelThemePreview() }
  }

  val allThemes = AccentTheme.entries.toList()

  Scaffold(
    modifier = modifier.fillMaxSize().testTag("theme_gallery_screen"),
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(strings.themeGalleryTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
              text = strings.themeGallerySubtitle.format(allThemes.size),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        navigationIcon = {
          IconButton(
            onClick = handleBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("theme_gallery_back_btn"),
          ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backToCategories)
          }
        },
        actions = {
          TextButton(
            onClick = { viewModel.restoreDefaultAppTheme(strings.appThemeDefaultsRestoredMsg) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("theme_gallery_restore_defaults_btn"),
          ) {
            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(strings.restoreDefaultsLabel, maxLines = 1)
          }
        },
      )
    },
    bottomBar = {
      if (livePreview != null) {
        Surface(
          tonalElevation = 6.dp,
          shadowElevation = 8.dp,
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier.fillMaxWidth().testTag("theme_preview_action_bar"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = strings.previewingThemeFormat.format(strings.accentTitle(effectiveAccent)),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = strings.instantLivePreview,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            OutlinedButton(
              onClick = viewModel::cancelThemePreview,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("theme_cancel_preview_btn"),
            ) {
              Text(strings.cancelPreviewLabel, maxLines = 1)
            }
            Button(
              onClick = {
                val msg = strings.themeAppliedMsgFormat.format(strings.accentTitle(effectiveAccent))
                viewModel.applyCurrentThemePreview(msg)
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("theme_apply_preview_btn"),
            ) {
              Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text(strings.applyThemeLabel, maxLines = 1)
            }
          }
        }
      }
    },
  ) { innerPadding ->
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      val columns = if (maxWidth >= 700.dp) 3 else 2
      val rows = remember(allThemes, columns) { allThemes.chunked(columns) }

      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 980.dp).testTag("theme_gallery_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        statusMessage?.let { msg ->
          item(key = "gallery_status_msg") {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().testTag("theme_gallery_status_banner"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = msg,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f),
                )
                TextButton(onClick = viewModel::clearMessage) { Text(strings.close) }
              }
            }
          }
        }

        // Instant Live Preview Card
        item(key = "live_preview_hero") {
          LiveThemePreviewCard(
            activeThemeTitle = strings.accentTitle(effectiveAccent),
            isPreviewing = livePreview != null,
            appearanceMode = effectiveMode,
            customAccentHex = effectiveCustomHex,
            onSelectMode = { mode ->
              if (livePreview != null) {
                viewModel.setPreviewAppearanceMode(mode)
              } else {
                viewModel.setAppearanceMode(mode)
              }
            },
          )
        }

        // Custom Accent Color Panel
        item(key = "custom_accent_panel") {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth().testTag("custom_accent_card"),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  Icon(Icons.Filled.ColorLens, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                  Text(strings.customAccentTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                if (!effectiveCustomHex.isNullOrBlank()) {
                  TextButton(
                    onClick = { viewModel.setCustomAccentColor(null) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_custom_accent_btn"),
                  ) {
                    Text(strings.resetCustomAccent)
                  }
                }
              }

              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                CustomAccentPresets.forEach { presetHex ->
                  val swatchColor = parseHexColorOrDefault(presetHex, MaterialTheme.colorScheme.primary)
                  val selected = effectiveCustomHex.equals(presetHex, ignoreCase = true)
                  Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                      Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(
                          width = if (selected) 3.dp else 1.5.dp,
                          color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline,
                          shape = CircleShape,
                        )
                        .clickable {
                          hexInput = presetHex
                          viewModel.setCustomAccentColor(presetHex)
                        }
                        .testTag("custom_swatch_${presetHex.removePrefix("#")}"),
                  ) {
                    if (selected) {
                      Icon(
                        Icons.Filled.Check,
                        contentDescription = strings.activeThemeBadge,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                }
              }

              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                OutlinedTextField(
                  value = hexInput,
                  onValueChange = { hexInput = it },
                  label = { Text(strings.customAccentHexHint) },
                  singleLine = true,
                  isError = !hexValid,
                  leadingIcon = {
                    val previewColor =
                      if (hexValid) parseHexColorOrDefault(normalizedInput, MaterialTheme.colorScheme.primary)
                      else MaterialTheme.colorScheme.outline
                    Box(
                      modifier =
                        Modifier
                          .size(20.dp)
                          .clip(CircleShape)
                          .background(previewColor)
                          .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                  },
                  modifier = Modifier.weight(1f).testTag("custom_accent_hex_input"),
                )
                Button(
                  onClick = {
                    if (hexValid) {
                      viewModel.setCustomAccentColor(normalizedInput)
                    }
                  },
                  enabled = hexValid,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("apply_custom_accent_btn"),
                ) {
                  Text(strings.applyHexLabel, maxLines = 1)
                }
              }
              if (!hexValid) {
                Text(
                  text = strings.invalidHexWarning,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
            }
          }
        }

        // Responsive Theme Card Grid
        items(items = rows, key = { row -> row.joinToString("_") { it.name } }) { rowItems ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            rowItems.forEach { accent ->
              val modeForCard =
                when (effectiveMode) {
                  AppearanceMode.SYSTEM -> if (accent.defaultDark) AppearanceMode.DARK else AppearanceMode.LIGHT
                  AppearanceMode.LIGHT -> AppearanceMode.LIGHT
                  AppearanceMode.DARK -> AppearanceMode.DARK
                }
              val palette =
                themePreviewPaletteFor(
                  accent = accent,
                  appearanceMode = modeForCard,
                  isSystemDark = systemDark,
                  customAccentHex = null,
                )
              val isSavedSelected = appPrefs.accentTheme == accent
              val isPreviewingCard = livePreview?.accentTheme == accent

              ThemePresetCard(
                accent = accent,
                title = strings.accentTitle(accent),
                polarityTag = if (accent.defaultDark) strings.signatureDarkTag else strings.signatureLightTag,
                palette = palette,
                isSavedSelected = isSavedSelected,
                isPreviewing = isPreviewingCard,
                selectedBadgeText = strings.activeThemeBadge,
                applyLabel = strings.applyThemeLabel,
                onPreview = {
                  val targetMode =
                    if (livePreview != null || appPrefs.appearanceMode != AppearanceMode.SYSTEM) {
                      effectiveMode
                    } else {
                      if (accent.defaultDark) AppearanceMode.DARK else AppearanceMode.LIGHT
                    }
                  viewModel.startThemePreview(
                    accent = accent,
                    appearanceMode =
                      if (livePreview == null && effectiveMode == appPrefs.appearanceMode) {
                        if (accent.defaultDark) AppearanceMode.DARK else AppearanceMode.LIGHT
                      } else {
                        targetMode
                      },
                  )
                },
                onApply = {
                  val targetMode = if (accent.defaultDark) AppearanceMode.DARK else AppearanceMode.LIGHT
                  val msg = strings.themeAppliedMsgFormat.format(strings.accentTitle(accent))
                  viewModel.applyThemeNow(
                    accent = accent,
                    appearanceMode = targetMode,
                    customHex = appPrefs.customAccentColorHex,
                    appliedMessage = msg,
                  )
                },
                modifier = Modifier.weight(1f),
              )
            }
            repeat(columns - rowItems.size) {
              Spacer(modifier = Modifier.weight(1f))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LiveThemePreviewCard(
  activeThemeTitle: String,
  isPreviewing: Boolean,
  appearanceMode: AppearanceMode,
  customAccentHex: String?,
  onSelectMode: (AppearanceMode) -> Unit,
) {
  val strings = LocalAynoxStrings.current
  Card(
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    modifier =
      Modifier
        .fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
        .testTag("theme_live_preview_card"),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Column {
            Text(strings.instantLivePreview, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(activeThemeTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          }
        }
        Surface(
          color = if (isPreviewing) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
          shape = RoundedCornerShape(10.dp),
        ) {
          Text(
            text = if (isPreviewing) strings.livePreviewLabel else strings.activeThemeBadge,
            color = if (isPreviewing) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      // Simulated miniature AYNOX chrome preview using live MaterialTheme.colorScheme
      Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .size(46.dp, 62.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
          ) {
            Text(
              "Aa",
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              strings.appName,
              color = MaterialTheme.colorScheme.onBackground,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = customAccentHex?.let { "${strings.customAccentTitle}: $it" } ?: strings.recommendedForYou,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodySmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Surface(
            color = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(10.dp),
          ) {
            Text(
              strings.readNow,
              color = MaterialTheme.colorScheme.onPrimary,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      }

      // Light / Dark / System Variant Selector
      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AppearanceMode.entries.forEach { mode ->
          val label =
            when (mode) {
              AppearanceMode.LIGHT -> strings.themeLight
              AppearanceMode.DARK -> strings.themeDark
              AppearanceMode.SYSTEM -> strings.themeSystem
            }
          FilterChip(
            selected = appearanceMode == mode,
            onClick = { onSelectMode(mode) },
            label = { Text(label) },
            modifier = Modifier.testTag("gallery_variant_${mode.name.lowercase()}"),
          )
        }
      }
    }
  }
}

@Composable
private fun ThemePresetCard(
  accent: AccentTheme,
  title: String,
  polarityTag: String,
  palette: com.example.ui.theme.ThemePreviewPalette,
  isSavedSelected: Boolean,
  isPreviewing: Boolean,
  selectedBadgeText: String,
  applyLabel: String,
  onPreview: () -> Unit,
  onApply: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val borderColor =
    when {
      isPreviewing -> MaterialTheme.colorScheme.secondary
      isSavedSelected -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    }
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    modifier =
      modifier
        .border(
          width = if (isSavedSelected || isPreviewing) 2.dp else 1.dp,
          color = borderColor,
          shape = RoundedCornerShape(18.dp),
        )
        .clip(RoundedCornerShape(18.dp))
        .clickable(onClick = onPreview)
        .testTag("theme_card_${accent.name.lowercase()}"),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      // Mini Theme Swatch Stage
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.background)
            .border(1.dp, palette.primary.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(8.dp),
      ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(palette.primary))
              Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(palette.secondary))
              Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(palette.surfaceVariant))
            }
            if (isSavedSelected) {
              Icon(
                Icons.Filled.CheckCircle,
                contentDescription = selectedBadgeText,
                tint = palette.primary,
                modifier = Modifier.size(16.dp).testTag("theme_selected_badge"),
              )
            }
          }
          Surface(
            color = palette.surfaceVariant,
            shape = RoundedCornerShape(7.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Aa",
                color = palette.onBackground,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
              )
              Box(
                modifier =
                  Modifier
                    .size(width = 24.dp, height = 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.primary),
              )
            }
          }
        }
      }

      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (isSavedSelected) selectedBadgeText else polarityTag,
          style = MaterialTheme.typography.labelSmall,
          color = if (isSavedSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
        FilledTonalButton(
          onClick = onApply,
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("theme_apply_${accent.name.lowercase()}"),
        ) {
          Text(
            text = if (isSavedSelected) selectedBadgeText else applyLabel,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
          )
        }
      }
    }
  }
}
