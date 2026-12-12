package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ReadingStatus(val label: String) {
  TO_READ("To Read"),
  READING_NOW("Reading Now"),
  FINISHED("Finished"),
  ABANDONED("Abandoned"),
}

@Entity(
  tableName = "downloaded_books",
  indices = [
    Index(value = ["lastReadAt"]),
    Index(value = ["fileHash"]),
    Index(value = ["sourceUrl"]),
  ],
)
data class DownloadedBookEntity(
  @PrimaryKey val bookId: String,
  val title: String,
  val authors: String,
  val language: String,
  val providerId: String,
  val providerName: String,
  val tier: String,
  val format: String,
  val localFilePath: String,
  val coverUrl: String?,
  val fileSizeBytes: Long,
  val downloadedAt: Long,
  val lastReadAt: Long = 0L,
  val currentChapterIndex: Int = 0,
  val currentScrollOffset: Int = 0,
  val currentPdfPage: Int = 0,
  val totalChaptersOrPages: Int = 1,
  val progressPercent: Float = 0f,
  val isRtl: Boolean = false,
  val subtitle: String? = null,
  val publisher: String? = null,
  val isbn: String? = null,
  val description: String? = null,
  val subjects: String = "",
  val isFavorite: Boolean = false,
  val isImported: Boolean = false,
  val fileHash: String? = null,
  val readingStatus: String = ReadingStatus.TO_READ.name,
  val sortOrder: Int = 0,
  val hideFromReadingNow: Boolean = false,
  val sourceUrl: String? = null,
  val isDrmProtected: Boolean = false,
) {
  val statusEnum: ReadingStatus
    get() = runCatching { ReadingStatus.valueOf(readingStatus) }.getOrDefault(
      when {
        progressPercent >= 0.98f -> ReadingStatus.FINISHED
        lastReadAt > 0L || progressPercent > 0f -> ReadingStatus.READING_NOW
        else -> ReadingStatus.TO_READ
      },
    )
}

@Entity(
  tableName = "downloaded_book_formats",
  primaryKeys = ["bookId", "format"],
  indices = [
    Index(value = ["bookId"]),
    Index(value = ["localFilePath"]),
    Index(value = ["fileHash"]),
    Index(value = ["sourceUrl"]),
  ],
)
data class DownloadedBookFormatEntity(
  val bookId: String,
  val format: String,
  val localFilePath: String,
  val fileSizeBytes: Long,
  val fileHash: String? = null,
  val sourceUrl: String? = null,
  val downloadedAt: Long,
  val lastReadAt: Long = 0L,
  val currentChapterIndex: Int = 0,
  val currentScrollOffset: Int = 0,
  val currentPdfPage: Int = 0,
  val totalChaptersOrPages: Int = 1,
  val progressPercent: Float = 0f,
  val isRtl: Boolean = false,
  val isImported: Boolean = false,
  val isDrmProtected: Boolean = false,
)

@Entity(tableName = "favorite_books")
data class FavoriteBookEntity(
  @PrimaryKey val bookId: String,
  val title: String,
  val authors: String,
  val language: String,
  val providerId: String,
  val providerName: String,
  val tier: String,
  val coverUrl: String?,
  val isFree: Boolean,
  val bookJson: String,
  val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "collections")
data class CollectionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val name: String,
  val createdAt: Long = System.currentTimeMillis(),
  val colorHex: String = "#7C4DFF",
  val coverPresetId: String = "DEFAULT",
  val customCoverPath: String? = null,
  val sortOrder: Int = 0,
)

@Entity(
  tableName = "collection_books",
  primaryKeys = ["collectionId", "bookId"],
  indices = [
    Index(value = ["collectionId"]),
    Index(value = ["bookId"]),
  ],
)
data class CollectionBookEntity(
  val collectionId: Long,
  val bookId: String,
  val addedAt: Long = System.currentTimeMillis(),
  val sortOrder: Int = 0,
)

@Entity(
  tableName = "bookmarks",
  indices = [Index(value = ["bookId"])],
)
data class BookmarkEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val bookId: String,
  val chapterIndex: Int,
  val chapterTitle: String,
  val scrollOffset: Int,
  val pdfPage: Int,
  val snippet: String,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "highlights",
  indices = [Index(value = ["bookId"])],
)
data class HighlightEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val bookId: String,
  val chapterIndex: Int,
  val paragraphIndex: Int,
  val pdfPage: Int,
  val selectedText: String,
  val colorKey: String,
  val note: String = "",
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "search_cache",
  indices = [
    Index(value = ["expiresAt"]),
    Index(value = ["cachedAt"]),
  ],
)
data class SearchCacheEntity(
  @PrimaryKey val cacheKey: String,
  val payloadJson: String,
  val cachedAt: Long,
  val expiresAt: Long,
)

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
  @PrimaryKey val query: String,
  val fieldName: String,
  val searchedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "reading_queue")
