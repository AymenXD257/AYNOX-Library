package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.core.ai.configureAppCheck
import com.example.core.filter.IslamicContentFilter
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.i18n.stringsForLanguage
import com.example.core.model.BookItem
import com.example.core.network.NetworkModule
import com.example.core.recommendation.RecommendationEngine
import com.example.core.recommendation.UserTasteProfile
import com.example.data.repository.DownloadStatus
import com.example.data.repository.toBookItem
import com.example.ui.components.LocalIsOnline
import com.example.ui.components.ManageSourcesDialog
import com.example.ui.components.UserProfileAvatar
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.viewmodel.AiWorkspaceTab
import com.example.ui.screens.BookDetailScreen
import com.example.ui.screens.CompareScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.FilterScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ThemeGalleryScreen
import com.example.ui.screens.TranslationLanguagesScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.AiAssistantViewModel
import com.example.ui.viewmodel.DashboardViewModel
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.LibraryViewModel
import com.example.ui.viewmodel.PremiumViewModel
import com.example.ui.viewmodel.ReaderViewModel
import com.example.ui.viewmodel.SettingsViewModel

object AynoxRoutes {
  const val ROUTE_HOME = "home"
  const val ROUTE_EXPLORE = "explore"
  const val ROUTE_LIBRARY = "library"
  const val ROUTE_DOWNLOADS = "downloads"
  const val ROUTE_SETTINGS = "settings"
  const val ROUTE_DETAIL = "detail/{bookId}"
  const val ROUTE_READER = "reader/{bookId}?chapter={chapter}&para={para}&pdfPage={pdfPage}&format={format}"
  const val ROUTE_FILTERS = "filters"
  const val ROUTE_AI_ASSISTANT = "ai_assistant"
  const val ROUTE_DASHBOARD = "dashboard"
  const val ROUTE_COMPARE = "compare"
  const val ROUTE_TRANSLATION_LANGUAGES = "translation_languages"
  const val ROUTE_THEME_GALLERY = "theme_gallery"
  const val ROUTE_ABOUT = "about"

  fun detail(bookId: String) = "detail/${Uri.encode(bookId)}"

  fun reader(
    bookId: String,
    chapter: Int = -1,
    para: Int = -1,
    pdfPage: Int = -1,
    format: String = "",
  ) = "reader/${Uri.encode(bookId)}?chapter=$chapter&para=$para&pdfPage=$pdfPage&format=${Uri.encode(format)}"
}

private data class TopTab(
  val route: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
  val badgeCount: Int = 0,
)

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
    enableEdgeToEdge()
    val container = (application as AynoxApplication).container
    setContent {
      AynoxAppRoot(container = container)
    }
  }
}

