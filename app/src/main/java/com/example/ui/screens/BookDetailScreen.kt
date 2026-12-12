package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.filter.ContentClassificationResult
import com.example.core.filter.IslamicContentFilter
import com.example.core.filter.IslamicContentFilterConfig
import com.example.core.filter.IslamicFilterMode
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookIdentityHelper
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.data.local.CollectionEntity
import com.example.data.local.DownloadedBookFormatEntity
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import com.example.ui.components.BookCoverThumbnail
import com.example.ui.components.BookShelfPosterCard
import com.example.ui.components.FormatOptionRowCard
import com.example.ui.components.PendingRemoveFormatTarget
import com.example.ui.components.RemoveFormatDownloadDialog
import com.example.ui.components.RestrictedContentBadge
import com.example.ui.components.SafeDeleteRestrictedBookDialog
import com.example.ui.components.formatClassificationReason
import com.example.ui.theme.CairoArabicFamily

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BookDetailScreen(
  book: BookItem,
  isDownloaded: Boolean,
  hasReadingProgress: Boolean = false,
  isFavorite: Boolean,
  isInQueue: Boolean,
  isInCompare: Boolean,
  matchScore: Int,
  matchReasons: List<String>,
  similarBooks: List<BookItem>,
  downloadedIds: Set<String>,
  favoriteIds: Set<String>,
  downloadTask: DownloadTaskInfo?,
  collections: List<CollectionEntity>,
  collectionIdsForBook: Set<Long>,
  onBack: () -> Unit,
  onToggleFavorite: () -> Unit,
  onToggleQueue: () -> Unit,
  onToggleCompare: () -> Unit,
  onOpenCompare: () -> Unit,
  onToggleBookInCollection: (collectionId: Long, currentlyInCollection: Boolean) -> Unit,
  onCreateCollection: (String) -> Unit,
  onShare: () -> Unit,
  onDownload: (BookDownloadOption) -> Unit,
  onDownloadAndRead: ((BookDownloadOption) -> Unit)? = null,
  onPauseDownload: () -> Unit = {},
  onResumeDownload: () -> Unit = {},
  onCancelDownload: () -> Unit,
  onRetryDownload: () -> Unit,
  onOpenReader: () -> Unit,
  onOpenExternalUrl: (String) -> Unit,
  onSelectSubject: (String) -> Unit,
  onSearchAuthor: (String) -> Unit,
  onOpenSimilarBook: (BookItem) -> Unit,
  onToggleSimilarFavorite: (BookItem) -> Unit,
  modifier: Modifier = Modifier,
  classificationResult: ContentClassificationResult? = null,
  filterConfig: IslamicContentFilterConfig = IslamicContentFilterConfig.DEFAULT,
  onToggleFilterOverride: ((allow: Boolean) -> Unit)? = null,
  onDeleteDownloadedBook: (() -> Unit)? = null,
  downloadedFormats: List<DownloadedBookFormatEntity> = emptyList(),
  formatDownloadTasks: Map<String, DownloadTaskInfo> = emptyMap(),
  openReaderKeys: Set<String> = emptySet(),
  missingFormatKeys: Set<String> = emptySet(),
  onOpenReaderFormat: (String) -> Unit = { _ -> onOpenReader() },
  onPauseFormatDownload: (String) -> Unit = { _ -> onPauseDownload() },
  onResumeFormatDownload: (String) -> Unit = { _ -> onResumeDownload() },
  onCancelFormatDownload: (String) -> Unit = { _ -> onCancelDownload() },
  onRetryFormatDownload: (String) -> Unit = { _ -> onRetryDownload() },
  onDeleteDownloadedFormat: ((format: String) -> Unit)? = null,
) {
  val strings = LocalAynoxStrings.current
  val layoutDir = if (book.isRtlLanguage) LayoutDirection.Rtl else LayoutDirection.Ltr
  val isPremium = book.tier == ProviderTier.PREMIUM
  var showCollectionDialog by remember { mutableStateOf(false) }
  var showSafeDeleteDialog by remember { mutableStateOf(false) }
  var pendingRemoveFormat by remember { mutableStateOf<PendingRemoveFormatTarget?>(null) }
  var selectedDetailTab by remember { mutableIntStateOf(0) }
  val availabilityState = book.availabilityState(isDownloaded)

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(strings.bookDetails, maxLines = 1) },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.close)
          }
        },
        actions = {
          IconButton(
            onClick = onToggleQueue,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_queue_btn"),
          ) {
            Icon(
              imageVector = if (isInQueue) Icons.Filled.BookmarkAdded else Icons.Filled.BookmarkAdd,
              contentDescription = strings.readingQueue,
              tint = if (isInQueue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
          }
          IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_favorite_btn"),
          ) {
            Icon(
              imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
              contentDescription = strings.favorites,
              tint = if (isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
            )
          }
          IconButton(
            onClick = { showCollectionDialog = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_collection_btn"),
          ) {
            Icon(Icons.Filled.CreateNewFolder, contentDescription = strings.addToCollection)
          }
          IconButton(
            onClick = onShare,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_share_btn"),
          ) {
            Icon(Icons.Filled.Share, contentDescription = strings.shareBook)
          }
        },
      )
    },
    modifier = modifier,
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Hero Header
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
          BookCoverThumbnail(
            coverUrl = book.coverUrl,
            title = book.title,
            isPremium = isPremium,
            modifier = Modifier.width(120.dp).height(176.dp),
          )
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Surface(
                shape = RoundedCornerShape(8.dp),
                color =
                  if (isPremium) MaterialTheme.colorScheme.secondaryContainer
                  else MaterialTheme.colorScheme.primaryContainer,
              ) {
                Text(
                  text = strings.localizeAccessLabel(book.accessLabel),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
              ) {
                Text(
                  text = strings.bookAvailabilityLabel(availabilityState),
                  style = MaterialTheme.typography.labelSmall,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
              if (classificationResult != null && (classificationResult.shouldShowMarkedBadge(filterConfig) || (classificationResult.isFlaggedByConfig && !classificationResult.isOverridden))) {
                RestrictedContentBadge(bookId = book.id)
              }
            }
            CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
              Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                  text = book.title,
                  style =
                    MaterialTheme.typography.headlineSmall.copy(
                      fontFamily = if (book.isRtlLanguage) CairoArabicFamily else MaterialTheme.typography.headlineSmall.fontFamily,
                    ),
                )
                book.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                  Spacer(Modifier.height(2.dp))
                  Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                  text = book.authors.joinToString(", "),
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.clickable { onSearchAuthor(book.primaryAuthor) },
                )
              }
            }
            Text(
              text = strings.sourceFormat.format(book.providerName),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            if (book.additionalSources.isNotEmpty()) {
              Text(
                text = strings.alsoIndexedOnFormat.format(book.additionalSources.joinToString(", ")),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        // Overview / Summary / About Tabs
        TabRow(selectedTabIndex = selectedDetailTab) {
          Tab(selected = selectedDetailTab == 0, onClick = { selectedDetailTab = 0 }, text = { Text(strings.tabOverview) })
          Tab(selected = selectedDetailTab == 1, onClick = { selectedDetailTab = 1 }, text = { Text(strings.tabSummary) })
          Tab(selected = selectedDetailTab == 2, onClick = { selectedDetailTab = 2 }, text = { Text(strings.tabAbout) })
        }

        when (selectedDetailTab) {
          0 -> {
            // Read Match Score Card
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(strings.readMatchScoreLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                  Text("$matchScore%", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                if (matchReasons.isNotEmpty()) {
                  Text(
                    text = matchReasons.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }

            // Documented Popularity & Reader Metrics Card (never fabricated)
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surface,
              modifier = Modifier.fillMaxWidth().testTag("detail_popularity_card"),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  text = strings.popularityStatsLabel,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                )
                if (!book.hasAnyPopularityMetric) {
                  Text(
                    text = strings.popularityMetricsUnavailable,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                } else {
                  book.averageRating?.takeIf { it > 0.0 }?.let { avg ->
                    val countPart = book.ratingsCount?.takeIf { it > 0 }?.let { " ($it)" }.orEmpty()
                    val srcPart = book.ratingsSource?.let { " • $it" }.orEmpty()
                    MetadataRow(
                      label = strings.ratingLabel,
                      value = String.format(java.util.Locale.US, "%.1f / 5.0%s%s", avg, countPart, srcPart),
                    )
                  }
                  book.likesCount?.takeIf { it > 0 }?.let { likes ->
                    val srcPart = book.likesSource?.let { " • $it" }.orEmpty()
                    MetadataRow(
                      label = strings.likesLabel,
                      value = "${java.text.NumberFormat.getIntegerInstance().format(likes)}$srcPart",
                    )
                  }
                  book.starsCount?.takeIf { it > 0 }?.let { stars ->
                    val srcPart = book.starsSource?.let { " • $it" }.orEmpty()
                    MetadataRow(
                      label = strings.starsLabel,
                      value = "${java.text.NumberFormat.getIntegerInstance().format(stars)}$srcPart",
                    )
                  }
                  book.viewsCount?.takeIf { it > 0 }?.let { views ->
                    val srcPart = book.viewsSource?.let { " • $it" }.orEmpty()
                    MetadataRow(
                      label = strings.viewsLabel,
                      value = "${java.text.NumberFormat.getIntegerInstance().format(views)}$srcPart",
                    )
                  }
                  book.downloadCount?.takeIf { it > 0 }?.let { dl ->
                    val srcPart = book.downloadsSource?.let { " • $it" }.orEmpty()
                    MetadataRow(
                      label = strings.downloadsStatLabel,
                      value = "${java.text.NumberFormat.getIntegerInstance().format(dl)}$srcPart",
                    )
                  }
                  book.citationsOrReadsCount?.takeIf { it > 0 }?.let { cit ->
                    val srcPart = book.citationsSource?.let { " • $it" }.orEmpty()
                    MetadataRow(
                      label = strings.citationsReadsLabel,
                      value = "${java.text.NumberFormat.getIntegerInstance().format(cit)}$srcPart",
                    )
                  }
                  book.wantToReadAddsCount?.takeIf { it > 0 }?.let { wants ->
                    val srcPart = book.wantToReadSource?.let { " • $it" }.orEmpty()
                    MetadataRow(
                      label = strings.wantToReadAddsLabel,
                      value = "${java.text.NumberFormat.getIntegerInstance().format(wants)}$srcPart",
                    )
                  }
                  book.readingLogAddsCount?.takeIf { it > 0 }?.let { logs ->
                    val srcPart = book.readingLogSource?.let { " • $it" }.orEmpty()
                    MetadataRow(
                      label = strings.readingLogAddsLabel,
                      value = "${java.text.NumberFormat.getIntegerInstance().format(logs)}$srcPart",
                    )
                  }
                  book.editionsCount?.takeIf { it > 0 }?.let { editions ->
                    val srcPart = book.editionsSource?.let { " • $it" }.orEmpty()
                    MetadataRow(
                      label = strings.editionsLabel,
                      value = "${java.text.NumberFormat.getIntegerInstance().format(editions)}$srcPart",
                    )
                  }
                }
              }
            }

            if (classificationResult != null && (classificationResult.isFlaggedByConfig || classificationResult.isOverridden)) {
              val reasonText = formatClassificationReason(classificationResult, strings)
              Surface(
                shape = RoundedCornerShape(16.dp),
                color =
                  if (classificationResult.isOverridden) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                  else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth().testTag("detail_content_filter_card"),
              ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    if (classificationResult.isOverridden) {
                      Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                      )
                      Text(
                        text = strings.bookOverriddenAllowedLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                      )
                    } else {
                      RestrictedContentBadge(bookId = book.id)
                    }
                  }
                  if (reasonText.isNotBlank()) {
                    Text(
                      text = reasonText,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                  }
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    if (onToggleFilterOverride != null) {
                      if (classificationResult.isOverridden) {
                        OutlinedButton(
                          onClick = { onToggleFilterOverride(false) },
                          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("detail_remove_override_btn"),
                        ) {
                          Text(strings.removeOverrideLabel, maxLines = 1)
                        }
                      } else {
                        Button(
                          onClick = { onToggleFilterOverride(true) },
                          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("detail_allow_book_btn"),
                        ) {
                          Text(strings.allowThisBookLabel, maxLines = 1)
                        }
                      }
                    }
                    if (isDownloaded && onDeleteDownloadedBook != null) {
                      OutlinedButton(
                        onClick = { showSafeDeleteDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_safe_delete_btn"),
                      ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.delete, maxLines = 1)
                      }
                    }
                  }
                }
              }
            }

            // Primary Reading / Download Actions
            if (isDownloaded) {
              Button(
                onClick = onOpenReader,
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("detail_open_reader_btn"),
              ) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (hasReadingProgress) strings.continueReading else strings.readNow)
              }
            }

            when (val st = downloadTask?.status) {
              is DownloadStatus.Queued -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                  OutlinedButton(
                    onClick = onCancelDownload,
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("detail_cancel_download_btn"),
                  ) {
                    Text(strings.cancel)
                  }
                }
              }
              is DownloadStatus.Downloading -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  if (st.progress >= 0f) {
                    LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
                  } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                  }
                  val sizeText =
                    if (st.totalBytes > 0L) "${formatDetailBytes(st.bytesRead)} / ${formatDetailBytes(st.totalBytes)}"
                    else formatDetailBytes(st.bytesRead)
                  Text(sizeText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (st.supportsResume) {
                      OutlinedButton(
                        onClick = onPauseDownload,
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("detail_pause_download_btn"),
                      ) {
                        Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.pause)
                      }
                    }
                    OutlinedButton(
                      onClick = onCancelDownload,
                      modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("detail_cancel_download_btn"),
                    ) {
                      Text(strings.cancel)
                    }
                  }
                }
              }
              is DownloadStatus.Paused -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  if (st.progress >= 0f) {
                    LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
                  }
                  Text(
                    text = strings.downloadPausedFormat.format(st.bytesRead / 1024),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                  )
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                      onClick = onResumeDownload,
                      modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("detail_resume_download_btn"),
                    ) {
                      Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(6.dp))
                      Text(strings.resume)
                    }
                    OutlinedButton(
                      onClick = onCancelDownload,
                      modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("detail_cancel_download_btn"),
                    ) {
                      Text(strings.cancel)
                    }
                  }
                }
              }
              is DownloadStatus.Failed -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(st.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                  val fallbackUrl = st.fallbackUrl ?: book.previewUrl ?: book.buyUrl
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRetryDownload, modifier = Modifier.weight(1f).minimumInteractiveComponentSize()) {
                      Text(strings.retry)
                    }
                    if (!fallbackUrl.isNullOrBlank()) {
                      Button(
                        onClick = { onOpenExternalUrl(fallbackUrl) },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("detail_fallback_source_btn"),
                      ) {
                        Text(strings.openOfficialSource, maxLines = 1)
                      }
                    }
                  }
                }
              }
              else -> Unit
            }

            val downloadedByFormat = downloadedFormats.associateBy { it.format.uppercase() }
            val onlineByFormat = book.downloadOptions.distinctBy { it.format.name.uppercase() }.associateBy { it.format.name.uppercase() }
            val allFormats =
              (downloadedByFormat.keys + onlineByFormat.keys)
                .distinct()
                .sortedWith(
                  compareBy { fmt ->
                    when (fmt) {
                      "EPUB" -> 0
                      "PDF" -> 1
                      "HTML" -> 2
                      "TXT" -> 3
                      else -> 4
                    }
                  },
                )

            if (!isDownloaded && book.downloadOptions.isNotEmpty() && onDownloadAndRead != null) {
              val preferred =
                book.downloadOptions.firstOrNull { it.format.name == "EPUB" }
                  ?: book.downloadOptions.firstOrNull { it.format.name == "PDF" }
                  ?: book.downloadOptions.first()
              Button(
                onClick = { onDownloadAndRead(preferred) },
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("detail_download_and_read_btn"),
              ) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("${strings.downloadAndRead} (${preferred.format.label})")
              }
            }

            if (allFormats.isNotEmpty()) {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.availableOfflineFormats, style = MaterialTheme.typography.titleSmall)
                allFormats.forEach { fmt ->
                  val key = DownloadRepository.formatTaskKey(book.id, fmt)
                  val dlEntry = downloadedByFormat[fmt]
                  val onlineOpt = onlineByFormat[fmt]
                  val fmtTask =
                    formatDownloadTasks[key]
                      ?: downloadTask?.takeIf { it.option.format.name.equals(fmt, ignoreCase = true) }
                  val isOpen = key in openReaderKeys || (dlEntry?.localFilePath?.let { it in openReaderKeys } == true)
                  val isMissing = key in missingFormatKeys
                  FormatOptionRowCard(
                    formatLabel = fmt,
                    downloadedEntry = dlEntry,
                    onlineOption = onlineOpt,
                    taskInfo = fmtTask,
                    isOpenInReader = isOpen,
                    isFileMissing = isMissing,
                    openButtonTag = "detail_open_format_$fmt",
                    downloadButtonTag = "detail_download_format_$fmt",
                    deleteButtonTag = "detail_delete_format_$fmt",
                    onOpenFormat = { onOpenReaderFormat(fmt) },
                    onDownloadFormat = { onlineOpt?.let(onDownload) },
                    onPauseDownload = { onPauseFormatDownload(fmt) },
                    onResumeDownload = { onResumeFormatDownload(fmt) },
                    onCancelDownload = { onCancelFormatDownload(fmt) },
                    onRetryDownload = { onRetryFormatDownload(fmt) },
                    onRequestRemoveDownload = {
                      if (dlEntry != null) {
                        pendingRemoveFormat =
                          PendingRemoveFormatTarget(
                            bookId = book.id,
                            bookTitle = book.title,
                            format = dlEntry.format.uppercase(),
                            fileSizeBytes = dlEntry.fileSizeBytes,
                          )
                      }
                    },
                  )
                  if (dlEntry == null && fmtTask == null) {
                    val extraFilesForFormat =
                      book.downloadOptions.filter {
                        it.format.name.equals(fmt, ignoreCase = true) && it.url != onlineOpt?.url
                      }
                    extraFilesForFormat.forEachIndexed { extraIdx, extraOpt ->
                      OutlinedButton(
                        onClick = { onDownloadAndRead?.invoke(extraOpt) ?: onDownload(extraOpt) },
                        modifier =
                          Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("detail_download_extra_${fmt}_$extraIdx"),
                      ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        val sizePart = extraOpt.fileSizeBytes?.takeIf { it > 0L }?.let { " • ${formatDetailBytes(it)}" }.orEmpty()
                        Text(
                          text = "${extraOpt.label}$sizePart",
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                }
              }
            }

            if (book.isDrmProtected) {
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(Icons.Filled.Lock, contentDescription = null)
                  Text(
                    text = strings.drmNoticeText,
                    style = MaterialTheme.typography.bodySmall,
                  )
                }
              }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              book.buyUrl?.let { url ->
                Button(
                  onClick = { onOpenExternalUrl(url) },
                  modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("detail_official_store_btn"),
                ) {
                  Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                  Spacer(Modifier.width(6.dp))
                  Text(strings.officialStore)
                }
              }
              if (!book.hasDownloadableFile && !isDownloaded) {
                book.previewUrl?.let { url ->
                  OutlinedButton(
                    onClick = { onOpenExternalUrl(url) },
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("detail_official_preview_btn"),
                  ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.webPreview)
                  }
                }
              }
            }

            // Secondary Quick Tools: Author Search + Compare + Reading Queue
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              AssistChip(
                onClick = { onSearchAuthor(book.primaryAuthor) },
                leadingIcon = { Icon(Icons.Filled.PersonSearch, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(strings.moreByAuthorFormat.format(book.primaryAuthor)) },
              )
              AssistChip(
                onClick = onToggleQueue,
                leadingIcon = {
                  Icon(
                    imageVector = if (isInQueue) Icons.Filled.BookmarkAdded else Icons.Filled.BookmarkAdd,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                },
                label = { Text(if (isInQueue) strings.inToReadQueue else strings.addToQueue) },
              )
              AssistChip(
                onClick = {
                  if (isInCompare) onOpenCompare() else onToggleCompare()
                },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(if (isInCompare) strings.viewComparison else strings.compareEditions) },
              )
            }
          }

          1 -> {
            if (book.description.isNullOrBlank()) {
              Text(strings.noSynopsisFormat.format(book.providerName), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
              CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                Text(
                  text = book.description,
                  style =
                    MaterialTheme.typography.bodyMedium.copy(
                      fontFamily =
                        if (BookItem.containsArabicScript(book.description)) CairoArabicFamily
                        else MaterialTheme.typography.bodyMedium.fontFamily,
                    ),
                )
              }
            }
            if (book.subjects.isNotEmpty()) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(strings.subjectsLabel, style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  book.subjects.forEach { subj ->
                    AssistChip(onClick = { onSelectSubject(subj) }, label = { Text(subj) })
                  }
                }
              }
            }
          }

          else -> {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surface,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MetadataRow(strings.metaProvider, book.providerName)
                MetadataRow(strings.metaAvailability, strings.bookAvailabilityLabel(availabilityState))
                MetadataRow(strings.metaLanguage, book.language.uppercase())
                book.publisher?.takeIf { it.isNotBlank() }?.let { MetadataRow(strings.metaPublisher, it) }
                book.publishedDate?.let { MetadataRow(strings.metaPublished, it) }
                book.pageCount?.let { MetadataRow(strings.metaPages, it.toString()) }
                book.isbn13?.let { MetadataRow("ISBN-13", it) }
                book.isbn10?.let { MetadataRow("ISBN-10", it) }
                book.license?.takeIf { it.isNotBlank() }?.let { MetadataRow(strings.metaLicense, it) }
                book.fileSizeBytes?.takeIf { it > 0L }?.let { MetadataRow(strings.metaFileSize, formatDetailBytes(it)) }
                book.formattedPrice?.let { MetadataRow(strings.metaPrice, it) }
                if (book.additionalSources.isNotEmpty()) {
                  MetadataRow(strings.metaAlsoOn, book.additionalSources.joinToString(", "))
                }
              }
            }
          }
        }

        val safeSimilarBooks =
          remember(similarBooks) { BookIdentityHelper.stabilizeBookList(similarBooks, mergeSameItems = true) }
        // Smart Similar Books Shelf
        if (safeSimilarBooks.isNotEmpty()) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(strings.similarBooks, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              items(safeSimilarBooks, key = { it.id }) { sim ->
                val simMarked =
                  filterConfig.mode == IslamicFilterMode.MARK_RESTRICTED &&
                    IslamicContentFilter.classify(sim, filterConfig).shouldShowMarkedBadge(filterConfig)
                BookShelfPosterCard(
                  book = sim,
                  isDownloaded = sim.id in downloadedIds,
                  isFavorite = sim.id in favoriteIds,
                  isRestrictedMarked = simMarked,
                  onClick = { onOpenSimilarBook(sim) },
                  onToggleFavorite = { onToggleSimilarFavorite(sim) },
                )
              }
            }
          }
        }
      }
    }
  }

  if (showCollectionDialog) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showCollectionDialog = false },
      title = { Text(strings.addToCollection) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (collections.isEmpty()) {
            Text(strings.createCollectionHint, style = MaterialTheme.typography.bodySmall)
          } else {
            collections.forEach { col ->
              val inCol = col.id in collectionIdsForBook
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable { onToggleBookInCollection(col.id, inCol) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(col.name, style = MaterialTheme.typography.bodyMedium)
                if (inCol) {
                  Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
              }
            }
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            OutlinedTextField(
              value = newName,
              onValueChange = { newName = it },
              label = { Text(strings.newCollection) },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = {
                if (newName.isNotBlank()) {
                  onCreateCollection(newName)
                  newName = ""
                }
              },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Filled.Add, contentDescription = strings.create)
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showCollectionDialog = false }) {
          Text(strings.close)
        }
      },
    )
  }

  if (showSafeDeleteDialog && onDeleteDownloadedBook != null) {
    SafeDeleteRestrictedBookDialog(
      bookTitle = book.title,
      onConfirmDelete = {
        showSafeDeleteDialog = false
        onDeleteDownloadedBook()
      },
      onDismiss = { showSafeDeleteDialog = false },
    )
  }

  pendingRemoveFormat?.let { target ->
    RemoveFormatDownloadDialog(
      target = target,
      onConfirmRemove = {
        pendingRemoveFormat = null
        onDeleteDownloadedFormat?.invoke(target.format)
      },
      onDismiss = { pendingRemoveFormat = null },
    )
  }
}

@Composable
private fun MetadataRow(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.width(12.dp))
    Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
  }
}

private fun formatDetailBytes(bytes: Long): String =
  when {
    bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
  }
