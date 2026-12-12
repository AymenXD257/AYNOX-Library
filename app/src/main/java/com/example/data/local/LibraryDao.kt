package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class CachedBookCountMeta(
  val bookId: String,
  val title: String,
  val authors: String,
  val subjects: String,
  val language: String,
  val providerId: String,
)

@Dao
interface LibraryDao {
  @Query("SELECT * FROM downloaded_books ORDER BY sortOrder ASC, CASE WHEN lastReadAt > 0 THEN lastReadAt ELSE downloadedAt END DESC")
  fun observeDownloadedBooks(): Flow<List<DownloadedBookEntity>>

  @Query("SELECT * FROM downloaded_books ORDER BY sortOrder ASC")
  suspend fun getDownloadedBooksOnce(): List<DownloadedBookEntity>

  @Query("SELECT * FROM downloaded_books WHERE bookId = :bookId LIMIT 1")
  suspend fun getDownloadedBook(bookId: String): DownloadedBookEntity?

  @Query("SELECT * FROM downloaded_books WHERE fileHash = :fileHash LIMIT 1")
  suspend fun getDownloadedBookByHash(fileHash: String): DownloadedBookEntity?

  @Query("SELECT * FROM downloaded_books WHERE sourceUrl = :sourceUrl LIMIT 1")
  suspend fun getDownloadedBookBySourceUrl(sourceUrl: String): DownloadedBookEntity?

  @Query("SELECT * FROM downloaded_books WHERE bookId = :bookId LIMIT 1")
  fun observeDownloadedBook(bookId: String): Flow<DownloadedBookEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDownloadedBook(book: DownloadedBookEntity)

  @Query("UPDATE downloaded_books SET isFavorite = :isFavorite WHERE bookId = :bookId")
  suspend fun setDownloadedBookFavorite(bookId: String, isFavorite: Boolean)

  @Query("UPDATE downloaded_books SET readingStatus = :status WHERE bookId = :bookId")
  suspend fun updateReadingStatus(bookId: String, status: String)

  @Query("UPDATE downloaded_books SET sortOrder = :sortOrder WHERE bookId = :bookId")
  suspend fun updateBookSortOrder(bookId: String, sortOrder: Int)

  @Query("UPDATE downloaded_books SET hideFromReadingNow = :hidden WHERE bookId = :bookId")
  suspend fun setHiddenFromReadingNow(bookId: String, hidden: Boolean)

  @Query("UPDATE downloaded_books SET currentChapterIndex = :chapterIndex, currentScrollOffset = :scrollOffset, currentPdfPage = :pdfPage, totalChaptersOrPages = :totalCount, progressPercent = :progress, lastReadAt = :lastReadAt, isRtl = :isRtl, hideFromReadingNow = 0, readingStatus = CASE WHEN :progress >= 0.98 THEN 'FINISHED' ELSE 'READING_NOW' END WHERE bookId = :bookId")
  suspend fun updateReadingProgress(
    bookId: String,
    chapterIndex: Int,
    scrollOffset: Int,
    pdfPage: Int,
    totalCount: Int,
    progress: Float,
    lastReadAt: Long,
    isRtl: Boolean,
  )

  @Query("DELETE FROM downloaded_books WHERE bookId = :bookId")
  suspend fun deleteDownloadedBook(bookId: String)

  @Query("SELECT COUNT(*) FROM downloaded_books WHERE localFilePath = :path")
  suspend fun countDownloadedBooksByFilePath(path: String): Int

  @Query("SELECT COUNT(*) FROM downloaded_books WHERE coverUrl = :coverUrl")
  suspend fun countDownloadedBooksByCoverUrl(coverUrl: String): Int

  // Per-Format Offline Files (allows multiple formats such as PDF + EPUB per bookId)
  @Query("SELECT * FROM downloaded_book_formats ORDER BY downloadedAt DESC")
  fun observeAllDownloadedFormats(): Flow<List<DownloadedBookFormatEntity>>

  @Query("SELECT * FROM downloaded_book_formats ORDER BY downloadedAt DESC")
  suspend fun getAllDownloadedFormatsOnce(): List<DownloadedBookFormatEntity>

  @Query("SELECT * FROM downloaded_book_formats WHERE bookId = :bookId ORDER BY downloadedAt DESC")
  fun observeDownloadedFormatsForBook(bookId: String): Flow<List<DownloadedBookFormatEntity>>

