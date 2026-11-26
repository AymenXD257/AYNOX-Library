package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.model.BookItem
import com.example.core.translation.TranslationOutcome
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.TranslationVisibilityMode
import com.example.ui.theme.CairoArabicFamily
import com.example.ui.viewmodel.ReaderOverlayTranslationState

/**
 * Floating translation panel displayed in OVERLAY mode (for both EPUB & PDF selectable text),
 * or when a missing-pack explicit-approval prompt is needed during page translation.
 */
@Composable
fun ReaderTranslationOverlayPanel(
  state: ReaderOverlayTranslationState,
  displayMode: TranslationDisplayMode,
  visibilityMode: TranslationVisibilityMode,
  onVisibilityModeChange: (TranslationVisibilityMode) -> Unit,
  onApproveDownloadPacks: (List<String>) -> Unit,
  onOpenTranslationLanguages: () -> Unit,
  onCopyTranslated: (String) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!state.isVisible) return

  Surface(
    shape = RoundedCornerShape(22.dp),
    tonalElevation = 8.dp,
    shadowElevation = 12.dp,
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
    modifier =
      modifier
        .fillMaxWidth()
        .widthIn(max = 680.dp)
        .padding(horizontal = 14.dp, vertical = 12.dp)
        .testTag("reader_translation_overlay"),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            Icons.Filled.Translate,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = state.title.ifBlank { "Translation" },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        val ok = state.outcome as? TranslationOutcome.Success
        if (ok != null) {
          IconButton(
            onClick = { onCopyTranslated(ok.translatedText) },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy translation")
          }
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("reader_overlay_close_btn"),
        ) {
          Icon(Icons.Filled.Close, contentDescription = "Close translation overlay")
        }
      }

      if (okOutcomeHasText(state.outcome)) {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TranslationVisibilityMode.entries.forEach { vis ->
            FilterChip(
              selected = visibilityMode == vis,
              onClick = { onVisibilityModeChange(vis) },
              label = { Text(vis.label) },
              modifier = Modifier.testTag("overlay_vis_${vis.name.lowercase()}"),
            )
          }
        }
      }

      when {
        state.isLoading || state.isDownloadingPacks -> {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
            Text(
              text =
                if (state.isDownloadingPacks) "Downloading selected language pack…"
                else "Translating on-device with ML Kit…",
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }

        state.outcome is TranslationOutcome.MissingLanguagePack -> {
          val missing = state.outcome
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(
                text = "Language Pack Approval Required (~${missing.estimatedTotalMb} MB)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
              )
              Text(
                text = missing.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = { onApproveDownloadPacks(missing.missingLangCodes) },
                  enabled = !missing.requiresOnlineToDownload,
                  modifier = Modifier.testTag("overlay_approve_download_btn"),
                ) {
                  Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Download (~${missing.estimatedTotalMb} MB)")
                }
                OutlinedButton(onClick = onOpenTranslationLanguages) {
                  Text("Manage Packs")
                }
              }
            }
          }
        }

        state.outcome is TranslationOutcome.Failure -> {
          Text(
            text = state.outcome.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }

        state.outcome is TranslationOutcome.Success -> {
          val ok = state.outcome
          if (ok.fromCache) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                Icons.Filled.OfflinePin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = "Loaded from offline cache",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }

          val origRtl = BookItem.containsArabicScript(state.originalText)
          val showOrig = visibilityMode != TranslationVisibilityMode.TRANSLATED_ONLY && state.originalText.isNotBlank()
          val showTrans = visibilityMode != TranslationVisibilityMode.ORIGINAL_ONLY

          BoxWithConstraints(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState()),
          ) {
            val useTwoColumns =
              displayMode == TranslationDisplayMode.BILINGUAL && maxWidth >= 520.dp && showOrig && showTrans

            if (useTwoColumns) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                SelectionContainer(modifier = Modifier.weight(1f)) {
                  CompositionLocalProvider(
                    LocalLayoutDirection provides if (origRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                  ) {
                    Text(
                      text = state.originalText,
                      style =
                        MaterialTheme.typography.bodySmall.copy(
                          fontFamily = if (origRtl) CairoArabicFamily else MaterialTheme.typography.bodySmall.fontFamily,
                        ),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                }
                SelectionContainer(modifier = Modifier.weight(1f)) {
                  CompositionLocalProvider(
                    LocalLayoutDirection provides if (ok.targetIsRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                  ) {
                    Text(
                      text = ok.translatedText,
                      style =
                        MaterialTheme.typography.bodyMedium.copy(
                          fontFamily = if (ok.targetIsRtl) CairoArabicFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                        ),
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                }
              }
            } else {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showOrig) {
                  SelectionContainer {
                    CompositionLocalProvider(
                      LocalLayoutDirection provides if (origRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                      Text(
                        text = state.originalText,
                        style =
                          MaterialTheme.typography.bodySmall.copy(
                            fontFamily = if (origRtl) CairoArabicFamily else MaterialTheme.typography.bodySmall.fontFamily,
                          ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                      )
                    }
                  }
                }
                if (showOrig && showTrans) {
                  HorizontalDivider()
                }
                if (showTrans) {
                  SelectionContainer {
                    CompositionLocalProvider(
                      LocalLayoutDirection provides if (ok.targetIsRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                      Text(
                        text = ok.translatedText,
                        style =
                          MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = if (ok.targetIsRtl) CairoArabicFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                          ),
                        modifier = Modifier.fillMaxWidth(),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

private fun okOutcomeHasText(outcome: TranslationOutcome?): Boolean =
  outcome is TranslationOutcome.Success
