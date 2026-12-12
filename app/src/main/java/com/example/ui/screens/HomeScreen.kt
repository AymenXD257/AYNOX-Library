package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.NotInterested
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.i18n.AynoxStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookCategory
import com.example.core.model.BookIdentityHelper
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.recommendation.DynamicHomeShelf
import com.example.core.recommendation.DynamicHomeShelfType
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.HomeCategoryId
import com.example.core.recommendation.IslamicSubcategory
import com.example.core.recommendation.RecommendationReasonType
import com.example.core.recommendation.RecommendedBookEntry
import com.example.data.local.DownloadedBookEntity
import com.example.ui.components.BookCoverThumbnail
import com.example.ui.components.BookShelfPosterCard
import com.example.ui.components.FilteredBooksReviewDialog
import com.example.ui.components.HiddenBooksNoticeBanner
import com.example.ui.components.LocalIsOnline
import com.example.ui.components.RestrictedContentBadge
import com.example.ui.components.UserProfileAvatar
import com.example.ui.theme.CairoArabicFamily
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.viewmodel.ExploreMode
import com.example.ui.viewmodel.HomeCategorySection
import com.example.ui.viewmodel.HomeViewModel
import java.util.Calendar

@Composable
fun HomeScreen(
  viewModel: HomeViewModel,
  onOpenSearch: (ExploreMode) -> Unit,
  onSelectCategory: (BookCategory) -> Unit,
  onOpenBookDetail: (BookItem) -> Unit,
  onOpenReader: (String) -> Unit,
  onOpenSettings: () -> Unit,
  onOpenAiAssistant: () -> Unit,
  onOpenDashboard: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
  val appPrefs by viewModel.appPreferences.collectAsStateWithLifecycle()
  val readingNowBooks by viewModel.readingNowBooks.collectAsStateWithLifecycle()
  val downloadedBooks by viewModel.downloadedBooks.collectAsStateWithLifecycle()
  val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
  val todayReadingMinutes by viewModel.todayReadingMinutes.collectAsStateWithLifecycle()
  val downloadedIds =
    remember(downloadedBooks) { downloadedBooks.map { it.bookId }.toSet() }
  var showReviewFilteredDialog by remember { mutableStateOf(false) }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, viewModel) {
    val observer =
      LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
          viewModel.onForegroundResumed()
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      viewModel.cancelScrollPrefetches()
    }
  }

  val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
  val greeting =
    when {
      hour < 12 -> strings.greetingMorning
      hour < 18 -> strings.greetingAfternoon
      else -> strings.greetingEvening
    }

  val safeReadingNowBooks =
    remember(readingNowBooks) { readingNowBooks.distinctBy { it.bookId } }
  val showTopContinueReading =
    uiState.activeCategoryFilter == null && safeReadingNowBooks.isNotEmpty()
  val topContinueSection =
    remember(uiState.sections) {
      uiState.sections.firstOrNull { it.id == HomeCategoryId.CONTINUE_READING }
    }

  val visibleSections =
    remember(uiState.sections, uiState.activeCategoryFilter, showTopContinueReading) {
      val base =
        if (uiState.activeCategoryFilter == null) {
          if (showTopContinueReading) {
            uiState.sections.filter { it.id != HomeCategoryId.CONTINUE_READING }
          } else {
            uiState.sections
          }
        } else {
          uiState.sections.filter { it.id == uiState.activeCategoryFilter }
        }
      base.distinctBy { it.id }
    }
  val safeDynamicShelves =
    remember(uiState.dynamicDiscoveryShelves) {
      uiState.dynamicDiscoveryShelves.distinctBy { it.type.id }
    }

  val seeAllSection =
    remember(uiState.sections, uiState.selectedSeeAllCategory) {
      uiState.selectedSeeAllCategory?.let { catId ->
        uiState.sections.firstOrNull { it.id == catId }
      }
    }

  val feedListState = rememberLazyListState()
  val latestVisibleSections by rememberUpdatedState(visibleSections)
  LaunchedEffect(feedListState, uiState.activeCategoryFilter) {
    snapshotFlow {
      feedListState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
    }
      .distinctUntilChanged()
      .collect { visibleKeys ->
        val sections = latestVisibleSections
        val visibleSet = visibleKeys.toSet()
        sections.forEachIndexed { idx, section ->
          if (section.id.name in visibleSet) {
            viewModel.onCategoryVisible(section.id)
            // Prefetch next category shelf smoothly ahead of scroll
            sections.getOrNull(idx + 1)?.let { next ->
              viewModel.onCategoryVisible(next.id)
            }
          }
        }
      }
  }

  CompositionLocalProvider(LocalIsOnline provides isOnline) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      state = feedListState,
      modifier = Modifier.fillMaxSize().widthIn(max = 960.dp).testTag("home_feed_list"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      // Header: Brand + single-line Online/Offline badge + Greeting & quick actions + Personal Avatar
      item(key = "home_header", contentType = "home_header") {
        Column(
          modifier = Modifier.fillMaxWidth().testTag("home_header"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(40.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  Icons.Filled.AutoStories,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.size(22.dp),
                )
              }
            }
            Text(
              text = strings.appName,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = if (isOnline) StatusOnline else StatusOffline,
              modifier = Modifier.wrapContentWidth().testTag("home_online_status_badge"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp).wrapContentWidth(),
              ) {
                Box(
                  modifier =
                    Modifier
                      .size(6.dp)
                      .clip(CircleShape)
                      .background(Color.White.copy(alpha = 0.92f)),
                )
                Text(
                  text = if (isOnline) strings.online else strings.offline,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = Color.White,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Visible,
                  modifier = Modifier.wrapContentWidth(),
                )
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "$greeting, ${appPrefs.profileName}",
              style = MaterialTheme.typography.headlineSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).padding(end = 8.dp),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
              IconButton(
                onClick = onOpenDashboard,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("home_dashboard_shortcut"),
              ) {
                Surface(
                  shape = CircleShape,
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  modifier = Modifier.size(40.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.BarChart, contentDescription = strings.dashboardTitle)
                  }
                }
              }
              IconButton(
                onClick = { viewModel.refreshHome(forceRefresh = true) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("home_refresh_btn"),
              ) {
                Surface(
                  shape = CircleShape,
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  modifier = Modifier.size(40.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Refresh, contentDescription = strings.retry)
                  }
                }
              }
              IconButton(
                onClick = { onOpenSearch(ExploreMode.ALL) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("home_search_shortcut"),
              ) {
                Surface(
                  shape = CircleShape,
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  modifier = Modifier.size(40.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Search, contentDescription = strings.tabExplore)
                  }
                }
              }
              IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("home_profile_shortcut"),
              ) {
                UserProfileAvatar(
                  avatarPath = appPrefs.profileAvatarPath,
                  displayName = appPrefs.profileName,
                  size = 40.dp,
                )
              }
            }
          }
        }
      }

      // Spotlight Banner
      item(key = "home_spotlight_banner", contentType = "home_spotlight_banner") {
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .height(144.dp)
              .clip(RoundedCornerShape(22.dp))
              .clickable { onOpenSearch(ExploreMode.ALL) },
        ) {
          Image(
            painter = painterResource(id = R.drawable.img_hero_library),
            contentDescription = stringResource(R.string.cd_hero_banner),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(listOf(Color(0xE80B1020), Color(0x9923184A))))
                .padding(18.dp),
          ) {
            Column(modifier = Modifier.align(Alignment.CenterStart)) {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFFE6B664),
                modifier = Modifier.wrapContentWidth(),
              ) {
                Text(
                  text = strings.categories,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = Color(0xFF2B1C00),
                  maxLines = 1,
                  softWrap = false,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp).wrapContentWidth(),
                )
              }
              Spacer(Modifier.height(8.dp))
              Text(
                text = strings.appName,
                style = MaterialTheme.typography.headlineMedium,
                color = Color(0xFFFAF7F2),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = strings.searchHint,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE6DEC8),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      // Reading Goal & Local AYNOX AI Strip
      item(key = "home_quick_strip", contentType = "home_quick_strip") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.weight(1f).clickable(onClick = onOpenDashboard),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.BarChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                  text = strings.quickStatsLabel,
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Text(
                text = "$todayReadingMinutes / ${appPrefs.dailyGoalMinutes} min",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              LinearProgressIndicator(
                progress = { (todayReadingMinutes.toFloat() / appPrefs.dailyGoalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }

          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.weight(1f).clickable(onClick = onOpenAiAssistant).testTag("home_ai_card"),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                Text(
                  text = strings.aiAssistantTitle,
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Text(
                text = strings.localAiTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      // 15-Category Quick Filter Strip (Preserves exact order 1..15)
      item(key = "home_category_pills", contentType = "home_category_pills") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = strings.categories,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            if (uiState.activeCategoryFilter != null) {
              TextButton(
                onClick = { viewModel.selectCategoryFilter(null) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Text(strings.viewAll)
              }
            }
          }
          LazyRow(
            modifier = Modifier.fillMaxWidth().testTag("home_category_pills"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            item(key = "pill_all", contentType = "category_pill") {
              FilterChip(
                selected = uiState.activeCategoryFilter == null,
                onClick = { viewModel.selectCategoryFilter(null) },
                label = { Text(strings.exploreAll, maxLines = 1) },
                modifier = Modifier.testTag("home_category_pill_all"),
              )
            }
            items(HomeCategoryId.ordered, key = { it.name }, contentType = { "category_pill" }) { catId ->
              val selected = uiState.activeCategoryFilter == catId
              FilterChip(
                selected = selected,
                onClick = { viewModel.selectCategoryFilter(catId) },
                leadingIcon = {
                  Icon(
                    imageVector = categoryIcon(catId),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                },
                label = { Text(catId.localizedTitle(strings), maxLines = 1) },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                  ),
                modifier = Modifier.testTag("home_category_pill_${catId.name.lowercase()}"),
              )
            }
          }
        }
      }

      if (uiState.isLoading || uiState.isBackgroundRefreshing) {
        item(key = "home_loading", contentType = "home_loading") {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxWidth().testTag("home_background_refresh_indicator"),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(
                  text = if (uiState.isBackgroundRefreshing) strings.updatingLibraryBackground else strings.loadingShelvesHint,
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
          }
        }
      }

      uiState.errorMessage?.let { err ->
        item(key = "home_error", contentType = "home_error") {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.fillMaxWidth().testTag("home_error_banner"),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
              IconButton(
                onClick = { viewModel.refreshHome(forceRefresh = true) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Filled.Refresh, contentDescription = strings.retry)
              }
            }
          }
        }
      }

      if (uiState.hiddenFilteredCount > 0) {
        item(key = "home_hidden_books_banner", contentType = "hidden_books_banner") {
          HiddenBooksNoticeBanner(
            hiddenCount = uiState.hiddenFilteredCount,
            onReviewClick = { showReviewFilteredDialog = true },
          )
        }
      }

      // Priority Top Slot: Continue Reading when user has active reading progress
      if (showTopContinueReading && topContinueSection != null) {
        item(key = topContinueSection.id.name, contentType = "category_section") {
          HomeOrderedCategorySectionBlock(
            section = topContinueSection,
            isOnline = isOnline,
            isGlobalAutoLoading = uiState.isLoading || uiState.isBackgroundRefreshing,
            readingNowBooks = safeReadingNowBooks,
            downloadedIds = downloadedIds,
            favoriteIds = favoriteIds,
            markedRestrictedBookIds = uiState.markedRestrictedBookIds,
            strings = strings,
            onOpenReader = onOpenReader,
            onRemoveFromReadingNow = viewModel::removeFromReadingNow,
            onOpenBookDetail = { book ->
              viewModel.rememberBook(book)
              onOpenBookDetail(book)
            },
            onToggleFavorite = viewModel::toggleFavorite,
            onDismissRecommendation = viewModel::dismissRecommendation,
            onSeeAll = { viewModel.openSeeAll(topContinueSection.id) },
            onLoadMore = {},
            onLoadCategory = {},
            onExploreCategory = { onOpenSearch(ExploreMode.ALL) },
          )
        }
      }

      // Dynamic YouTube-style personalized discovery shelves (shown only when non-empty)
      if (uiState.activeCategoryFilter == null && safeDynamicShelves.isNotEmpty()) {
        items(
          items = safeDynamicShelves,
          key = { "dynamic_shelf_${it.type.id}" },
          contentType = { "dynamic_discovery_shelf" },
        ) { shelf ->
          DynamicDiscoveryShelfBlock(
            shelf = shelf,
            downloadedIds = downloadedIds,
            favoriteIds = favoriteIds,
            markedRestrictedBookIds = uiState.markedRestrictedBookIds,
            strings = strings,
            onOpenBookDetail = { book ->
              viewModel.rememberBook(book)
              onOpenBookDetail(book)
            },
            onToggleFavorite = viewModel::toggleFavorite,
            onDismissBook = { book -> viewModel.dismissRecommendation(book) },
          )
        }

        item(key = "home_explore_other_categories", contentType = "section_group_header") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("home_explore_other_categories"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            HorizontalDivider(modifier = Modifier.weight(0.15f))
            Text(
              text = strings.exploreOtherCategoriesTitle,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            HorizontalDivider(modifier = Modifier.weight(1f))
          }
        }
      }

      // All 15 Ordered Discovery Categories
      items(visibleSections, key = { it.id.name }, contentType = { "category_section" }) { section ->
        HomeOrderedCategorySectionBlock(
          section = section,
          isOnline = isOnline,
          isGlobalAutoLoading = uiState.isLoading || uiState.isBackgroundRefreshing,
          readingNowBooks = safeReadingNowBooks,
          downloadedIds = downloadedIds,
          favoriteIds = favoriteIds,
          markedRestrictedBookIds = uiState.markedRestrictedBookIds,
          strings = strings,
          onOpenReader = onOpenReader,
          onRemoveFromReadingNow = viewModel::removeFromReadingNow,
          onOpenBookDetail = { book ->
            viewModel.rememberBook(book)
            onOpenBookDetail(book)
          },
          onToggleFavorite = viewModel::toggleFavorite,
          onDismissRecommendation = viewModel::dismissRecommendation,
          onSeeAll = { viewModel.openSeeAll(section.id) },
          onLoadMore = { viewModel.loadMoreForCategory(section.id) },
          onLoadCategory = {
            if (section.id == HomeCategoryId.RECENTLY_ADDED || section.id == HomeCategoryId.FREE_BOOKS) {
              viewModel.refreshHome(forceRefresh = true)
            } else {
              viewModel.discoverCategoryBooks(section.id)
            }
          },
          onExploreCategory = {
            when (section.id) {
              HomeCategoryId.FREE_BOOKS -> onOpenSearch(ExploreMode.FREE)
              HomeCategoryId.CONTINUE_READING,
              HomeCategoryId.RECENTLY_ADDED,
              HomeCategoryId.POPULAR_ACADEMIC,
              HomeCategoryId.RECOMMENDED_BOOKS,
              -> onOpenSearch(ExploreMode.ALL)
              else -> onSelectCategory(section.id.toBookCategory(strings))
            }
          },
          selectedIslamicSubcategory = uiState.selectedIslamicSubcategory,
          onSelectIslamicSubcategory = viewModel::selectIslamicSubcategory,
        )
      }
    }
  }

  // Interactive "See All" Dialog with BackHandler, lazy pagination, & "Search more in Discover" action
  if (seeAllSection != null) {
    BackHandler { viewModel.closeSeeAll() }
    SeeAllCategoryDialog(
      section = seeAllSection,
      readingNowBooks = safeReadingNowBooks,
      downloadedIds = downloadedIds,
      favoriteIds = favoriteIds,
      markedRestrictedBookIds = uiState.markedRestrictedBookIds,
      strings = strings,
      selectedIslamicSubcategory = uiState.selectedIslamicSubcategory,
      onSelectIslamicSubcategory = viewModel::selectIslamicSubcategory,
      onDismiss = { viewModel.closeSeeAll() },
      onOpenReader = { bookId ->
        viewModel.closeSeeAll()
        onOpenReader(bookId)
      },
      onOpenBookDetail = { book ->
        viewModel.rememberBook(book)
        viewModel.closeSeeAll()
        onOpenBookDetail(book)
      },
      onToggleFavorite = viewModel::toggleFavorite,
      onLoadMore = { viewModel.loadMoreForCategory(seeAllSection.id) },
      onSearchInDiscover = {
        val id = seeAllSection.id
        viewModel.closeSeeAll()
        when (id) {
          HomeCategoryId.FREE_BOOKS -> onOpenSearch(ExploreMode.FREE)
          HomeCategoryId.CONTINUE_READING,
          HomeCategoryId.RECENTLY_ADDED,
          HomeCategoryId.POPULAR_ACADEMIC,
          HomeCategoryId.RECOMMENDED_BOOKS,
          -> onOpenSearch(ExploreMode.ALL)
          else -> onSelectCategory(id.toBookCategory(strings))
        }
      },
    )
  }

  if (showReviewFilteredDialog) {
    FilteredBooksReviewDialog(
      candidates = uiState.hiddenFilteredBooks,
      onToggleOverride = viewModel::setBookFilterOverride,
      onOpenBookDetails = { book ->
        showReviewFilteredDialog = false
        viewModel.rememberBook(book)
        onOpenBookDetail(book)
      },
      onDeleteDownloadedBook = viewModel::deleteDownloadedBookSafe,
      onClearOverrides = viewModel::clearBookFilterOverrides,
      onDismiss = { showReviewFilteredDialog = false },
    )
  }
  }
}