  @Query("SELECT * FROM downloaded_book_formats WHERE bookId = :bookId ORDER BY downloadedAt DESC")
  suspend fun getDownloadedFormatsForBook(bookId: String): List<DownloadedBookFormatEntity>

  @Query("SELECT * FROM downloaded_book_formats WHERE bookId = :bookId AND format = :format LIMIT 1")
  suspend fun getDownloadedFormat(bookId: String, format: String): DownloadedBookFormatEntity?

  @Query("SELECT * FROM downloaded_book_formats WHERE fileHash = :fileHash LIMIT 1")
  suspend fun getDownloadedFormatByHash(fileHash: String): DownloadedBookFormatEntity?

  @Query("SELECT * FROM downloaded_book_formats WHERE sourceUrl = :sourceUrl LIMIT 1")
  suspend fun getDownloadedFormatBySourceUrl(sourceUrl: String): DownloadedBookFormatEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDownloadedFormat(entry: DownloadedBookFormatEntity)

  @Query(
    "UPDATE downloaded_book_formats SET currentChapterIndex = :chapterIndex, currentScrollOffset = :scrollOffset, currentPdfPage = :pdfPage, totalChaptersOrPages = :totalCount, progressPercent = :progress, lastReadAt = :lastReadAt, isRtl = :isRtl WHERE bookId = :bookId AND format = :format",
  )
  suspend fun updateFormatReadingProgress(
    bookId: String,
    format: String,
    chapterIndex: Int,
    scrollOffset: Int,
    pdfPage: Int,
    totalCount: Int,
    progress: Float,
    lastReadAt: Long,
    isRtl: Boolean,
  )

  @Query("DELETE FROM downloaded_book_formats WHERE bookId = :bookId AND format = :format")
  suspend fun deleteDownloadedFormat(bookId: String, format: String)

  @Query("DELETE FROM downloaded_book_formats WHERE bookId = :bookId")
  suspend fun deleteAllFormatsForBook(bookId: String)

  @Query("SELECT COUNT(*) FROM downloaded_book_formats WHERE localFilePath = :path")
  suspend fun countDownloadedFormatsByFilePath(path: String): Int

  // Favorites
  @Query("SELECT * FROM favorite_books ORDER BY addedAt DESC")
  fun observeFavorites(): Flow<List<FavoriteBookEntity>>

  @Query("SELECT * FROM favorite_books ORDER BY addedAt DESC")
  suspend fun getFavoritesOnce(): List<FavoriteBookEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertFavorite(favorite: FavoriteBookEntity)

  @Query("DELETE FROM favorite_books WHERE bookId = :bookId")
  suspend fun deleteFavorite(bookId: String)

  @Query("SELECT EXISTS(SELECT 1 FROM favorite_books WHERE bookId = :bookId)")
  suspend fun isFavorite(bookId: String): Boolean

  // Collections
  @Query("SELECT * FROM collections ORDER BY sortOrder ASC, createdAt ASC")
  fun observeCollections(): Flow<List<CollectionEntity>>

  @Query("SELECT * FROM collections ORDER BY sortOrder ASC, createdAt ASC")
  suspend fun getCollectionsOnce(): List<CollectionEntity>

  @Query("SELECT * FROM collections WHERE id = :id LIMIT 1")
  suspend fun getCollectionById(id: Long): CollectionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCollection(collection: CollectionEntity): Long

  @Query("UPDATE collections SET name = :name WHERE id = :id")
  suspend fun renameCollection(id: Long, name: String)

  @Query("UPDATE collections SET name = :name, colorHex = :colorHex, coverPresetId = :coverPresetId, customCoverPath = :customCoverPath WHERE id = :id")
  suspend fun updateCollectionDetails(
    id: Long,
    name: String,
    colorHex: String,
    coverPresetId: String,
    customCoverPath: String?,
  )

  @Query("UPDATE collections SET sortOrder = :sortOrder WHERE id = :id")
  suspend fun updateCollectionSortOrder(id: Long, sortOrder: Int)

  @Query("DELETE FROM collections WHERE id = :id")
  suspend fun deleteCollection(id: Long)

  @Query("DELETE FROM collection_books WHERE collectionId = :collectionId")
  suspend fun deleteCollectionLinksByCollection(collectionId: Long)

