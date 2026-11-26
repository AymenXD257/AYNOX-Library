package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookItem
import com.example.core.translation.TranslationOutcome
import com.example.data.local.BookmarkEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.PageTurnStyle
import com.example.data.local.PdfFitMode
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderImageZoomSettings
import com.example.data.local.ReaderSettings
import com.example.data.local.ReaderThemeMode
import com.example.data.local.ReadingDirectionMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.TranslationVisibilityMode
import com.example.data.repository.HighlightColorOption
import com.example.reader.InBookSearchMatch
import com.example.reader.ReaderChapter
import com.example.ui.theme.CairoArabicFamily
import com.example.ui.theme.HighlightAmber
import com.example.ui.theme.HighlightLavender
import com.example.ui.theme.HighlightMint
import com.example.ui.theme.HighlightRose
import com.example.ui.theme.HighlightSky
import com.example.ui.theme.parseHexColorOrDefault
import com.example.ui.viewmodel.ReaderPassageActionState

fun highlightColorForKey(key: String): Color =
  when (key) {
    HighlightColorOption.MINT.key -> HighlightMint
    HighlightColorOption.ROSE.key -> HighlightRose
    HighlightColorOption.SKY.key -> HighlightSky
    HighlightColorOption.LAVENDER.key -> HighlightLavender
    else -> HighlightAmber
  }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderContextualActionSheet(
  passageText: String,
  locationLabel: String,
  targetLangCode: String,
  actionState: ReaderPassageActionState,
  isDownloadingPacks: Boolean = false,
  onSelectTargetLang: (String) -> Unit,
  onTranslate: () -> Unit,
  onApproveDownloadPacks: (List<String>) -> Unit = {},
  onExplain: () -> Unit,
  onDefine: () -> Unit,
  onCopy: () -> Unit,
  onHighlight: () -> Unit,
  onAskAi: () -> Unit,
  onOpenTranslationLanguages: () -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  val passageRtl = BookItem.containsArabicScript(passageText)

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(max = 620.dp)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 8.dp)
          .testTag("reader_contextual_sheet"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = locationLabel,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
        )
        TextButton(onClick = onOpenTranslationLanguages) {
          Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text(strings.offlineLanguagesTitle)
        }
      }

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
      ) {
        CompositionLocalProvider(
          LocalLayoutDirection provides if (passageRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          Text(
            text = passageText.take(360) + if (passageText.length > 360) "…" else "",
            style =
              MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (passageRtl) CairoArabicFamily else MaterialTheme.typography.bodyMedium.fontFamily,
              ),
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
          )
        }
      }

      // Quick target language selector for ML Kit offline translation
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("To:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf("ar" to "العربية", "en" to "English", "fr" to "Français", "es" to "Español", "de" to "Deutsch").forEach { (code, label) ->
          FilterChip(
            selected = targetLangCode.equals(code, ignoreCase = true),
            onClick = { onSelectTargetLang(code) },
            label = { Text(label) },
          )
        }
      }

      // 6 contextual One UI 9 actions
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        AssistChip(
          onClick = onTranslate,
          leadingIcon = { Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(18.dp)) },
          label = { Text(strings.ctxTranslate) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ctx_translate_btn"),
        )
        AssistChip(
          onClick = onExplain,
          leadingIcon = { Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp)) },
          label = { Text(strings.ctxExplain) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ctx_explain_btn"),
        )
        AssistChip(
          onClick = onDefine,
          leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp)) },
          label = { Text(strings.ctxDefine) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ctx_define_btn"),
        )
        AssistChip(
          onClick = onCopy,
          leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) },
          label = { Text(strings.ctxCopy) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ctx_copy_btn"),
        )
        AssistChip(
          onClick = onHighlight,
          leadingIcon = { Icon(Icons.Filled.BorderColor, contentDescription = null, modifier = Modifier.size(18.dp)) },
          label = { Text(strings.ctxHighlight) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ctx_highlight_btn"),
        )
        AssistChip(
          onClick = onAskAi,
          leadingIcon = { Icon(Icons.Filled.Psychology, contentDescription = null, modifier = Modifier.size(18.dp)) },
          label = { Text(strings.ctxAskAi) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ctx_ask_ai_btn"),
        )
      }

      when (actionState) {
        ReaderPassageActionState.Idle -> Unit

        is ReaderPassageActionState.Loading -> {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
              Text(actionState.actionLabel, style = MaterialTheme.typography.bodyMedium)
            }
          }
        }

        is ReaderPassageActionState.Translation -> {
          when (val outcome = actionState.outcome) {
            is TranslationOutcome.Success -> {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  val cacheSuffix = if (outcome.fromCache) " • Cached Offline" else ""
                  Text(
                    text = "ML Kit (${outcome.sourceLangCode.uppercase()} → ${outcome.targetLangCode.uppercase()})$cacheSuffix",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  CompositionLocalProvider(
                    LocalLayoutDirection provides if (outcome.targetIsRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                  ) {
                    Text(
                      text = outcome.translatedText,
                      style =
                        MaterialTheme.typography.bodyMedium.copy(
                          fontFamily = if (outcome.targetIsRtl) CairoArabicFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                        ),
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                }
              }
            }

            is TranslationOutcome.MissingLanguagePack -> {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Text(
                    text = outcome.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                  )
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                      onClick = { onApproveDownloadPacks(outcome.missingLangCodes) },
                      enabled = !outcome.requiresOnlineToDownload && !isDownloadingPacks,
                      modifier = Modifier.testTag("ctx_approve_pack_download_btn"),
                    ) {
                      if (isDownloadingPacks) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Downloading…")
                      } else {
                        Text("Download (~${outcome.estimatedTotalMb} MB)")
                      }
                    }
                    OutlinedButton(onClick = onOpenTranslationLanguages) {
                      Text(strings.offlineLanguagesTitle)
                    }
                  }
                }
              }
            }

            is TranslationOutcome.Failure -> {
              Text(outcome.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
          }
        }

        is ReaderPassageActionState.AiExplanation -> {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = actionState.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
              val bodyRtl = BookItem.containsArabicScript(actionState.body)
              CompositionLocalProvider(
                LocalLayoutDirection provides if (bodyRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
              ) {
                Text(
                  text = actionState.body,
                  style =
                    MaterialTheme.typography.bodyMedium.copy(
                      fontFamily = if (bodyRtl) CairoArabicFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                    ),
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }
        }

        is ReaderPassageActionState.Error -> {
          Text(actionState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }

      Spacer(Modifier.height(12.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderContentsSheet(
  chapters: List<ReaderChapter>,
  currentChapterIndex: Int,
  bookmarks: List<BookmarkEntity>,
  highlights: List<HighlightEntity>,
  isPdf: Boolean,
  onSelectChapter: (Int) -> Unit,
  onJumpBookmark: (BookmarkEntity) -> Unit,
  onDeleteBookmark: (Long) -> Unit,
  onJumpHighlight: (HighlightEntity) -> Unit,
  onDeleteHighlight: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(if (isPdf) 1 else 0) }
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp, max = 520.dp)) {
      TabRow(selectedTabIndex = selectedTab) {
        Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Chapters") })
        Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Bookmarks (${bookmarks.size})") })
        Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Highlights (${highlights.size})") })
      }

      when (selectedTab) {
        0 -> {
          if (isPdf) {
            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
              Text("Use the page slider at the bottom to jump between PDF pages.", style = MaterialTheme.typography.bodyMedium)
            }
          } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
              items(chapters, key = { it.index }) { ch ->
                val isCurrent = ch.index == currentChapterIndex
                Row(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .clickable {
                        onSelectChapter(ch.index)
                        onDismiss()
                      }
                      .padding(vertical = 12.dp, horizontal = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "${ch.index + 1}. ${ch.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                HorizontalDivider()
              }
            }
          }
        }

        1 -> {
          if (bookmarks.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
              Text("No bookmarks saved yet.", style = MaterialTheme.typography.bodyMedium)
            }
          } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
              items(bookmarks, key = { it.id }) { bm ->
                Row(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .clickable {
                        onJumpBookmark(bm)
                        onDismiss()
                      }
                      .padding(vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(Icons.Filled.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                  Spacer(Modifier.width(10.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(bm.chapterTitle, style = MaterialTheme.typography.titleSmall)
                    Text(bm.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                  }
                  IconButton(onClick = { onDeleteBookmark(bm.id) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete bookmark")
                  }
                }
                HorizontalDivider()
              }
            }
          }
        }

        else -> {
          if (highlights.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
              Text("Tap any paragraph while reading to translate, ask AI, or highlight with color & notes.", style = MaterialTheme.typography.bodyMedium)
            }
          } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
              items(highlights, key = { it.id }) { hl ->
                Row(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .clickable {
                        onJumpHighlight(hl)
                        onDismiss()
                      }
                      .padding(vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(
                    modifier =
                      Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(highlightColorForKey(hl.colorKey)),
                  )
                  Spacer(Modifier.width(10.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(hl.selectedText, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (hl.note.isNotBlank()) {
                      Text("Note: ${hl.note}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                  }
                  IconButton(onClick = { onDeleteHighlight(hl.id) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete highlight")
                  }
                }
                HorizontalDivider()
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSearchSheet(
  query: String,
  matches: List<InBookSearchMatch>,
  onQueryChange: (String) -> Unit,
  onSelectMatch: (InBookSearchMatch) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 520.dp).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text("Search Inside Book", style = MaterialTheme.typography.titleMedium)
      OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("Type word or phrase (Arabic / English / French)…") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Text("${matches.size} matching passages", style = MaterialTheme.typography.labelSmall)
      LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(matches) { match ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable {
                  onSelectMatch(match)
                  onDismiss()
                },
          ) {
            Column(modifier = Modifier.padding(12.dp)) {
              Text(match.chapterTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
              Spacer(Modifier.height(4.dp))
              Text(match.snippet, style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
  settings: ReaderSettings,
  isPdf: Boolean,
  pdfNightInvert: Boolean,
  targetTranslationLang: String = "ar",
  translationCacheCount: Int = 0,
  translationCacheBytes: Long = 0L,
  onFontSizeDelta: (Float) -> Unit,
  onFontSizeSet: (Float) -> Unit = { delta -> onFontSizeDelta(delta - settings.fontSizeSp) },
  onFontSizeReset: () -> Unit = { onFontSizeDelta(18f - settings.fontSizeSp) },
  onLineHeightChange: (Float) -> Unit,
  onMarginChange: (Float) -> Unit,
  onThemeChange: (ReaderThemeMode) -> Unit,
  onFontChange: (ReaderFontChoice) -> Unit,
  onPageTurnStyleChange: (PageTurnStyle) -> Unit = {},
  onReadingDirectionChange: (ReadingDirectionMode) -> Unit = {},
  onTranslationDisplayModeChange: (TranslationDisplayMode) -> Unit = {},
  onTranslationVisibilityModeChange: (TranslationVisibilityMode) -> Unit = {},
  onSelectTranslationTargetLang: (String) -> Unit = {},
  onClearTranslationCache: () -> Unit = {},
  onOpenTranslationLanguages: () -> Unit = {},
  onToggleForceRtl: () -> Unit,
  onSetPagedMode: (Boolean) -> Unit,
  onBrightnessChange: (Float) -> Unit,
  onSetTextAlignJustify: (Boolean) -> Unit,
  onResetDefaults: () -> Unit,
  onTogglePdfNightInvert: () -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  var selectedTab by remember { mutableIntStateOf(0) }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(max = 620.dp)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      TabRow(selectedTabIndex = selectedTab) {
        Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Reading") })
        Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Translation & Cache") })
      }

      if (selectedTab == 0) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(Icons.Filled.Brightness6, contentDescription = "Brightness")
          Slider(
            value = if (settings.brightnessOverride < 0f) 0.55f else settings.brightnessOverride,
            onValueChange = onBrightnessChange,
            valueRange = 0.08f..1.0f,
            modifier = Modifier.weight(1f),
          )
          FilterChip(
            selected = settings.brightnessOverride < 0f,
            onClick = { onBrightnessChange(-1f) },
            label = { Text("Auto") },
          )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Page-Turn Animation", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val options =
              if (isPdf) listOf(PageTurnStyle.CURL, PageTurnStyle.SLIDE)
              else PageTurnStyle.entries
            options.forEach { style ->
              FilterChip(
                selected = settings.pageTurnStyle == style,
                onClick = { onPageTurnStyleChange(style) },
                label = { Text(style.label) },
                modifier = Modifier.testTag("settings_turn_style_${style.name.lowercase()}"),
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Reading Direction", style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReadingDirectionMode.entries.forEach { dir ->
              FilterChip(
                selected = settings.readingDirectionMode == dir,
                onClick = { onReadingDirectionChange(dir) },
                label = { Text(dir.label) },
                modifier = Modifier.testTag("settings_direction_${dir.name.lowercase()}"),
              )
            }
          }
        }

        if (isPdf) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Night Invert PDF Pages", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = pdfNightInvert, onCheckedChange = { onTogglePdfNightInvert() })
          }
        } else {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                ReaderFontChoice.entries.forEach { font ->
                  FilterChip(
                    selected = settings.fontChoice == font,
                    onClick = { onFontChange(font) },
                    label = { Text(font.label) },
                  )
                }
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${strings.textSizeLabel}: ${settings.fontSizeSp.toInt()} sp",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("settings_font_size_value"),
              )
              Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                  onClick = { onFontSizeDelta(-2f) },
                  enabled = settings.fontSizeSp > 12f,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_font_decrease_btn"),
                ) { Text("A-") }
                OutlinedButton(
                  onClick = { onFontSizeDelta(2f) },
                  enabled = settings.fontSizeSp < 48f,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_font_increase_btn"),
                ) { Text("A+") }
                TextButton(
                  onClick = onFontSizeReset,
                  enabled = kotlin.math.abs(settings.fontSizeSp - 18f) > 0.5f,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_font_reset_btn"),
                ) { Text(strings.resetTextSizeLabel) }
              }
            }
            Slider(
              value = settings.fontSizeSp.coerceIn(12f, 48f),
              onValueChange = onFontSizeSet,
              valueRange = 12f..48f,
              modifier = Modifier.fillMaxWidth().testTag("settings_font_size_slider"),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              ReaderThemeMode.entries.forEach { mode ->
                val swatch =
                  when (mode) {
                    ReaderThemeMode.PAPER -> Color(0xFFFCF9F2)
                    ReaderThemeMode.SEPIA -> Color(0xFFF3E7CE)
                    ReaderThemeMode.MIDNIGHT -> Color(0xFF101514)
                    ReaderThemeMode.EMERALD -> Color(0xFF0E211B)
                    ReaderThemeMode.CUSTOM -> parseHexColorOrDefault(settings.customBgColorHex, Color(0xFF161B2E))
                  }
                val swatchText =
                  when (mode) {
                    ReaderThemeMode.PAPER, ReaderThemeMode.SEPIA -> Color(0xFF1B1E1C)
                    ReaderThemeMode.MIDNIGHT, ReaderThemeMode.EMERALD -> Color(0xFFF5F5F5)
                    ReaderThemeMode.CUSTOM -> parseHexColorOrDefault(settings.customTextColorHex, Color(0xFFF3F5FC))
                  }
                val selected = settings.themeMode == mode
                Box(
                  contentAlignment = Alignment.Center,
                  modifier =
                    Modifier
                      .size(40.dp)
                      .clip(CircleShape)
                      .background(swatch)
                      .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray,
                        shape = CircleShape,
                      )
                      .clickable { onThemeChange(mode) }
                      .testTag("settings_theme_${mode.name.lowercase()}"),
                ) {
                  Text("Aa", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = swatchText)
                }
              }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              IconButton(
                onClick = { onSetTextAlignJustify(false) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  Icons.AutoMirrored.Filled.FormatAlignLeft,
                  contentDescription = "Natural alignment",
                  tint = if (!settings.textAlignJustify) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(
                onClick = { onSetTextAlignJustify(true) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  Icons.Filled.FormatAlignJustify,
                  contentDescription = "Justified alignment",
                  tint = if (settings.textAlignJustify) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          Column {
            Text("Line Spacing (${String.format(java.util.Locale.US, "%.2fx", settings.lineHeightMultiplier)})", style = MaterialTheme.typography.bodyMedium)
            Slider(
              value = settings.lineHeightMultiplier,
              onValueChange = onLineHeightChange,
              valueRange = 1.2f..2.1f,
            )
          }

          Column {
            Text("Margins (${settings.marginDp.toInt()} dp)", style = MaterialTheme.typography.bodyMedium)
            Slider(
              value = settings.marginDp,
              onValueChange = onMarginChange,
              valueRange = 8f..44f,
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(strings.scrollingView, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Switch(
                checked = !settings.isPagedMode,
                onCheckedChange = { scrolling -> onSetPagedMode(!scrolling) },
                modifier = Modifier.testTag("reader_scrolling_switch"),
              )
              IconButton(onClick = onResetDefaults, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.RestartAlt, contentDescription = "Reset reader defaults")
              }
            }
          }
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Translation Display Mode", style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val modes =
              if (isPdf) listOf(TranslationDisplayMode.OVERLAY, TranslationDisplayMode.BILINGUAL)
              else TranslationDisplayMode.entries
            modes.forEach { mode ->
              FilterChip(
                selected = settings.translationDisplayMode == mode,
                onClick = { onTranslationDisplayModeChange(mode) },
                label = { Text(mode.label) },
                modifier = Modifier.testTag("settings_translation_mode_${mode.name.lowercase()}"),
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Visible Text", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            TranslationVisibilityMode.entries.forEach { vis ->
              FilterChip(
                selected = settings.translationVisibilityMode == vis,
                onClick = { onTranslationVisibilityModeChange(vis) },
                label = { Text(vis.label) },
                modifier = Modifier.testTag("settings_translation_visibility_${vis.name.lowercase()}"),
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Target Language", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf("ar" to "العربية", "en" to "English", "fr" to "Français", "es" to "Español", "de" to "Deutsch").forEach { (code, label) ->
              FilterChip(
                selected = targetTranslationLang.equals(code, ignoreCase = true),
                onClick = { onSelectTranslationTargetLang(code) },
                label = { Text(label) },
              )
            }
          }
        }

        HorizontalDivider()

        val cacheKb = (translationCacheBytes / 1024f)
        val formattedCache =
          if (translationCacheBytes >= 1024L * 1024L) String.format(java.util.Locale.US, "%.2f MB", translationCacheBytes / (1024f * 1024f))
          else if (translationCacheBytes >= 1024L) String.format(java.util.Locale.US, "%.1f KB", cacheKb)
          else "$translationCacheBytes B"

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Offline Translation Cache", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
              text = "$translationCacheCount cached items • $formattedCache",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          OutlinedButton(
            onClick = onClearTranslationCache,
            enabled = translationCacheCount > 0,
            modifier = Modifier.testTag("reader_clear_translation_cache_btn"),
          ) {
            Text("Clear")
          }
        }

        OutlinedButton(
          onClick = onOpenTranslationLanguages,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(8.dp))
          Text("Manage Language Packs (~30 MB / pack)")
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Force Arabic / RTL Layout", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = settings.forceRtl, onCheckedChange = { onToggleForceRtl() })
        }
      }

      Spacer(Modifier.height(10.dp))
    }
  }
}

@Composable
fun ReaderAiSummaryDialog(
  chapterTitle: String,
  isSummarizing: Boolean,
  summaryText: String?,
  errorText: String?,
  onRetry: () -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
    title = { Text("${strings.summarizeChapter}: $chapterTitle", maxLines = 2, overflow = TextOverflow.Ellipsis) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (isSummarizing) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text("Summarizing chapter excerpt…", style = MaterialTheme.typography.bodySmall)
          }
        }
        if (!errorText.isNullOrBlank()) {
          Text(errorText, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (!summaryText.isNullOrBlank()) {
          LazyColumn {
            item {
              Text(summaryText, style = MaterialTheme.typography.bodyMedium)
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text(strings.close) }
    },
    dismissButton =
      if (errorText != null) {
        {
          TextButton(onClick = onRetry) { Text(strings.retry) }
        }
      } else null,
  )
}

@Composable
fun HighlightEditorDialog(
  excerpt: String,
  initialColorKey: String,
  initialNote: String,
  isExisting: Boolean,
  onSave: (colorKey: String, note: String) -> Unit,
  onDelete: (() -> Unit)?,
  onDismiss: () -> Unit,
) {
  var colorKey by remember { mutableStateOf(initialColorKey) }
  var note by remember { mutableStateOf(initialNote) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (isExisting) "Edit Highlight" else "Highlight Passage") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "\"${excerpt.take(140)}${if (excerpt.length > 140) "…" else ""}\"",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Highlight Color", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          HighlightColorOption.entries.forEach { opt ->
            val selected = colorKey == opt.key
            Box(
              modifier =
                Modifier
                  .size(34.dp)
                  .clip(CircleShape)
                  .background(highlightColorForKey(opt.key))
                  .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray,
                    shape = CircleShape,
                  )
                  .clickable { colorKey = opt.key },
            )
          }
        }
        OutlinedTextField(
          value = note,
          onValueChange = { note = it },
          label = { Text("Personal Note (optional)") },
          maxLines = 3,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(onClick = { onSave(colorKey, note) }) {
        Text("Save")
      }
    },
    dismissButton = {
      Row {
        if (isExisting && onDelete != null) {
          TextButton(onClick = onDelete) { Text("Remove", color = MaterialTheme.colorScheme.error) }
        }
        TextButton(onClick = onDismiss) { Text("Cancel") }
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderImageZoomSheet(
  currentZoomScale: Float,
  imageZoomSettings: ReaderImageZoomSettings,
  onSelectFitMode: (PdfFitMode) -> Unit,
  onMaxZoomChange: (Float) -> Unit,
  onDoubleTapZoomChange: (Float) -> Unit,
  onRotateClockwise: () -> Unit,
  onResetCurrentZoom: () -> Unit,
  onResetImageDefaults: () -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 8.dp)
          .testTag("reader_image_zoom_sheet"),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Filled.ZoomIn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text(
            text = strings.pdfZoomCustomizeTitle,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        }
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
        ) {
          Text(
            text = "${(currentZoomScale * 100f).toInt()}%",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(strings.pdfFitModeLabel, style = MaterialTheme.typography.labelLarge)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = imageZoomSettings.fitMode == PdfFitMode.FIT_PAGE,
            onClick = { onSelectFitMode(PdfFitMode.FIT_PAGE) },
            label = { Text(strings.pdfFitPageLabel) },
            modifier = Modifier.testTag("pdf_fit_page_chip"),
          )
          FilterChip(
            selected = imageZoomSettings.fitMode == PdfFitMode.FIT_WIDTH,
            onClick = { onSelectFitMode(PdfFitMode.FIT_WIDTH) },
            label = { Text(strings.pdfFitWidthLabel) },
            modifier = Modifier.testTag("pdf_fit_width_chip"),
          )
        }
      }

      Column {
        Text(
          text = String.format(java.util.Locale.US, strings.pdfMaxZoomFormat, imageZoomSettings.maxZoomScale),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
        )
        Slider(
          value = imageZoomSettings.maxZoomScale.coerceIn(2.0f, 8.0f),
          onValueChange = onMaxZoomChange,
          valueRange = 2.0f..8.0f,
          steps = 11,
          modifier = Modifier.testTag("pdf_max_zoom_slider"),
        )
      }

      Column {
        val safeUpper = imageZoomSettings.maxZoomScale.coerceIn(2.0f, 8.0f)
        Text(
          text = String.format(java.util.Locale.US, strings.pdfDoubleTapZoomFormat, imageZoomSettings.doubleTapZoomScale),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
        )
        Slider(
          value = imageZoomSettings.doubleTapZoomScale.coerceIn(1.5f, safeUpper),
          onValueChange = onDoubleTapZoomChange,
          valueRange = 1.5f..safeUpper,
          modifier = Modifier.testTag("pdf_double_tap_zoom_slider"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = String.format(java.util.Locale.US, strings.pdfRotationFormat, imageZoomSettings.rotationDegrees),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.testTag("pdf_rotation_label"),
        )
        OutlinedButton(
          onClick = onRotateClockwise,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("pdf_rotate_btn"),
        ) {
          Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(strings.pdfRotateClockwiseLabel)
        }
      }

      HorizontalDivider()

      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onResetCurrentZoom,
          enabled = currentZoomScale > 1.02f,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("pdf_zoom_sheet_reset_btn"),
        ) {
          Text(strings.resetZoomFitLabel)
        }
        TextButton(
          onClick = onResetImageDefaults,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("pdf_zoom_settings_reset_defaults_btn"),
        ) {
          Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(strings.pdfResetZoomImagePrefsLabel)
        }
      }

      Spacer(Modifier.height(10.dp))
    }
  }
}
