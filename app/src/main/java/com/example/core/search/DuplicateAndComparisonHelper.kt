package com.example.core.search

import com.example.core.model.BookAvailabilityState
import com.example.core.model.BookItem
import com.example.data.local.DownloadedBookEntity

data class DuplicateGroup(
  val groupKey: String,
  val displayTitle: String,
  val reason: String,
  val books: List<DownloadedBookEntity>,
)

data class EditionComparisonEntry(
  val book: BookItem,
  val availability: BookAvailabilityState,
  val formatsLabel: String,
  val priceLabel: String,
  val yearLabel: String,
  val pagesLabel: String,
  val publisherLabel: String,
  val isbnLabel: String,
  val isBestChoice: Boolean,
)

object DuplicateAndComparisonHelper {

  fun findLibraryDuplicates(downloaded: List<DownloadedBookEntity>): List<DuplicateGroup> {
    if (downloaded.size < 2) return emptyList()

    val groups = LinkedHashMap<String, Pair<String, MutableList<DownloadedBookEntity>>>()

    for (book in downloaded) {
      val hashKey = book.fileHash?.takeIf { it.isNotBlank() }?.let { "hash:$it" }
      val isbnKey = book.isbn?.filter { it.isDigit() || it == 'X' || it == 'x' }?.takeIf { it.length >= 10 }?.let { "isbn:$it" }
      val titleAuthorKey =
        "ta:${SearchTextNormalizer.normalize(book.title)}|${SearchTextNormalizer.normalize(book.authors.substringBefore(','))}"

      // Prefer fileHash match if any group already shares it, then ISBN, then normalized title+author
      val matchedKey =
        when {
          hashKey != null && downloaded.count { it.fileHash == book.fileHash } > 1 ->
            hashKey to "Identical file checksum (SHA-256)"
          isbnKey != null && downloaded.count {
            it.isbn?.filter { c -> c.isDigit() || c == 'X' || c == 'x' } == isbnKey.removePrefix("isbn:")
          } > 1 ->
            isbnKey to "Same ISBN across editions"
          else ->
            titleAuthorKey to "Same title & primary author"
        }

      val entry = groups.getOrPut(matchedKey.first) { matchedKey.second to mutableListOf() }
      entry.second.add(book)
    }

    return groups.entries
      .filter { it.value.second.size > 1 }
      .map { (key, pair) ->
        val sorted =
          pair.second.sortedWith(
            compareByDescending<DownloadedBookEntity> { it.progressPercent > 0f }
              .thenByDescending { it.lastReadAt }
              .thenByDescending { it.fileSizeBytes },
          )
        DuplicateGroup(
          groupKey = key,
          displayTitle = sorted.first().title,
          reason = pair.first,
          books = sorted,
        )
      }
  }

  fun compareEditions(
    editions: List<BookItem>,
    downloadedIds: Set<String>,
  ): List<EditionComparisonEntry> {
    if (editions.isEmpty()) return emptyList()
    val scored =
      editions.map { item ->
        var rank = 0
        if (item.id in downloadedIds) rank += 30
        if (item.hasDownloadableFile) rank += 20
        if (item.isFree) rank += 12
        if (!item.description.isNullOrBlank()) rank += 4
        if (!item.coverUrl.isNullOrBlank()) rank += 3
        if ((item.pageCount ?: 0) > 0) rank += 2
        item to rank
      }
    val maxRank = scored.maxOf { it.second }

    return scored.map { (book, rank) ->
      val formats =
        book.downloadOptions
          .map { it.format.label }
          .distinct()
          .joinToString(", ")
          .ifBlank { if (book.previewUrl != null) "Web Preview" else "Metadata" }
      EditionComparisonEntry(
        book = book,
        availability = book.availabilityState(book.id in downloadedIds),
        formatsLabel = formats,
        priceLabel = book.formattedPrice ?: if (book.isFree) "Free" else "Paid / Storefront",
        yearLabel = book.publishedDate ?: "—",
        pagesLabel = book.pageCount?.toString() ?: "—",
        publisherLabel = book.publisher?.takeIf { it.isNotBlank() } ?: "—",
        isbnLabel = book.isbn13 ?: book.isbn10 ?: "—",
        isBestChoice = rank == maxRank,
      )
    }
  }
}
