package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookIdentityHelper
import com.example.core.model.ProviderTier
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.DownloadedBookFormatEntity
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import com.example.ui.components.BookCoverThumbnail
import com.example.ui.components.PendingRemoveFormatTarget
import com.example.ui.components.RemoveFormatDownloadDialog
import com.example.ui.components.formatFileSizeDisplay
import com.example.ui.viewmodel.LibraryViewModel

@Composable
fun DownloadsScreen(
  viewModel: LibraryViewModel,
  onOpenReader: (String) -> Unit,
  onBack: (() -> Unit)? = null,
  onOpenExternalUrl: (String) -> Unit = {},
  modifier: Modifier = Modifier,
  onOpenReaderFormat: (bookId: String, format: String) -> Unit = { id, _ -> onOpenReader(id) },
) {
  if (onBack != null) {
    BackHandler(onBack = onBack)
  }
  val strings = LocalAynoxStrings.current
  val formatTasks by viewModel.formatDownloadTasks.collectAsStateWithLifecycle()
  val legacyTasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
  val downloadedBooks by viewModel.downloadedBooks.collectAsStateWithLifecycle()
  val downloadedFormats by viewModel.downloadedFormats.collectAsStateWithLifecycle()
  val cachedBooksById by viewModel.cachedBooksById.collectAsStateWithLifecycle()
  val openReaderKeys by viewModel.openReaderKeys.collectAsStateWithLifecycle()
  val missingFormatKeys by viewModel.missingFormatKeys.collectAsStateWithLifecycle()
  var pendingRemoveFormat by remember { mutableStateOf<PendingRemoveFormatTarget?>(null) }

  val booksById = remember(downloadedBooks) { downloadedBooks.associateBy { it.bookId } }
  val activeOrHistoricalTasks =
    remember(formatTasks, legacyTasks) {
      val raw = if (formatTasks.isNotEmpty()) formatTasks.values.toList() else legacyTasks.values.toList()
      raw.distinctBy { "${it.book.id}_${it.option.format.name}_${BookIdentityHelper.fnv1a64Hex(it.option.url).take(8)}" }
    }
  val completedOfflineFormats =
    remember(downloadedFormats, downloadedBooks) {
      val fromTable = downloadedFormats.filter { !it.isImported }
      val raw =
        if (fromTable.isNotEmpty()) {
          fromTable
        } else {
          downloadedBooks.filter { !it.isImported }.map { b ->
            DownloadedBookFormatEntity(
              bookId = b.bookId,
              format = b.format.uppercase(),
              localFilePath = b.localFilePath,
              fileSizeBytes = b.fileSizeBytes,
              fileHash = b.fileHash,
              sourceUrl = b.sourceUrl,
              downloadedAt = b.downloadedAt,
              lastReadAt = b.lastReadAt,
              currentChapterIndex = b.currentChapterIndex,
              currentScrollOffset = b.currentScrollOffset,
              currentPdfPage = b.currentPdfPage,
              totalChaptersOrPages = b.totalChaptersOrPages,
              progressPercent = b.progressPercent,
              isRtl = b.isRtl,
              isImported = b.isImported,
              isDrmProtected = b.isDrmProtected,
            )
          }
        }
      raw.distinctBy { "dl_fmt_${it.bookId}_${it.format}" }
    }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).testTag("downloads_screen"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.close)
            }
          }
          Column {
            Text(strings.downloadsTitle, style = MaterialTheme.typography.headlineMedium)
            Text(
              text = strings.activeQueuedCountFormat.format(activeOrHistoricalTasks.size, completedOfflineFormats.size),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (activeOrHistoricalTasks.isEmpty() && completedOfflineFormats.isEmpty()) {
        item {
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Image(
                painter = painterResource(id = R.drawable.img_empty_shelf),
                contentDescription = stringResource(R.string.cd_empty_shelf),
                modifier = Modifier.height(150.dp).clip(RoundedCornerShape(16.dp)),
                contentScale = ContentScale.Fit,
              )
              Spacer(Modifier.height(12.dp))
              Text(strings.noDownloadsTitle, style = MaterialTheme.typography.titleMedium)
              Spacer(Modifier.height(4.dp))
              Text(
                text = strings.noDownloadsHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      if (activeOrHistoricalTasks.isNotEmpty()) {
        item { Text("Transfer Queue", style = MaterialTheme.typography.titleMedium) }
        items(
          activeOrHistoricalTasks,
          key = { "${it.book.id}_${it.option.format.name}_${BookIdentityHelper.fnv1a64Hex(it.option.url).take(8)}" },
        ) { task ->
          val fmt = task.option.format.name
          DownloadTaskCard(
            task = task,
            onPause = { viewModel.pauseFormatDownload(task.book.id, fmt) },
            onResume = { viewModel.resumeFormatDownload(task.book.id, fmt) },
            onCancel = { viewModel.cancelFormatDownload(task.book.id, fmt) },
            onRetry = { viewModel.retryFormatDownload(task.book.id, fmt) },
            onDismiss = { viewModel.dismissFormatTask(task.book.id, fmt) },
            onOpenReader = { onOpenReaderFormat(task.book.id, fmt) },
            onOpenExternalUrl = onOpenExternalUrl,
          )
        }
      }

      if (completedOfflineFormats.isNotEmpty()) {
        item {
          Spacer(Modifier.height(4.dp))
          Text(strings.downloadedFormatsTitle, style = MaterialTheme.typography.titleMedium)
        }
        items(completedOfflineFormats, key = { "dl_fmt_${it.bookId}_${it.format}" }) { fmtEntry ->
          val bookMeta = booksById[fmtEntry.bookId]
          val cachedMeta = cachedBooksById[fmtEntry.bookId]
          val title = bookMeta?.title ?: cachedMeta?.title ?: fmtEntry.bookId
          val coverUrl = bookMeta?.coverUrl ?: cachedMeta?.coverUrl
          val isPremium = (bookMeta?.tier == "PREMIUM") || (cachedMeta?.tier == ProviderTier.PREMIUM)
          val providerName = bookMeta?.providerName ?: cachedMeta?.providerName ?: "AYNOX"
          val fKey = DownloadRepository.formatTaskKey(fmtEntry.bookId, fmtEntry.format)
          val isOpenInReader = fKey in openReaderKeys || fmtEntry.localFilePath in openReaderKeys
          val isFileMissing = fKey in missingFormatKeys

          CompletedFormatDownloadRow(
            title = title,
            coverUrl = coverUrl,
            isPremium = isPremium,
            providerName = providerName,
            formatEntry = fmtEntry,
            isOpenInReader = isOpenInReader,
            isFileMissing = isFileMissing,
            openTag = "downloads_open_format_${fmtEntry.bookId}_${fmtEntry.format}",
            deleteTag = "downloads_delete_format_${fmtEntry.bookId}_${fmtEntry.format}",
            onOpenReader = { onOpenReaderFormat(fmtEntry.bookId, fmtEntry.format) },
            onRequestDelete = {
              pendingRemoveFormat =
                PendingRemoveFormatTarget(
                  bookId = fmtEntry.bookId,
                  bookTitle = title,
                  format = fmtEntry.format.uppercase(),
                  fileSizeBytes = fmtEntry.fileSizeBytes,
                )
            },
          )
        }
      }
    }
  }

  pendingRemoveFormat?.let { target ->
    RemoveFormatDownloadDialog(
      target = target,
      onConfirmRemove = {
        pendingRemoveFormat = null
        viewModel.deleteDownloadedFormat(
          bookId = target.bookId,
          format = target.format,
          deletedMessage = { strings.formatRemovedMsgFormat.format(target.format) },
          blockedMessage = strings.formatBlockedInReaderMsgFormat.format(target.format),
        )
      },
      onDismiss = { pendingRemoveFormat = null },
    )
  }
}

@Composable
private fun DownloadTaskCard(
  task: DownloadTaskInfo,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onCancel: () -> Unit,
  onRetry: () -> Unit,
  onDismiss: () -> Unit,
  onOpenReader: () -> Unit,
  onOpenExternalUrl: (String) -> Unit,
) {
  val strings = LocalAynoxStrings.current
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BookCoverThumbnail(
        coverUrl = task.book.coverUrl,
        title = task.book.title,
        isPremium = task.book.tier == ProviderTier.PREMIUM,
        modifier = Modifier.width(56.dp).height(82.dp),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(task.book.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          text = "${task.book.providerName} • ${task.option.format.label}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )

        when (val st = task.status) {
          is DownloadStatus.Queued -> {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("Queued…", style = MaterialTheme.typography.labelSmall)
              TextButton(onClick = onCancel) { Text(strings.cancel) }
            }
          }
          is DownloadStatus.Downloading -> {
            if (st.progress >= 0f) {
              LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
            } else {
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            val sizeLabel =
              if (st.totalBytes > 0) "${formatBytesDl(st.bytesRead)} / ${formatBytesDl(st.totalBytes)}"
              else formatBytesDl(st.bytesRead)
            Text(sizeLabel, style = MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (st.supportsResume) {
                OutlinedButton(onClick = onPause, modifier = Modifier.minimumInteractiveComponentSize()) {
                  Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(strings.pause)
                }
              }
              TextButton(onClick = onCancel, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.cancel)
              }
            }
          }
          is DownloadStatus.Paused -> {
            if (st.progress >= 0f) {
              LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
            }
            Text(
              text = "Paused (${formatBytesDl(st.bytesRead)})",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.secondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(onClick = onResume, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.resume)
              }
              TextButton(onClick = onCancel) { Text(strings.cancel) }
            }
          }
          is DownloadStatus.Failed -> {
            Text(st.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            val fallbackUrl = st.fallbackUrl ?: task.book.previewUrl ?: task.book.buyUrl
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(onClick = onRetry, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.retry)
              }
              if (!fallbackUrl.isNullOrBlank()) {
                OutlinedButton(
                  onClick = { onOpenExternalUrl(fallbackUrl) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(strings.openOfficialSource, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
              TextButton(onClick = onDismiss) { Text(strings.close) }
            }
          }
          DownloadStatus.Cancelled -> {
            Text("Cancelled", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(onClick = onRetry) { Text(strings.retry) }
              TextButton(onClick = onDismiss) { Text(strings.close) }
            }
          }
          is DownloadStatus.Completed -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(onClick = onOpenReader, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.readOffline)
              }
              TextButton(onClick = onDismiss) { Text(strings.close) }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CompletedFormatDownloadRow(
  title: String,
  coverUrl: String?,
  isPremium: Boolean,
  providerName: String,
  formatEntry: DownloadedBookFormatEntity,
  isOpenInReader: Boolean,
  isFileMissing: Boolean,
  openTag: String,
  deleteTag: String,
  onOpenReader: () -> Unit,
  onRequestDelete: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  val statusText =
    when {
      isOpenInReader -> strings.formatStatusOpenInReader
      isFileMissing -> strings.formatStatusMissingFile
      else -> strings.formatStatusDownloaded
    }
  val statusColor =
    when {
      isOpenInReader -> MaterialTheme.colorScheme.tertiary
      isFileMissing -> MaterialTheme.colorScheme.error
      else -> MaterialTheme.colorScheme.primary
    }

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
      BookCoverThumbnail(
        coverUrl = coverUrl,
        title = title,
        isPremium = isPremium,
        modifier = Modifier.width(48.dp).height(68.dp),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
          ) {
            Text(
              text = formatEntry.format,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
          Text(
            text = "${formatFileSizeDisplay(formatEntry.fileSizeBytes)} • $statusText",
            style = MaterialTheme.typography.labelSmall,
            color = statusColor,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = providerName,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (!isFileMissing) {
        IconButton(onClick = onOpenReader, modifier = Modifier.minimumInteractiveComponentSize().testTag(openTag)) {
          Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = strings.openFormatLabel.format(formatEntry.format))
        }
      }
      IconButton(onClick = onRequestDelete, modifier = Modifier.minimumInteractiveComponentSize().testTag(deleteTag)) {
        Icon(
          imageVector = Icons.Filled.Delete,
          contentDescription = "${strings.removeDownloadLabel} (${formatEntry.format})",
          tint = MaterialTheme.colorScheme.error,
        )
      }
    }
  }
}

private fun formatBytesDl(bytes: Long): String =
  when {
    bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
  }
