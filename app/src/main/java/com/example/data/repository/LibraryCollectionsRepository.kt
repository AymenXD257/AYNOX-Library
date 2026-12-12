package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.network.CoverUrlHelper
import com.example.data.local.BookmarkEntity
import com.example.data.local.CollectionBookEntity
import com.example.data.local.CollectionEntity
import com.example.data.local.DismissedRecommendationEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FavoriteBookEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.LibraryDao
import com.example.data.local.PreferencesStore
import com.example.data.local.ReadingQueueEntity
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.ReadingStatus
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@JsonClass(generateAdapter = true)
data class AnnotationExportPayload(
  val app: String = "AYNOX-Library",
  val exportedAt: Long,
  val bookmarks: List<ExportedBookmark>,
  val highlights: List<ExportedHighlight>,
)

@JsonClass(generateAdapter = true)
data class ExportedBookmark(
  val bookId: String,
  val chapterTitle: String,
  val pdfPage: Int,
  val snippet: String,
  val createdAt: Long,
)

@JsonClass(generateAdapter = true)
data class ExportedHighlight(
  val bookId: String,
  val chapterIndex: Int,
  val paragraphIndex: Int,
  val pdfPage: Int,
  val selectedText: String,
  val colorKey: String,
  val note: String,
  val createdAt: Long,
)

data class StorageUsageInfo(
  val booksBytes: Long,
  val coversBytes: Long,
  val cacheDbBytes: Long,
) {
  val totalBytes: Long get() = booksBytes + coversBytes + cacheDbBytes
}

