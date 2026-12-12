package com.example.data.repository

import com.example.core.translation.TranslationOutcome
import com.example.data.local.BookmarkEntity
import com.example.data.local.CachedTranslationEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.LibraryDao
import java.security.MessageDigest
import kotlinx.coroutines.flow.Flow

enum class HighlightColorOption(
  val key: String,
  val label: String,
) {
  AMBER("amber", "Amber"),
  MINT("mint", "Mint"),
  ROSE("rose", "Rose"),
  SKY("sky", "Sky"),
  LAVENDER("lavender", "Lavender"),
}

class ReaderRepository(private val libraryDao: LibraryDao) {
  fun observeBook(bookId: String): Flow<DownloadedBookEntity?> =
    libraryDao.observeDownloadedBook(bookId)

  suspend fun getBook(bookId: String): DownloadedBookEntity? =
    libraryDao.getDownloadedBook(bookId)

  suspend fun getBookForFormat(
    bookId: String,
    preferredFormat: String = "",
  ): DownloadedBookEntity? {
    val primary = libraryDao.getDownloadedBook(bookId)
    val cleanFormat = preferredFormat.trim().uppercase()
    if (cleanFormat.isBlank()) {
      if (primary != null && java.io.File(primary.localFilePath).exists()) {
        return primary
      }
      val anyFmt = libraryDao.getDownloadedFormatsForBook(bookId)
        .firstOrNull { java.io.File(it.localFilePath).exists() }
      return if (anyFmt != null) mergeBookWithFormat(primary, bookId, anyFmt) else primary
    }

    val fmtEntity = libraryDao.getDownloadedFormat(bookId, cleanFormat)
    if (fmtEntity != null) {
      return mergeBookWithFormat(primary, bookId, fmtEntity)
    }
    if (primary != null && primary.format.equals(cleanFormat, ignoreCase = true)) {
      return primary
    }
    // Requested format was deleted/missing; fall back to another downloaded format if any exists
    val fallbackFmt =
      libraryDao.getDownloadedFormatsForBook(bookId)
        .firstOrNull { java.io.File(it.localFilePath).exists() }
    return if (fallbackFmt != null) mergeBookWithFormat(primary, bookId, fallbackFmt) else primary
  }

  private fun mergeBookWithFormat(
    primary: DownloadedBookEntity?,
    bookId: String,
    fmt: com.example.data.local.DownloadedBookFormatEntity,
  ): DownloadedBookEntity =
    (primary ?: DownloadedBookEntity(
      bookId = bookId,
      title = bookId,
      authors = "",
      language = "en",
      providerId = "unknown",
      providerName = "AYNOX",
      tier = "FREE",
      format = fmt.format,
      localFilePath = fmt.localFilePath,
      coverUrl = null,
      fileSizeBytes = fmt.fileSizeBytes,
      downloadedAt = fmt.downloadedAt,
    )).copy(
      format = fmt.format,
      localFilePath = fmt.localFilePath,
      fileSizeBytes = fmt.fileSizeBytes,
      fileHash = fmt.fileHash,
      sourceUrl = fmt.sourceUrl,
      downloadedAt = fmt.downloadedAt,
      lastReadAt = fmt.lastReadAt,
      currentChapterIndex = fmt.currentChapterIndex,
      currentScrollOffset = fmt.currentScrollOffset,
      currentPdfPage = fmt.currentPdfPage,
      totalChaptersOrPages = fmt.totalChaptersOrPages,
      progressPercent = fmt.progressPercent,
      isRtl = fmt.isRtl,
      isImported = fmt.isImported,
      isDrmProtected = fmt.isDrmProtected,
    )

  fun observeBookmarks(bookId: String): Flow<List<BookmarkEntity>> =
    libraryDao.observeBookmarks(bookId)

  fun observeHighlights(bookId: String): Flow<List<HighlightEntity>> =
    libraryDao.observeHighlights(bookId)

  fun observeTranslationCacheBytes(): Flow<Long> =
    libraryDao.observeTranslationCacheBytes()

  fun observeTranslationCacheCount(): Flow<Int> =
    libraryDao.observeTranslationCacheCount()