  @Query("SELECT * FROM collection_books ORDER BY sortOrder ASC, addedAt DESC")
  fun observeAllCollectionBooks(): Flow<List<CollectionBookEntity>>

  @Query("SELECT * FROM collection_books ORDER BY sortOrder ASC, addedAt DESC")
  suspend fun getAllCollectionBooksOnce(): List<CollectionBookEntity>

  @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM collection_books WHERE collectionId = :collectionId")
  suspend fun getMaxCollectionBookSortOrder(collectionId: Long): Int

  @Query("UPDATE collection_books SET sortOrder = :sortOrder WHERE collectionId = :collectionId AND bookId = :bookId")
  suspend fun updateCollectionBookSortOrder(collectionId: Long, bookId: String, sortOrder: Int)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun addBookToCollection(entry: CollectionBookEntity)

  @Query("DELETE FROM collection_books WHERE collectionId = :collectionId AND bookId = :bookId")
  suspend fun removeBookFromCollection(collectionId: Long, bookId: String)

  @Query("DELETE FROM collection_books WHERE collectionId = :collectionId AND bookId IN (:bookIds)")
  suspend fun bulkRemoveBooksFromCollection(collectionId: Long, bookIds: List<String>)

  @Query("DELETE FROM collection_books WHERE bookId = :bookId")
  suspend fun removeBookFromAllCollections(bookId: String)

  // Bookmarks
  @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt DESC")
  fun observeBookmarks(bookId: String): Flow<List<BookmarkEntity>>

  @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
  suspend fun getAllBookmarksOnce(): List<BookmarkEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBookmark(bookmark: BookmarkEntity)

  @Query("DELETE FROM bookmarks WHERE id = :id")
  suspend fun deleteBookmark(id: Long)

  // Highlights
  @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex ASC, paragraphIndex ASC, createdAt DESC")
  fun observeHighlights(bookId: String): Flow<List<HighlightEntity>>

  @Query("SELECT * FROM highlights ORDER BY createdAt DESC")
  suspend fun getAllHighlightsOnce(): List<HighlightEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHighlight(highlight: HighlightEntity)

  @Query("UPDATE highlights SET colorKey = :colorKey, note = :note WHERE id = :id")
  suspend fun updateHighlight(id: Long, colorKey: String, note: String)

  @Query("DELETE FROM highlights WHERE id = :id")
  suspend fun deleteHighlight(id: Long)

  // Search Cache
  @Query("SELECT * FROM search_cache WHERE cacheKey = :key LIMIT 1")
  suspend fun getSearchCache(key: String): SearchCacheEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSearchCache(entry: SearchCacheEntity)

  @Query("DELETE FROM search_cache WHERE expiresAt < :now")
  suspend fun pruneExpiredCache(now: Long)

  @Query("DELETE FROM search_cache WHERE cacheKey NOT IN (SELECT cacheKey FROM search_cache ORDER BY cachedAt DESC LIMIT :maxRows)")
  suspend fun pruneSearchCacheToLimit(maxRows: Int = 60)

  @Query("DELETE FROM search_cache")
  suspend fun clearAllSearchCache()

  // Recent Searches
  @Query("SELECT * FROM recent_searches ORDER BY searchedAt DESC LIMIT 16")
  fun observeRecentSearches(): Flow<List<RecentSearchEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertRecentSearch(entry: RecentSearchEntity)

  @Query("DELETE FROM recent_searches")
  suspend fun clearRecentSearches()

  // Reading Queue
  @Query("SELECT * FROM reading_queue ORDER BY addedAt DESC")
  fun observeReadingQueue(): Flow<List<ReadingQueueEntity>>

  @Query("SELECT * FROM reading_queue ORDER BY addedAt DESC")
  suspend fun getReadingQueueOnce(): List<ReadingQueueEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertReadingQueue(entry: ReadingQueueEntity)

  @Query("DELETE FROM reading_queue WHERE bookId = :bookId")
  suspend fun removeFromReadingQueue(bookId: String)

  // Reading Sessions
  @Query("SELECT * FROM reading_sessions ORDER BY startedAt DESC")
  fun observeReadingSessions(): Flow<List<ReadingSessionEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertReadingSession(session: ReadingSessionEntity)

  @Query("DELETE FROM reading_sessions")
  suspend fun clearReadingSessions()

