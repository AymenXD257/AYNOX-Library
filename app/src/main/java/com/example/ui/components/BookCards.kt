package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookItem
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.network.CoverUrlHelper
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import com.example.ui.theme.CairoArabicFamily
import com.example.ui.theme.PlayfairDisplayFamily
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning

val LocalIsOnline = staticCompositionLocalOf { true }

private val CardShape18 = RoundedCornerShape(18.dp)
private val PosterShape16 = RoundedCornerShape(16.dp)
private val ThumbShape12 = RoundedCornerShape(12.dp)
private val BadgeShape8 = RoundedCornerShape(8.dp)
private val BadgeShape6 = RoundedCornerShape(6.dp)
private val ShimmerBarShape4 = RoundedCornerShape(4.dp)

@Composable
fun BookCoverThumbnail(
  coverUrl: String?,
  title: String,
  isPremium: Boolean,
  modifier: Modifier = Modifier,
) {
  val normalizedCoverUrl = remember(coverUrl) { CoverUrlHelper.normalizeCoverUrl(coverUrl) }
  Box(
    modifier =
      modifier
        .clip(ThumbShape12)
        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
  ) {
    if (normalizedCoverUrl.isNullOrBlank()) {
      CoverFallbackContent(
        title = title,
        isPremium = isPremium,
        modifier = Modifier.fillMaxSize().testTag("cover_fallback_placeholder"),
      )
    } else {
      val strings = LocalAynoxStrings.current
      val context = LocalContext.current
      val isOnline = LocalIsOnline.current
      var retryNonce by remember(normalizedCoverUrl) { mutableIntStateOf(0) }
      var sawOffline by remember(normalizedCoverUrl) { mutableStateOf(!isOnline) }
      val coverDesc =
        remember(strings.coverImageContentDescFormat, title) {
          formatSingleStringArg(strings.coverImageContentDescFormat, title)
        }
      val request =
        remember(normalizedCoverUrl, context, retryNonce) {
          ImageRequest.Builder(context)
            .data(normalizedCoverUrl)
            .memoryCacheKey(normalizedCoverUrl)
            .diskCacheKey(normalizedCoverUrl)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED)
            .apply {
              if (retryNonce > 0) {
                setParameter("online_retry", retryNonce, memoryCacheKey = null)
              }
            }
            .size(320, 460)
            .precision(coil.size.Precision.INEXACT)
            .allowRgb565(true)
            .crossfade(false)
            .build()
        }
      val painter = rememberAsyncImagePainter(model = request)
      val state = painter.state
      LaunchedEffect(isOnline, state) {
        if (!isOnline) {
          sawOffline = true
        } else if (sawOffline && state is AsyncImagePainter.State.Error && retryNonce < 2) {
          sawOffline = false
          retryNonce += 1
        }
      }
      val showCoverImage =
        if (state is AsyncImagePainter.State.Success) {
          val w = state.result.drawable.intrinsicWidth
          val h = state.result.drawable.intrinsicHeight
          (w <= 0 || w >= 8) && (h <= 0 || h >= 8)
        } else {
          false
        }
      val isLoadingState = state is AsyncImagePainter.State.Loading || state is AsyncImagePainter.State.Empty
      Box(modifier = Modifier.fillMaxSize()) {
        if (!showCoverImage) {
          if (isLoadingState) {
            CoverLoadingPlaceholder(
              modifier = Modifier.fillMaxSize().testTag("cover_loading_placeholder"),
            )
          } else {
            CoverFallbackContent(
              title = title,
              isPremium = isPremium,
              modifier = Modifier.fillMaxSize().testTag("cover_fallback_placeholder"),
            )
          }
        }
        Image(
          painter = painter,
          contentDescription = coverDesc,
          contentScale = ContentScale.Crop,
          modifier =
            Modifier
              .fillMaxSize()
              .then(if (showCoverImage) Modifier.testTag("cover_image_loaded") else Modifier)
              .alpha(if (showCoverImage) 1f else 0f),
        )
      }
    }
  }
}