  suspend fun saveProgress(
    bookId: String,
    chapterIndex: Int,
    scrollOffset: Int,
    pdfPage: Int,
    totalCount: Int,
    progressPercent: Float,
    isRtl: Boolean,
    format: String = "",
  ) {
    val now = System.currentTimeMillis()
    val clampedTotal = totalCount.coerceAtLeast(1)
    val clampedProgress = progressPercent.coerceIn(0f, 1f)
    val cleanFormat = format.trim().uppercase()
    if (cleanFormat.isNotEmpty()) {
      libraryDao.updateFormatReadingProgress(
        bookId = bookId,
        format = cleanFormat,
        chapterIndex = chapterIndex,
        scrollOffset = scrollOffset,
        pdfPage = pdfPage,
        totalCount = clampedTotal,
        progress = clampedProgress,
        lastReadAt = now,
        isRtl = isRtl,
      )
    }
    libraryDao.updateReadingProgress(
      bookId = bookId,
      chapterIndex = chapterIndex,
      scrollOffset = scrollOffset,
      pdfPage = pdfPage,
      totalCount = clampedTotal,
      progress = clampedProgress,
      lastReadAt = now,
      isRtl = isRtl,
    )
  }

  suspend fun removeFromReadingNow(bookId: String) {
    libraryDao.setHiddenFromReadingNow(bookId, true)
  }

  suspend fun addBookmark(
    bookId: String,
    chapterIndex: Int,
    chapterTitle: String,
    scrollOffset: Int,
    pdfPage: Int,
    snippet: String,
  ) {
    libraryDao.insertBookmark(
      BookmarkEntity(
        bookId = bookId,
        chapterIndex = chapterIndex,
        chapterTitle = chapterTitle,
        scrollOffset = scrollOffset,
        pdfPage = pdfPage,
        snippet = snippet.take(140),
      ),
    )
  }

  suspend fun removeBookmark(id: Long) = libraryDao.deleteBookmark(id)

  suspend fun addHighlight(
    bookId: String,
    chapterIndex: Int,
    paragraphIndex: Int,
    pdfPage: Int,
    selectedText: String,
    colorKey: String,
    note: String = "",
  ) {
    libraryDao.insertHighlight(
      HighlightEntity(
        bookId = bookId,
        chapterIndex = chapterIndex,
        paragraphIndex = paragraphIndex,
        pdfPage = pdfPage,
        selectedText = selectedText,
        colorKey = colorKey,
        note = note,
      ),
    )
  }

  suspend fun updateHighlight(id: Long, colorKey: String, note: String) {
    libraryDao.updateHighlight(id, colorKey, note)
  }

  suspend fun deleteHighlight(id: Long) = libraryDao.deleteHighlight(id)

  fun buildTranslationCacheKey(
    sourceText: String,
    sourceLangCode: String,
    targetLangCode: String,
  ): String {
    val normalized = "${sourceLangCode.lowercase()}|${targetLangCode.lowercase()}|${sourceText.trim()}"
    val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }

  suspend fun getCachedTranslation(
    sourceText: String,
    sourceLangCode: String,
    targetLangCode: String,
  ): CachedTranslationEntity? {
    val key = buildTranslationCacheKey(sourceText, sourceLangCode, targetLangCode)
    return libraryDao.getCachedTranslation(key)
  }

  suspend fun saveCachedTranslation(
    bookId: String,
    sourceText: String,
    outcome: TranslationOutcome.Success,
  ) {
    val cleanSource = sourceText.trim()
    val cleanTranslated = outcome.translatedText.trim()
    if (cleanSource.isEmpty() || cleanTranslated.isEmpty()) return
    val key = buildTranslationCacheKey(cleanSource, outcome.sourceLangCode, outcome.targetLangCode)
    val bytes = (cleanSource.toByteArray(Charsets.UTF_8).size + cleanTranslated.toByteArray(Charsets.UTF_8).size).toLong()
    libraryDao.upsertCachedTranslation(
      CachedTranslationEntity(
        cacheKey = key,
        bookId = bookId,
        sourceLangCode = outcome.sourceLangCode,
        targetLangCode = outcome.targetLangCode,
        sourceText = cleanSource,
        translatedText = cleanTranslated,
        targetIsRtl = outcome.targetIsRtl,
        byteSize = bytes,
      ),
    )
  }

  suspend fun clearBookTranslationCache(bookId: String) =
    libraryDao.clearTranslationCacheForBook(bookId)

  suspend fun clearAllTranslationCache() =
    libraryDao.clearAllTranslationCache()
}
