package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookItem
import com.example.core.model.LibraryCategory
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.IslamicSubcategory
import com.example.ui.components.BookCatalogCard
import com.example.ui.components.CategoryDetailHeader
import com.example.ui.components.FeaturedLibrariesStrip
import com.example.ui.components.LibraryCategoryGridCard
import com.example.ui.components.ManageSourcesDialog
import com.example.ui.components.ProviderStatusStrip
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.ExploreMode
import com.example.ui.viewmodel.PremiumViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverScreen(
  viewModel: DiscoverViewModel,
  premiumViewModel: PremiumViewModel,
  onBookSelected: (BookItem) -> Unit,
  onOpenReader: (String) -> Unit,
  onOpenExternalUrl: (String) -> Unit,
  onOpenFilters: () -> Unit,
  onOpenAiAssistant: () -> Unit,
  onOpenCompare: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
  val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
  val downloadTasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
  val downloadedIds by viewModel.downloadedIds.collectAsStateWithLifecycle()
  val downloadedBooksById by viewModel.downloadedBooksById.collectAsStateWithLifecycle()
  val disabledProviderIds by viewModel.disabledProviderIds.collectAsStateWithLifecycle()
  val pendingAutoOpenBookId by viewModel.pendingAutoOpenBookId.collectAsStateWithLifecycle()
  val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
  val queueIds by viewModel.queueIds.collectAsStateWithLifecycle()
  val compareBooks by viewModel.compareBooks.collectAsStateWithLifecycle()
  val opdsConfig by premiumViewModel.opdsConfig.collectAsStateWithLifecycle()
  val premState by premiumViewModel.uiState.collectAsStateWithLifecycle()
  LaunchedEffect(uiState.exploreMode) {
    if (uiState.exploreMode == ExploreMode.PREMIUM) {
      premiumViewModel.ensureLoaded()
    }
  }
  var showManageSources by remember { mutableStateOf(false) }

  val keyboard = LocalSoftwareKeyboardController.current
  val listState = rememberLazyListState()
  val activeFilterCount = uiState.toFilterDraft().activeCount()
  val compareIds = compareBooks.map { it.id }.toSet()
  val enabledSourceCount = viewModel.availableProviders.count { it.id !in disabledProviderIds }
  val lang = strings.inferredLanguage()
  val selectedCategory = uiState.selectedLibraryCategory
  val categoryProviders =
    remember(selectedCategory, viewModel.availableProviders) {
      if (selectedCategory == null) emptyList()
      else viewModel.availableProviders.filter { selectedCategory in it.categories }
    }
  val applySubcatFilter =
    selectedCategory == LibraryCategory.ISLAMIC_HERITAGE &&
      uiState.selectedIslamicSubcategory != IslamicSubcategory.ALL
  val rawExactList =
    if (uiState.exactMatches.isNotEmpty() || uiState.broaderResults.isNotEmpty()) uiState.exactMatches
    else uiState.books
  val rawBroaderList =
    if (uiState.exactMatches.isNotEmpty() || uiState.broaderResults.isNotEmpty()) uiState.broaderResults
    else emptyList()
  val exactList =
    remember(rawExactList, applySubcatFilter, uiState.selectedIslamicSubcategory) {
      if (!applySubcatFilter) rawExactList
      else {
        val filtered = rawExactList.filter { uiState.selectedIslamicSubcategory in HomeCategoryClassifier.classifyIslamicSubcategories(it) }
        filtered.ifEmpty { rawExactList }
      }
    }
  val broaderList =
    remember(rawBroaderList, applySubcatFilter, uiState.selectedIslamicSubcategory) {
      if (!applySubcatFilter) rawBroaderList
      else rawBroaderList.filter { uiState.selectedIslamicSubcategory in HomeCategoryClassifier.classifyIslamicSubcategories(it) }
    }

  BackHandler(enabled = selectedCategory != null) {
    viewModel.exitLibraryCategory()
  }

  LaunchedEffect(selectedCategory) {
    listState.scrollToItem(0)
  }

  LaunchedEffect(pendingAutoOpenBookId) {
    val targetId = pendingAutoOpenBookId ?: return@LaunchedEffect
    viewModel.consumePendingAutoOpen()
    onOpenReader(targetId)
  }

  val reachedBottom by remember {
    derivedStateOf {
      val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
      val total = listState.layoutInfo.totalItemsCount
      total > 3 && lastVisible >= total - 3
    }
  }

  LaunchedEffect(reachedBottom, uiState.hasMore, uiState.isLoading, uiState.isLoadingMore) {
    if (reachedBottom && uiState.hasMore && !uiState.isLoading && !uiState.isLoadingMore) {
      viewModel.loadNextPage()
    }
  }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(modifier = Modifier.fillMaxSize().widthIn(max = 860.dp)) {
      // Pinned Explore Mode Tabs (All / Free / Premium)
      SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
      ) {
        val modes = listOf(
          ExploreMode.ALL to strings.exploreAll,
          ExploreMode.FREE to strings.exploreFree,
          ExploreMode.PREMIUM to strings.explorePremium,
        )
        modes.forEachIndexed { idx, (mode, label) ->
          SegmentedButton(
            selected = uiState.exploreMode == mode,
            onClick = { viewModel.setExploreMode(mode) },
            shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
            modifier = Modifier.testTag("explore_mode_${mode.name.lowercase()}"),
          ) {
            Text(label, maxLines = 1)
          }
        }
      }

      // Pinned Search Bar + Full-Screen Filter Launch + AI Sparkle Launch
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = uiState.queryText,
          onValueChange = viewModel::onQueryChange,
          placeholder = {
            val hint =
              when {
                selectedCategory != null ->
                  strings.searchWithinCategoryHint.format(strings.libraryCategoryTitle(selectedCategory, lang))
                uiState.exploreMode == ExploreMode.PREMIUM -> strings.searchPremiumHint
                else -> strings.searchHint
              }
            Text(hint, maxLines = 1)
          },
          leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
          trailingIcon = {
            if (uiState.isLoading) {
              IconButton(onClick = viewModel::cancelSearch) {
                Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
              }
            } else if (uiState.queryText.isNotEmpty()) {
              IconButton(onClick = { viewModel.onQueryChange("") }) {
                Icon(Icons.Filled.Clear, contentDescription = "Clear search")
              }
            }
          },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions =
            KeyboardActions(
              onSearch = {
                keyboard?.hide()
                viewModel.submitSearch()
              },
            ),
          shape = RoundedCornerShape(16.dp),
          modifier =
            Modifier
              .weight(1f)
              .onFocusChanged { focus ->
                if (focus.isFocused && uiState.queryText.isBlank()) {
                  viewModel.setPreSearchMode(true)
                }
              }
              .testTag("discover_search_input"),
        )

        Surface(
          shape = RoundedCornerShape(14.dp),
          color =
            if (activeFilterCount > 0) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          IconButton(
            onClick = onOpenFilters,
            modifier = Modifier.testTag("toggle_filters_button"),
          ) {
            BadgedBox(
              badge = {
                if (activeFilterCount > 0) {
                  Badge { Text(activeFilterCount.toString()) }
                }
              },
            ) {
              Icon(
                Icons.Filled.FilterList,
                contentDescription = strings.filtersTitle,
                tint =
                  if (activeFilterCount > 0) MaterialTheme.colorScheme.onPrimaryContainer
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          IconButton(
            onClick = onOpenAiAssistant,
            modifier = Modifier.testTag("open_ai_assistant_btn"),
          ) {
            Icon(
              Icons.Filled.AutoAwesome,
              contentDescription = strings.aiAssistantTitle,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
        }
      }

      // Lazy Search Scope Controls: Smart 5–8 sources vs Search All Libraries + Manage Sources
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FilterChip(
          selected = uiState.searchAllLibraries,
          onClick = viewModel::toggleSearchAllLibraries,
          leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(strings.searchAllLibraries, maxLines = 1) },
          modifier = Modifier.testTag("discover_search_all_chip"),
        )
        AssistChip(
          onClick = { showManageSources = true },
          leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text("${strings.manageSources} ($enabledSourceCount/${viewModel.availableProviders.size})", maxLines = 1) },
          modifier = Modifier.testTag("discover_manage_sources_btn"),
        )
      }

      if (compareBooks.isNotEmpty()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          AssistChip(
            onClick = onOpenCompare,
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text("${strings.compareEditions} (${compareBooks.size})") },
            modifier = Modifier.testTag("open_compare_chip"),
          )
          TextButton(onClick = viewModel::clearCompareBooks) {
            Text("Clear")
          }
        }
      }

      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("discover_lazy_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (selectedCategory != null) {
          item(key = "category_detail_header") {
            CategoryDetailHeader(
              category = selectedCategory,
              categoryProviders = categoryProviders,
              disabledProviderIds = disabledProviderIds,
              selectedAccessType = uiState.accessTypeFilter,
              selectedProviderIds = uiState.selectedProviderIds,
              onBackToCategories = viewModel::exitLibraryCategory,
              onExploreTopBooks = { viewModel.browseCategoryTopBooks(selectedCategory) },
              onSelectTopic = { topic -> viewModel.submitSearch(topic) },
              onSelectAccessType = viewModel::updateAccessTypeFilter,
              onSelectSingleProvider = viewModel::toggleProviderFilter,
              selectedIslamicSubcategory = uiState.selectedIslamicSubcategory,
              onSelectIslamicSubcategory = viewModel::selectIslamicSubcategory,
            )
          }
        }

        // Predictive Pre-Search UX Panel
        if (uiState.isPreSearchMode) {
          val sug = uiState.liveSuggestions
          item {
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().testTag("pre_search_panel"),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text("Instant Discovery", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                  TextButton(onClick = { viewModel.setPreSearchMode(false) }) { Text("Hide") }
                }

                if (recentSearches.isNotEmpty()) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text("Recent Searches", style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = viewModel::clearRecentSearches) { Text("Clear") }
                  }
                  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    recentSearches.take(5).forEach { rec ->
                      AssistChip(
                        onClick = { viewModel.submitSearch(rec.query) },
                        leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(rec.query) },
                      )
                    }
                  }
                }

                if (sug.matchingCachedBooks.isNotEmpty()) {
                  Text("Instant Local Cache Matches", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                  sug.matchingCachedBooks.take(4).forEach { cached ->
                    Row(
                      modifier =
                        Modifier
                          .fillMaxWidth()
                          .clip(RoundedCornerShape(10.dp))
                          .clickable {
                            viewModel.rememberBook(cached)
                            onBookSelected(cached)
                          }
                          .padding(vertical = 6.dp, horizontal = 4.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                      Column(modifier = Modifier.weight(1f)) {
                        Text(cached.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        Text("${cached.primaryAuthor} • ${cached.providerName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                      }
                    }
                  }
                }

                if (sug.matchingAuthors.isNotEmpty()) {
                  Text("Suggested Authors", style = MaterialTheme.typography.labelMedium)
                  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    sug.matchingAuthors.forEach { author ->
                      AssistChip(
                        onClick = { viewModel.searchAuthor(author) },
                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(author) },
                      )
                    }
                  }
                }

                if (sug.trendingQueries.isNotEmpty()) {
                  Text("Trending Topics", style = MaterialTheme.typography.labelMedium)
                  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    sug.trendingQueries.forEach { trend ->
                      AssistChip(
                        onClick = { viewModel.submitSearch(trend) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(trend) },
                      )
                    }
                  }
                }

                if (sug.matchingCategories.isNotEmpty()) {
                  Text("Categories", style = MaterialTheme.typography.labelMedium)
                  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    sug.matchingCategories.take(6).forEach { cat ->
                      AssistChip(
                        onClick = { viewModel.searchSubject(cat.queryTerm) },
                        label = { Text(cat.labelEn) },
                      )
                    }
                  }
                }
              }
            }
          }
        } else if (uiState.liveSuggestions.matchingTitles.isNotEmpty() || uiState.liveSuggestions.similarQueries.isNotEmpty()) {
          // Compact horizontal suggestion chips when actively searching/typing
          item {
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              uiState.liveSuggestions.similarQueries.forEach { sug ->
                AssistChip(
                  onClick = { viewModel.submitSearch(sug) },
                  label = { Text(sug) },
                )
              }
              uiState.liveSuggestions.matchingTitles.take(3).forEach { t ->
                AssistChip(
                  onClick = { viewModel.submitSearch(t) },
                  label = { Text(t) },
                )
              }
            }
          }
        }

        // Distinct Premium Banner & OPDS Config
        if (uiState.exploreMode == ExploreMode.PREMIUM) {
          item {
            Box(
              modifier = Modifier.fillMaxWidth().height(126.dp).clip(RoundedCornerShape(22.dp)),
            ) {
              Image(
                painter = painterResource(id = R.drawable.img_premium_banner),
                contentDescription = stringResource(R.string.cd_premium_banner),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
              Box(
                modifier =
                  Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0x550E1412), Color(0xE00E1412))))
                    .padding(16.dp),
              ) {
                Column(modifier = Modifier.align(Alignment.BottomStart)) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = Color(0xFFE6B664))
                    Text("AYNOX Premium Sources", style = MaterialTheme.typography.headlineSmall, color = Color(0xFFFFF3DC))
                  }
                  Spacer(Modifier.height(4.dp))
                  Text(
                    "Commercial storefronts, retail pricing, and authenticated OPDS 1.2/2.0 catalogs",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFD9CDB8),
                  )
                }
              }
            }
          }

          item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("Integrated Premium Servers", style = MaterialTheme.typography.titleMedium)
              premiumViewModel.premiumProviders.forEach { provider ->
                val isOpds = provider.id == "opds_premium"
                Card(
                  shape = RoundedCornerShape(14.dp),
                  colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                  ) {
                    Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Column(modifier = Modifier.weight(1f)) {
                      Text(provider.name, style = MaterialTheme.typography.titleSmall)
                      Text(provider.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                      Text(
                        text = "Languages: ${provider.supportedLanguages.joinToString(", ").uppercase()} • ${provider.authNote}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                      )
                    }
                    if (isOpds) {
                      OutlinedButton(
                        onClick = premiumViewModel::openOpdsDialog,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("configure_opds_button"),
                      ) {
                        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (opdsConfig.isEnabled) "Edit" else "Connect")
                      }
                    }
                  }
                }
              }
            }
          }
        }

        if (!isOnline) {
          item {
            Surface(
              color = MaterialTheme.colorScheme.tertiaryContainer,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(Icons.Filled.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Text(strings.offlineBanner, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
              }
            }
          }
        }

        if (uiState.providerStatuses.isNotEmpty()) {
          item {
            ProviderStatusStrip(
              statuses = uiState.providerStatuses,
              onRetryAll = viewModel::retrySearch,
            )
          }
        }

        if (uiState.isLoading || uiState.isStreamingPartial) {
          item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${uiState.completedSourcesCount} / ${uiState.targetSourcesCount} sources",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.testTag("discover_progress_counter"),
                )
                TextButton(
                  onClick = viewModel::cancelSearch,
                  modifier = Modifier.testTag("discover_cancel_search_btn"),
                ) {
                  Icon(Icons.Filled.Clear, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(strings.cancelSearch)
                }
              }
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
          }
        }

        // Timed Latency & Stale-While-Revalidate status line
        if (uiState.books.isNotEmpty() || uiState.elapsedMs > 0L) {
          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text =
                  buildString {
                    append("${uiState.books.size} results")
                    if (uiState.elapsedMs > 0L) append(" • ${uiState.elapsedMs} ms")
                    if (uiState.fromCache) append(" • Instant Cache")
                    if (uiState.isStreamingPartial) append(" • Streaming…")
                  },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
              if (uiState.isRevalidating) {
                Text(
                  text = "Refreshing live sources…",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.secondary,
                )
              }
            }
          }
        }

        // Smart Spelling Correction & Original-Query Bypass Banner
        if (uiState.hasSearchedOnce && !uiState.isPreSearchMode) {
          val showAutoAppliedBanner =
            uiState.autoAppliedCorrection &&
              uiState.originalQuery.isNotBlank() &&
              !uiState.effectiveQuery.equals(uiState.originalQuery, ignoreCase = true)
          val showDidYouMeanBanner =
            !uiState.autoAppliedCorrection &&
              !uiState.spellingSuggestion.isNullOrBlank() &&
              !uiState.spellingSuggestion.equals(uiState.originalQuery, ignoreCase = true)
          if (showAutoAppliedBanner || showDidYouMeanBanner) {
            item(key = "spelling_correction_banner") {
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth().testTag("spelling_correction_banner"),
              ) {
                Column(
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                  verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                  if (showAutoAppliedBanner) {
                    Text(
                      text = strings.showingResultsForFormat.format(uiState.effectiveQuery),
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    TextButton(
                      onClick = viewModel::searchOriginalUnchanged,
                      contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                      modifier = Modifier.testTag("search_instead_original_btn"),
                    ) {
                      Text(
                        text = strings.searchInsteadForFormat.format(uiState.originalQuery),
                        style = MaterialTheme.typography.labelLarge,
                      )
                    }
                  } else if (showDidYouMeanBanner) {
                    val suggestion = uiState.spellingSuggestion.orEmpty()
                    TextButton(
                      onClick = { viewModel.acceptSpellingSuggestion(suggestion) },
                      contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                      modifier = Modifier.testTag("did_you_mean_btn"),
                    ) {
                      Text(
                        text = strings.didYouMeanFormat.format(suggestion),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                      )
                    }
                  }
                }
              }
            }
          }
        }

        // Skeleton Cards when loading first partial wave
        if (uiState.isLoading && uiState.books.isEmpty()) {
          items(3) {
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
              modifier = Modifier.fillMaxWidth().height(130.dp),
            ) {}
          }
        }

        if (!uiState.hasSearchedOnce && !uiState.isLoading && !uiState.isStreamingPartial && uiState.books.isEmpty()) {
          if (selectedCategory == null) {
            item(key = "discover_ready_card") {
              Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().testTag("discover_ready_card"),
              ) {
                Column(
                  modifier = Modifier.padding(20.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Text(
                    text = strings.discoverReadyTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = strings.discoverReadyHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    listOf("Exo7 Math", "Python", "Arabic Literature", "OpenStax", "Algebra").forEach { topic ->
                      AssistChip(
                        onClick = { viewModel.submitSearch(topic) },
                        label = { Text(topic) },
                        modifier = Modifier.testTag("discover_quick_topic_${topic.lowercase().replace(" ", "_")}"),
                      )
                    }
                  }
                }
              }
            }

            item(key = "featured_libraries_strip") {
              FeaturedLibrariesStrip(
                onOpenCategoryAndSearch = { cat, q -> viewModel.openCategoryWithQuery(cat, q) },
              )
            }

            item(key = "explore_categories_header") {
              Row(
                modifier = Modifier.fillMaxWidth().testTag("explore_categories_section"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = strings.browseLibraryCategories,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "${LibraryCategory.entries.size} • ${viewModel.availableProviders.size}",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }

            items(LibraryCategory.entries.chunked(2), key = { row -> row.joinToString("_") { it.id } }) { pair ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                pair.forEach { cat ->
                  val inCategory = viewModel.availableProviders.filter { cat in it.categories }
                  val enabledInCat = inCategory.count { it.id !in disabledProviderIds }
                  LibraryCategoryGridCard(
                    category = cat,
                    sourceCount = inCategory.size,
                    enabledCount = enabledInCat,
                    onClick = { viewModel.openLibraryCategory(cat) },
                    modifier = Modifier.weight(1f),
                  )
                }
                if (pair.size == 1) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
          }
        } else if (!uiState.isLoading && !uiState.isStreamingPartial && uiState.books.isEmpty()) {
          item(key = "no_matches_empty_card") {
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().testTag("no_exact_matches_banner"),
            ) {
              Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Image(
                  painter = painterResource(id = R.drawable.img_empty_shelf),
                  contentDescription = stringResource(R.string.cd_empty_shelf),
                  modifier = Modifier.height(140.dp).clip(RoundedCornerShape(14.dp)),
                  contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                  text = uiState.errorMessage ?: strings.noExactMatchesTitle,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                )
                if (uiState.errorMessage == null) {
                  Text(
                    text = strings.noExactMatchesHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(Modifier.height(4.dp))
                Button(onClick = viewModel::retrySearch) {
                  Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(strings.retry)
                }
              }
            }
          }
        } else {
          if (uiState.noExactMatchesFound && !uiState.isLoading && !uiState.isStreamingPartial && uiState.broaderResults.isNotEmpty()) {
            item(key = "no_exact_matches_banner") {
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth().testTag("no_exact_matches_banner"),
              ) {
                Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Text(
                    text = strings.noExactMatchesTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                  )
                  Text(
                    text = strings.noExactMatchesHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                  )
                }
              }
            }
          }

          if (exactList.isNotEmpty() && broaderList.isNotEmpty()) {
            item(key = "exact_matches_header") {
              Text(
                text = strings.exactMatchesHeaderFormat.format(exactList.size),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp).testTag("exact_matches_header"),
              )
            }
          }

          items(exactList, key = { "exact_${it.id}" }) { book ->
            val dlEntity = downloadedBooksById[book.id]
            val hasProgress = dlEntity != null && (dlEntity.progressPercent > 0f || dlEntity.lastReadAt > 0L)
            BookCatalogCard(
              book = book,
              isDownloaded = book.id in downloadedIds,
              hasReadingProgress = hasProgress,
              isFavorite = book.id in favoriteIds,
              isInQueue = book.id in queueIds,
              isCompared = book.id in compareIds,
              downloadTask = downloadTasks[book.id],
              onOpenDetails = {
                viewModel.rememberBook(book)
                onBookSelected(book)
              },
              onToggleFavorite = { viewModel.toggleFavorite(book) },
              onToggleQueue = { viewModel.toggleReadingQueue(book) },
              onToggleCompare = { viewModel.toggleCompareBook(book) },
              onDownload = { opt -> viewModel.startDownload(book, opt) },
              onDownloadAndRead = { opt -> viewModel.downloadAndRead(book, opt) },
              onCancelDownload = { viewModel.cancelDownload(book.id) },
              onRetryDownload = { viewModel.retryDownload(book.id) },
              onOpenOfflineReader = { onOpenReader(book.id) },
              onOpenExternalStore = onOpenExternalUrl,
            )
          }

          if (broaderList.isNotEmpty()) {
            item(key = "broader_results_header") {
              Text(
                text = strings.broaderRelatedHeaderFormat.format(broaderList.size),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 8.dp).testTag("broader_results_header"),
              )
            }

            items(broaderList, key = { "broader_${it.id}" }) { book ->
              val dlEntity = downloadedBooksById[book.id]
              val hasProgress = dlEntity != null && (dlEntity.progressPercent > 0f || dlEntity.lastReadAt > 0L)
              BookCatalogCard(
                book = book,
                isDownloaded = book.id in downloadedIds,
                hasReadingProgress = hasProgress,
                isFavorite = book.id in favoriteIds,
                isInQueue = book.id in queueIds,
                isCompared = book.id in compareIds,
                downloadTask = downloadTasks[book.id],
                onOpenDetails = {
                  viewModel.rememberBook(book)
                  onBookSelected(book)
                },
                onToggleFavorite = { viewModel.toggleFavorite(book) },
                onToggleQueue = { viewModel.toggleReadingQueue(book) },
                onToggleCompare = { viewModel.toggleCompareBook(book) },
                onDownload = { opt -> viewModel.startDownload(book, opt) },
                onDownloadAndRead = { opt -> viewModel.downloadAndRead(book, opt) },
                onCancelDownload = { viewModel.cancelDownload(book.id) },
                onRetryDownload = { viewModel.retryDownload(book.id) },
                onOpenOfflineReader = { onOpenReader(book.id) },
                onOpenExternalStore = onOpenExternalUrl,
              )
            }
          }
        }

        if (uiState.isLoadingMore) {
          item {
            Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
          }
        } else if (uiState.hasMore && uiState.books.isNotEmpty()) {
          item {
            OutlinedButton(
              onClick = viewModel::loadNextPage,
              modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
            ) {
              Text("Load More Books (Page ${uiState.currentPage + 1})")
            }
          }
        }

        if (uiState.exploreMode == ExploreMode.PREMIUM) {
          item {
            Spacer(Modifier.height(8.dp))
            Text("External Platforms & API Transparency", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "AYNOX never scrapes closed websites or bypasses DRM/paywalls. Platforms below lack open public APIs:",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          items(premiumViewModel.ecosystemNotices, key = { it.id }) { notice ->
            Card(
              shape = RoundedCornerShape(14.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    Text(notice.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                  }
                  Text(notice.statusLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                }
                Text("Languages: ${notice.languages}", style = MaterialTheme.typography.labelSmall)
                Text(notice.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { onOpenExternalUrl(notice.officialUrl) }) {
                  Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(strings.officialStore)
                }
              }
            }
          }
        }
      }
    }
  }

  if (premState.showOpdsDialog) {
    OpdsConfigDialog(
      initial = opdsConfig,
      onDismiss = premiumViewModel::closeOpdsDialog,
      onSave = { cfg ->
        premiumViewModel.saveOpdsConfig(cfg)
        viewModel.retrySearch()
      },
    )
  }

  if (showManageSources) {
    ManageSourcesDialog(
      providers = viewModel.availableProviders,
      disabledProviderIds = disabledProviderIds,
      onToggleProvider = viewModel::toggleProviderEnabled,
      onEnableAll = viewModel::enableAllProviders,
      onDisableAll = viewModel::disableAllProviders,
      onDismiss = { showManageSources = false },
      onToggleCategory = viewModel::toggleCategoryProviders,
      onApplyPreset = viewModel::applySourcePreset,
    )
  }
}