@Composable
private fun HomeOrderedCategorySectionBlock(
  section: HomeCategorySection,
  isOnline: Boolean,
  isGlobalAutoLoading: Boolean,
  readingNowBooks: List<DownloadedBookEntity>,
  downloadedIds: Set<String>,
  favoriteIds: Set<String>,
  markedRestrictedBookIds: Set<String>,
  strings: AynoxStrings,
  onOpenReader: (String) -> Unit,
  onRemoveFromReadingNow: (String) -> Unit,
  onOpenBookDetail: (BookItem) -> Unit,
  onToggleFavorite: (BookItem) -> Unit,
  onDismissRecommendation: (String) -> Unit,
  onSeeAll: () -> Unit,
  onLoadMore: () -> Unit,
  onLoadCategory: () -> Unit,
  onExploreCategory: () -> Unit,
  selectedIslamicSubcategory: IslamicSubcategory = IslamicSubcategory.ALL,
  onSelectIslamicSubcategory: (IslamicSubcategory) -> Unit = {},
) {
  val sectionTag = "home_section_${section.id.name.lowercase()}"
  val displayedBooks =
    remember(section.id, section.books, selectedIslamicSubcategory) {
      val filtered =
        if (section.id == HomeCategoryId.ISLAMIC_STUDIES && selectedIslamicSubcategory != IslamicSubcategory.ALL) {
          section.books.filter { selectedIslamicSubcategory in HomeCategoryClassifier.classifyIslamicSubcategories(it) }
        } else {
          section.books
        }
      BookIdentityHelper.stabilizeBookList(filtered, mergeSameItems = true)
    }
  val safeRecommendedEntries =
    remember(section.recommendedEntries) {
      BookIdentityHelper.stabilizeWrappedBooks(
        items = section.recommendedEntries,
        extractBook = { it.book },
        replaceBook = { entry, stableBook -> entry.copy(book = stableBook) },
      )
    }
  val itemCount =
    if (section.id == HomeCategoryId.CONTINUE_READING) readingNowBooks.size
    else displayedBooks.size

  val shelfListState = rememberLazyListState()
  if (section.id != HomeCategoryId.CONTINUE_READING && section.hasMore && displayedBooks.size >= 4) {
    val shouldPaginate =
      remember(shelfListState, section.hasMore, section.isLoadingMore, isGlobalAutoLoading) {
        derivedStateOf {
          val info = shelfListState.layoutInfo
          val total = info.totalItemsCount
          val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
          val hasScrolled =
            shelfListState.firstVisibleItemIndex > 0 || shelfListState.firstVisibleItemScrollOffset > 0
          total >= 4 &&
            hasScrolled &&
            lastVisible >= (total - 2) &&
            section.hasMore &&
            !section.isLoadingMore &&
            !isGlobalAutoLoading
        }
      }
    LaunchedEffect(shouldPaginate.value, section.id) {
      if (shouldPaginate.value && section.books.isNotEmpty()) {
        onLoadMore()
      }
    }
  }

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .testTag(sectionTag),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Section Header with Icon + Localized Title + Count + View all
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
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
          modifier = Modifier.size(30.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = categoryIcon(section.id),
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(17.dp),
            )
          }
        }
        Text(
          text = section.id.localizedTitle(strings),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (itemCount > 0) {
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
          ) {
            Text(
              text = itemCount.toString(),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            )
          }
        }
      }
      if (itemCount > 0) {
        TextButton(
          onClick = onSeeAll,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("home_see_all_${section.id.name.lowercase()}"),
        ) {
          Text(strings.viewAll, maxLines = 1)
        }
      }
    }

    AnimatedVisibility(visible = section.isLoading, enter = fadeIn(), exit = fadeOut()) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    if (section.id == HomeCategoryId.ISLAMIC_STUDIES) {
      LazyRow(
        modifier = Modifier.fillMaxWidth().testTag("home_islamic_subcategories"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(IslamicSubcategory.entries, key = { it.id }, contentType = { "islamic_subcat_chip" }) { sub ->
          FilterChip(
            selected = selectedIslamicSubcategory == sub,
            onClick = { onSelectIslamicSubcategory(sub) },
            label = { Text(sub.localizedTitle(strings), maxLines = 1) },
            modifier = Modifier.testTag("home_islamic_subcat_${sub.id}"),
          )
        }
      }
    }

    when {
      section.id == HomeCategoryId.CONTINUE_READING -> {
        if (readingNowBooks.isNotEmpty()) {
          LazyRow(
            modifier = Modifier.testTag("reading_now_section_home"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(readingNowBooks, key = { it.bookId }, contentType = { "continue_reading_card" }) { book ->
              ContinueReadingCard(
                book = book,
                isRestrictedMarked = book.bookId in markedRestrictedBookIds,
                onClick = { onOpenReader(book.bookId) },
                onRemoveFromReadingNow = { onRemoveFromReadingNow(book.bookId) },
              )
            }
          }
        } else {
          EmptyCategoryShelfCard(
            categoryId = section.id,
            isLoading = false,
            isOffline = !isOnline,
            errorMessage = null,
            strings = strings,
            onPrimaryAction = onExploreCategory,
            primaryLabel = strings.tabExplore,
            secondaryLabel = null,
            onSecondaryAction = null,
          )
        }
      }

      section.id == HomeCategoryId.RECOMMENDED_BOOKS && safeRecommendedEntries.isNotEmpty() -> {
        LazyRow(
          state = shelfListState,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(safeRecommendedEntries, key = { it.book.id }, contentType = { "recommended_card" }) { entry ->
            RecommendedMatchCard(
              entry = entry,
              isDownloaded = entry.book.id in downloadedIds,
              isRestrictedMarked = entry.book.id in markedRestrictedBookIds,
              onOpenBook = { onOpenBookDetail(entry.book) },
              onDismiss = { onDismissRecommendation(entry.book.id) },
            )
          }
          if (section.isLoadingMore) {
            item(key = "load_more_${section.id.name}", contentType = "pagination_footer") {
              ShelfPaginationFooterCard(
                categoryId = section.id,
                strings = strings,
              )
            }
          }
        }
      }

      displayedBooks.isNotEmpty() -> {
        LazyRow(
          state = shelfListState,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(displayedBooks, key = { it.id }, contentType = { "book_poster_card" }) { book ->
            BookShelfPosterCard(
              book = book,
              isDownloaded = book.id in downloadedIds,
              isFavorite = book.id in favoriteIds,
              isRestrictedMarked = book.id in markedRestrictedBookIds,
              onClick = { onOpenBookDetail(book) },
              onToggleFavorite = { onToggleFavorite(book) },
            )
          }
          if (section.isLoadingMore) {
            item(key = "load_more_${section.id.name}", contentType = "pagination_footer") {
              ShelfPaginationFooterCard(
                categoryId = section.id,
                strings = strings,
              )
            }
          }
        }
      }

      section.isLoading || (isOnline && isGlobalAutoLoading) -> {
        CategoryLoadingSkeletonRow(
          categoryId = section.id,
          strings = strings,
        )
      }

      else -> {
        EmptyCategoryShelfCard(
          categoryId = section.id,
          isLoading = section.isLoading,
          isOffline = !isOnline,
          errorMessage = section.errorMessage,
          strings = strings,
          onPrimaryAction = onLoadCategory,
          primaryLabel = if (!isOnline) strings.retry else strings.discoverCuratedBooksCta,
          secondaryLabel = strings.seeAllInDiscover,
          onSecondaryAction = onExploreCategory,
        )
      }
    }
  }
}