@Composable
fun AynoxAppRoot(container: AppContainer) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route
  val context = LocalContext.current
  val appCoroutineScope = rememberCoroutineScope()

  val homeVm: HomeViewModel = viewModel(factory = HomeViewModel.Factory(container))
  val settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
  val viewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current)
  val getDiscoverVm: () -> DiscoverViewModel =
    remember(viewModelStoreOwner, container) {
      { ViewModelProvider(viewModelStoreOwner, DiscoverViewModel.Factory(container))[DiscoverViewModel::class.java] }
    }
  val getLibraryVm: () -> LibraryViewModel =
    remember(viewModelStoreOwner, container) {
      { ViewModelProvider(viewModelStoreOwner, LibraryViewModel.Factory(container))[LibraryViewModel::class.java] }
    }
  val getAiVm: () -> AiAssistantViewModel =
    remember(viewModelStoreOwner, container) {
      { ViewModelProvider(viewModelStoreOwner, AiAssistantViewModel.Factory(container))[AiAssistantViewModel::class.java] }
    }
  val getDashboardVm: () -> DashboardViewModel =
    remember(viewModelStoreOwner, container) {
      { ViewModelProvider(viewModelStoreOwner, DashboardViewModel.Factory(container))[DashboardViewModel::class.java] }
    }

  val appPrefs by settingsVm.appPreferences.collectAsStateWithLifecycle()
  val liveThemePreview by settingsVm.liveThemePreview.collectAsStateWithLifecycle()
  val activeDownloadsCount by container.activeDownloadsCountFlow.collectAsStateWithLifecycle()
  val isOnline by container.connectivityObserver.isOnline.collectAsStateWithLifecycle()

  val strings = stringsForLanguage(appPrefs.appLanguage)
  val layoutDirection = if (appPrefs.appLanguage.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

  val openExternalUrl: (String) -> Unit =
    remember(context) {
      { url ->
        if (NetworkModule.isSafeHttpUrl(url)) {
          runCatching {
            val intent = Intent(Intent.ACTION_VIEW, url.trim().toUri())
            context.startActivity(intent)
          }
        }
      }
    }

  val shareBook: (BookItem) -> Unit =
    remember(context, strings) {
      { book ->
        runCatching {
          val link = book.previewUrl ?: book.buyUrl ?: ""
          val shareText =
            buildString {
              append(book.title)
              append(" — ")
              append(book.primaryAuthor)
              append(" (")
              append(book.providerName)
              append(")")
              if (link.isNotBlank()) {
                append("\n")
                append(link)
              }
            }
          val sendIntent =
            Intent(Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(Intent.EXTRA_SUBJECT, book.title)
              putExtra(Intent.EXTRA_TEXT, shareText)
            }
          context.startActivity(Intent.createChooser(sendIntent, strings.shareBook))
        }
      }
    }

  val topTabs =
    remember(strings, activeDownloadsCount) {
      listOf(
        TopTab(
          route = AynoxRoutes.ROUTE_HOME,
          label = strings.tabHome,
          selectedIcon = Icons.Filled.Home,
          unselectedIcon = Icons.Outlined.Home,
          testTag = "nav_home",
        ),
        TopTab(
          route = AynoxRoutes.ROUTE_EXPLORE,
          label = strings.tabExplore,
          selectedIcon = Icons.Filled.Explore,
          unselectedIcon = Icons.Outlined.Explore,
          testTag = "nav_explore",
        ),
        TopTab(
          route = AynoxRoutes.ROUTE_LIBRARY,
          label = strings.tabLibrary,
          selectedIcon = Icons.AutoMirrored.Filled.LibraryBooks,
          unselectedIcon = Icons.AutoMirrored.Outlined.LibraryBooks,
          testTag = "nav_library",
          badgeCount = activeDownloadsCount,
        ),
        TopTab(
          route = AynoxRoutes.ROUTE_AI_ASSISTANT,
          label = strings.tabAi,
          selectedIcon = Icons.Filled.AutoAwesome,
          unselectedIcon = Icons.Outlined.AutoAwesome,
          testTag = "nav_ai",
        ),
        TopTab(
          route = AynoxRoutes.ROUTE_SETTINGS,
          label = strings.tabSettings,
          selectedIcon = Icons.Filled.Person,
          unselectedIcon = Icons.Outlined.Person,
          testTag = "nav_settings",
        ),
      )
    }

  val showMainChrome =
    currentRoute == AynoxRoutes.ROUTE_HOME ||
      currentRoute == AynoxRoutes.ROUTE_EXPLORE ||
      currentRoute == AynoxRoutes.ROUTE_LIBRARY ||
      currentRoute == AynoxRoutes.ROUTE_AI_ASSISTANT ||
      currentRoute == AynoxRoutes.ROUTE_SETTINGS

  val navigateToTab: (String) -> Unit =
    remember(navController) {
      { target ->
        navController.navigate(target) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
          restoreState = true
        }
      }
    }

  val activeAppearanceMode = liveThemePreview?.appearanceMode ?: appPrefs.appearanceMode
  val activeAccentTheme = liveThemePreview?.accentTheme ?: appPrefs.accentTheme
  val activeCustomAccentHex = liveThemePreview?.customAccentColorHex ?: appPrefs.customAccentColorHex

  AynoxLibraryTheme(
    appearanceMode = activeAppearanceMode,
    accentTheme = activeAccentTheme,
    appFontChoice = appPrefs.appFontChoice,
    customAccentColorHex = activeCustomAccentHex,
  ) {
    CompositionLocalProvider(
      LocalAynoxStrings provides strings,
      LocalLayoutDirection provides layoutDirection,
      LocalIsOnline provides isOnline,
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp && showMainChrome

        Scaffold(
          containerColor = MaterialTheme.colorScheme.background,
          contentColor = MaterialTheme.colorScheme.onBackground,
          contentWindowInsets =
            if (showMainChrome) WindowInsets.safeDrawing.exclude(WindowInsets.ime)
            else WindowInsets(0, 0, 0, 0),
          bottomBar = {
            if (showMainChrome && !useRail) {
              NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
              ) {
                topTabs.forEach { tab ->
                  val selected = currentRoute == tab.route
                  NavigationBarItem(
                    selected = selected,
                    onClick = { navigateToTab(tab.route) },
                    colors =
                      NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                      ),
                    icon = {
                      BadgedBox(
                        badge = {
                          if (tab.badgeCount > 0) {
                            Badge { Text(tab.badgeCount.toString()) }
                          }
                        },
                      ) {
                        if (tab.route == AynoxRoutes.ROUTE_SETTINGS && !appPrefs.profileAvatarPath.isNullOrBlank()) {
                          UserProfileAvatar(
                            avatarPath = appPrefs.profileAvatarPath,
                            displayName = appPrefs.profileName,
                            size = 24.dp,
                          )
                        } else {
                          Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                          )
                        }
                      }
                    },
                    label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.testTag(tab.testTag),
                  )
                }
              }
            }
          },
        ) { innerPadding ->
          Row(modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
            if (useRail) {
              NavigationRail(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
              ) {
                topTabs.forEach { tab ->
                  val selected = currentRoute == tab.route
                  NavigationRailItem(
                    selected = selected,
                    onClick = { navigateToTab(tab.route) },
                    colors =
                      NavigationRailItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                      ),
                    icon = {
                      BadgedBox(
                        badge = {
                          if (tab.badgeCount > 0) {
                            Badge { Text(tab.badgeCount.toString()) }
                          }
                        },
                      ) {
                        if (tab.route == AynoxRoutes.ROUTE_SETTINGS && !appPrefs.profileAvatarPath.isNullOrBlank()) {
                          UserProfileAvatar(
                            avatarPath = appPrefs.profileAvatarPath,
                            displayName = appPrefs.profileName,
                            size = 24.dp,
                          )
                        } else {
                          Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                          )
                        }
                      }
                    },
                    label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.testTag(tab.testTag),
                  )
                }
              }
            }

            NavHost(
              navController = navController,
              startDestination = AynoxRoutes.ROUTE_HOME,
              enterTransition = { EnterTransition.None },
              exitTransition = { ExitTransition.None },
              popEnterTransition = { EnterTransition.None },
              popExitTransition = { ExitTransition.None },
              modifier = Modifier.weight(1f).fillMaxSize(),
            ) {
              composable(AynoxRoutes.ROUTE_HOME) {
                HomeScreen(
                  viewModel = homeVm,
                  onOpenSearch = { mode ->
                    getDiscoverVm().setExploreMode(mode)
                    navigateToTab(AynoxRoutes.ROUTE_EXPLORE)
                  },
                  onSelectCategory = { cat ->
                    getDiscoverVm().searchSubject(cat.queryTerm)
                    navigateToTab(AynoxRoutes.ROUTE_EXPLORE)
                  },
                  onOpenBookDetail = { book ->
                    homeVm.recordBookOpened(book)
                    navController.navigate(AynoxRoutes.detail(book.id))
                  },
                  onOpenReader = { bookId -> navController.navigate(AynoxRoutes.reader(bookId)) },
                  onOpenSettings = { navigateToTab(AynoxRoutes.ROUTE_SETTINGS) },
                  onOpenAiAssistant = {
                    getAiVm().selectWorkspaceTab(AiWorkspaceTab.DISCOVERY)
                    navigateToTab(AynoxRoutes.ROUTE_AI_ASSISTANT)
                  },
                  onOpenDashboard = { navController.navigate(AynoxRoutes.ROUTE_DASHBOARD) },
                )
              }

              composable(AynoxRoutes.ROUTE_EXPLORE) {
                val discoverVm = remember { getDiscoverVm() }
                val premiumVm: PremiumViewModel = viewModel(factory = PremiumViewModel.Factory(container))
                DiscoverScreen(
                  viewModel = discoverVm,
                  premiumViewModel = premiumVm,
                  onBookSelected = { book ->
                    discoverVm.recordBookOpened(book)
                    navController.navigate(AynoxRoutes.detail(book.id))
                  },
                  onOpenReader = { bookId -> navController.navigate(AynoxRoutes.reader(bookId)) },
                  onOpenExternalUrl = openExternalUrl,
                  onOpenFilters = { navController.navigate(AynoxRoutes.ROUTE_FILTERS) },
                  onOpenAiAssistant = {
                    getAiVm().selectWorkspaceTab(AiWorkspaceTab.DISCOVERY)
                    navigateToTab(AynoxRoutes.ROUTE_AI_ASSISTANT)
                  },
                  onOpenCompare = { navController.navigate(AynoxRoutes.ROUTE_COMPARE) },
                )
              }

              composable(AynoxRoutes.ROUTE_FILTERS) {
                val discoverVm = remember { getDiscoverVm() }
                val discoverState by discoverVm.uiState.collectAsStateWithLifecycle()
                val disabledProviderIds by discoverVm.disabledProviderIds.collectAsStateWithLifecycle()
                var showManageSources by remember { mutableStateOf(false) }
                FilterScreen(
                  initialDraft = discoverState.toFilterDraft(),
                  exploreMode = discoverState.exploreMode,
                  availableProviders = discoverVm.availableProviders,
                  suggestedAuthors = discoverState.liveSuggestions.matchingAuthors,
                  onApply = discoverVm::applyFilterDraft,
                  onBack = { navController.popBackStack() },
                  searchAllLibraries = discoverState.searchAllLibraries,
                  onToggleSearchAllLibraries = discoverVm::toggleSearchAllLibraries,
                  onOpenManageSources = { showManageSources = true },
                  hasCitationMetrics = discoverState.books.any { (it.citationsOrReadsCount ?: 0) > 0 },
                )
                if (showManageSources) {
                  ManageSourcesDialog(
                    providers = discoverVm.availableProviders,
                    disabledProviderIds = disabledProviderIds,
                    onToggleProvider = discoverVm::toggleProviderEnabled,
                    onEnableAll = discoverVm::enableAllProviders,
                    onDisableAll = discoverVm::disableAllProviders,
                    onDismiss = { showManageSources = false },
                    onToggleCategory = discoverVm::toggleCategoryProviders,
                    onApplyPreset = discoverVm::applySourcePreset,
                  )
                }
              }

              composable(AynoxRoutes.ROUTE_AI_ASSISTANT) {
                val aiVm = remember { getAiVm() }
                AiAssistantScreen(
                  viewModel = aiVm,
                  onBack = { navController.popBackStack() },
                  onOpenBookDetail = { book ->
                    container.rememberBook(book)
                    navController.navigate(AynoxRoutes.detail(book.id))
                  },
                  onOpenReader = { bookId -> navController.navigate(AynoxRoutes.reader(bookId)) },
                  onOpenReaderAtLocation = { bookId, chIdx, pIdx, pdfPage ->
                    navController.navigate(AynoxRoutes.reader(bookId, chIdx, pIdx, pdfPage))
                  },
                  showBackButton = false,
                )
              }

              composable(AynoxRoutes.ROUTE_DASHBOARD) {
                val dashboardVm = remember { getDashboardVm() }
                DashboardScreen(
                  viewModel = dashboardVm,
                  onBack = { navController.popBackStack() },
                )
              }

              composable(AynoxRoutes.ROUTE_COMPARE) {
                val discoverVm = remember { getDiscoverVm() }
                val compareBooks by discoverVm.compareBooks.collectAsStateWithLifecycle()
                val downloadedIds by discoverVm.downloadedIds.collectAsStateWithLifecycle()
                CompareScreen(
                  books = compareBooks,
                  downloadedIds = downloadedIds,
                  onRemoveBook = discoverVm::toggleCompareBook,
                  onClearAll = discoverVm::clearCompareBooks,
                  onOpenDetails = { book ->
                    container.rememberBook(book)
                    navController.navigate(AynoxRoutes.detail(book.id))
                  },
                  onOpenReader = { bookId -> navController.navigate(AynoxRoutes.reader(bookId)) },
                  onBack = { navController.popBackStack() },
                )
              }

              composable(AynoxRoutes.ROUTE_LIBRARY) {
                val libraryVm = remember { getLibraryVm() }
                LibraryScreen(
                  viewModel = libraryVm,
                  onOpenReader = { bookId -> navController.navigate(AynoxRoutes.reader(bookId)) },
                  onOpenBookDetails = { book ->
                    container.rememberBook(book)
                    navController.navigate(AynoxRoutes.detail(book.id))
                  },
                  onOpenReaderFormat = { bookId, fmt ->
                    navController.navigate(AynoxRoutes.reader(bookId, format = fmt))
                  },
                )
              }

              composable(AynoxRoutes.ROUTE_DOWNLOADS) {
                val libraryVm = remember { getLibraryVm() }
                DownloadsScreen(
                  viewModel = libraryVm,
                  onOpenReader = { bookId -> navController.navigate(AynoxRoutes.reader(bookId)) },
                  onBack = { navController.popBackStack() },
                  onOpenExternalUrl = openExternalUrl,
                  onOpenReaderFormat = { bookId, fmt ->
                    navController.navigate(AynoxRoutes.reader(bookId, format = fmt))
                  },
                )
              }

              composable(AynoxRoutes.ROUTE_TRANSLATION_LANGUAGES) {
                TranslationLanguagesScreen(
                  viewModel = settingsVm,
                  onBack = { navController.popBackStack() },
                )
              }

              composable(AynoxRoutes.ROUTE_THEME_GALLERY) {
                ThemeGalleryScreen(
                  viewModel = settingsVm,
                  onBack = { navController.popBackStack() },
                )
              }

              composable(AynoxRoutes.ROUTE_ABOUT) {
                AboutScreen(
                  viewModel = settingsVm,
                  onBack = { navController.popBackStack() },
                  onOpenExternalUrl = openExternalUrl,
                )
              }

              composable(AynoxRoutes.ROUTE_SETTINGS) {
                SettingsScreen(
                  viewModel = settingsVm,
                  onOpenDownloads = { navController.navigate(AynoxRoutes.ROUTE_DOWNLOADS) },
                  onOpenDashboard = { navController.navigate(AynoxRoutes.ROUTE_DASHBOARD) },
                  onOpenExternalUrl = openExternalUrl,
                  onOpenTranslationLanguages = { navController.navigate(AynoxRoutes.ROUTE_TRANSLATION_LANGUAGES) },
                  onOpenThemeGallery = { navController.navigate(AynoxRoutes.ROUTE_THEME_GALLERY) },
                  onOpenAbout = { navController.navigate(AynoxRoutes.ROUTE_ABOUT) },
                )
              }

              composable(
                route = AynoxRoutes.ROUTE_DETAIL,
                arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
              ) { entry ->
                val libraryVm = remember { getLibraryVm() }
                val discoverVm = remember { getDiscoverVm() }
                val rawId = Uri.decode(entry.arguments?.getString("bookId").orEmpty())
                val downloadedBooks by libraryVm.downloadedBooks.collectAsStateWithLifecycle()
                val downloadedFormatsByBook by libraryVm.downloadedFormatsByBook.collectAsStateWithLifecycle()
                val formatTasks by libraryVm.formatDownloadTasks.collectAsStateWithLifecycle()
                val openReaderKeys by libraryVm.openReaderKeys.collectAsStateWithLifecycle()
                val missingFormatKeys by libraryVm.missingFormatKeys.collectAsStateWithLifecycle()
                val favorites by libraryVm.favorites.collectAsStateWithLifecycle()
                val readingQueue by libraryVm.readingQueue.collectAsStateWithLifecycle()
                val recentSearches by discoverVm.recentSearches.collectAsStateWithLifecycle()
                val collections by libraryVm.collections.collectAsStateWithLifecycle()
                val collectionBooks by libraryVm.collectionBooks.collectAsStateWithLifecycle()
                val tasks by discoverVm.downloadTasks.collectAsStateWithLifecycle()
                val compareBooks by discoverVm.compareBooks.collectAsStateWithLifecycle()
                val pendingAutoOpenBookId by discoverVm.pendingAutoOpenBookId.collectAsStateWithLifecycle()

                LaunchedEffect(pendingAutoOpenBookId, rawId) {
                  val target = pendingAutoOpenBookId ?: return@LaunchedEffect
                  if (target == rawId) {
                    discoverVm.consumePendingAutoOpen()
                    navController.navigate(AynoxRoutes.reader(target))
                  }
                }

                val rememberedBook = remember(rawId) { container.getBook(rawId) }
                val cachedFallbackBook by produceState<BookItem?>(initialValue = null, key1 = rawId, key2 = rememberedBook) {
                  if (rememberedBook == null) {
                    value = container.getBookOrCached(rawId)
                  }
                }
                val book =
                  remember(rememberedBook, cachedFallbackBook, downloadedBooks, favorites, readingQueue, rawId) {
                    rememberedBook
                      ?: cachedFallbackBook
                      ?: downloadedBooks.firstOrNull { it.bookId == rawId }?.toBookItem()
                      ?: favorites.firstOrNull { it.bookId == rawId }?.let { libraryVm.decodeFavorite(it) }
                      ?: readingQueue.firstOrNull { it.bookId == rawId }?.let { libraryVm.decodeQueueBook(it) }
                  }

                if (book != null) {
                  val downloadedIdSet =
                    remember(downloadedBooks) { downloadedBooks.mapTo(HashSet(downloadedBooks.size * 2)) { it.bookId } }
                  val dlEntity =
                    remember(downloadedBooks, book.id) { downloadedBooks.firstOrNull { it.bookId == book.id } }
                  val formatsForBook = downloadedFormatsByBook[book.id].orEmpty()
                  val hasReadingProgress = dlEntity != null && (dlEntity.progressPercent > 0f || dlEntity.lastReadAt > 0L)
                  val favoriteIdSet =
                    remember(favorites) { favorites.mapTo(HashSet(favorites.size * 2)) { it.bookId } }
                  val isDownloaded = book.id in downloadedIdSet || formatsForBook.isNotEmpty()
                  val isFavorite = book.id in favoriteIdSet ||
                    (dlEntity?.isFavorite == true)
                  val isInQueue =
                    remember(readingQueue, book.id) { readingQueue.any { it.bookId == book.id } }
                  val isInCompare =
                    remember(compareBooks, book.id) { compareBooks.any { it.id == book.id } }
                  val colIdsForBook =
                    remember(collectionBooks, book.id) {
                      collectionBooks.filter { it.bookId == book.id }.map { it.collectionId }.toSet()
                    }

                  val readingSessions by container.collectionsRepository.readingSessions.collectAsStateWithLifecycle(initialValue = emptyList())
                  val personalizationSignals by container.preferencesStore.personalizationSignals.collectAsStateWithLifecycle(
                    initialValue = com.example.data.local.PersonalizationSignalsSnapshot(),
                  )
                  val dismissedEntries by container.collectionsRepository.dismissedRecommendations.collectAsStateWithLifecycle(initialValue = emptyList())
                  val knownLookup =
                    remember(downloadedBooks) {
                      buildMap {
                        container.getAllRememberedBooks().forEach { put(it.id, it) }
                        downloadedBooks.forEach { put(it.bookId, it.toBookItem()) }
                      }
                    }
                  val profile =
                    remember(
                      downloadedBooks,
                      favorites,
                      readingQueue,
                      recentSearches,
                      appPrefs.preferredCategories,
                      appPrefs.appLanguage,
                      dismissedEntries,
                      readingSessions,
                      personalizationSignals,
                      knownLookup,
                    ) {
                      UserTasteProfile.fromLocalData(
                        downloaded = downloadedBooks,
                        favorites = favorites,
                        queue = readingQueue,
                        recentSearches = recentSearches,
                        preferredCategories = appPrefs.preferredCategories,
                        appLanguageCode = appPrefs.appLanguage.code,
                        dismissedIds = dismissedEntries.map { it.bookId }.toSet(),
                        readingSessions = readingSessions,
                        bookViews = personalizationSignals.bookViews,
                        exploredCategories = personalizationSignals.exploredCategories,
                        dismissedEntries = dismissedEntries,
                        knownBooksById = knownLookup,
                        sessionSeed = personalizationSignals.sessionSeed,
                        recentlyShownKeys = personalizationSignals.recentlyShownKeys,
                      )
                    }
                  val recScore =
                    remember(book.id, profile) {
                      RecommendationEngine.scoreRecommendation(book, profile)
                    }
                  val similarBooks =
                    remember(book.id, discoverVm) {
                      discoverVm.findSimilarForBook(book)
                    }
                  val filterConfig =
                    remember(appPrefs) { appPrefs.toIslamicFilterConfig() }
                  val classificationResult =
                    remember(book.id, filterConfig) {
                      IslamicContentFilter.classify(book, filterConfig)
                    }

                  BookDetailScreen(
                    book = book,
                    isDownloaded = isDownloaded,
                    hasReadingProgress = hasReadingProgress,
                    isFavorite = isFavorite,
                    isInQueue = isInQueue,
                    isInCompare = isInCompare,
                    matchScore = recScore.matchScore,
                    matchReasons = listOf(recScore.reason),
                    similarBooks = similarBooks,
                    downloadedIds = downloadedIdSet,
                    favoriteIds = favoriteIdSet,
                    downloadTask = tasks[book.id],
                    collections = collections,
                    collectionIdsForBook = colIdsForBook,
                    onBack = { navController.popBackStack() },
                    onToggleFavorite = { libraryVm.toggleFavoriteBook(book) },
                    onToggleQueue = { discoverVm.toggleReadingQueue(book) },
                    onToggleCompare = { discoverVm.toggleCompareBook(book) },
                    onOpenCompare = { navController.navigate(AynoxRoutes.ROUTE_COMPARE) },
                    onToggleBookInCollection = { colId, inCol ->
                      if (inCol) libraryVm.removeBookFromCollection(colId, book.id)
                      else libraryVm.addBookToCollection(colId, book)
                    },
                    onCreateCollection = { name -> libraryVm.createCollection(name) },
                    onShare = { shareBook(book) },
                    onDownload = { opt -> discoverVm.startDownload(book, opt) },
                    onDownloadAndRead = { opt -> discoverVm.downloadAndRead(book, opt) },
                    onPauseDownload = { discoverVm.pauseDownload(book.id) },
                    onResumeDownload = { discoverVm.resumeDownload(book.id) },
                    onCancelDownload = { discoverVm.cancelDownload(book.id) },
                    onRetryDownload = { discoverVm.retryDownload(book.id) },
                    onOpenReader = { navController.navigate(AynoxRoutes.reader(book.id)) },
                    onOpenExternalUrl = openExternalUrl,
                    onSelectSubject = { subj ->
                      discoverVm.searchSubject(subj)
                      navController.popBackStack()
                      navigateToTab(AynoxRoutes.ROUTE_EXPLORE)
                    },
                    onSearchAuthor = { author ->
                      discoverVm.searchAuthor(author)
                      navController.popBackStack()
                      navigateToTab(AynoxRoutes.ROUTE_EXPLORE)
                    },
                    onOpenSimilarBook = { sim ->
                      container.rememberBook(sim)
                      navController.navigate(AynoxRoutes.detail(sim.id))
                    },
                    onToggleSimilarFavorite = { sim -> libraryVm.toggleFavoriteBook(sim) },
                    classificationResult = classificationResult,
                    filterConfig = filterConfig,
                    onToggleFilterOverride = { allow -> settingsVm.setBookFilterOverride(book.id, allow) },
                    onDeleteDownloadedBook =
                      dlEntity?.let { entity ->
                        {
                          libraryVm.deleteBook(entity)
                          navController.popBackStack()
                        }
                      },
                    downloadedFormats = formatsForBook,
                    formatDownloadTasks = formatTasks,
                    openReaderKeys = openReaderKeys,
                    missingFormatKeys = missingFormatKeys,
                    onOpenReaderFormat = { fmt -> navController.navigate(AynoxRoutes.reader(book.id, format = fmt)) },
                    onPauseFormatDownload = { fmt -> discoverVm.pauseFormatDownload(book.id, fmt) },
                    onResumeFormatDownload = { fmt -> discoverVm.resumeFormatDownload(book.id, fmt) },
                    onCancelFormatDownload = { fmt -> discoverVm.cancelFormatDownload(book.id, fmt) },
                    onRetryFormatDownload = { fmt -> discoverVm.retryFormatDownload(book.id, fmt) },
                    onDeleteDownloadedFormat = { fmt ->
                      container.rememberBook(book)
                      libraryVm.deleteDownloadedFormat(
                        bookId = book.id,
                        format = fmt,
                        deletedMessage = { strings.formatRemovedMsgFormat.format(fmt) },
                        blockedMessage = strings.formatBlockedInReaderMsgFormat.format(fmt),
                      )
                    },
                  )
                } else {
                  LaunchedEffect(rawId, downloadedBooks, cachedFallbackBook, favorites, readingQueue) {
                    // Wait briefly for Room flows on activity recreation before popping a missing book route
                    kotlinx.coroutines.delay(450L)
                    val resolvedAfterDelay =
                      container.getBookOrCached(rawId)
                        ?: libraryVm.downloadedBooks.value.firstOrNull { it.bookId == rawId }
                        ?: libraryVm.favorites.value.firstOrNull { it.bookId == rawId }
                        ?: libraryVm.readingQueue.value.firstOrNull { it.bookId == rawId }
                    if (resolvedAfterDelay == null) {
                      navController.popBackStack()
                    }
                  }
                  Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                  ) {
                    CircularProgressIndicator()
                  }
                }
              }

              composable(
                route = AynoxRoutes.ROUTE_READER,
                arguments =
                  listOf(
                    navArgument("bookId") { type = NavType.StringType },
                    navArgument("chapter") {
                      type = NavType.IntType
                      defaultValue = -1
                    },
                    navArgument("para") {
                      type = NavType.IntType
                      defaultValue = -1
                    },
                    navArgument("pdfPage") {
                      type = NavType.IntType
                      defaultValue = -1
                    },
                    navArgument("format") {
                      type = NavType.StringType
                      defaultValue = ""
                    },
                  ),
              ) { entry ->
                val rawId = Uri.decode(entry.arguments?.getString("bookId").orEmpty())
                val ch = entry.arguments?.getInt("chapter") ?: -1
                val para = entry.arguments?.getInt("para") ?: -1
                val pdfPage = entry.arguments?.getInt("pdfPage") ?: -1
                val format = Uri.decode(entry.arguments?.getString("format").orEmpty())
                val readerVm: ReaderViewModel =
                  viewModel(
                    key = "reader_${rawId}_${ch}_${para}_${pdfPage}_$format",
                    factory = ReaderViewModel.Factory(rawId, container, ch, para, pdfPage, format),
                  )
                ReaderScreen(
                  viewModel = readerVm,
                  onBack = { navController.popBackStack() },
                  onAskAiAboutBook = { bid, passage ->
                    getAiVm().openBookWorkspace(bid, passage)
                    navigateToTab(AynoxRoutes.ROUTE_AI_ASSISTANT)
                  },
                  onOpenTranslationLanguages = {
                    navController.navigate(AynoxRoutes.ROUTE_TRANSLATION_LANGUAGES)
                  },
                )
              }
            }
          }
        }
      }
    }
  }
}
