package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    DownloadedBookEntity::class,
    FavoriteBookEntity::class,
    CollectionEntity::class,
    CollectionBookEntity::class,
    BookmarkEntity::class,
    HighlightEntity::class,
    SearchCacheEntity::class,
    RecentSearchEntity::class,
    ReadingQueueEntity::class,
    ReadingSessionEntity::class,
    DismissedRecommendationEntity::class,
    CachedBookEntity::class,
    AiResponseCacheEntity::class,
    AiUsageCounterEntity::class,
    StudySummaryEntity::class,
    StudyQuizEntity::class,
    FlashcardEntity::class,
    AiBookMessageEntity::class,
    SyncPendingOpEntity::class,
    CachedTranslationEntity::class,
    LocalAiModelEntity::class,
    DownloadedBookFormatEntity::class,
  ],
  version = 11,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun libraryDao(): LibraryDao

  companion object {
    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN subtitle TEXT")
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN publisher TEXT")
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN isbn TEXT")
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN description TEXT")
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN subjects TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN isImported INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN fileHash TEXT")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS favorite_books (
              bookId TEXT NOT NULL PRIMARY KEY,
              title TEXT NOT NULL,
              authors TEXT NOT NULL,
              language TEXT NOT NULL,
              providerId TEXT NOT NULL,
              providerName TEXT NOT NULL,
              tier TEXT NOT NULL,
              coverUrl TEXT,
              isFree INTEGER NOT NULL,
              bookJson TEXT NOT NULL,
              addedAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS collections (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              name TEXT NOT NULL,
              createdAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS collection_books (
              collectionId INTEGER NOT NULL,
              bookId TEXT NOT NULL,
              addedAt INTEGER NOT NULL,
              PRIMARY KEY(collectionId, bookId)
            )
            """.trimIndent(),
          )
        }
      }

    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN readingStatus TEXT NOT NULL DEFAULT 'TO_READ'")
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS reading_queue (
              bookId TEXT NOT NULL PRIMARY KEY,
              title TEXT NOT NULL,
              authors TEXT NOT NULL,
              providerName TEXT NOT NULL,
              coverUrl TEXT,
              tier TEXT NOT NULL,
              bookJson TEXT NOT NULL,
              addedAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS reading_sessions (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              bookId TEXT NOT NULL,
              bookTitle TEXT NOT NULL,
              author TEXT NOT NULL,
              startedAt INTEGER NOT NULL,
              durationSeconds INTEGER NOT NULL,
              pagesOrChaptersRead INTEGER NOT NULL,
              format TEXT NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS dismissed_recommendations (
              bookId TEXT NOT NULL PRIMARY KEY,
              dismissedAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cached_books (
              bookId TEXT NOT NULL PRIMARY KEY,
              title TEXT NOT NULL,
              normalizedTitle TEXT NOT NULL,
              authors TEXT NOT NULL,
              normalizedAuthors TEXT NOT NULL,
              subjects TEXT NOT NULL,
              language TEXT NOT NULL,
              providerId TEXT NOT NULL,
              bookJson TEXT NOT NULL,
              cachedAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )
        }
      }

    val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ai_response_cache (
              cacheKey TEXT NOT NULL PRIMARY KEY,
              taskType TEXT NOT NULL,
              payloadJson TEXT NOT NULL,
              createdAt INTEGER NOT NULL,
              expiresAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ai_usage_counters (
              dateKey TEXT NOT NULL PRIMARY KEY,
              requestCount INTEGER NOT NULL,
              estimatedTokens INTEGER NOT NULL,
              lastUpdatedAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS study_summaries (
              id TEXT NOT NULL PRIMARY KEY,
              bookId TEXT NOT NULL,
              bookTitle TEXT NOT NULL,
              chapterIndex INTEGER,
              chapterTitle TEXT,
              depthLevel TEXT NOT NULL,
              content TEXT NOT NULL,
              keyTakeawaysJson TEXT NOT NULL,
              createdAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS study_quizzes (
              id TEXT NOT NULL PRIMARY KEY,
              bookId TEXT NOT NULL,
              bookTitle TEXT NOT NULL,
              title TEXT NOT NULL,
              difficulty TEXT NOT NULL,
              questionsJson TEXT NOT NULL,
              bestScore INTEGER NOT NULL,
              totalQuestions INTEGER NOT NULL,
              attempts INTEGER NOT NULL,
              createdAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS study_flashcards (
              id TEXT NOT NULL PRIMARY KEY,
              bookId TEXT NOT NULL,
              bookTitle TEXT NOT NULL,
              front TEXT NOT NULL,
              back TEXT NOT NULL,
              chapterRef TEXT NOT NULL,
              masteryState TEXT NOT NULL,
              repetitions INTEGER NOT NULL,
              easeFactor REAL NOT NULL,
              intervalDays INTEGER NOT NULL,
              nextReviewAt INTEGER NOT NULL,
              lastReviewedAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ai_book_messages (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              bookId TEXT NOT NULL,
              isUser INTEGER NOT NULL,
              message TEXT NOT NULL,
              citationsJson TEXT NOT NULL,
              createdAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_pending_ops (
              opKey TEXT NOT NULL PRIMARY KEY,
              collectionName TEXT NOT NULL,
              docId TEXT NOT NULL,
              opType TEXT NOT NULL,
              payloadJson TEXT NOT NULL,
              updatedAtClient INTEGER NOT NULL,
              retryCount INTEGER NOT NULL
            )
            """.trimIndent(),
          )
        }
      }

    val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cached_translations (
              cacheKey TEXT NOT NULL PRIMARY KEY,
              bookId TEXT NOT NULL,
              sourceLangCode TEXT NOT NULL,
              targetLangCode TEXT NOT NULL,
              sourceText TEXT NOT NULL,
              translatedText TEXT NOT NULL,
              targetIsRtl INTEGER NOT NULL,
              byteSize INTEGER NOT NULL,
              createdAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )
        }
      }

    val MIGRATION_5_6 =
      object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE collections ADD COLUMN colorHex TEXT NOT NULL DEFAULT '#7C4DFF'")
          db.execSQL("ALTER TABLE collections ADD COLUMN coverPresetId TEXT NOT NULL DEFAULT 'DEFAULT'")
          db.execSQL("ALTER TABLE collections ADD COLUMN customCoverPath TEXT")
          db.execSQL("ALTER TABLE collections ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE collection_books ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
        }
      }

    val MIGRATION_6_7 =
      object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN hideFromReadingNow INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN sourceUrl TEXT")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_downloaded_books_lastReadAt ON downloaded_books(lastReadAt)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_downloaded_books_fileHash ON downloaded_books(fileHash)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_downloaded_books_sourceUrl ON downloaded_books(sourceUrl)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_collection_books_collectionId ON collection_books(collectionId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_collection_books_bookId ON collection_books(bookId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_bookId ON bookmarks(bookId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_highlights_bookId ON highlights(bookId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_search_cache_expiresAt ON search_cache(expiresAt)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_search_cache_cachedAt ON search_cache(cachedAt)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_sessions_bookId ON reading_sessions(bookId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_sessions_startedAt ON reading_sessions(startedAt)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_cached_books_normalizedTitle ON cached_books(normalizedTitle)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_cached_books_cachedAt ON cached_books(cachedAt)")
        }
      }

    val MIGRATION_7_8 =
      object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE downloaded_books ADD COLUMN isDrmProtected INTEGER NOT NULL DEFAULT 0")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS referral_clicks (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              bookId TEXT NOT NULL,
              bookTitle TEXT NOT NULL,
              partnerId TEXT NOT NULL,
              partnerName TEXT NOT NULL,
              targetUrl TEXT NOT NULL,
              referralUrl TEXT NOT NULL,
              clickToken TEXT NOT NULL,
              affiliateTrackingActive INTEGER NOT NULL DEFAULT 0,
              disclosureShown INTEGER NOT NULL DEFAULT 1,
              clickedAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_referral_clicks_partnerId ON referral_clicks(partnerId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_referral_clicks_bookId ON referral_clicks(bookId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_referral_clicks_clickedAt ON referral_clicks(clickedAt)")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS commission_records (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              partnerId TEXT NOT NULL,
              partnerName TEXT NOT NULL,
              orderReference TEXT NOT NULL,
              bookId TEXT,
              bookTitle TEXT NOT NULL,
              clickToken TEXT,
              currency TEXT NOT NULL,
              grossAmount REAL NOT NULL,
              commissionAmount REAL NOT NULL,
              status TEXT NOT NULL,
              sourceType TEXT NOT NULL,
              notes TEXT NOT NULL,
              createdAt INTEGER NOT NULL,
              updatedAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_commission_records_partnerId ON commission_records(partnerId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_commission_records_status ON commission_records(status)")
          db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_commission_records_orderReference ON commission_records(orderReference)")
        }
      }

    val MIGRATION_8_9 =
      object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("DROP TABLE IF EXISTS referral_clicks")
          db.execSQL("DROP TABLE IF EXISTS commission_records")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS local_ai_models (
              modelId TEXT NOT NULL PRIMARY KEY,
              displayName TEXT NOT NULL,
              fileName TEXT NOT NULL,
              filePath TEXT NOT NULL,
              fileSizeBytes INTEGER NOT NULL,
              sha256 TEXT NOT NULL,
              quantization TEXT NOT NULL,
              minRamMb INTEGER NOT NULL,
              languagesCsv TEXT NOT NULL,
              isSelected INTEGER NOT NULL DEFAULT 0,
              installedAt INTEGER NOT NULL
            )
            """.trimIndent(),
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_local_ai_models_isSelected ON local_ai_models(isSelected)")
        }
      }

    val MIGRATION_9_10 =
      object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("CREATE INDEX IF NOT EXISTS index_study_summaries_bookId ON study_summaries(bookId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_study_quizzes_bookId ON study_quizzes(bookId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_study_flashcards_bookId ON study_flashcards(bookId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_study_flashcards_nextReviewAt ON study_flashcards(nextReviewAt)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_ai_book_messages_bookId_createdAt ON ai_book_messages(bookId, createdAt)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_cached_translations_bookId ON cached_translations(bookId)")
        }
      }

    val MIGRATION_10_11 =
      object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS downloaded_book_formats (
              bookId TEXT NOT NULL,
              format TEXT NOT NULL,
              localFilePath TEXT NOT NULL,
              fileSizeBytes INTEGER NOT NULL,
              fileHash TEXT,
              sourceUrl TEXT,
              downloadedAt INTEGER NOT NULL,
              lastReadAt INTEGER NOT NULL,
              currentChapterIndex INTEGER NOT NULL,
              currentScrollOffset INTEGER NOT NULL,
              currentPdfPage INTEGER NOT NULL,
              totalChaptersOrPages INTEGER NOT NULL,
              progressPercent REAL NOT NULL,
              isRtl INTEGER NOT NULL,
              isImported INTEGER NOT NULL,
              isDrmProtected INTEGER NOT NULL,
              PRIMARY KEY(bookId, format)
            )
            """.trimIndent(),
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_downloaded_book_formats_bookId ON downloaded_book_formats(bookId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_downloaded_book_formats_localFilePath ON downloaded_book_formats(localFilePath)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_downloaded_book_formats_fileHash ON downloaded_book_formats(fileHash)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_downloaded_book_formats_sourceUrl ON downloaded_book_formats(sourceUrl)")
          db.execSQL(
            """
            INSERT OR IGNORE INTO downloaded_book_formats (
              bookId, format, localFilePath, fileSizeBytes, fileHash, sourceUrl,
              downloadedAt, lastReadAt, currentChapterIndex, currentScrollOffset,
              currentPdfPage, totalChaptersOrPages, progressPercent, isRtl, isImported, isDrmProtected
            )
            SELECT
              bookId, UPPER(TRIM(format)), localFilePath, fileSizeBytes, fileHash, sourceUrl,
              downloadedAt, lastReadAt, currentChapterIndex, currentScrollOffset,
              currentPdfPage, totalChaptersOrPages, progressPercent, isRtl, isImported, isDrmProtected
            FROM downloaded_books
            WHERE localFilePath != ''
            """.trimIndent(),
          )
        }
      }

    @Volatile private var instance: AppDatabase? = null

    fun create(context: Context): AppDatabase =
      instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "aynox_library.db")
          .addMigrations(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
          )
          .build()
          .also { instance = it }
      }
  }
}
