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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookItem
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import com.example.ui.theme.CairoArabicFamily
import com.example.ui.theme.PlayfairDisplayFamily
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning

@Composable
fun BookCoverThumbnail(
  coverUrl: String?,
  title: String,
  isPremium: Boolean,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val fallbackContent: @Composable () -> Unit = {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(
            Brush.linearGradient(
              colors =
                if (isPremium) {
                  listOf(Color(0xFF151C36), Color(0xFF33235C))
                } else {
                  listOf(
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.secondaryContainer,
                  )
                },
            ),
          )
          .padding(8.dp),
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
          style =
            MaterialTheme.typography.labelSmall.copy(
              fontFamily =
                if (BookItem.containsArabicScript(title)) CairoArabicFamily else PlayfairDisplayFamily,
              fontWeight = FontWeight.SemiBold,
            ),
          color = if (isPremium) Color(0xFFFFF3DC) else MaterialTheme.colorScheme.onPrimaryContainer,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }

  Surface(
    modifier = modifier.clip(RoundedCornerShape(12.dp)),
    shape = RoundedCornerShape(12.dp),
    tonalElevation = 2.dp,
  ) {
    if (coverUrl.isNullOrBlank()) {
      fallbackContent()
    } else {
      val context = LocalContext.current
      var isLoaded by remember(coverUrl) { mutableStateOf(false) }
      val request =
        remember(coverUrl, context) {
          ImageRequest.Builder(context)
            .data(coverUrl)
            .size(320, 460)
            .crossfade(false)
            .build()
        }
      Box(modifier = Modifier.fillMaxSize()) {
        if (!isLoaded) {
          fallbackContent()
        }
        AsyncImage(
          model = request,
          contentDescription = strings.coverImageContentDescFormat.format(title),
          contentScale = ContentScale.Crop,
          onState = { state ->
            isLoaded = state is AsyncImagePainter.State.Success
          },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
  }
}

@Composable
fun BookShelfPosterCard(
  book: BookItem,
  isDownloaded: Boolean,
  isFavorite: Boolean,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  modifier: Modifier = Modifier,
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
          if (isPremium) MaterialTheme.colorScheme.secondary
          else if (isDownloaded) StatusOnline
          else Color(0xCC1B2440),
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
          color = Color.White,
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
              .background(Color(0x99000000)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = strings.favorites,
            tint = if (isFavorite) Color(0xFFFF6B6B) else Color.White,
            modifier = Modifier.size(16.dp),
          )
        }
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
) {
  val strings = LocalAynoxStrings.current
  val layoutDir = if (book.isRtlLanguage) LayoutDirection.Rtl else LayoutDirection.Ltr
  val isPremium = book.tier == ProviderTier.PREMIUM

  Card(
    modifier =
      modifier
        .fillMaxWidth()
        .testTag("book_card_${book.id}")
        .clickable(onClick = onOpenDetails),
    shape = RoundedCornerShape(18.dp),
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
      ),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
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
              Surface(
                shape = RoundedCornerShape(8.dp),
                color =
                  if (isPremium) MaterialTheme.colorScheme.secondaryContainer
                  else MaterialTheme.colorScheme.primaryContainer,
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
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }

              Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
              ) {
                Text(
                  text = book.language.uppercase(),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  softWrap = false,
                  modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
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

          CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
            Column(modifier = Modifier.fillMaxWidth()) {
              Text(
                text = book.title,
                style =
                  MaterialTheme.typography.titleMedium.copy(
                    fontFamily =
                      if (book.isRtlLanguage) CairoArabicFamily else MaterialTheme.typography.titleMedium.fontFamily,
                  ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(Modifier.height(2.dp))
              Text(
                text = book.primaryAuthor,
                style =
                  MaterialTheme.typography.bodyMedium.copy(
                    fontFamily =
                      if (BookItem.containsArabicScript(book.primaryAuthor)) CairoArabicFamily
                      else MaterialTheme.typography.bodyMedium.fontFamily,
                  ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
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

          if (book.downloadOptions.isNotEmpty() || isDownloaded) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              if (isDownloaded) {
                Box(
                  modifier =
                    Modifier
                      .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp))
                      .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                  Text(
                    text = strings.offlineReady,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                }
              }
              book.downloadOptions.distinctBy { it.format }.take(3).forEach { opt ->
                Box(
                  modifier =
                    Modifier
                      .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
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

      Spacer(Modifier.height(10.dp))

      when {
        isDownloaded -> {
          Button(
            onClick = onOpenOfflineReader,
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("open_reader_${book.id}"),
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
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("download_btn_${book.id}"),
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
              modifier = Modifier.minimumInteractiveComponentSize(),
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
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (book.buyUrl != null && !book.isFree) strings.officialStore else strings.webPreview)
              }
            }
            OutlinedButton(
              onClick = onOpenDetails,
              modifier = Modifier.minimumInteractiveComponentSize(),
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