class LibraryCollectionsRepository(
  private val context: Context,
  private val libraryDao: LibraryDao,
  private val moshi: Moshi,
  private val preferencesStore: PreferencesStore? = null,
  private val onClearNetworkAndImageCaches: () -> Unit = {},
) {
  private val bookAdapter by lazy { moshi.adapter(BookItem::class.java) }
  private val exportAdapter by lazy { moshi.adapter(AnnotationExportPayload::class.java) }

  val favorites: Flow<List<FavoriteBookEntity>> = libraryDao.observeFavorites()
  val collections: Flow<List<CollectionEntity>> = libraryDao.observeCollections()
  val collectionBooks: Flow<List<CollectionBookEntity>> = libraryDao.observeAllCollectionBooks()
  val readingQueue: Flow<List<ReadingQueueEntity>> = libraryDao.observeReadingQueue()
  val readingSessions: Flow<List<ReadingSessionEntity>> = libraryDao.observeReadingSessions()
  val dismissedRecommendations: Flow<List<DismissedRecommendationEntity>> = libraryDao.observeDismissedRecommendations()

  suspend fun toggleFavorite(book: BookItem): Boolean {
    val currentlyFav = libraryDao.isFavorite(book.id)
    return if (currentlyFav) {
      libraryDao.deleteFavorite(book.id)
      libraryDao.setDownloadedBookFavorite(book.id, false)
      false
    } else {
      val json = runCatching { bookAdapter.toJson(book) }.getOrDefault("")
      libraryDao.upsertFavorite(
        FavoriteBookEntity(
          bookId = book.id,
          title = book.title,
          authors = book.authors.joinToString(", "),
          language = book.language,
          providerId = book.providerId,
          providerName = book.providerName,
          tier = book.tier.name,
          coverUrl = book.coverUrl,
          isFree = book.isFree,
          bookJson = json,
        ),
      )
      libraryDao.setDownloadedBookFavorite(book.id, true)
      true
    }
  }

  suspend fun toggleDownloadedFavorite(entity: DownloadedBookEntity): Boolean {
    val next = !entity.isFavorite
    libraryDao.setDownloadedBookFavorite(entity.bookId, next)
    if (next) {
      val item = entity.toBookItem()
      val json = runCatching { bookAdapter.toJson(item) }.getOrDefault("")
      libraryDao.upsertFavorite(
        FavoriteBookEntity(
          bookId = entity.bookId,
          title = entity.title,
          authors = entity.authors,
          language = entity.language,
          providerId = entity.providerId,
          providerName = entity.providerName,
          tier = entity.tier,
          coverUrl = entity.coverUrl,
          isFree = entity.tier != ProviderTier.PREMIUM.name,
          bookJson = json,
        ),
      )
    } else {
      libraryDao.deleteFavorite(entity.bookId)
    }
    return next
  }

  fun decodeFavoriteBook(fav: FavoriteBookEntity): BookItem {
    val parsed = runCatching { bookAdapter.fromJson(fav.bookJson) }.getOrNull()
    val bestCover = CoverUrlHelper.selectBestCoverUrl(listOf(parsed?.coverUrl, fav.coverUrl))
    return if (parsed != null) {
      if (bestCover == parsed.coverUrl) parsed else parsed.copy(coverUrl = bestCover)
    } else {
      BookItem(
        id = fav.bookId,
        providerId = fav.providerId,
        providerName = fav.providerName,
        tier = if (fav.tier == ProviderTier.PREMIUM.name) ProviderTier.PREMIUM else ProviderTier.FREE,
        title = fav.title,
        authors = fav.authors.split(",").map { it.trim() }.filter { it.isNotBlank() },
        language = fav.language,
        coverUrl = bestCover,
        isFree = fav.isFree,
      )
    }
  }

  fun decodeQueueBook(entry: ReadingQueueEntity): BookItem {
    val parsed = runCatching { bookAdapter.fromJson(entry.bookJson) }.getOrNull()
    val bestCover = CoverUrlHelper.selectBestCoverUrl(listOf(parsed?.coverUrl, entry.coverUrl))
    return if (parsed != null) {
      if (bestCover == parsed.coverUrl) parsed else parsed.copy(coverUrl = bestCover)
    } else {
      BookItem(
        id = entry.bookId,
        providerId = "queue",
        providerName = entry.providerName,
        tier = if (entry.tier == ProviderTier.PREMIUM.name) ProviderTier.PREMIUM else ProviderTier.FREE,
        title = entry.title,
        authors = entry.authors.split(",").map { it.trim() }.filter { it.isNotBlank() },
        coverUrl = bestCover,
      )
    }
  }

  suspend fun addToReadingQueue(book: BookItem) {
    val json = runCatching { bookAdapter.toJson(book) }.getOrDefault("")
    libraryDao.upsertReadingQueue(
      ReadingQueueEntity(
        bookId = book.id,
        title = book.title,
        authors = book.authors.joinToString(", "),
        providerName = book.providerName,
        coverUrl = book.coverUrl,
        tier = book.tier.name,
        bookJson = json,
      ),
    )
  }

  suspend fun removeFromReadingQueue(bookId: String) {
    libraryDao.removeFromReadingQueue(bookId)
  }

  suspend fun updateBookReadingStatus(bookId: String, status: ReadingStatus) {
    libraryDao.updateReadingStatus(bookId, status.name)
  }

  suspend fun reorderBooks(orderedBookIds: List<String>) {
    orderedBookIds.forEachIndexed { idx, bookId ->
      libraryDao.updateBookSortOrder(bookId, idx)
    }
  }

  suspend fun logReadingSession(
    bookId: String,
    bookTitle: String,
    author: String,
    startedAt: Long,
    durationSeconds: Int,
    pagesOrChaptersRead: Int,
    format: String,
  ) {
    if (durationSeconds < 2 && pagesOrChaptersRead <= 0) return
    libraryDao.insertReadingSession(
      ReadingSessionEntity(
        bookId = bookId,
        bookTitle = bookTitle,
        author = author,
        startedAt = startedAt,
        durationSeconds = durationSeconds.coerceAtLeast(1),
        pagesOrChaptersRead = pagesOrChaptersRead.coerceAtLeast(1),
        format = format,
      ),
    )
  }

  suspend fun dismissRecommendation(bookId: String) {
    libraryDao.dismissRecommendation(DismissedRecommendationEntity(bookId = bookId))
  }

  suspend fun resetPersonalizationData() {
    libraryDao.clearDismissedRecommendations()
    libraryDao.clearRecentSearches()
    preferencesStore?.resetPersonalizationPreferences()
  }

  suspend fun createCollection(
    name: String,
    colorHex: String = "#7C4DFF",
    coverPresetId: String = "DEFAULT",
    customCoverPath: String? = null,
  ): Long? {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return null
    val existing = libraryDao.getCollectionsOnce()
    val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
    return libraryDao.insertCollection(
      CollectionEntity(
        name = trimmed,
        colorHex = colorHex,
        coverPresetId = coverPresetId,
        customCoverPath = customCoverPath,
        sortOrder = nextOrder,
      ),
    )
  }

  suspend fun renameCollection(id: Long, newName: String) {
    val trimmed = newName.trim()
    if (trimmed.isNotEmpty()) {
      libraryDao.renameCollection(id, trimmed)
    }
  }

  suspend fun updateCollection(
    id: Long,
    name: String,
    colorHex: String,
    coverPresetId: String,
    customCoverPath: String?,
  ) {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return
    val previous = libraryDao.getCollectionById(id)
    libraryDao.updateCollectionDetails(
      id = id,
      name = trimmed,
      colorHex = colorHex,
      coverPresetId = coverPresetId,
      customCoverPath = customCoverPath,
    )
    val prevPath = previous?.customCoverPath
    if (!prevPath.isNullOrBlank() && prevPath != customCoverPath) {
      deleteManagedMediaFileIfInside(prevPath, "shelf_covers")
    }
  }

  suspend fun reorderCollections(orderedCollectionIds: List<Long>) {
    orderedCollectionIds.forEachIndexed { idx, colId ->
      libraryDao.updateCollectionSortOrder(colId, idx)
    }
  }

  suspend fun reorderBooksInCollection(collectionId: Long, orderedBookIds: List<String>) {
    orderedBookIds.forEachIndexed { idx, bookId ->
      libraryDao.updateCollectionBookSortOrder(collectionId, bookId, idx)
    }
  }

  suspend fun deleteCollection(id: Long) {
    val existing = libraryDao.getCollectionById(id)
    libraryDao.deleteCollectionLinksByCollection(id)
    libraryDao.deleteCollection(id)
    existing?.customCoverPath?.let { deleteManagedMediaFileIfInside(it, "shelf_covers") }
  }

  private fun deleteManagedMediaFileIfInside(path: String, folderName: String) {
    val managedDir = File(context.filesDir, folderName)
    val target = File(path)
    runCatching {
      if (target.exists() && target.canonicalPath.startsWith(managedDir.canonicalPath)) {
        target.delete()
      }
    }
  }

  suspend fun addBookToCollection(collectionId: Long, book: BookItem) {
    val existingFav = libraryDao.isFavorite(book.id)
    if (!existingFav && libraryDao.getDownloadedBook(book.id) == null) {
      val json = runCatching { bookAdapter.toJson(book) }.getOrDefault("")
      libraryDao.upsertFavorite(
        FavoriteBookEntity(
          bookId = book.id,
          title = book.title,
          authors = book.authors.joinToString(", "),
          language = book.language,
          providerId = book.providerId,
          providerName = book.providerName,
          tier = book.tier.name,
          coverUrl = book.coverUrl,
          isFree = book.isFree,
          bookJson = json,
        ),
      )
    }
    val alreadyIn = libraryDao.getAllCollectionBooksOnce().any { it.collectionId == collectionId && it.bookId == book.id }
    if (!alreadyIn) {
      val nextOrder = libraryDao.getMaxCollectionBookSortOrder(collectionId) + 1
      libraryDao.addBookToCollection(
        CollectionBookEntity(collectionId = collectionId, bookId = book.id, sortOrder = nextOrder),
      )
    }
  }

  suspend fun addDownloadedBookToCollection(collectionId: Long, bookId: String) {
    val alreadyIn = libraryDao.getAllCollectionBooksOnce().any { it.collectionId == collectionId && it.bookId == bookId }
    if (!alreadyIn) {
      val nextOrder = libraryDao.getMaxCollectionBookSortOrder(collectionId) + 1
      libraryDao.addBookToCollection(
        CollectionBookEntity(collectionId = collectionId, bookId = bookId, sortOrder = nextOrder),
      )
    }
  }

  suspend fun removeBookFromCollection(collectionId: Long, bookId: String) {
    libraryDao.removeBookFromCollection(collectionId, bookId)
  }

  suspend fun bulkRemoveFromCollection(collectionId: Long, bookIds: List<String>) {
    if (bookIds.isNotEmpty()) {
      libraryDao.bulkRemoveBooksFromCollection(collectionId, bookIds)
    }
  }

  suspend fun bulkMoveToCollection(bookIds: List<String>, fromCollectionId: Long?, toCollectionId: Long) {
    var nextOrder = libraryDao.getMaxCollectionBookSortOrder(toCollectionId) + 1
    val existingTargetIds = libraryDao.getAllCollectionBooksOnce().filter { it.collectionId == toCollectionId }.map { it.bookId }.toSet()
    for (id in bookIds) {
      if (fromCollectionId != null) {
        libraryDao.removeBookFromCollection(fromCollectionId, id)
      }
      if (id !in existingTargetIds) {
        libraryDao.addBookToCollection(CollectionBookEntity(collectionId = toCollectionId, bookId = id, sortOrder = nextOrder++))
      }
    }
  }

  suspend fun moveBookBetweenCollections(bookId: String, fromCollectionId: Long?, toCollectionId: Long) {
    if (fromCollectionId != null) {
      libraryDao.removeBookFromCollection(fromCollectionId, bookId)
    }
    val alreadyIn = libraryDao.getAllCollectionBooksOnce().any { it.collectionId == toCollectionId && it.bookId == bookId }
    if (!alreadyIn) {
      val nextOrder = libraryDao.getMaxCollectionBookSortOrder(toCollectionId) + 1
      libraryDao.addBookToCollection(CollectionBookEntity(collectionId = toCollectionId, bookId = bookId, sortOrder = nextOrder))
    }
  }

  suspend fun clearSearchCache() {
    libraryDao.clearAllSearchCache()
    libraryDao.clearCachedBooks()
    withContext(Dispatchers.IO) {
      runCatching { onClearNetworkAndImageCaches() }
      runCatching {
        val protectedDirs = setOf("http_cache", "coil_cover_cache", "litert_lm_cache")
        context.cacheDir.listFiles()?.forEach { child ->
          if (child.name !in protectedDirs) {
            child.deleteRecursively()
          }
        }
      }
    }
  }

  suspend fun clearSearchHistory() {
    libraryDao.clearRecentSearches()
  }

  suspend fun computeStorageUsage(): StorageUsageInfo =
    withContext(Dispatchers.IO) {
      val booksDir = File(context.filesDir, "books")
      val coversDir = File(context.filesDir, "covers")
      val booksBytes = directorySize(booksDir)
      val coversBytes = directorySize(coversDir)
      val cacheBytes = directorySize(context.cacheDir)
      StorageUsageInfo(booksBytes, coversBytes, cacheBytes)
    }

  suspend fun exportAnnotationsToUri(destUri: Uri): Result<Int> =
    withContext(Dispatchers.IO) {
      runCatching {
        val bookmarks: List<BookmarkEntity> = libraryDao.getAllBookmarksOnce()
        val highlights: List<HighlightEntity> = libraryDao.getAllHighlightsOnce()
        val payload =
          AnnotationExportPayload(
            exportedAt = System.currentTimeMillis(),
            bookmarks =
              bookmarks.map {
                ExportedBookmark(
                  bookId = it.bookId,
                  chapterTitle = it.chapterTitle,
                  pdfPage = it.pdfPage,
                  snippet = it.snippet,
                  createdAt = it.createdAt,
                )
              },
            highlights =
              highlights.map {
                ExportedHighlight(
                  bookId = it.bookId,
                  chapterIndex = it.chapterIndex,
                  paragraphIndex = it.paragraphIndex,
                  pdfPage = it.pdfPage,
                  selectedText = it.selectedText,
                  colorKey = it.colorKey,
                  note = it.note,
                  createdAt = it.createdAt,
                )
              },
          )
        val json = exportAdapter.indent("  ").toJson(payload)
        context.contentResolver.openOutputStream(destUri)?.use { out ->
          out.write(json.toByteArray(Charsets.UTF_8))
          out.flush()
        } ?: error("Unable to open destination file")
        bookmarks.size + highlights.size
      }
    }

  private fun directorySize(dir: File): Long {
    if (!dir.exists()) return 0L
    var total = 0L
    dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
    return total
  }
}

fun DownloadedBookEntity.toBookItem(): BookItem =
  BookItem(
    id = bookId,
    providerId = providerId,
    providerName = providerName,
    tier = if (tier == ProviderTier.PREMIUM.name) ProviderTier.PREMIUM else ProviderTier.FREE,
    title = title,
    subtitle = subtitle,
    authors = authors.split(",").map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { listOf("Author") },
    publisher = publisher,
    isbn13 = isbn?.takeIf { it.length >= 13 },
    isbn10 = isbn?.takeIf { it.length == 10 },
    description = description,
    subjects = subjects.split("|").map { it.trim() }.filter { it.isNotBlank() },
    language = language,
    coverUrl = coverUrl,
    isFree = tier != ProviderTier.PREMIUM.name,
    fileSizeBytes = fileSizeBytes,
    accessLabel = if (isImported) "Imported Local File" else "Stored Offline",
  )
