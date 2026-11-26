package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.model.BookItem
import com.example.core.search.DuplicateAndComparisonHelper
import com.example.ui.components.BookCoverThumbnail

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareScreen(
  books: List<BookItem>,
  downloadedIds: Set<String>,
  onRemoveBook: (BookItem) -> Unit,
  onClearAll: () -> Unit,
  onOpenDetails: (BookItem) -> Unit,
  onOpenReader: (String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAynoxStrings.current
  val entries = DuplicateAndComparisonHelper.compareEditions(books, downloadedIds)

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("${strings.compareEditions} (${entries.size})") },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.close)
          }
        },
        actions = {
          if (entries.isNotEmpty()) {
            TextButton(onClick = onClearAll) { Text("Clear") }
          }
        },
      )
    },
    modifier = modifier.testTag("compare_screen"),
  ) { innerPadding ->
    if (entries.isEmpty()) {
      Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "Select 2 or more editions from Explore or Book Details to compare formats, availability, price, publisher, and metadata side-by-side.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      Row(
        modifier =
          Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .horizontalScroll(rememberScrollState())
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        entries.forEach { entry ->
          val book = entry.book
          val isDl = book.id in downloadedIds
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.width(240.dp),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (entry.isBestChoice) {
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                      Text("Best Match", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                  }
                } else {
                  Spacer(Modifier.width(1.dp))
                }
                IconButton(onClick = { onRemoveBook(book) }) {
                  Icon(Icons.Filled.Close, contentDescription = "Remove ${book.title}")
                }
              }

              BookCoverThumbnail(
                coverUrl = book.coverUrl,
                title = book.title,
                isPremium = !book.isFree,
                modifier = Modifier.width(100.dp).height(145.dp).align(Alignment.CenterHorizontally),
              )

              Text(book.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
              Text(book.primaryAuthor, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
              HorizontalDivider()

              CompareRow("Provider", book.providerName)
              CompareRow("Status", entry.availability.label)
              CompareRow("Formats", entry.formatsLabel)
              CompareRow("Price", entry.priceLabel)
              CompareRow("Year", entry.yearLabel)
              CompareRow("Pages", entry.pagesLabel)
              CompareRow("Publisher", entry.publisherLabel)
              CompareRow("ISBN", entry.isbnLabel)

              Spacer(Modifier.height(6.dp))
              if (isDl) {
                Button(onClick = { onOpenReader(book.id) }, modifier = Modifier.fillMaxWidth()) {
                  Text(strings.openOffline)
                }
              } else {
                OutlinedButton(onClick = { onOpenDetails(book) }, modifier = Modifier.fillMaxWidth()) {
                  Text(strings.bookDetails)
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CompareRow(label: String, value: String) {
  Column {
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}