@Composable
private fun CategoryLoadingSkeletonRow(
  categoryId: HomeCategoryId,
  strings: AynoxStrings,
) {
  Column(
    modifier = Modifier.fillMaxWidth().testTag("home_loading_placeholder_${categoryId.name.lowercase()}"),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Text(
      text = strings.loadingShelvesHint,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      repeat(3) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
          modifier = Modifier.weight(1f).height(196.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Box(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .height(118.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Box(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
              )
              Box(
                modifier =
                  Modifier
                    .fillMaxWidth(0.65f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ShelfPaginationFooterCard(
  categoryId: HomeCategoryId,
  strings: AynoxStrings,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    modifier = Modifier.width(110.dp).height(196.dp).testTag("home_loading_more_${categoryId.name.lowercase()}"),
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
      Spacer(Modifier.height(8.dp))
      Text(
        text = strings.loadingMoreBooks,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun EmptyCategoryShelfCard(
  categoryId: HomeCategoryId,
  isLoading: Boolean,
  isOffline: Boolean,
  errorMessage: String?,
  strings: AynoxStrings,
  onPrimaryAction: () -> Unit,
  primaryLabel: String,
  secondaryLabel: String?,
  onSecondaryAction: (() -> Unit)?,
) {
  val cardTag =
    if (isOffline && categoryId != HomeCategoryId.CONTINUE_READING) {
      "home_offline_empty_${categoryId.name.lowercase()}"
    } else {
      "home_empty_${categoryId.name.lowercase()}"
    }
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
    modifier = Modifier.fillMaxWidth().testTag(cardTag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = categoryIcon(categoryId),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(28.dp),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = categoryId.localizedTitle(strings),
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
        if (isOffline && categoryId != HomeCategoryId.CONTINUE_READING) {
          Text(
            text = strings.offlineEmptyShelfHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
          )
        } else if (!errorMessage.isNullOrBlank()) {
          Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = onPrimaryAction,
            enabled = !isLoading,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("home_load_${categoryId.name.lowercase()}"),
          ) {
            if (isLoading) {
              CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
              Spacer(Modifier.width(6.dp))
            }
            Text(primaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          if (secondaryLabel != null && onSecondaryAction != null) {
            TextButton(
              onClick = onSecondaryAction,
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Text(secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SeeAllCategoryDialog(
  section: HomeCategorySection,
  readingNowBooks: List<DownloadedBookEntity>,
  downloadedIds: Set<String>,
  favoriteIds: Set<String>,
  markedRestrictedBookIds: Set<String>,
  strings: AynoxStrings,
  selectedIslamicSubcategory: IslamicSubcategory = IslamicSubcategory.ALL,
  onSelectIslamicSubcategory: (IslamicSubcategory) -> Unit = {},
  onDismiss: () -> Unit,
  onOpenReader: (String) -> Unit,
  onOpenBookDetail: (BookItem) -> Unit,
  onToggleFavorite: (BookItem) -> Unit,
  onLoadMore: () -> Unit,
  onSearchInDiscover: () -> Unit,
) {
  val dialogListState = rememberLazyListState()
  val shouldPaginateDialog =
    remember(dialogListState, section.hasMore, section.isLoadingMore) {
      derivedStateOf {
        val info = dialogListState.layoutInfo
        val total = info.totalItemsCount
        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
        val hasScrolled =
          dialogListState.firstVisibleItemIndex > 0 || dialogListState.firstVisibleItemScrollOffset > 0
        total >= 4 && hasScrolled && lastVisible >= (total - 2) && section.hasMore && !section.isLoadingMore
      }
    }
  LaunchedEffect(shouldPaginateDialog.value, section.id) {
    if (shouldPaginateDialog.value && section.id != HomeCategoryId.CONTINUE_READING && section.books.isNotEmpty()) {
      onLoadMore()
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 4.dp,
      modifier = Modifier.fillMaxWidth().padding(16.dp).widthIn(max = 720.dp).heightIn(max = 680.dp).testTag("home_see_all_dialog"),
    ) {
      Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            Icon(categoryIcon(section.id), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
              text = section.id.localizedTitle(strings),
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize().testTag("home_see_all_close")) {
            Icon(Icons.Filled.Close, contentDescription = strings.close)
          }
        }

        HorizontalDivider()

        if (section.id == HomeCategoryId.ISLAMIC_STUDIES) {
          LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(IslamicSubcategory.entries, key = { it.id }, contentType = { "islamic_subcat_chip" }) { sub ->
              FilterChip(
                selected = selectedIslamicSubcategory == sub,
                onClick = { onSelectIslamicSubcategory(sub) },
                label = { Text(sub.localizedTitle(strings), maxLines = 1) },
                modifier = Modifier.testTag("see_all_islamic_subcat_${sub.id}"),
              )
            }
          }
        }

        val dialogBooks =
          remember(section.id, section.books, selectedIslamicSubcategory) {
            val filtered =
              if (section.id == HomeCategoryId.ISLAMIC_STUDIES && selectedIslamicSubcategory != IslamicSubcategory.ALL) {
                section.books.filter { selectedIslamicSubcategory in HomeCategoryClassifier.classifyIslamicSubcategories(it) }
              } else {
                section.books
              }
            BookIdentityHelper.stabilizeBookList(filtered, mergeSameItems = true)
          }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
          if (section.id == HomeCategoryId.CONTINUE_READING) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              items(readingNowBooks, key = { it.bookId }, contentType = { "see_all_continue_row" }) { dl ->
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  modifier = Modifier.fillMaxWidth().clickable { onOpenReader(dl.bookId) },
                ) {
                  Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BookCoverThumbnail(dl.coverUrl, dl.title, dl.tier == "PREMIUM", Modifier.width(52.dp).height(76.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      if (dl.bookId in markedRestrictedBookIds) {
                        RestrictedContentBadge(bookId = dl.bookId)
                      }
                      Text(dl.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                      Text(dl.authors, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                      LinearProgressIndicator(progress = { dl.progressPercent.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    }
                    Button(onClick = { onOpenReader(dl.bookId) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                      Text(strings.continueReading, maxLines = 1)
                    }
                  }
                }
              }
            }
          } else {
            LazyColumn(state = dialogListState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
              items(dialogBooks, key = { it.id }, contentType = { "see_all_book_row" }) { book ->
                val isFav = book.id in favoriteIds
                val isDl = book.id in downloadedIds
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  modifier = Modifier.fillMaxWidth().clickable { onOpenBookDetail(book) },
                ) {
                  Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    BookCoverThumbnail(
                      coverUrl = book.coverUrl,
                      title = book.title,
                      isPremium = book.tier == ProviderTier.PREMIUM,
                      modifier = Modifier.width(54.dp).height(80.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      if (book.id in markedRestrictedBookIds) {
                        RestrictedContentBadge(bookId = book.id)
                      }
                      Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = book.primaryAuthor,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text =
                          buildString {
                            append(book.providerName)
                            if (isDl) append(" • ${strings.offlineReady}")
                            else if (book.isFree) append(" • ${strings.freeLabel}")
                          },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                      )
                    }
                    IconButton(
                      onClick = { onToggleFavorite(book) },
                      modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                      Icon(
                        imageVector = if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = strings.favorites,
                        tint = if (isFav) Color(0xFFFF6B6B) else MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
              if (section.isLoadingMore) {
                item(key = "see_all_loading_more", contentType = "see_all_loading_more") {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.loadingMoreBooks, style = MaterialTheme.typography.labelMedium)
                  }
                }
              }
            }
          }
        }

        Button(
          onClick = onSearchInDiscover,
          modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("home_see_all_discover_btn"),
        ) {
          Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text(strings.seeAllInDiscover, maxLines = 1)
        }
      }
    }
  }
}

private fun categoryIcon(categoryId: HomeCategoryId): ImageVector =
  when (categoryId) {
    HomeCategoryId.CONTINUE_READING -> Icons.AutoMirrored.Filled.MenuBook
    HomeCategoryId.RECENTLY_ADDED -> Icons.Filled.NewReleases
    HomeCategoryId.FREE_BOOKS -> Icons.Filled.Public
    HomeCategoryId.MATHEMATICS -> Icons.Filled.Calculate
    HomeCategoryId.PSYCHOLOGY -> Icons.Filled.Psychology
    HomeCategoryId.CS_PROGRAMMING -> Icons.Filled.Code
    HomeCategoryId.ENGINEERING_TECH -> Icons.Filled.Architecture
    HomeCategoryId.PHYSICS -> Icons.Filled.Science
    HomeCategoryId.LITERATURE_NOVELS -> Icons.Filled.Book
    HomeCategoryId.HISTORY -> Icons.Filled.HistoryEdu
    HomeCategoryId.PHILOSOPHY -> Icons.Filled.Balance
    HomeCategoryId.LANGUAGES -> Icons.Filled.Language
    HomeCategoryId.ISLAMIC_STUDIES -> Icons.AutoMirrored.Filled.MenuBook
    HomeCategoryId.POPULAR_ACADEMIC -> Icons.Filled.School
    HomeCategoryId.RECOMMENDED_BOOKS -> Icons.Filled.AutoAwesome
  }

private fun RecommendedBookEntry.localizedReasonText(strings: AynoxStrings): String =
  when (reasonType) {
    RecommendationReasonType.BECAUSE_YOU_READ ->
      anchorBookTitle?.takeIf { it.isNotBlank() }?.let { strings.becauseYouReadFormat.format(it) } ?: reason
    RecommendationReasonType.POPULAR_IN_INTEREST ->
      matchedTopic?.takeIf { it.isNotBlank() }?.let { strings.popularInInterestsTopicFormat.format(it) }
        ?: strings.popularInInterestsTitle
    RecommendationReasonType.AUTHOR_AFFINITY ->
      book.primaryAuthor.takeIf { it.isNotBlank() }?.let { strings.reasonByFavoriteAuthorFormat.format(it) } ?: reason
    RecommendationReasonType.INTEREST_MATCH ->
      matchedTopic?.takeIf { it.isNotBlank() }?.let { strings.reasonMatchesTopicFormat.format(it) } ?: reason
    RecommendationReasonType.SEARCH_INTENT -> strings.reasonRecentSearch
    RecommendationReasonType.LANGUAGE_PICK -> strings.reasonLanguagePick
    RecommendationReasonType.DISCOVERY_GEM ->
      matchedTopic?.takeIf { it.isNotBlank() }?.let { strings.reasonDiscoveryGem.format(it) } ?: reason
    RecommendationReasonType.POPULAR_PICK -> reason
  }

@Composable
private fun DynamicDiscoveryShelfBlock(
  shelf: DynamicHomeShelf,
  downloadedIds: Set<String>,
  favoriteIds: Set<String>,
  markedRestrictedBookIds: Set<String>,
  strings: AynoxStrings,
  onOpenBookDetail: (BookItem) -> Unit,
  onToggleFavorite: (BookItem) -> Unit,
  onDismissBook: (BookItem) -> Unit,
) {
  if (shelf.entries.isEmpty()) return

  val shelfTitle =
    when (shelf.type) {
      DynamicHomeShelfType.FOR_YOU -> strings.recommendedForYou
      DynamicHomeShelfType.BECAUSE_YOU_READ ->
        shelf.anchorTitle?.takeIf { it.isNotBlank() }?.let { strings.becauseYouReadFormat.format(it) }
          ?: strings.recommendedForYou
      DynamicHomeShelfType.POPULAR_IN_INTERESTS ->
        shelf.focusTopic?.takeIf { it.isNotBlank() }?.let { strings.popularInInterestsTopicFormat.format(it) }
          ?: strings.popularInInterestsTitle
      DynamicHomeShelfType.DISCOVER_SOMETHING_NEW -> strings.discoverSomethingNewTitle
    }
  val shelfIcon =
    when (shelf.type) {
      DynamicHomeShelfType.FOR_YOU -> Icons.Filled.AutoAwesome
      DynamicHomeShelfType.BECAUSE_YOU_READ -> Icons.Filled.AutoStories
      DynamicHomeShelfType.POPULAR_IN_INTERESTS -> Icons.Filled.Whatshot
      DynamicHomeShelfType.DISCOVER_SOMETHING_NEW -> Icons.Filled.Explore
    }

  Column(
    modifier = Modifier.fillMaxWidth().testTag("home_dynamic_shelf_${shelf.type.id}"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
        modifier = Modifier.size(30.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = shelfIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(17.dp),
          )
        }
      }
      Text(
        text = shelfTitle,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false),
      )
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
      ) {
        Text(
          text = shelf.entries.size.toString(),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
      }
    }

    val safeShelfEntries =
      remember(shelf.entries) {
        BookIdentityHelper.stabilizeWrappedBooks(
          items = shelf.entries,
          extractBook = { it.book },
          replaceBook = { entry, stableBook -> entry.copy(book = stableBook) },
        )
      }
    LazyRow(
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      items(safeShelfEntries, key = { it.book.id }, contentType = { "dynamic_discovery_card" }) { entry ->
        DynamicDiscoveryBookCard(
          entry = entry,
          isDownloaded = entry.book.id in downloadedIds,
          isFavorite = entry.book.id in favoriteIds,
          isRestrictedMarked = entry.book.id in markedRestrictedBookIds,
          strings = strings,
          onOpenBook = { onOpenBookDetail(entry.book) },
          onToggleFavorite = { onToggleFavorite(entry.book) },
          onNotInterested = { onDismissBook(entry.book) },
        )
      }
    }
  }
}

@Composable
private fun DynamicDiscoveryBookCard(
  entry: RecommendedBookEntry,
  isDownloaded: Boolean,
  isFavorite: Boolean,
  isRestrictedMarked: Boolean,
  strings: AynoxStrings,
  onOpenBook: () -> Unit,
  onToggleFavorite: () -> Unit,
  onNotInterested: () -> Unit,
) {
  val book = entry.book
  val reasonText = remember(entry, strings) { entry.localizedReasonText(strings) }
  val matchLabel = remember(entry.matchScore, strings) { formatIntTemplate(strings.matchBadgeFormat, entry.matchScore) }
  val layoutDir = if (book.isRtlLanguage) LayoutDirection.Rtl else LayoutDirection.Ltr
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    modifier = Modifier.width(248.dp).clickable(onClick = onOpenBook).testTag("home_dynamic_card_${book.id}"),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.weight(1f, fill = false),
        ) {
          Text(
            text = if (isDownloaded) "$matchLabel • ${strings.offline}" else matchLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("home_dynamic_fav_${book.id}"),
          ) {
            Icon(
              imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
              contentDescription = strings.favorites,
              tint = if (isFavorite) Color(0xFFFF6B6B) else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
          IconButton(
            onClick = onNotInterested,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("home_not_interested_${book.id}"),
          ) {
            Icon(
              imageVector = Icons.Filled.NotInterested,
              contentDescription = strings.notInterestedLabel,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
      if (isRestrictedMarked) {
        RestrictedContentBadge(bookId = book.id)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BookCoverThumbnail(
          coverUrl = book.coverUrl,
          title = book.title,
          isPremium = book.tier == ProviderTier.PREMIUM,
          modifier = Modifier.width(64.dp).height(94.dp),
        )
        CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
              text = book.title,
              style =
                MaterialTheme.typography.titleSmall.copy(
                  fontFamily =
                    if (book.isRtlLanguage) CairoArabicFamily else MaterialTheme.typography.titleSmall.fontFamily,
                ),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = book.primaryAuthor,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = book.providerName,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = reasonText,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        )
      }
    }
  }
}

@Composable
private fun RecommendedMatchCard(
  entry: RecommendedBookEntry,
  isDownloaded: Boolean,
  isRestrictedMarked: Boolean = false,
  onOpenBook: () -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  val book = entry.book
  val reasonText = remember(entry, strings) { entry.localizedReasonText(strings) }
  val matchLabel = remember(entry.matchScore, strings) { formatIntTemplate(strings.matchBadgeFormat, entry.matchScore) }
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    modifier = Modifier.width(260.dp).clickable(onClick = onOpenBook),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.weight(1f, fill = false),
        ) {
          Text(
            text = if (isDownloaded) "$matchLabel • ${strings.offline}" else matchLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("home_not_interested_${book.id}"),
        ) {
          Icon(Icons.Filled.Close, contentDescription = strings.notInterestedLabel, modifier = Modifier.size(18.dp))
        }
      }
      if (isRestrictedMarked) {
        RestrictedContentBadge(bookId = book.id)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BookCoverThumbnail(
          coverUrl = book.coverUrl,
          title = book.title,
          isPremium = !book.isFree,
          modifier = Modifier.width(62.dp).height(90.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = book.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = book.primaryAuthor,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = book.providerName,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
          )
        }
      }
      Text(
        text = reasonText,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun ContinueReadingCard(
  book: DownloadedBookEntity,
  isRestrictedMarked: Boolean = false,
  onClick: () -> Unit,
  onRemoveFromReadingNow: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  val rtl = book.isRtl || BookItem.containsArabicScript(book.title)
  val pct = (book.progressPercent * 100).toInt().coerceIn(0, 100)
  val totalUnits = book.totalChaptersOrPages.coerceAtLeast(1)
  val positionLabel =
    if (book.format.equals("PDF", ignoreCase = true)) {
      formatTwoIntsTemplate(strings.positionPageFormat, (book.currentPdfPage + 1).coerceIn(1, totalUnits), totalUnits)
    } else {
      formatTwoIntsTemplate(strings.positionChapterFormat, (book.currentChapterIndex + 1).coerceIn(1, totalUnits), totalUnits)
    }
  Card(
    modifier = Modifier.width(292.dp).testTag("home_reading_now_card_${book.bookId}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
      ) {
        BookCoverThumbnail(
          coverUrl = book.coverUrl,
          title = book.title,
          isPremium = book.tier == "PREMIUM",
          modifier = Modifier.width(60.dp).height(88.dp).clickable(onClick = onClick),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
          ) {
            CompositionLocalProvider(
              LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                if (isRestrictedMarked) {
                  RestrictedContentBadge(bookId = book.bookId)
                }
                Text(
                  text = book.title,
                  style =
                    MaterialTheme.typography.titleSmall.copy(
                      fontFamily = if (rtl) CairoArabicFamily else MaterialTheme.typography.titleSmall.fontFamily,
                    ),
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = book.authors,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            IconButton(
              onClick = onRemoveFromReadingNow,
              modifier = Modifier.size(32.dp).testTag("home_remove_reading_now_${book.bookId}"),
            ) {
              Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = strings.removeFromReadingNow,
                modifier = Modifier.size(16.dp),
              )
            }
          }
          Spacer(Modifier.height(2.dp))
          LinearProgressIndicator(progress = { book.progressPercent.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
          Text(
            text = "$pct% • $positionLabel",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
      Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("home_continue_reading_${book.bookId}"),
      ) {
        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(strings.continueReading, maxLines = 1)
      }
    }
  }
}

private fun formatIntTemplate(template: String, value: Int): String {
  val dIdx = template.indexOf("%d")
  if (dIdx >= 0) return template.substring(0, dIdx) + value + template.substring(dIdx + 2)
  val pIdx = template.indexOf("%1\$d")
  if (pIdx >= 0) return template.substring(0, pIdx) + value + template.substring(pIdx + 4)
  return String.format(java.util.Locale.getDefault(), template, value)
}

private fun formatTwoIntsTemplate(template: String, first: Int, second: Int): String {
  val idx1 = template.indexOf("%1\$d")
  val idx2 = template.indexOf("%2\$d")
  if (idx1 in 0 until idx2) {
    return template.substring(0, idx1) + first +
      template.substring(idx1 + 4, idx2) + second +
      template.substring(idx2 + 4)
  }
  val d1 = template.indexOf("%d")
  if (d1 >= 0) {
    val d2 = template.indexOf("%d", d1 + 2)
    if (d2 > d1) {
      return template.substring(0, d1) + first +
        template.substring(d1 + 2, d2) + second +
        template.substring(d2 + 2)
    }
  }
  return String.format(java.util.Locale.getDefault(), template, first, second)
}
