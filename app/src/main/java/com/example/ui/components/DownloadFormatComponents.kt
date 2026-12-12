package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookDownloadOption
import com.example.data.local.DownloadedBookFormatEntity
import com.example.data.repository.DownloadStatus
import com.example.data.repository.DownloadTaskInfo
import java.util.Locale

data class PendingRemoveFormatTarget(
  val bookId: String,
  val bookTitle: String,
  val format: String,
  val fileSizeBytes: Long,
)

@Composable
fun RemoveFormatDownloadDialog(
  target: PendingRemoveFormatTarget,
  onConfirmRemove: () -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  val sizeText = formatFileSizeDisplay(target.fileSizeBytes)
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(strings.removeDownloadDialogTitle.format(target.format)) },
    text = {
      Text(
        text = strings.removeDownloadDialogMessage.format(target.format, sizeText, target.bookTitle),
        style = MaterialTheme.typography.bodyMedium,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirmRemove,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("confirm_remove_format_btn"),
      ) {
        Text(strings.removeDownloadLabel)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("cancel_remove_format_btn"),
      ) {
        Text(strings.cancel)
      }
    },
    modifier = Modifier.testTag("remove_format_dialog"),
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormatOptionRowCard(
  formatLabel: String,
  downloadedEntry: DownloadedBookFormatEntity?,
  onlineOption: BookDownloadOption?,
  taskInfo: DownloadTaskInfo?,
  isOpenInReader: Boolean,
  isFileMissing: Boolean,
  openButtonTag: String,
  downloadButtonTag: String,
  deleteButtonTag: String,
  onOpenFormat: () -> Unit,
  onDownloadFormat: () -> Unit,
  onPauseDownload: () -> Unit,
  onResumeDownload: () -> Unit,
  onCancelDownload: () -> Unit,
  onRetryDownload: () -> Unit,
  onRequestRemoveDownload: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val effectiveSizeBytes =
    downloadedEntry?.fileSizeBytes?.takeIf { it > 0L }
      ?: onlineOption?.fileSizeBytes?.takeIf { it > 0L }
  val taskStatus = taskInfo?.status

  val statusLabel =
    when {
      isOpenInReader -> strings.formatStatusOpenInReader
      taskStatus is DownloadStatus.Downloading -> strings.formatStatusDownloading
      taskStatus is DownloadStatus.Queued -> strings.formatStatusQueued
      taskStatus is DownloadStatus.Paused -> strings.formatStatusPaused
      taskStatus is DownloadStatus.Failed -> strings.formatStatusFailed
      downloadedEntry != null && isFileMissing -> strings.formatStatusMissingFile
      downloadedEntry != null -> strings.formatStatusDownloaded
      else -> strings.formatStatusAvailableOnline
    }

  val statusColor =
    when {
      isOpenInReader -> MaterialTheme.colorScheme.tertiary
      taskStatus is DownloadStatus.Failed || (downloadedEntry != null && isFileMissing) -> MaterialTheme.colorScheme.error
      downloadedEntry != null -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FlowRow(
          modifier = Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color =
              if (downloadedEntry != null && !isFileMissing) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surface,
          ) {
            Text(
              text = formatLabel,
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          effectiveSizeBytes?.let { bytes ->
            Text(
              text = formatFileSizeDisplay(bytes),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.align(Alignment.CenterVertically),
            )
          }
          Text(
            text = "• $statusLabel",
            style = MaterialTheme.typography.labelMedium,
            color = statusColor,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.CenterVertically),
          )
        }

        if (downloadedEntry != null) {
          IconButton(
            onClick = onRequestRemoveDownload,
            modifier = Modifier.minimumInteractiveComponentSize().testTag(deleteButtonTag),
          ) {
            Icon(
              imageVector = Icons.Filled.DeleteOutline,
              contentDescription = "${strings.removeDownloadLabel} ($formatLabel)",
              tint = MaterialTheme.colorScheme.error,
            )
          }
        }
      }

      val filenameHint =
        onlineOption?.label
          ?.takeIf { it.isNotBlank() && !it.equals(formatLabel, ignoreCase = true) }
      if (filenameHint != null) {
        Text(
          text = filenameHint,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (taskStatus is DownloadStatus.Downloading) {
        if (taskStatus.progress >= 0f) {
          LinearProgressIndicator(progress = { taskStatus.progress }, modifier = Modifier.fillMaxWidth())
        } else {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
      } else if (taskStatus is DownloadStatus.Queued) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      } else if (taskStatus is DownloadStatus.Paused && taskStatus.progress >= 0f) {
        LinearProgressIndicator(progress = { taskStatus.progress }, modifier = Modifier.fillMaxWidth())
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (downloadedEntry != null && !isFileMissing) {
          Button(
            onClick = onOpenFormat,
            modifier = Modifier.minimumInteractiveComponentSize().testTag(openButtonTag),
          ) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(strings.openFormatLabel.format(formatLabel))
          }
        } else if (taskStatus is DownloadStatus.Downloading) {
          if (taskStatus.supportsResume) {
            OutlinedButton(onClick = onPauseDownload, modifier = Modifier.minimumInteractiveComponentSize()) {
              Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(strings.pause)
            }
          }
          TextButton(onClick = onCancelDownload, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(strings.cancel)
          }
        } else if (taskStatus is DownloadStatus.Queued) {
          TextButton(onClick = onCancelDownload, modifier = Modifier.minimumInteractiveComponentSize()) {
            Text(strings.cancel)
          }
        } else if (taskStatus is DownloadStatus.Paused) {
          Button(onClick = onResumeDownload, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(strings.resume)
          }
          TextButton(onClick = onCancelDownload, modifier = Modifier.minimumInteractiveComponentSize()) {
            Text(strings.cancel)
          }
        } else if (taskStatus is DownloadStatus.Failed) {
          OutlinedButton(onClick = onRetryDownload, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(strings.retry)
          }
        } else if (onlineOption != null) {
          OutlinedButton(
            onClick = onDownloadFormat,
            modifier = Modifier.minimumInteractiveComponentSize().testTag(downloadButtonTag),
          ) {
            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              if (isFileMissing) strings.reDownloadFormatLabel.format(formatLabel)
              else "${strings.download} $formatLabel",
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManageDownloadedFormatsDialog(
  bookId: String,
  bookTitle: String,
  downloadedFormats: List<DownloadedBookFormatEntity>,
  onlineOptions: List<BookDownloadOption>,
  formatTasks: Map<String, DownloadTaskInfo>,
  openReaderKeys: Set<String>,
  missingFormatKeys: Set<String>,
  onOpenReaderFormat: (String) -> Unit,
  onDownloadOption: (BookDownloadOption) -> Unit,
  onPauseDownload: (String) -> Unit,
  onResumeDownload: (String) -> Unit,
  onCancelDownload: (String) -> Unit,
  onRetryDownload: (String) -> Unit,
  onRequestRemoveFormat: (DownloadedBookFormatEntity) -> Unit,
  onRequestDeleteEntireBook: () -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  val downloadedByFormat = downloadedFormats.associateBy { it.format.uppercase() }
  val onlineByFormat = onlineOptions.distinctBy { it.format.name.uppercase() }.associateBy { it.format.name.uppercase() }
  val allFormats =
    (downloadedByFormat.keys + onlineByFormat.keys)
      .distinct()
      .sortedWith(compareBy { fmt -> formatDisplayOrder(fmt) })

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      modifier = Modifier.fillMaxWidth().testTag("manage_formats_dialog"),
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = strings.downloadedFormatsTitle,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = bookTitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = strings.otherFormatsAndDataPreservedNote,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(
          modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (allFormats.isEmpty()) {
            Text(
              text = strings.noDownloadedFormatsHint,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            allFormats.forEach { fmt ->
              val key = "$bookId::$fmt"
              val downloadedEntry = downloadedByFormat[fmt]
              val onlineOpt = onlineByFormat[fmt]
              val isOpen = key in openReaderKeys || (downloadedEntry?.localFilePath?.let { it in openReaderKeys } == true)
              val isMissing = key in missingFormatKeys
              FormatOptionRowCard(
                formatLabel = fmt,
                downloadedEntry = downloadedEntry,
                onlineOption = onlineOpt,
                taskInfo = formatTasks[key],
                isOpenInReader = isOpen,
                isFileMissing = isMissing,
                openButtonTag = "library_open_format_${bookId}_$fmt",
                downloadButtonTag = "library_download_format_${bookId}_$fmt",
                deleteButtonTag = "library_delete_format_${bookId}_$fmt",
                onOpenFormat = {
                  onDismiss()
                  onOpenReaderFormat(fmt)
                },
                onDownloadFormat = { onlineOpt?.let(onDownloadOption) },
                onPauseDownload = { onPauseDownload(fmt) },
                onResumeDownload = { onResumeDownload(fmt) },
                onCancelDownload = { onCancelDownload(fmt) },
                onRetryDownload = { onRetryDownload(fmt) },
                onRequestRemoveDownload = { downloadedEntry?.let(onRequestRemoveFormat) },
              )
            }
          }
        }

        HorizontalDivider()

        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          TextButton(
            onClick = {
              onDismiss()
              onRequestDeleteEntireBook()
            },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("manage_formats_delete_entire_book_btn"),
          ) {
            Text(strings.deleteEntireBookLabel, maxLines = 1)
          }
          Button(
            onClick = onDismiss,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("manage_formats_close_btn"),
          ) {
            Text(strings.close)
          }
        }
      }
    }
  }
}

private fun formatDisplayOrder(format: String): Int =
  when (format.uppercase()) {
    "EPUB" -> 0
    "PDF" -> 1
    "HTML" -> 2
    "TXT" -> 3
    else -> 4
  }

fun formatFileSizeDisplay(bytes: Long): String {
  val safe = bytes.coerceAtLeast(0L)
  return when {
    safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024f * 1024f))
    safe >= 1024L -> "${safe / 1024L} KB"
    else -> "$safe B"
  }
}