  // Dismissed Recommendations
  @Query("SELECT * FROM dismissed_recommendations ORDER BY dismissedAt DESC")
  fun observeDismissedRecommendations(): Flow<List<DismissedRecommendationEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun dismissRecommendation(entry: DismissedRecommendationEntity)

  @Query("DELETE FROM dismissed_recommendations")
  suspend fun clearDismissedRecommendations()

  // Cached Book Metadata
  @Query("SELECT * FROM cached_books ORDER BY cachedAt DESC LIMIT 250")
  fun observeCachedBooks(): Flow<List<CachedBookEntity>>

  @Query("SELECT bookId, title, authors, subjects, language, providerId FROM cached_books ORDER BY cachedAt DESC LIMIT 250")
  fun observeCachedBookCountMeta(): Flow<List<CachedBookCountMeta>>

  @Query("SELECT * FROM cached_books ORDER BY cachedAt DESC LIMIT 250")
  suspend fun getCachedBooksOnce(): List<CachedBookEntity>

  @Query("SELECT * FROM cached_books WHERE bookId = :bookId LIMIT 1")
  suspend fun getCachedBook(bookId: String): CachedBookEntity?

  @Query("SELECT * FROM cached_books WHERE normalizedTitle LIKE '%' || :norm || '%' OR normalizedAuthors LIKE '%' || :norm || '%' ORDER BY cachedAt DESC LIMIT 12")
  suspend fun searchCachedBooks(norm: String): List<CachedBookEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCachedBooks(entries: List<CachedBookEntity>)

  @Query("DELETE FROM cached_books WHERE bookId NOT IN (SELECT bookId FROM cached_books ORDER BY cachedAt DESC LIMIT :maxRows)")
  suspend fun pruneCachedBooksToLimit(maxRows: Int = 250)

  @Query("DELETE FROM cached_books")
  suspend fun clearCachedBooks()

  // AI Response Cache & Daily Usage Quota
  @Query("SELECT * FROM ai_response_cache WHERE cacheKey = :key LIMIT 1")
  suspend fun getAiResponseCache(key: String): AiResponseCacheEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAiResponseCache(entry: AiResponseCacheEntity)

  @Query("DELETE FROM ai_response_cache WHERE expiresAt < :now")
  suspend fun pruneExpiredAiCache(now: Long)

  @Query("SELECT * FROM ai_usage_counters WHERE dateKey = :dateKey LIMIT 1")
  suspend fun getAiUsageCounter(dateKey: String): AiUsageCounterEntity?

  @Query("SELECT * FROM ai_usage_counters WHERE dateKey = :dateKey LIMIT 1")
  fun observeAiUsageCounter(dateKey: String): Flow<AiUsageCounterEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAiUsageCounter(counter: AiUsageCounterEntity)

  // Study Materials: Summaries, Quizzes, Flashcards
  @Query("SELECT * FROM study_summaries ORDER BY createdAt DESC")
  fun observeAllStudySummaries(): Flow<List<StudySummaryEntity>>

  @Query("SELECT * FROM study_summaries WHERE bookId = :bookId ORDER BY createdAt DESC")
  fun observeBookSummaries(bookId: String): Flow<List<StudySummaryEntity>>

  @Query("SELECT * FROM study_summaries ORDER BY createdAt DESC")
  suspend fun getAllStudySummariesOnce(): List<StudySummaryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertStudySummary(summary: StudySummaryEntity)

  @Query("DELETE FROM study_summaries WHERE id = :id")
  suspend fun deleteStudySummary(id: String)

  @Query("SELECT * FROM study_quizzes ORDER BY createdAt DESC")
  fun observeAllStudyQuizzes(): Flow<List<StudyQuizEntity>>

  @Query("SELECT * FROM study_quizzes WHERE bookId = :bookId ORDER BY createdAt DESC")
  fun observeBookQuizzes(bookId: String): Flow<List<StudyQuizEntity>>

  @Query("SELECT * FROM study_quizzes ORDER BY createdAt DESC")
  suspend fun getAllStudyQuizzesOnce(): List<StudyQuizEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertStudyQuiz(quiz: StudyQuizEntity)

  @Query("UPDATE study_quizzes SET bestScore = :bestScore, attempts = :attempts WHERE id = :id")
  suspend fun updateQuizAttempt(id: String, bestScore: Int, attempts: Int)

  @Query("DELETE FROM study_quizzes WHERE id = :id")
  suspend fun deleteStudyQuiz(id: String)

