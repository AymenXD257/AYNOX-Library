package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.AvailabilityFilter
import com.example.core.model.BookCategories
import com.example.core.model.FormatFilter
import com.example.core.model.LanguageFilter
import com.example.core.model.PriceFilter
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import com.example.core.model.SearchField
import com.example.core.model.SortOption
import com.example.core.model.YearFilter
import com.example.ui.viewmodel.ExploreMode
import com.example.ui.viewmodel.FilterDraft

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterScreen(
  initialDraft: FilterDraft,
  exploreMode: ExploreMode,
  availableProviders: List<ProviderDescriptor>,
  suggestedAuthors: List<String>,
  onApply: (FilterDraft) -> Unit,
  onBack: () -> Unit,
  searchAllLibraries: Boolean = false,
  onToggleSearchAllLibraries: (() -> Unit)? = null,
  onOpenManageSources: (() -> Unit)? = null,
  hasCitationMetrics: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  var draft by remember(initialDraft) { mutableStateOf(initialDraft) }
  val activeCount = draft.activeCount()

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = if (activeCount > 0) "${strings.filtersTitle} ($activeCount)" else strings.filtersTitle,
            fontWeight = FontWeight.Bold,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("filters_back_btn"),
          ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.close)
          }
        },
        actions = {
          TextButton(
            onClick = { draft = FilterDraft() },
            enabled = activeCount > 0,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("filters_reset_all_btn"),
          ) {
            Icon(Icons.Filled.RestartAlt, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text(strings.resetAll)
          }
        },
      )
    },
    bottomBar = {
      Surface(
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = if (activeCount == 0) "No filters active" else "$activeCount filter(s) selected",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = strings.sortedByFormat.format(strings.sortOptionLabel(draft.sortOption)),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Button(
            onClick = {
              onApply(draft)
              onBack()
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("filters_apply_btn"),
          ) {
            Icon(Icons.Filled.Check, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(strings.applyFilters)
          }
        }
      }
    },
    modifier = modifier.testTag("filter_screen"),
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 820.dp).testTag("filter_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (onToggleSearchAllLibraries != null || onOpenManageSources != null) {
          item {
            ExpandableFilterSection(
              title = "Library Search Scope",
              subtitle = if (searchAllLibraries) strings.searchAllLibraries else "Smart 5–8 Sources",
              initiallyExpanded = true,
            ) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                if (onToggleSearchAllLibraries != null) {
                  FilterChip(
                    selected = searchAllLibraries,
                    onClick = onToggleSearchAllLibraries,
                    leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null) },
                    label = { Text(strings.searchAllLibraries) },
                    modifier = Modifier.testTag("filter_search_all_chip"),
                  )
                }
                if (onOpenManageSources != null) {
                  androidx.compose.material3.OutlinedButton(
                    onClick = onOpenManageSources,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("filter_manage_sources_btn"),
                  ) {
                    Icon(Icons.Filled.Tune, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("${strings.manageSources} (${availableProviders.size})")
                  }
                }
              }
            }
          }
        }

        item {
          ExpandableFilterSection(
            title = strings.sortingTitle,
            subtitle = strings.sortOptionLabel(draft.sortOption),
            initiallyExpanded = true,
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              val sortChoices =
                remember(hasCitationMetrics, draft.sortOption) {
                  if (hasCitationMetrics || draft.sortOption == SortOption.MOST_CITED) SortOption.entries
                  else SortOption.entries.filter { it != SortOption.MOST_CITED }
                }
              sortChoices.forEach { option ->
                FilterChip(
                  selected = draft.sortOption == option,
                  onClick = { draft = draft.copy(sortOption = option) },
                  label = { Text(strings.sortOptionLabel(option)) },
                  modifier = Modifier.testTag("filter_sort_${option.name.lowercase()}"),
                )
              }
            }
          }
        }

        item {
          ExpandableFilterSection(
            title = "Search Field Scope",
            subtitle = draft.searchField.label,
            initiallyExpanded = true,
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              SearchField.entries.forEach { field ->
                FilterChip(
                  selected = draft.searchField == field,
                  onClick = { draft = draft.copy(searchField = field) },
                  label = { Text(field.label) },
                )
              }
            }
          }
        }

        item {
          ExpandableFilterSection(
            title = "Categories & Subjects",
            subtitle = draft.categoryFilter.ifBlank { "All Categories" },
            initiallyExpanded = draft.categoryFilter.isNotBlank(),
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FilterChip(
                selected = draft.categoryFilter.isBlank(),
                onClick = { draft = draft.copy(categoryFilter = "") },
                label = { Text("All") },
              )
              BookCategories.defaults.forEach { cat ->
                FilterChip(
                  selected = draft.categoryFilter.equals(cat.queryTerm, ignoreCase = true),
                  onClick = {
                    val next = if (draft.categoryFilter.equals(cat.queryTerm, ignoreCase = true)) "" else cat.queryTerm
                    draft = draft.copy(categoryFilter = next)
                  },
                  label = { Text(cat.labelEn) },
                )
              }
            }
          }
        }

        item {
          ExpandableFilterSection(
            title = "Language",
            subtitle = draft.languageFilter.label,
            initiallyExpanded = true,
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              LanguageFilter.entries.forEach { lang ->
                FilterChip(
                  selected = draft.languageFilter == lang,
                  onClick = { draft = draft.copy(languageFilter = lang) },
                  label = { Text(lang.label) },
                  modifier = Modifier.testTag("filter_lang_${lang.name.lowercase()}"),
                )
              }
            }
          }
        }

        item {
          ExpandableFilterSection(
            title = "Book Format",
            subtitle = draft.formatFilter.label,
            initiallyExpanded = true,
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FormatFilter.entries.forEach { fmt ->
                FilterChip(
                  selected = draft.formatFilter == fmt,
                  onClick = { draft = draft.copy(formatFilter = fmt) },
                  label = { Text(fmt.label) },
                )
              }
            }
          }
        }

        item {
          ExpandableFilterSection(
            title = "Availability",
            subtitle = draft.availabilityFilter.label,
            initiallyExpanded = true,
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              AvailabilityFilter.entries.forEach { avail ->
                FilterChip(
                  selected = draft.availabilityFilter == avail,
                  onClick = { draft = draft.copy(availabilityFilter = avail) },
                  label = { Text(avail.label) },
                )
              }
            }
          }
        }

        item {
          ExpandableFilterSection(
            title = "Price",
            subtitle = draft.priceFilter.label,
            initiallyExpanded = draft.priceFilter != PriceFilter.ALL,
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              PriceFilter.entries.forEach { pf ->
                FilterChip(
                  selected = draft.priceFilter == pf,
                  onClick = { draft = draft.copy(priceFilter = pf) },
                  label = { Text(pf.label) },
                )
              }
            }
          }
        }

        item {
          ExpandableFilterSection(
            title = "Publication Year",
            subtitle = draft.yearFilter.label,
            initiallyExpanded = draft.yearFilter != YearFilter.ALL,
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              YearFilter.entries.forEach { yr ->
                FilterChip(
                  selected = draft.yearFilter == yr,
                  onClick = { draft = draft.copy(yearFilter = yr) },
                  label = { Text(yr.label) },
                )
              }
            }
          }
        }

        item {
          ExpandableFilterSection(
            title = "Author Filter",
            subtitle = draft.authorFilter.ifBlank { "Any Author" },
            initiallyExpanded = draft.authorFilter.isNotBlank(),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = draft.authorFilter,
                onValueChange = { draft = draft.copy(authorFilter = it) },
                label = { Text("Filter by author name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
              if (suggestedAuthors.isNotEmpty()) {
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  suggestedAuthors.take(8).forEach { author ->
                    FilterChip(
                      selected = draft.authorFilter.equals(author, ignoreCase = true),
                      onClick = {
                        val next = if (draft.authorFilter.equals(author, ignoreCase = true)) "" else author
                        draft = draft.copy(authorFilter = next)
                      },
                      label = { Text(author) },
                    )
                  }
                }
              }
            }
          }
        }

        item {
          val filteredProviders =
            availableProviders.filter {
              exploreMode == ExploreMode.ALL ||
                (exploreMode == ExploreMode.FREE && it.tier == ProviderTier.FREE) ||
                (exploreMode == ExploreMode.PREMIUM && it.tier == ProviderTier.PREMIUM)
            }
          ExpandableFilterSection(
            title = "Sources & Providers",
            subtitle =
              if (draft.selectedProviderIds.isEmpty()) "All (${filteredProviders.size} active)"
              else "${draft.selectedProviderIds.size} selected",
            initiallyExpanded = draft.selectedProviderIds.isNotEmpty(),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              TextButton(
                onClick = { draft = draft.copy(selectedProviderIds = emptySet()) },
                enabled = draft.selectedProviderIds.isNotEmpty(),
              ) {
                Text("Select All Active Providers")
              }
              filteredProviders.forEach { provider ->
                val checked = provider.id in draft.selectedProviderIds
                Row(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .clickable {
                        val next =
                          if (checked) draft.selectedProviderIds - provider.id
                          else draft.selectedProviderIds + provider.id
                        draft = draft.copy(selectedProviderIds = next)
                      }
                      .padding(vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Checkbox(
                    checked = checked,
                    onCheckedChange = { isChecked ->
                      val next =
                        if (isChecked) draft.selectedProviderIds + provider.id
                        else draft.selectedProviderIds - provider.id
                      draft = draft.copy(selectedProviderIds = next)
                    },
                  )
                  Spacer(Modifier.width(8.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text("${provider.name} (${provider.tier.label})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(provider.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                }
                HorizontalDivider()
              }
            }
          }
        }

        item { Spacer(Modifier.height(16.dp)) }
      }
    }
  }
}

@Composable
private fun ExpandableFilterSection(
  title: String,
  subtitle: String,
  initiallyExpanded: Boolean,
  content: @Composable () -> Unit,
) {
  var expanded by remember { mutableStateOf(initiallyExpanded) }
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Icon(
          imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = if (expanded) "Collapse $title" else "Expand $title",
        )
      }
      AnimatedVisibility(visible = expanded) {
        Column {
          Spacer(Modifier.height(10.dp))
          content()
        }
      }
    }
  }
}