data class ReadingQueueEntity(
  @PrimaryKey val bookId: String,
  val title: String,
  val authors: String,
  val providerName: String,
  val coverUrl: String?,
  val tier: String,
  val bookJson: String,
  val addedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "reading_sessions",
  indices = [
    Index(value = ["bookId"]),
    Index(value = ["startedAt"]),
  ],
)
data class ReadingSessionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val bookId: String,
  val bookTitle: String,
  val author: String,
  val startedAt: Long,
  val durationSeconds: Int,
  val pagesOrChaptersRead: Int,
  val format: String,
)

@Entity(tableName = "dismissed_recommendations")
data class DismissedRecommendationEntity(
  @PrimaryKey val bookId: String,
  val dismissedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "cached_books",
  indices = [
    Index(value = ["normalizedTitle"]),
    Index(value = ["cachedAt"]),
  ],
)
data class CachedBookEntity(
  @PrimaryKey val bookId: String,
  val title: String,
  val normalizedTitle: String,
  val authors: String,
  val normalizedAuthors: String,
  val subjects: String,
  val language: String,
  val providerId: String,
  val bookJson: String,
  val cachedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "ai_response_cache")
data class AiResponseCacheEntity(
  @PrimaryKey val cacheKey: String,
  val taskType: String,
  val payloadJson: String,
  val createdAt: Long = System.currentTimeMillis(),
  val expiresAt: Long,
)

@Entity(tableName = "ai_usage_counters")
data class AiUsageCounterEntity(
  @PrimaryKey val dateKey: String,
  val requestCount: Int = 0,
  val estimatedTokens: Int = 0,
  val lastUpdatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "study_summaries",
  indices = [Index(value = ["bookId"])],
)
data class StudySummaryEntity(
  @PrimaryKey val id: String,
  val bookId: String,
  val bookTitle: String,
  val chapterIndex: Int?,
  val chapterTitle: String?,
  val depthLevel: String,
  val content: String,
  val keyTakeawaysJson: String = "[]",
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "study_quizzes",
  indices = [Index(value = ["bookId"])],
)
data class StudyQuizEntity(
  @PrimaryKey val id: String,
  val bookId: String,
  val bookTitle: String,
  val title: String,
  val difficulty: String,
  val questionsJson: String,
  val bestScore: Int = 0,
  val totalQuestions: Int = 0,
  val attempts: Int = 0,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "study_flashcards",
  indices = [Index(value = ["bookId"]), Index(value = ["nextReviewAt"])],
)
data class FlashcardEntity(
  @PrimaryKey val id: String,
  val bookId: String,
  val bookTitle: String,
  val front: String,
  val back: String,
  val chapterRef: String,
  val masteryState: String = "NEW",
  val repetitions: Int = 0,
  val easeFactor: Float = 2.5f,
  val intervalDays: Int = 1,
  val nextReviewAt: Long = System.currentTimeMillis(),
  val lastReviewedAt: Long = 0L,
)

@Entity(
  tableName = "ai_book_messages",
  indices = [Index(value = ["bookId", "createdAt"])],
)
data class AiBookMessageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val bookId: String,
  val isUser: Boolean,
  val message: String,
  val citationsJson: String = "[]",
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "sync_pending_ops")
data class SyncPendingOpEntity(
  @PrimaryKey val opKey: String,
  val collectionName: String,
  val docId: String,
  val opType: String,
  val payloadJson: String,
  val updatedAtClient: Long = System.currentTimeMillis(),
  val retryCount: Int = 0,
)

@Entity(
  tableName = "cached_translations",
  indices = [Index(value = ["bookId"])],
)
data class CachedTranslationEntity(
  @PrimaryKey val cacheKey: String,
  val bookId: String,
  val sourceLangCode: String,
  val targetLangCode: String,
  val sourceText: String,
  val translatedText: String,
  val targetIsRtl: Boolean,
  val byteSize: Long,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "local_ai_models",
  indices = [Index(value = ["isSelected"])],
)
data class LocalAiModelEntity(
  @PrimaryKey val modelId: String,
  val displayName: String,
  val fileName: String,
  val filePath: String,
  val fileSizeBytes: Long,
  val sha256: String,
  val quantization: String,
  val minRamMb: Int,
  val languagesCsv: String,
  val isSelected: Boolean = false,
  val installedAt: Long = System.currentTimeMillis(),
)