  @Query("SELECT * FROM study_flashcards ORDER BY nextReviewAt ASC")
  fun observeAllFlashcards(): Flow<List<FlashcardEntity>>

  @Query("SELECT * FROM study_flashcards WHERE bookId = :bookId ORDER BY nextReviewAt ASC")
  fun observeBookFlashcards(bookId: String): Flow<List<FlashcardEntity>>

  @Query("SELECT * FROM study_flashcards ORDER BY nextReviewAt ASC")
  suspend fun getAllFlashcardsOnce(): List<FlashcardEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertFlashcards(cards: List<FlashcardEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertFlashcard(card: FlashcardEntity)

  @Query("DELETE FROM study_flashcards WHERE id = :id")
  suspend fun deleteFlashcard(id: String)

  @Query("DELETE FROM study_flashcards WHERE bookId = :bookId")
  suspend fun deleteBookFlashcards(bookId: String)

  // Book RAG Chat History
  @Query("SELECT * FROM ai_book_messages WHERE bookId = :bookId ORDER BY createdAt ASC, id ASC")
  fun observeBookChatMessages(bookId: String): Flow<List<AiBookMessageEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBookChatMessage(msg: AiBookMessageEntity)

  @Query("DELETE FROM ai_book_messages WHERE bookId = :bookId")
  suspend fun clearBookChatMessages(bookId: String)

  // Offline Cloud Sync Pending Queue
  @Query("SELECT * FROM sync_pending_ops ORDER BY updatedAtClient ASC")
  fun observePendingSyncOps(): Flow<List<SyncPendingOpEntity>>

  @Query("SELECT * FROM sync_pending_ops ORDER BY updatedAtClient ASC")
  suspend fun getPendingSyncOpsOnce(): List<SyncPendingOpEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPendingSyncOp(op: SyncPendingOpEntity)

  @Query("DELETE FROM sync_pending_ops WHERE opKey = :opKey")
  suspend fun deletePendingSyncOp(opKey: String)

  @Query("DELETE FROM sync_pending_ops")
  suspend fun clearPendingSyncOps()

  // Local Reader Translation Cache (ML Kit offline persistence)
  @Query("SELECT * FROM cached_translations WHERE cacheKey = :cacheKey LIMIT 1")
  suspend fun getCachedTranslation(cacheKey: String): CachedTranslationEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCachedTranslation(entry: CachedTranslationEntity)

  @Query("SELECT COALESCE(SUM(byteSize), 0) FROM cached_translations")
  fun observeTranslationCacheBytes(): Flow<Long>

  @Query("SELECT COUNT(*) FROM cached_translations")
  fun observeTranslationCacheCount(): Flow<Int>

  @Query("SELECT COALESCE(SUM(byteSize), 0) FROM cached_translations")
  suspend fun getTranslationCacheBytesOnce(): Long

  @Query("DELETE FROM cached_translations WHERE bookId = :bookId")
  suspend fun clearTranslationCacheForBook(bookId: String)

  @Query("DELETE FROM cached_translations")
  suspend fun clearAllTranslationCache()

  // Local On-Device AI Models
  @Query("SELECT * FROM local_ai_models ORDER BY installedAt DESC")
  fun observeLocalAiModels(): Flow<List<LocalAiModelEntity>>

  @Query("SELECT * FROM local_ai_models ORDER BY installedAt DESC")
  suspend fun getLocalAiModelsOnce(): List<LocalAiModelEntity>

  @Query("SELECT * FROM local_ai_models WHERE modelId = :modelId LIMIT 1")
  suspend fun getLocalAiModel(modelId: String): LocalAiModelEntity?

  @Query("SELECT * FROM local_ai_models WHERE isSelected = 1 LIMIT 1")
  suspend fun getSelectedLocalAiModel(): LocalAiModelEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertLocalAiModel(model: LocalAiModelEntity)

  @Query("UPDATE local_ai_models SET isSelected = 0")
  suspend fun clearSelectedLocalAiModel()

  @Query("UPDATE local_ai_models SET isSelected = CASE WHEN modelId = :modelId THEN 1 ELSE 0 END")
  suspend fun markLocalAiModelSelected(modelId: String)

  @Query("DELETE FROM local_ai_models WHERE modelId = :modelId")
  suspend fun deleteLocalAiModel(modelId: String)
}
