package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.filter.ContentClassificationKind
import com.example.core.filter.ContentClassificationResult
import com.example.core.filter.ContentFilterCandidate
import com.example.core.i18n.AynoxStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookIdentityHelper
import com.example.core.model.BookItem
import com.example.data.local.DownloadedBookEntity

@Composable
fun RestrictedContentBadge(
  bookId: String,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.errorContainer,
    modifier = modifier.testTag("restricted_badge_$bookId"),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.WarningAmber,
        contentDescription = strings.restrictedBadgeLabel,
        tint = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.size(13.dp),
      )
      Text(
        text = strings.restrictedBadgeLabel,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onErrorContainer,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun HiddenBooksNoticeBanner(
  hiddenCount: Int,
  onReviewClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (hiddenCount <= 0) return
  val strings = LocalAynoxStrings.current
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
    modifier = modifier.fillMaxWidth().testTag("hidden_books_banner"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.VisibilityOff,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = strings.hiddenBooksBannerFormat.format(hiddenCount),
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      TextButton(
        onClick = onReviewClick,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("review_hidden_books_btn"),
      ) {
        Text(strings.reviewFilteredBooksLabel, maxLines = 1)
      }
    }
  }
}

@Composable
fun FilteredBooksReviewDialog(
  candidates: List<ContentFilterCandidate>,
  onToggleOverride: (bookId: String, allow: Boolean) -> Unit,
  onOpenBookDetails: ((BookItem) -> Unit)? = null,
  onDeleteDownloadedBook: ((DownloadedBookEntity) -> Unit)? = null,
  onClearOverrides: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  var pendingDeleteTarget by remember { mutableStateOf<DownloadedBookEntity?>(null) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 4.dp,
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(16.dp)
          .widthIn(max = 680.dp)
          .heightIn(max = 640.dp)
          .testTag("filtered_books_review_dialog"),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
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
            Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
              text = strings.reviewFilteredBooksTitle,
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("review_filtered_close_btn"),
          ) {
            Icon(Icons.Filled.Close, contentDescription = strings.close)
          }
        }

        HorizontalDivider()

        if (candidates.isEmpty()) {
          Text(
            text = strings.reviewFilteredBooksEmpty,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 20.dp),
          )
        } else {
          val safeCandidates =
            remember(candidates) {
              BookIdentityHelper.stabilizeWrappedBooks(
                items = candidates,
                extractBook = { it.book },
                replaceBook = { candidate, stableBook -> candidate.copy(book = stableBook) },
              )
            }
          LazyColumn(
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            items(safeCandidates, key = { it.book.id }) { candidate ->
              val book = candidate.book
              val cls = candidate.classification
              val reasonText = formatClassificationReason(cls, strings)
              Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .then(
                      if (onOpenBookDetails != null) {
                        Modifier.clickable { onOpenBookDetails(book) }
                      } else {
                        Modifier
                      },
                    )
                    .testTag("review_candidate_${book.id}"),
              ) {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                  ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = "${book.primaryAuthor} • ${book.providerName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    if (cls.isOverridden) {
                      Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                      ) {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(4.dp),
                          modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        ) {
                          Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(13.dp),
                          )
                          Text(
                            text = strings.bookOverriddenAllowedLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                          )
                        }
                      }
                    } else {
                      RestrictedContentBadge(bookId = book.id)
                    }
                  }

                  if (reasonText.isNotBlank()) {
                    Text(
                      text = reasonText,
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }

                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    if (cls.isOverridden) {
                      OutlinedButton(
                        onClick = { onToggleOverride(book.id, false) },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("remove_override_${book.id}"),
                      ) {
                        Text(strings.removeOverrideLabel, maxLines = 1)
                      }
                    } else {
                      Button(
                        onClick = { onToggleOverride(book.id, true) },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("allow_book_${book.id}"),
                      ) {
                        Text(strings.allowThisBookLabel, maxLines = 1)
                      }
                    }

                    val downloaded = candidate.downloadedEntity
                    if (downloaded != null && onDeleteDownloadedBook != null) {
                      OutlinedButton(
                        onClick = { pendingDeleteTarget = downloaded },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("safe_delete_filtered_${book.id}"),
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
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (onClearOverrides != null && candidates.any { it.classification.isOverridden }) {
            TextButton(onClick = onClearOverrides, modifier = Modifier.minimumInteractiveComponentSize()) {
              Text(strings.clearOverridesLabel)
            }
          } else {
            Spacer(Modifier.width(1.dp))
          }
          Button(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
            Text(strings.close)
          }
        }
      }
    }
  }

  pendingDeleteTarget?.let { target ->
    SafeDeleteRestrictedBookDialog(
      bookTitle = target.title,
      onConfirmDelete = {
        onDeleteDownloadedBook?.invoke(target)
        pendingDeleteTarget = null
      },
      onDismiss = { pendingDeleteTarget = null },
    )
  }
}

@Composable
fun SafeDeleteRestrictedBookDialog(
  bookTitle: String,
  onConfirmDelete: () -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAynoxStrings.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(strings.safeDeleteBookTitle) },
    text = { Text(strings.safeDeleteBookMessageFormat.format(bookTitle)) },
    confirmButton = {
      Button(
        onClick = onConfirmDelete,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("confirm_safe_delete_book_btn"),
      ) {
        Text(strings.deleteOfflineBookLabel)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Text(strings.cancel)
      }
    },
  )
}

fun formatClassificationReason(
  result: ContentClassificationResult,
  strings: AynoxStrings,
): String {
  val parts = mutableListOf<String>()
  if (result.matchedCategories.isNotEmpty()) {
    val catNames = result.matchedCategories.joinToString(", ") { strings.restrictedCategoryLabel(it) }
    parts += strings.classificationReasonFormat.format(catNames)
  }
  if (result.matchedCustomTopics.isNotEmpty()) {
    parts += strings.matchedCustomTopicFormat.format(result.matchedCustomTopics.joinToString(", "))
  }
  if (parts.isEmpty()) {
    when (result.kind) {
      ContentClassificationKind.NEUTRAL_ACADEMIC_RESEARCH ->
        parts += strings.classificationNeutralAcademicNote
      ContentClassificationKind.RELIGIOUS_DISCUSSION_OR_REFUTATION ->
        parts += strings.classificationReligiousRefutationNote
      else -> Unit
    }
  }
  return parts.joinToString(" • ")
}