@Composable
private fun CoverFallbackContent(
  title: String,
  isPremium: Boolean,
  modifier: Modifier = Modifier,
) {
  val primaryContainer = MaterialTheme.colorScheme.primaryContainer
  val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
  val fallbackBrush =
    remember(isPremium, primaryContainer, secondaryContainer) {
      Brush.linearGradient(
        colors =
          if (isPremium) {
            listOf(Color(0xFF151C36), Color(0xFF33235C))
          } else {
            listOf(primaryContainer, secondaryContainer)
          },
      )
    }
  Box(
    modifier = modifier.background(fallbackBrush).padding(8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(
        imageVector = if (isPremium) Icons.Filled.WorkspacePremium else Icons.AutoMirrored.Filled.MenuBook,
        contentDescription = null,
        tint = if (isPremium) Color(0xFFE6B664) else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(26.dp),
      )
      Spacer(Modifier.height(6.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        fontFamily = if (BookItem.containsArabicScript(title)) CairoArabicFamily else PlayfairDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        color = if (isPremium) Color(0xFFFFF3DC) else MaterialTheme.colorScheme.onPrimaryContainer,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun CoverLoadingPlaceholder(modifier: Modifier = Modifier) {
  val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
  val primaryContainer = MaterialTheme.colorScheme.primaryContainer
  val onSurface = MaterialTheme.colorScheme.onSurface
  val loadingBrush =
    remember(surfaceVariant, primaryContainer) {
      Brush.verticalGradient(
        colors = listOf(surfaceVariant.copy(alpha = 0.85f), primaryContainer.copy(alpha = 0.45f)),
      )
    }
  Box(modifier = modifier.background(loadingBrush).padding(10.dp)) {
    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier
              .width(24.dp)
              .height(8.dp)
              .background(onSurface.copy(alpha = 0.12f), ShimmerBarShape4),
        )
        Icon(
          imageVector = Icons.AutoMirrored.Filled.MenuBook,
          contentDescription = null,
          tint = onSurface.copy(alpha = 0.22f),
          modifier = Modifier.size(16.dp),
        )
      }
      Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth(0.88f)
              .height(8.dp)
              .background(onSurface.copy(alpha = 0.13f), ShimmerBarShape4),
        )
        Box(
          modifier =
            Modifier
              .fillMaxWidth(0.58f)
              .height(7.dp)
              .background(onSurface.copy(alpha = 0.09f), ShimmerBarShape4),
        )
      }
    }
  }
}

private fun formatSingleStringArg(template: String, arg: String): String {
  val sIdx = template.indexOf("%s")
  if (sIdx >= 0) return template.substring(0, sIdx) + arg + template.substring(sIdx + 2)
  val pIdx = template.indexOf("%1\$s")
  if (pIdx >= 0) return template.substring(0, pIdx) + arg + template.substring(pIdx + 4)
  return String.format(java.util.Locale.US, template, arg)
}

