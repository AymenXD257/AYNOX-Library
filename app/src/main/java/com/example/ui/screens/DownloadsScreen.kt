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
import com.example.core.model.ProviderTier
import com.example.data.local.DownloadedBookEntity
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import com.example.ui.components.BookCoverThumbnail
import com.example.ui.viewmodel.LibraryViewModel

@Composable
fun DownloadsScreen(
  viewModel: LibraryViewModel,
  onOpenReader: (String) -> Unit,
  onBack: (() -> Unit)? = null,
  onOpenExternalUrl: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  if (onBack != null) {
    BackHandler(onBack = onBack)
  }
  val strings = LocalAynoxStrings.current
  val tasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
  val downloadedBooks by viewModel.downloadedBooks.collectAsStateWithLifecycle()
  val activeOrHistoricalTasks = tasks.values.toList()
  val completedOffline = downloadedBooks.filter { !it.isImported }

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
              text = "${activeOrHistoricalTasks.size} active/recent • ${completedOffline.size} downloaded files",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (activeOrHistoricalTasks.isEmpty() && completedOffline.isEmpty()) {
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
        items(activeOrHistoricalTasks, key = { it.book.id }) { task ->
          DownloadTaskCard(
            task = task,
            onPause = { viewModel.pauseDownload(task.book.id) },
            onResume = { viewModel.resumeDownload(task.book.id) },
            onCancel = { viewModel.cancelDownload(task.book.id) },
            onRetry = { viewModel.retryDownload(task.book.id) },
            onDismiss = { viewModel.dismissTask(task.book.id) },
            onOpenReader = { onOpenReader(task.book.id) },
            onOpenExternalUrl = onOpenExternalUrl,
          )
        }
      }

      if (completedOffline.isNotEmpty()) {
        item {
          Spacer(Modifier.height(4.dp))
          Text("Completed Offline Files", style = MaterialTheme.typography.titleMedium)
        }
        items(completedOffline, key = { "dl_${it.bookId}" }) { book ->
          CompletedDownloadRow(
            book = book,
            onOpenReader = { onOpenReader(book.bookId) },
            onDelete = { viewModel.deleteBook(book) },
          )
        }
      }
    }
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
private fun CompletedDownloadRow(
  book: DownloadedBookEntity,
  onOpenReader: () -> Unit,
  onDelete: () -> Unit,
) {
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
        coverUrl = book.coverUrl,
        title = book.title,
        isPremium = book.tier == "PREMIUM",
        modifier = Modifier.width(48.dp).height(68.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(book.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          text = "${book.format} • ${formatBytesDl(book.fileSizeBytes)} • ${book.providerName}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          fontWeight = FontWeight.Medium,
        )
      }
      IconButton(onClick = onOpenReader, modifier = Modifier.minimumInteractiveComponentSize()) {
        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Open offline")
      }
      IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
        Icon(Icons.Filled.Delete, contentDescription = "Delete download")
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
