package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.LibraryCategory
import com.example.ui.theme.PlayfairDisplayFamily
import com.example.ui.viewmodel.SettingsViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(
  viewModel: SettingsViewModel,
  onBack: () -> Unit,
  onOpenExternalUrl: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val storageUsage by viewModel.storageUsage.collectAsStateWithLifecycle()
  val sourceCount = remember(viewModel.availableProviders) { viewModel.availableProviders.size.coerceAtLeast(100) }
  val categoryCount = LibraryCategory.entries.size
  var showLicensesDialog by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) {
    viewModel.refreshStorageUsage()
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(strings.aboutTitle, fontWeight = FontWeight.Bold) },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("about_back_btn"),
          ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.close)
          }
        },
      )
    },
    modifier = modifier.testTag("about_screen"),
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp).testTag("about_scroll_list"),
      ) {
        // Product Hero Identity Card
        item {
          Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth().testTag("about_hero_card"),
          ) {
            Box(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .background(
                    Brush.linearGradient(
                      colors =
                        listOf(
                          MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                          MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                          MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ),
                  )
                  .padding(20.dp),
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                  Box(
                    modifier =
                      Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.primary)
                        .testTag("about_brand_logo"),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      imageVector = Icons.Filled.AutoStories,
                      contentDescription = strings.appName,
                      tint = MaterialTheme.colorScheme.onPrimary,
                      modifier = Modifier.size(34.dp),
                    )
                  }
                  Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                  ) {
                    Text(
                      text = "AYNOX-Library",
                      style = MaterialTheme.typography.headlineSmall,
                      fontFamily = PlayfairDisplayFamily,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = strings.aboutTagline,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                      shape = RoundedCornerShape(10.dp),
                      color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                      modifier = Modifier.semantics(mergeDescendants = true) {}.testTag("about_version_badge"),
                    ) {
                      Text(
                        text =
                          String.format(
                            Locale.US,
                            strings.aboutVersionBuildFormat,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.VERSION_CODE,
                          ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                      )
                    }
                  }
                }
                Text(
                  text = strings.aboutDescription,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }

        // Key Capabilities Overview
        item {
          AboutSectionCard(
            title = strings.aboutFeaturesTitle,
            modifier = Modifier.testTag("about_features_section"),
          ) {
            AboutFeatureItem(
              icon = Icons.Filled.Public,
              title = String.format(Locale.US, strings.aboutFeatureSourcesTitleFormat, sourceCount),
              description = String.format(Locale.US, strings.aboutFeatureSourcesDescFormat, categoryCount),
            )
            HorizontalDivider()
            AboutFeatureItem(
              icon = Icons.AutoMirrored.Filled.MenuBook,
              title = strings.aboutFeatureReaderTitle,
              description = strings.aboutFeatureReaderDesc,
            )
            HorizontalDivider()
            AboutFeatureItem(
              icon = Icons.Filled.AutoAwesome,
              title = strings.aboutFeatureLocalAiTitle,
              description = strings.aboutFeatureLocalAiDesc,
            )
            HorizontalDivider()
            AboutFeatureItem(
              icon = Icons.Filled.Translate,
              title = strings.aboutFeatureTranslationTitle,
              description = strings.aboutFeatureTranslationDesc,
            )
            HorizontalDivider()
            AboutFeatureItem(
              icon = Icons.Filled.CollectionsBookmark,
              title = strings.aboutFeatureShelvesTitle,
              description = strings.aboutFeatureShelvesDesc,
            )
          }
        }

        // Supported Languages
        item {
          AboutSectionCard(
            title = strings.aboutLanguagesTitle,
            modifier = Modifier.testTag("about_languages_section"),
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              AppLanguage.entries.forEach { lang ->
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                      text = "${lang.nativeLabel} (${lang.code.uppercase(Locale.US)})",
                      style = MaterialTheme.typography.labelLarge,
                      fontWeight = FontWeight.SemiBold,
                    )
                  }
                }
              }
            }
          }
        }

        // Local AI & Privacy
        item {
          AboutSectionCard(
            title = strings.aboutPrivacyTitle,
            modifier = Modifier.testTag("about_privacy_section"),
          ) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 2.dp),
              )
              Text(
                text = strings.aboutPrivacyBody,
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          }
        }

        // Offline Storage & Cache
        item {
          AboutSectionCard(
            title = strings.aboutStorageTitle,
            modifier = Modifier.testTag("about_storage_section"),
          ) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Filled.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text =
                    String.format(
                      Locale.US,
                      strings.storageBreakdownFormat,
                      formatAboutBytes(storageUsage.booksBytes),
                      formatAboutBytes(storageUsage.coversBytes),
                      formatAboutBytes(storageUsage.cacheDbBytes),
                    ),
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Medium,
                )
              }
            }
          }
        }

        // Developer Identity & Third-Party Licenses
        item {
          AboutSectionCard(
            title = strings.aboutDeveloperTitle,
            modifier = Modifier.testTag("about_developer_section"),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Column {
                Text(
                  text = strings.developerBrandLine,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = strings.aboutDeveloperRole,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            HorizontalDivider()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { onOpenExternalUrl("https://github.com/AymenXD257") },
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("about_github_btn"),
              ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("GitHub: AymenXD257")
              }
              OutlinedButton(
                onClick = { showLicensesDialog = true },
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("about_licenses_btn"),
              ) {
                Icon(Icons.Filled.Gavel, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.aboutLicensesBtnLabel)
              }
            }
          }
        }

        item { Spacer(Modifier.height(12.dp)) }
      }
    }
  }

  if (showLicensesDialog) {
    AlertDialog(
      onDismissRequest = { showLicensesDialog = false },
      modifier = Modifier.testTag("about_licenses_dialog"),
      title = { Text(strings.openSourceAttributionsTitle) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("• Jetpack Compose, Material 3, Room, DataStore, Navigation (Apache 2.0)")
          Text("• LiteRT-LM On-Device Inference Runtime (Apache 2.0)")
          Text("• Firebase Auth, Firestore, App Check (Apache 2.0)")
          Text("• Google ML Kit On-Device Translation & Apache PDFBox Android")
          Text("• Project Gutenberg, Open Library & Internet Archive")
          Text("• OpenAlex Open-Access Scholarly Books (CC0), DOAB & OAPEN")
          Text("• Google Books Volumes API & Apple Books Search API")
        }
      },
      confirmButton = {
        Button(onClick = { showLicensesDialog = false }) { Text(strings.close) }
      },
    )
  }
}

@Composable
private fun AboutSectionCard(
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

@Composable
private fun AboutFeatureItem(
  icon: ImageVector,
  title: String,
  description: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.Top,
  ) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
      modifier = Modifier.size(36.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
      Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

private fun formatAboutBytes(bytes: Long): String =
  when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
  }