@Composable
fun BookShelfPosterCard(
  book: BookItem,
  isDownloaded: Boolean,
  isFavorite: Boolean,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  modifier: Modifier = Modifier,
  isRestrictedMarked: Boolean = false,
) {
  val isPremium = book.tier == ProviderTier.PREMIUM
  val layoutDir = if (book.isRtlLanguage) LayoutDirection.Rtl else LayoutDirection.Ltr
  Column(
    modifier =
      modifier
        .width(136.dp)
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .padding(4.dp),
  ) {
    val strings = LocalAynoxStrings.current
    Box(modifier = Modifier.fillMaxWidth().height(188.dp)) {
      BookCoverThumbnail(
        coverUrl = book.coverUrl,
        title = book.title,
        isPremium = isPremium,
        modifier = Modifier.fillMaxSize(),
      )
      Surface(
        shape = RoundedCornerShape(8.dp),
        color =
          when {
            isPremium -> MaterialTheme.colorScheme.secondary
            isDownloaded -> StatusOnline
            else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f)
          },
        modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
      ) {
        Text(
          text =
            when {
              isDownloaded -> strings.offline
              isPremium -> book.formattedPrice ?: strings.premiumLabel
              else -> strings.freeLabel
            },
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color =
            when {
              isPremium -> MaterialTheme.colorScheme.onSecondary
              isDownloaded -> Color.White
              else -> MaterialTheme.colorScheme.onSurface
            },
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
      IconButton(
        onClick = onToggleFavorite,
        modifier =
          Modifier
            .align(Alignment.TopEnd)
            .size(36.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(28.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = strings.favorites,
            tint = if (isFavorite) Color(0xFFFF6B6B) else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp),
          )
        }
      }
      if (isRestrictedMarked) {
        RestrictedContentBadge(
          bookId = book.id,
          modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
        )
      }
    }
    Spacer(Modifier.height(6.dp))
    CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = book.title,
          style =
            MaterialTheme.typography.titleSmall.copy(
              fontFamily = if (book.isRtlLanguage) CairoArabicFamily else MaterialTheme.typography.titleSmall.fontFamily,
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
      }
    }
    Text(
      text = book.providerName,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.primary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun BookCatalogCard(
  book: BookItem,
  isDownloaded: Boolean,
  hasReadingProgress: Boolean = false,
  isFavorite: Boolean = false,
  isInQueue: Boolean = false,
  isCompared: Boolean = false,
  downloadTask: DownloadTaskInfo?,
  onOpenDetails: () -> Unit,
  onToggleFavorite: () -> Unit = {},
  onToggleQueue: (() -> Unit)? = null,
  onToggleCompare: (() -> Unit)? = null,
  onDownload: (BookDownloadOption) -> Unit,
  onDownloadAndRead: ((BookDownloadOption) -> Unit)? = null,
  onCancelDownload: () -> Unit,
  onRetryDownload: () -> Unit,
  onOpenOfflineReader: () -> Unit,
  onOpenExternalStore: (String) -> Unit,
  modifier: Modifier = Modifier,
  isRestrictedMarked: Boolean = false,
) {
  val strings = LocalAynoxStrings.current
  val isRtlBook = book.isRtlLanguage
  val author = book.primaryAuthor
  val currentLayoutDir = LocalLayoutDirection.current
  val layoutDir = if (isRtlBook) LayoutDirection.Rtl else LayoutDirection.Ltr
  val isPremium = book.tier == ProviderTier.PREMIUM

  Card(
    onClick = onOpenDetails,
    modifier =
      modifier
        .fillMaxWidth()
        .testTag("book_card_${book.id}"),
    shape = CardShape18,
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
      ),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        BookCoverThumbnail(
          coverUrl = book.coverUrl,
          title = book.title,
          isPremium = isPremium,
          modifier = Modifier.width(86.dp).height(126.dp),
        )

        Column(modifier = Modifier.weight(1f)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier = Modifier.weight(1f, fill = false),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(
                modifier =
                  Modifier
                    .background(
                      color =
                        if (isPremium) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.primaryContainer,
                      shape = BadgeShape8,
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
              ) {
                Text(
                  text = if (isPremium) (book.formattedPrice ?: strings.premiumLabel.uppercase()) else strings.freeLabel.uppercase(),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color =
                    if (isPremium) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onPrimaryContainer,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              Box(
                modifier =
                  Modifier
                    .background(
                      color = MaterialTheme.colorScheme.surface,
                      shape = BadgeShape8,
                    )
                    .padding(horizontal = 7.dp, vertical = 3.dp),
              ) {
                Text(
                  text = book.language.uppercase(),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  softWrap = false,
                )
              }

              if (book.isDrmProtected) {
                Icon(
                  imageVector = Icons.Filled.Lock,
                  contentDescription = strings.drmProtectedDesc,
                  tint = MaterialTheme.colorScheme.secondary,
                  modifier = Modifier.size(14.dp),
                )
              }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
              if (onToggleQueue != null) {
                IconButton(onClick = onToggleQueue, modifier = Modifier.size(34.dp)) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = if (isInQueue) strings.removeFromQueueDesc else strings.addToQueueDesc,
                    tint = if (isInQueue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
              if (onToggleCompare != null) {
                IconButton(onClick = onToggleCompare, modifier = Modifier.size(34.dp)) {
                  Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = if (isCompared) strings.removeFromCompareDesc else strings.compareEditionDesc,
                    tint = if (isCompared) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
              IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(36.dp),
              ) {
                Icon(
                  imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                  contentDescription = strings.favorites,
                  tint = if (isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }

          Spacer(Modifier.height(4.dp))

          if (isRestrictedMarked) {
            RestrictedContentBadge(bookId = book.id)
            Spacer(Modifier.height(4.dp))
          }

          if (layoutDir != currentLayoutDir) {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
              BookCardTitleAndAuthor(
                title = book.title,
                author = author,
                isRtlBook = isRtlBook,
              )
            }
          } else {
            BookCardTitleAndAuthor(
              title = book.title,
              author = author,
              isRtlBook = isRtlBook,
            )
          }

          Spacer(Modifier.height(6.dp))

          val sourcesText =
            if (book.additionalSources.isEmpty()) book.providerName
            else "${book.providerName} +${book.additionalSources.size}"
          Text(
            text = sourcesText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          if (book.hasAnyPopularityMetric) {
            Spacer(Modifier.height(4.dp))
            PopularityMetricsRow(book = book)
          }

          if (book.downloadOptions.isNotEmpty() || isDownloaded) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              if (isDownloaded) {
                Box(
                  modifier =
                    Modifier
                      .background(MaterialTheme.colorScheme.primaryContainer, BadgeShape6)
                      .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                  Text(
                    text = strings.offlineReady,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                }
              }
              val opts = book.downloadOptions
              if (opts.size == 1) {
                Box(
                  modifier =
                    Modifier
                      .border(1.dp, MaterialTheme.colorScheme.outline, BadgeShape6)
                      .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                  Text(
                    text = opts[0].format.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else if (opts.isNotEmpty()) {
                opts.distinctBy { it.format }.take(3).forEach { opt ->
                  Box(
                    modifier =
                      Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outline, BadgeShape6)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                  ) {
                    Text(
                      text = opt.format.label,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
            }
          }
        }
      }

      Spacer(Modifier.height(10.dp))

      when {
        isDownloaded -> {
          Button(
            onClick = onOpenOfflineReader,
            modifier = Modifier.fillMaxWidth().testTag("open_reader_${book.id}"),
          ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (hasReadingProgress) strings.continueReading else strings.readNow)
          }
        }

        downloadTask?.status is DownloadStatus.Downloading -> {
          val dl = downloadTask.status
          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text =
                  if (dl.progress >= 0f) "${strings.download} ${(dl.progress * 100).toInt()}%"
                  else "${strings.download} ${dl.bytesRead / 1024} KB…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              IconButton(
                onClick = onCancelDownload,
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Filled.Close, contentDescription = strings.cancel)
              }
            }
            if (dl.progress >= 0f) {
              LinearProgressIndicator(progress = { dl.progress }, modifier = Modifier.fillMaxWidth())
            } else {
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
          }
        }

        downloadTask?.status is DownloadStatus.Queued -> {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(strings.queuedStatusLabel, style = MaterialTheme.typography.labelMedium)
            IconButton(onClick = onCancelDownload, modifier = Modifier.minimumInteractiveComponentSize()) {
              Icon(Icons.Filled.Close, contentDescription = strings.cancel)
            }
          }
        }

        downloadTask?.status is DownloadStatus.Failed -> {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = downloadTask.status.message,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              OutlinedButton(onClick = onRetryDownload, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.retry)
              }
            }
            val fallbackUrl = downloadTask.status.fallbackUrl ?: book.previewUrl ?: book.buyUrl
            if (!fallbackUrl.isNullOrBlank()) {
              TextButton(
                onClick = { onOpenExternalStore(fallbackUrl) },
                modifier = Modifier.align(Alignment.End).minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.openOfficialSource)
              }
            }
          }
        }

        book.hasDownloadableFile -> {
          val preferred =
            book.downloadOptions.firstOrNull { it.format.name == "EPUB" }
              ?: book.downloadOptions.firstOrNull { it.format.name == "PDF" }
              ?: book.downloadOptions.first()
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = { onDownloadAndRead?.invoke(preferred) ?: onDownload(preferred) },
              modifier = Modifier.weight(1f).testTag("download_btn_${book.id}"),
            ) {
              Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text(
                text =
                  if (onDownloadAndRead != null) "${strings.downloadAndRead} (${preferred.format.label})"
                  else "${strings.download} ${preferred.format.label}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            OutlinedButton(
              onClick = onOpenDetails,
            ) {
              Text(strings.infoBtnLabel)
            }
          }
        }

        else -> {
          val targetUrl = book.buyUrl ?: book.previewUrl
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (!targetUrl.isNullOrBlank()) {
              Button(
                onClick = { onOpenExternalStore(targetUrl) },
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor =
                      if (isPremium) MaterialTheme.colorScheme.secondary
                      else MaterialTheme.colorScheme.primary,
                  ),
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (book.buyUrl != null && !book.isFree) strings.officialStore else strings.webPreview)
              }
            }
            OutlinedButton(
              onClick = onOpenDetails,
            ) {
              Text(strings.infoBtnLabel)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun BookCardTitleAndAuthor(
  title: String,
  author: String,
  isRtlBook: Boolean,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      fontFamily = if (isRtlBook) CairoArabicFamily else MaterialTheme.typography.titleMedium.fontFamily,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(2.dp))
    Text(
      text = author,
      style = MaterialTheme.typography.bodyMedium,
      fontFamily =
        if (BookItem.containsArabicScript(author)) CairoArabicFamily
        else MaterialTheme.typography.bodyMedium.fontFamily,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun ProviderStatusStrip(
  statuses: List<ProviderStatus>,
  onRetryAll: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (statuses.isEmpty()) return
  val strings = LocalAynoxStrings.current
  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      statuses.forEach { status ->
        val dotColor =
          when (status.state) {
            ProviderStatusState.ONLINE -> StatusOnline
            ProviderStatusState.CACHED -> MaterialTheme.colorScheme.primary
            ProviderStatusState.RATE_LIMITED, ProviderStatusState.AUTH_REQUIRED -> StatusWarning
            ProviderStatusState.OFFLINE, ProviderStatusState.ERROR, ProviderStatusState.UNAVAILABLE -> StatusOffline
          }
        AssistChip(
          onClick = {
            if (status.state == ProviderStatusState.ERROR || status.state == ProviderStatusState.OFFLINE) {
              onRetryAll()
            }
          },
          leadingIcon = {
            Box(
              modifier =
                Modifier
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(dotColor),
            )
          },
          label = {
            Text(
              text =
                when (status.state) {
                  ProviderStatusState.ONLINE -> "${status.providerName} (${status.resultCount})"
                  ProviderStatusState.CACHED -> "${status.providerName} (${strings.cachedStatusTag})"
                  ProviderStatusState.RATE_LIMITED -> "${status.providerName} (429)"
                  ProviderStatusState.AUTH_REQUIRED -> "${status.providerName} (${strings.authRequiredShort})"
                  ProviderStatusState.OFFLINE -> "${status.providerName} (${strings.offline})"
                  ProviderStatusState.ERROR, ProviderStatusState.UNAVAILABLE -> "${status.providerName} (${strings.statusUnavailable})"
                },
              style = MaterialTheme.typography.labelSmall,
            )
          },
        )
      }
    }
  }
}

@Composable
fun PopularityMetricsRow(
  book: BookItem,
  modifier: Modifier = Modifier,
) {
  var metricCount = 0
  if ((book.averageRating ?: 0.0) > 0.0) metricCount++
  if ((book.likesCount ?: 0) > 0) metricCount++
  if ((book.starsCount ?: 0) > 0) metricCount++
  if ((book.viewsCount ?: 0) > 0) metricCount++
  if ((book.downloadCount ?: 0) > 0) metricCount++
  if ((book.citationsOrReadsCount ?: 0) > 0) metricCount++
  if ((book.wantToReadAddsCount ?: 0) > 0) metricCount++
  if ((book.readingLogAddsCount ?: 0) > 0) metricCount++
  if ((book.editionsCount ?: 0) > 0) metricCount++
  if (metricCount == 0) return

  val strings = LocalAynoxStrings.current
  val rowModifier =
    if (metricCount >= 4) {
      modifier.testTag("book_popularity_row_${book.id}").horizontalScroll(rememberScrollState())
    } else {
      modifier.testTag("book_popularity_row_${book.id}")
    }
  Row(
    modifier = rowModifier,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    book.averageRating?.takeIf { it > 0.0 }?.let { rating ->
      val rounded = kotlin.math.round(rating * 10.0).toInt()
      val base = "${rounded / 10}.${rounded % 10}"
      val ratingText =
        if ((book.ratingsCount ?: 0) > 0) {
          "$base (${formatCompactMetricCount(book.ratingsCount!!)})"
        } else {
          base
        }
      MetricBadgePill(
        icon = Icons.Filled.Star,
        iconTint = Color(0xFFE5A93B),
        contentDescription = strings.ratingLabel,
        text = ratingText,
      )
    }
    book.likesCount?.takeIf { it > 0 }?.let { likes ->
      MetricBadgePill(
        icon = Icons.Filled.Favorite,
        iconTint = MaterialTheme.colorScheme.tertiary,
        contentDescription = book.likesSource ?: strings.likesLabel,
        text = formatCompactMetricCount(likes),
      )
    }
    book.starsCount?.takeIf { it > 0 }?.let { stars ->
      MetricBadgePill(
        icon = Icons.Filled.Star,
        iconTint = MaterialTheme.colorScheme.secondary,
        contentDescription = strings.starsLabel,
        text = "${formatCompactMetricCount(stars)} ★",
      )
    }
    book.viewsCount?.takeIf { it > 0 }?.let { views ->
      MetricBadgePill(
        icon = Icons.Filled.Visibility,
        iconTint = MaterialTheme.colorScheme.primary,
        contentDescription = strings.viewsLabel,
        text = formatCompactMetricCount(views),
      )
    }
    book.downloadCount?.takeIf { it > 0 }?.let { dl ->
      MetricBadgePill(
        icon = Icons.Filled.Download,
        iconTint = MaterialTheme.colorScheme.secondary,
        contentDescription = strings.downloadsStatLabel,
        text = formatCompactMetricCount(dl),
      )
    }
    book.citationsOrReadsCount?.takeIf { it > 0 }?.let { cit ->
      MetricBadgePill(
        icon = Icons.Filled.FormatQuote,
        iconTint = MaterialTheme.colorScheme.primary,
        contentDescription = strings.citationsReadsLabel,
        text = formatCompactMetricCount(cit),
      )
    }
    book.wantToReadAddsCount?.takeIf { it > 0 }?.let { wants ->
      MetricBadgePill(
        icon = Icons.Filled.BookmarkAdd,
        iconTint = MaterialTheme.colorScheme.tertiary,
        contentDescription = strings.wantToReadAddsLabel,
        text = formatCompactMetricCount(wants),
      )
    }
    book.readingLogAddsCount?.takeIf { it > 0 }?.let { logs ->
      MetricBadgePill(
        icon = Icons.Filled.Bookmarks,
        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        contentDescription = strings.readingLogAddsLabel,
        text = formatCompactMetricCount(logs),
      )
    }
    book.editionsCount?.takeIf { it > 0 }?.let { editions ->
      MetricBadgePill(
        icon = Icons.Filled.Layers,
        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        contentDescription = strings.editionsLabel,
        text = formatCompactMetricCount(editions),
      )
    }
  }
}

@Composable
private fun MetricBadgePill(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  iconTint: Color,
  contentDescription: String,
  text: String,
) {
  Row(
    modifier =
      Modifier
        .background(
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
          shape = BadgeShape6,
        )
        .padding(horizontal = 6.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = iconTint,
      modifier = Modifier.size(12.dp),
    )
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      softWrap = false,
    )
  }
}

fun formatCompactMetricCount(count: Int): String =
  when {
    count >= 1_000_000 -> {
      val tenths = (count + 50_000) / 100_000
      val whole = tenths / 10
      val rem = tenths % 10
      if (rem == 0) "${whole}M" else "${whole}.${rem}M"
    }
    count >= 1_000 -> {
      val tenths = (count + 50) / 100
      val whole = tenths / 10
      val rem = tenths % 10
      if (rem == 0) "${whole}K" else "${whole}.${rem}K"
    }
    else -> count.toString()
  }
