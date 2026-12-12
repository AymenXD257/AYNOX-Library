package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AynoxStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.data.provider.SourcePreset

/**
 * Lightweight local source manager dialog grouped by all 12 Library Categories with quick presets,
 * category-level switches, and access/status/format badges. Toggling persists in DataStore and
 * never executes background network calls.
 */
@Composable
fun ManageSourcesDialog(
  providers: List<ProviderDescriptor>,
  disabledProviderIds: Set<String>,
  onToggleProvider: (String) -> Unit,
  onEnableAll: () -> Unit,
  onDisableAll: () -> Unit,
  onDismiss: () -> Unit,
  onToggleCategory: ((LibraryCategory, Boolean) -> Unit)? = null,
  onApplyPreset: ((SourcePreset) -> Unit)? = null,
) {
  val strings = LocalAynoxStrings.current
  val lang = strings.inferredLanguage()
  var filterText by remember { mutableStateOf("") }
  var expandedCategoryIds by remember {
    mutableStateOf(
      setOf(
        LibraryCategory.MATH_STATS.id,
        LibraryCategory.CS_PROGRAMMING.id,
        LibraryCategory.GENERAL_MULTIDISCIPLINARY.id,
      ),
    )
  }

  val filtered =
    remember(providers, filterText, lang) {
      val q = filterText.trim().lowercase()
      if (q.isEmpty()) providers
      else providers.filter { provider ->
        provider.name.lowercase().contains(q) ||
          provider.tagline.lowercase().contains(q) ||
          provider.supportedLanguages.any { l -> l.lowercase().contains(q) } ||
          strings.libraryCategoryTitle(provider.primaryCategory, lang).lowercase().contains(q)
      }
    }

  val groupedByCategory =
    remember(filtered) {
      LibraryCategory.entries.mapNotNull { cat ->
        val list = filtered.filter { it.primaryCategory == cat }
        if (list.isEmpty()) null else cat to list
      }
    }

  val enabledCount =
    remember(providers, disabledProviderIds) {
      providers.count { it.id !in disabledProviderIds }
    }

  val flatRows =
    remember(groupedByCategory, expandedCategoryIds, filterText) {
      val showAll = filterText.isNotBlank()
      buildList<ManageSourceRow> {
        groupedByCategory.forEach { (category, catProviders) ->
          val isExpanded = showAll || category.id in expandedCategoryIds
          add(ManageSourceRow.CategoryHeader(category, catProviders, isExpanded))
          if (isExpanded) {
            catProviders.forEach { provider ->
              add(ManageSourceRow.ProviderRow(category.id, provider))
            }
          }
        }
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    textContentColor = MaterialTheme.colorScheme.onSurface,
    title = {
      Column {
        Text(strings.manageSources, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
          text = "$enabledCount / ${providers.size} active",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = filterText,
          onValueChange = { filterText = it },
          placeholder = { Text("Filter ${providers.size} libraries…", maxLines = 1) },
          leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
          trailingIcon = {
            if (filterText.isNotEmpty()) {
              IconButton(onClick = { filterText = "" }) {
                Icon(Icons.Filled.Close, contentDescription = strings.close)
              }
            }
          },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("manage_sources_filter_input"),
        )

        if (onApplyPreset != null) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = strings.presetsLabel,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              SourcePreset.entries.forEach { preset ->
                AssistChip(
                  onClick = { onApplyPreset(preset) },
                  label = { Text(presetDisplayLabel(preset, strings), maxLines = 1) },
                  modifier = Modifier.testTag("manage_sources_preset_${preset.id}"),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onEnableAll,
            modifier = Modifier.weight(1f).testTag("manage_sources_enable_all"),
          ) {
            Text(strings.enableAllSources, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          OutlinedButton(
            onClick = onDisableAll,
            modifier = Modifier.weight(1f).testTag("manage_sources_disable_all"),
          ) {
            Text(strings.disableAllSources, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }

        LazyColumn(
          modifier =
            Modifier
              .fillMaxWidth()
              .weight(1f, fill = false)
              .heightIn(max = 280.dp)
              .testTag("manage_sources_lazy_list"),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          items(
            items = flatRows,
            key = { row ->
              when (row) {
                is ManageSourceRow.CategoryHeader -> "hdr_${row.category.id}"
                is ManageSourceRow.ProviderRow -> "src_${row.categoryId}_${row.provider.id}"
              }
            },
            contentType = { row ->
              when (row) {
                is ManageSourceRow.CategoryHeader -> "source_category_header"
                is ManageSourceRow.ProviderRow -> "source_provider_row"
              }
            },
          ) { row ->
            when (row) {
              is ManageSourceRow.CategoryHeader -> {
                val category = row.category
                val catProviders = row.providers
                val catEnabled = catProviders.count { it.id !in disabledProviderIds }
                val allCatEnabled = catEnabled == catProviders.size && catProviders.isNotEmpty()
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerHighest,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                          expandedCategoryIds =
                            if (category.id in expandedCategoryIds) expandedCategoryIds - category.id
                            else expandedCategoryIds + category.id
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("source_category_header_${category.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                      modifier = Modifier.weight(1f).padding(end = 6.dp),
                    ) {
                      Icon(
                        imageVector = if (row.isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                      )
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = strings.libraryCategoryTitle(category, lang),
                          style = MaterialTheme.typography.labelLarge,
                          fontWeight = FontWeight.Bold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                          text = "$catEnabled / ${catProviders.size}",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.primary,
                        )
                      }
                    }
                    Switch(
                      checked = allCatEnabled,
                      onCheckedChange = { checked ->
                        if (onToggleCategory != null) {
                          onToggleCategory(category, checked)
                        } else {
                          catProviders.forEach { p ->
                            val isDisabled = p.id in disabledProviderIds
                            if (checked && isDisabled) onToggleProvider(p.id)
                            else if (!checked && !isDisabled) onToggleProvider(p.id)
                          }
                        }
                      },
                      modifier =
                        Modifier
                          .minimumInteractiveComponentSize()
                          .testTag("source_category_toggle_${category.id}"),
                    )
                  }
                }
              }

              is ManageSourceRow.ProviderRow -> {
                val provider = row.provider
                val isEnabled = provider.id !in disabledProviderIds
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = MaterialTheme.colorScheme.surfaceContainer,
                  modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Column(
                      modifier = Modifier.weight(1f).padding(end = 8.dp),
                      verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                      Text(
                        text = provider.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = provider.tagline,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        SourceBadgeChip(
                          label = provider.supportedLanguages.take(2).joinToString("/").uppercase(),
                          isHighlight = false,
                        )
                        SourceBadgeChip(
                          label = strings.accessTypeLabel(provider.accessType),
                          isHighlight = provider.accessType == SourceAccessType.PUBLIC_DOMAIN,
                        )
                        SourceBadgeChip(
                          label = provider.supportedFormats.take(2).joinToString("/") { it.label },
                          isHighlight = false,
                        )
                        Icon(
                          imageVector =
                            when (provider.functionalityStatus) {
                              SourceFunctionalityStatus.FULLY_FUNCTIONAL -> Icons.Filled.CheckCircle
                              SourceFunctionalityStatus.RESTRICTED -> Icons.Filled.Lock
                              SourceFunctionalityStatus.UNAVAILABLE -> Icons.Filled.CloudOff
                              SourceFunctionalityStatus.SEARCH_ONLY -> Icons.Filled.Public
                            },
                          contentDescription = strings.statusLabel(provider.functionalityStatus),
                          tint =
                            when (provider.functionalityStatus) {
                              SourceFunctionalityStatus.FULLY_FUNCTIONAL -> MaterialTheme.colorScheme.primary
                              SourceFunctionalityStatus.RESTRICTED, SourceFunctionalityStatus.UNAVAILABLE -> MaterialTheme.colorScheme.error
                              SourceFunctionalityStatus.SEARCH_ONLY -> MaterialTheme.colorScheme.tertiary
                            },
                          modifier = Modifier.size(14.dp),
                        )
                      }
                    }
                    Switch(
                      checked = isEnabled,
                      onCheckedChange = { onToggleProvider(provider.id) },
                      modifier =
                        Modifier
                          .minimumInteractiveComponentSize()
                          .testTag("source_toggle_${provider.id}"),
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        modifier = Modifier.testTag("manage_sources_done_btn"),
      ) {
        Text(strings.close)
      }
    },
    modifier = Modifier.testTag("manage_sources_dialog"),
  )
}

private sealed interface ManageSourceRow {
  data class CategoryHeader(
    val category: LibraryCategory,
    val providers: List<ProviderDescriptor>,
    val isExpanded: Boolean,
  ) : ManageSourceRow

  data class ProviderRow(
    val categoryId: String,
    val provider: ProviderDescriptor,
  ) : ManageSourceRow
}

@Composable
private fun SourceBadgeChip(
  label: String,
  isHighlight: Boolean,
) {
  Surface(
    shape = RoundedCornerShape(6.dp),
    color =
      if (isHighlight) MaterialTheme.colorScheme.secondaryContainer
      else MaterialTheme.colorScheme.surface,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color =
        if (isHighlight) MaterialTheme.colorScheme.onSecondaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
    )
  }
}

private fun presetDisplayLabel(
  preset: SourcePreset,
  strings: AynoxStrings,
): String =
  when (preset) {
    SourcePreset.MATHEMATICS -> strings.presetMath
    SourcePreset.PROGRAMMING -> strings.presetProgramming
    SourcePreset.ARABIC -> strings.presetArabic
    SourcePreset.FRENCH -> strings.presetFrench
    SourcePreset.ENGLISH -> strings.presetEnglish
    SourcePreset.ACADEMIC_RESEARCH -> strings.presetAcademic
  }
