package com.example.data.repository

import android.util.Log
import com.example.core.i18n.AppLanguage
import com.example.core.model.BookItem
import com.example.core.network.NetworkModule
import com.example.data.local.AppearanceMode
import com.example.data.local.BookmarkEntity
import com.example.data.local.CollectionBookEntity
import com.example.data.local.CollectionEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FavoriteBookEntity
import com.example.data.local.FlashcardEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.LibraryDao
import com.example.data.local.PreferencesStore
import com.example.data.local.ReadingQueueEntity
import com.example.data.local.ReadingStatus
import com.example.data.local.StudyQuizEntity
import com.example.data.local.StudySummaryEntity
import com.example.data.local.SyncPendingOpEntity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.util.Date
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

enum class SyncStatusBadge(val label: String) {
  SIGNED_OUT("Signed Out (Local Only)"),
  DISABLED("Cloud Sync Paused"),
  SYNCING("Syncing…"),
  SYNCED("Cloud Synced"),
  OFFLINE_QUEUED("Offline — Changes Queued"),
  ERROR("Sync Attention Needed"),
}

data class CloudSyncState(
  val status: SyncStatusBadge = SyncStatusBadge.SIGNED_OUT,
  val lastSyncAtMs: Long = 0L,
  val pendingOpsCount: Int = 0,
  val lastError: String? = null,
  val syncedBooksCount: Int = 0,
)

data class RemoteProfileDto(
  @DocumentId val id: String = "",
  val displayName: String = "Reader",
  val preferredLanguage: String = "en",
  val themeMode: String = "DARK",
  val dailyGoalMinutes: Int = 20,
  val dailyGoalPages: Int = 15,
  val monthlyGoalBooks: Int = 2,
  val cloudSyncEnabled: Boolean = true,
  val updatedAtClient: Long = 0L,
  val createdAt: Date? = null,
  val updatedAt: Date? = null,
)

data class RemoteLibraryBookDto(
  @DocumentId val id: String = "",
  val bookId: String = "",
  val title: String = "",
  val authors: String = "",
  val language: String = "en",
  val providerId: String = "",
  val providerName: String = "",
  val tier: String = "FREE",
  val format: String = "EPUB",
  val coverUrl: String? = null,
  val isFavorite: Boolean = false,
  val inQueue: Boolean = false,
  val readingStatus: String = ReadingStatus.TO_READ.name,
  val currentChapterIndex: Int = 0,
  val currentScrollOffset: Int = 0,
  val currentPdfPage: Int = 0,
  val totalChaptersOrPages: Int = 1,
  val progressPercent: Double = 0.0,
  val isRtl: Boolean = false,
  val bookJson: String = "",
  val version: Int = 1,
  val updatedAtClient: Long = 0L,
  val createdAt: Date? = null,
  val updatedAt: Date? = null,
)

data class RemoteCollectionDto(
  @DocumentId val id: String = "",
  val name: String = "",
  val bookIds: List<String> = emptyList(),
  val updatedAtClient: Long = 0L,
  val createdAt: Date? = null,
  val updatedAt: Date? = null,
)

data class RemoteBookmarkDto(
  @DocumentId val id: String = "",
  val bookId: String = "",
  val chapterIndex: Int = 0,
  val chapterTitle: String = "",
  val scrollOffset: Int = 0,
  val pdfPage: Int = 0,
  val snippet: String = "",
  val updatedAtClient: Long = 0L,
  val createdAt: Date? = null,
  val updatedAt: Date? = null,
)

data class RemoteHighlightDto(
  @DocumentId val id: String = "",
  val bookId: String = "",
  val chapterIndex: Int = 0,
  val paragraphIndex: Int = 0,
  val pdfPage: Int = 0,
  val selectedText: String = "",
  val colorKey: String = "amber",
  val note: String = "",
  val updatedAtClient: Long = 0L,
  val createdAt: Date? = null,
  val updatedAt: Date? = null,
)

data class RemoteStudyMaterialDto(
  @DocumentId val id: String = "",
  val bookId: String = "",
  val bookTitle: String = "",
  val materialType: String = "SUMMARY",
  val level: String = "",
  val payloadJson: String = "",
  val updatedAtClient: Long = 0L,
  val createdAt: Date? = null,
  val updatedAt: Date? = null,
)

@JsonClass(generateAdapter = true)
internal data class SyncSummaryPayloadJson(
  val id: String,
  val chapterIndex: Int?,
  val chapterTitle: String?,
  val depthLevel: String,
  val content: String,
  val keyTakeawaysJson: String,
  val createdAt: Long,
)

@JsonClass(generateAdapter = true)
internal data class SyncQuizPayloadJson(
  val id: String,
  val title: String,
  val difficulty: String,
  val questionsJson: String,
  val bestScore: Int,
  val totalQuestions: Int,
  val attempts: Int,
  val createdAt: Long,
)

@JsonClass(generateAdapter = true)
internal data class SyncFlashcardDeckJson(
  val cards: List<SyncFlashcardItemJson>,
)

@JsonClass(generateAdapter = true)
internal data class SyncFlashcardItemJson(
  val id: String,
  val front: String,
  val back: String,
  val chapterRef: String,
  val masteryState: String,
  val repetitions: Int,
  val easeFactor: Float,
  val intervalDays: Int,
  val nextReviewAt: Long,
  val lastReviewedAt: Long,
)

class FirestoreSyncRepository(
  private val firestore: FirebaseFirestore,
  private val auth: FirebaseAuth,
  private val libraryDao: LibraryDao,
  private val preferencesStore: PreferencesStore,
  private val moshi: Moshi = NetworkModule.createMoshi(),
) {
  private val _syncState = MutableStateFlow(CloudSyncState())
  val syncState: StateFlow<CloudSyncState> = _syncState.asStateFlow()

  private val bookAdapter by lazy { moshi.adapter(BookItem::class.java) }
  private val summaryPayloadAdapter by lazy { moshi.adapter(SyncSummaryPayloadJson::class.java) }
  private val quizPayloadAdapter by lazy { moshi.adapter(SyncQuizPayloadJson::class.java) }
  private val flashcardDeckAdapter by lazy { moshi.adapter(SyncFlashcardDeckJson::class.java) }

  companion object {
    private const val TAG = "FirestoreSyncRepo"
    private const val TIMEOUT_MS = 12_000L

    fun sanitizeDocId(raw: String): String {
      val cleaned =
        raw
          .replace("/", "_")
          .replace("\\", "_")
          .replace("..", "_")
          .replace(" ", "_")
          .filter { it.isLetterOrDigit() || it == '_' || it == '-' || it == ':' || it == '.' }
      return cleaned.ifBlank { "doc_${raw.hashCode().toUInt()}" }.take(150)
    }

    /**
     * Deterministic conflict resolution:
     * Latest client timestamp wins; if timestamps tie on reading progress, prefer higher progress
     * so offline reading progress is never overwritten by an older snapshot.
     */
    fun shouldAcceptRemote(
      localUpdatedAt: Long,
      remoteUpdatedAt: Long,
      localProgress: Float = 0f,
      remoteProgress: Float = 0f,
    ): Boolean =
      when {
        remoteUpdatedAt > localUpdatedAt -> true
        remoteUpdatedAt == localUpdatedAt -> remoteProgress > localProgress
        else -> false
      }
  }

  private fun userRoot(uid: String) = firestore.collection("users").document(uid)

  fun handleFirestoreError(
    error: Throwable,
    operationType: String,
    path: String,
  ) {
    val user = auth.currentUser
    val providers =
      user?.providerData?.joinToString(",") { p ->
        "{\"providerId\":\"${p.providerId}\",\"email\":\"${p.email.orEmpty()}\"}"
      }.orEmpty()
    val payload =
      "{\"error\":\"${error.message?.replace("\"", "'") ?: "Unknown Firestore error"}\"," +
        "\"operationType\":\"$operationType\"," +
        "\"path\":\"$path\"," +
        "\"authInfo\":{\"userId\":\"${user?.uid.orEmpty()}\",\"email\":\"${user?.email.orEmpty()}\",\"providerInfo\":[$providers]}}"
    runCatching { Log.e("FirestoreError", "Firestore Error: $payload", error) }
  }

  suspend fun refreshStatusBadge(isOnline: Boolean) {
    val prefs = preferencesStore.getCurrentAppPreferences()
    val pendingCount = libraryDao.getPendingSyncOpsOnce().size
    val user = auth.currentUser
    val badge =
      when {
        user == null -> SyncStatusBadge.SIGNED_OUT
        !prefs.cloudSyncEnabled -> SyncStatusBadge.DISABLED
        !isOnline && pendingCount > 0 -> SyncStatusBadge.OFFLINE_QUEUED
        !isOnline -> SyncStatusBadge.OFFLINE_QUEUED
        pendingCount > 0 -> SyncStatusBadge.OFFLINE_QUEUED
        prefs.lastCloudSyncAt > 0L -> SyncStatusBadge.SYNCED
        else -> SyncStatusBadge.SYNCED
      }
    _syncState.value =
      _syncState.value.copy(
        status = badge,
        lastSyncAtMs = prefs.lastCloudSyncAt,
        pendingOpsCount = pendingCount,
      )
  }

  suspend fun queueOrPushBookProgress(entity: DownloadedBookEntity, isOnline: Boolean) {
    val now = maxOf(entity.lastReadAt, System.currentTimeMillis())
    val docId = sanitizeDocId(entity.bookId)
    val prefs = preferencesStore.getCurrentAppPreferences()
    val user = auth.currentUser
    if (user == null || !prefs.cloudSyncEnabled) {
      refreshStatusBadge(isOnline)
      return
    }
    if (!isOnline) {
      enqueuePendingOp("library", docId, "UPSERT", entity.bookId, now)
      refreshStatusBadge(false)
      return
    }
    runCatching {
      pushSingleDownloadedBook(user.uid, entity, isFavorite = entity.isFavorite, inQueue = false, updatedAtClient = now)
      libraryDao.deletePendingSyncOp("library:$docId")
    }.onFailure { err ->
      handleFirestoreError(err, "write", "users/${user.uid}/library/$docId")
      enqueuePendingOp("library", docId, "UPSERT", entity.bookId, now)
    }
    refreshStatusBadge(isOnline)
  }

  suspend fun syncAll(isOnline: Boolean): Result<Int> {
    val user = auth.currentUser
    if (user == null) {
      refreshStatusBadge(isOnline)
      return Result.failure(IllegalStateException("Sign in with Google to enable Cloud Sync."))
    }
    val prefs = preferencesStore.getCurrentAppPreferences()
    if (!prefs.cloudSyncEnabled) {
      refreshStatusBadge(isOnline)
      return Result.failure(IllegalStateException("Cloud Sync is currently paused in Profile settings."))
    }
    if (!isOnline) {
      refreshStatusBadge(false)
      return Result.failure(IllegalStateException("Offline: local changes are queued and will sync when back online."))
    }

    _syncState.value = _syncState.value.copy(status = SyncStatusBadge.SYNCING, lastError = null)
    val uid = user.uid

    return try {
      var syncedItems = 0
      // 1. Flush any queued offline mutations first
      val pending = libraryDao.getPendingSyncOpsOnce()
      for (op in pending) {
        if (op.collectionName == "library" && op.opType == "UPSERT") {
          libraryDao.getDownloadedBook(op.payloadJson)?.let { local ->
            pushSingleDownloadedBook(uid, local, local.isFavorite, inQueue = false, updatedAtClient = op.updatedAtClient)
            syncedItems++
          }
        }
        libraryDao.deletePendingSyncOp(op.opKey)
      }

      // 2. Profile & goals two-way sync
      syncedItems += syncProfile(uid)

      // 3. Library books, favorites, reading queue, and progress merge
      syncedItems += syncLibraryBooks(uid)

      // 4. Collections sync
      syncedItems += syncCollections(uid)

      // 5. Bookmarks & Highlights sync
      syncedItems += syncBookmarks(uid)
      syncedItems += syncHighlights(uid)

      // 6. Study materials (Summaries, Quizzes, Flashcards) sync
      syncedItems += syncStudyMaterials(uid)

      val now = System.currentTimeMillis()
      preferencesStore.updateAppPreferences { it.copy(lastCloudSyncAt = now) }
      _syncState.value =
        CloudSyncState(
          status = SyncStatusBadge.SYNCED,
          lastSyncAtMs = now,
          pendingOpsCount = 0,
          lastError = null,
          syncedBooksCount = syncedItems,
        )
      Result.success(syncedItems)
    } catch (t: Throwable) {
      handleFirestoreError(t, "sync", "users/$uid")
      _syncState.value =
        _syncState.value.copy(
          status = SyncStatusBadge.ERROR,
          lastError = t.localizedMessage ?: "Cloud sync failed.",
        )
      Result.failure(t)
    }
  }

  private suspend fun enqueuePendingOp(
    collectionName: String,
    docId: String,
    opType: String,
    payload: String,
    updatedAtClient: Long,
  ) {
    libraryDao.upsertPendingSyncOp(
      SyncPendingOpEntity(
        opKey = "$collectionName:$docId",
        collectionName = collectionName,
        docId = docId,
        opType = opType,
        payloadJson = payload,
        updatedAtClient = updatedAtClient,
      ),
    )
  }

  private suspend fun syncProfile(uid: String): Int =
    withTimeout(TIMEOUT_MS) {
      val docRef = userRoot(uid).collection("profile").document("preferences")
      val path = "users/$uid/profile/preferences"
      val local = preferencesStore.getCurrentAppPreferences()
      val snap =
        try {
          docRef.get().await()
        } catch (t: Throwable) {
          handleFirestoreError(t, "get", path)
          throw t
        }

      if (!snap.exists()) {
        val createMap =
          mapOf(
            "displayName" to local.profileName.take(120).ifBlank { "Reader" },
            "preferredLanguage" to local.appLanguage.code,
            "themeMode" to local.appearanceMode.name,
            "dailyGoalMinutes" to local.dailyGoalMinutes,
            "dailyGoalPages" to local.dailyGoalPages,
            "monthlyGoalBooks" to local.monthlyGoalBooks,
            "cloudSyncEnabled" to local.cloudSyncEnabled,
            "updatedAtClient" to maxOf(local.lastCloudSyncAt, System.currentTimeMillis()),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(createMap).await()
        return@withTimeout 1
      }

      val remote = snap.toObject(RemoteProfileDto::class.java)
      if (remote != null && remote.updatedAtClient > local.lastCloudSyncAt) {
        preferencesStore.updateAppPreferences { current ->
          current.copy(
            profileName = remote.displayName.takeIf { it.isNotBlank() } ?: current.profileName,
            appLanguage = AppLanguage.entries.firstOrNull { it.code == remote.preferredLanguage } ?: current.appLanguage,
            appearanceMode = runCatching { AppearanceMode.valueOf(remote.themeMode) }.getOrDefault(current.appearanceMode),
            dailyGoalMinutes = remote.dailyGoalMinutes.coerceIn(5, 600),
            dailyGoalPages = remote.dailyGoalPages.coerceIn(1, 500),
            monthlyGoalBooks = remote.monthlyGoalBooks.coerceIn(1, 50),
            cloudSyncEnabled = remote.cloudSyncEnabled,
          )
        }
      } else {
        val updateMap =
          mapOf(
            "displayName" to local.profileName.take(120).ifBlank { "Reader" },
            "preferredLanguage" to local.appLanguage.code,
            "themeMode" to local.appearanceMode.name,
            "dailyGoalMinutes" to local.dailyGoalMinutes,
            "dailyGoalPages" to local.dailyGoalPages,
            "monthlyGoalBooks" to local.monthlyGoalBooks,
            "cloudSyncEnabled" to local.cloudSyncEnabled,
            "updatedAtClient" to System.currentTimeMillis(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.update(updateMap).await()
      }
      1
    }

  private suspend fun syncLibraryBooks(uid: String): Int =
    withTimeout(TIMEOUT_MS) {
      val colRef = userRoot(uid).collection("library")
      val path = "users/$uid/library"
      val remoteSnaps =
        try {
          colRef.get().await()
        } catch (t: Throwable) {
          handleFirestoreError(t, "list", path)
          throw t
        }
      val remoteByDoc =
        remoteSnaps.documents.mapNotNull { it.toObject(RemoteLibraryBookDto::class.java) }.associateBy { it.bookId }

      val localDownloaded = libraryDao.getDownloadedBooksOnce().associateBy { it.bookId }
      val localFavorites = libraryDao.getFavoritesOnce().associateBy { it.bookId }
      val localQueue = libraryDao.getReadingQueueOnce().associateBy { it.bookId }

      var count = 0
      val allIds = (localDownloaded.keys + localFavorites.keys + localQueue.keys + remoteByDoc.keys).distinct()
      for (bookId in allIds) {
        val localDl = localDownloaded[bookId]
        val localFav = localFavorites[bookId]
        val localQ = localQueue[bookId]
        val remote = remoteByDoc[bookId]

        val localUpdated = maxOf(localDl?.lastReadAt ?: 0L, localDl?.downloadedAt ?: 0L, localFav?.addedAt ?: 0L, localQ?.addedAt ?: 0L)
        val localProg = localDl?.progressPercent ?: 0f

        if (remote != null && (localDl == null && localFav == null && localQ == null ||
            shouldAcceptRemote(localUpdated, remote.updatedAtClient, localProg, remote.progressPercent.toFloat()))
        ) {
          // Pull remote state down cleanly into Room
          if (localDl != null) {
            libraryDao.upsertDownloadedBook(
              localDl.copy(
                isFavorite = remote.isFavorite,
                readingStatus = remote.readingStatus,
                currentChapterIndex = remote.currentChapterIndex,
                currentScrollOffset = remote.currentScrollOffset,
                currentPdfPage = remote.currentPdfPage,
                totalChaptersOrPages = remote.totalChaptersOrPages,
                progressPercent = remote.progressPercent.toFloat().coerceIn(0f, 1f),
                lastReadAt = maxOf(localDl.lastReadAt, remote.updatedAtClient),
                isRtl = remote.isRtl,
              ),
            )
          }
          if (remote.isFavorite) {
            libraryDao.upsertFavorite(
              FavoriteBookEntity(
                bookId = remote.bookId,
                title = remote.title,
                authors = remote.authors,
                language = remote.language,
                providerId = remote.providerId,
                providerName = remote.providerName,
                tier = remote.tier,
                coverUrl = remote.coverUrl,
                isFree = remote.tier == "FREE",
                bookJson = remote.bookJson,
                addedAt = remote.updatedAtClient,
              ),
            )
          }
          if (remote.inQueue) {
            libraryDao.upsertReadingQueue(
              ReadingQueueEntity(
                bookId = remote.bookId,
                title = remote.title,
                authors = remote.authors,
                providerName = remote.providerName,
                coverUrl = remote.coverUrl,
                tier = remote.tier,
                bookJson = remote.bookJson,
                addedAt = remote.updatedAtClient,
              ),
            )
          }
          count++
        } else if (localDl != null) {
          pushSingleDownloadedBook(
            uid = uid,
            entity = localDl,
            isFavorite = localDl.isFavorite || localFav != null,
            inQueue = localQ != null,
            updatedAtClient = localUpdated.coerceAtLeast(1L),
            existingRemoteVersion = remote?.version,
          )
          count++
        } else if (localFav != null || localQ != null) {
          val refTitle = localFav?.title ?: localQ?.title.orEmpty()
          val refAuthors = localFav?.authors ?: localQ?.authors.orEmpty()
          val refProviderName = localFav?.providerName ?: localQ?.providerName.orEmpty()
          val refCover = localFav?.coverUrl ?: localQ?.coverUrl
          val refTier = localFav?.tier ?: localQ?.tier ?: "FREE"
          val refJson = (localFav?.bookJson ?: localQ?.bookJson.orEmpty()).take(31000)
          val decoded = runCatching { bookAdapter.fromJson(refJson) }.getOrNull()
          val docId = sanitizeDocId(bookId)
          val docRef = colRef.document(docId)
          val payload =
            buildMap<String, Any> {
              put("bookId", bookId.take(160))
              put("title", refTitle.take(400).ifBlank { "Untitled" })
              put("authors", refAuthors.take(400))
              put("language", (localFav?.language ?: decoded?.language ?: "en").take(32))
              put("providerId", (localFav?.providerId ?: decoded?.providerId ?: "aynox").take(80))
              put("providerName", refProviderName.take(120).ifBlank { "AYNOX" })
              put("tier", if (refTier == "PREMIUM") "PREMIUM" else "FREE")
              put("format", "EPUB")
              if (!refCover.isNullOrBlank()) put("coverUrl", refCover.take(1024))
              put("isFavorite", localFav != null)
              put("inQueue", localQ != null)
              put("readingStatus", ReadingStatus.TO_READ.name)
              put("currentChapterIndex", 0)
              put("currentScrollOffset", 0)
              put("currentPdfPage", 0)
              put("totalChaptersOrPages", 1)
              put("progressPercent", 0.0)
              put("isRtl", decoded?.isRtlLanguage ?: false)
              put("bookJson", refJson)
              put("version", (remote?.version ?: 0) + 1)
              put("updatedAtClient", localUpdated.coerceAtLeast(1L))
              put("updatedAt", FieldValue.serverTimestamp())
            }
          if (remote == null) {
            docRef.set(payload + ("createdAt" to FieldValue.serverTimestamp())).await()
          } else {
            docRef.update(payload - "bookId").await()
          }
          count++
        }
      }
      count
    }

  private suspend fun pushSingleDownloadedBook(
    uid: String,
    entity: DownloadedBookEntity,
    isFavorite: Boolean,
    inQueue: Boolean,
    updatedAtClient: Long,
    existingRemoteVersion: Int? = null,
  ) {
    val docId = sanitizeDocId(entity.bookId)
    val docRef = userRoot(uid).collection("library").document(docId)
    val remoteVersion =
      existingRemoteVersion ?: run {
        val snap = docRef.get().await()
        if (snap.exists()) (snap.getLong("version")?.toInt() ?: 1) else null
      }
    val json =
      runCatching { bookAdapter.toJson(entity.toBookItem()).take(31000) }
        .getOrDefault("{\"id\":\"${entity.bookId}\"}")
    val basePayload =
      buildMap<String, Any> {
        put("bookId", entity.bookId.take(160))
        put("title", entity.title.take(400).ifBlank { "Untitled" })
        put("authors", entity.authors.take(400))
        put("language", entity.language.take(32))
        put("providerId", entity.providerId.take(80).ifBlank { "local_import" })
        put("providerName", entity.providerName.take(120).ifBlank { "Local Import" })
        put("tier", if (entity.tier == "PREMIUM") "PREMIUM" else "FREE")
        put("format", entity.format.take(24).ifBlank { "EPUB" })
        if (!entity.coverUrl.isNullOrBlank() && entity.coverUrl.startsWith("http")) {
          put("coverUrl", entity.coverUrl.take(1024))
        }
        put("isFavorite", isFavorite)
        put("inQueue", inQueue)
        put("readingStatus", entity.readingStatus.take(40))
        put("currentChapterIndex", entity.currentChapterIndex.coerceAtLeast(0))
        put("currentScrollOffset", entity.currentScrollOffset.coerceAtLeast(0))
        put("currentPdfPage", entity.currentPdfPage.coerceAtLeast(0))
        put("totalChaptersOrPages", entity.totalChaptersOrPages.coerceAtLeast(1))
        put("progressPercent", entity.progressPercent.toDouble().coerceIn(0.0, 1.0))
        put("isRtl", entity.isRtl)
        put("bookJson", json)
        put("version", (remoteVersion ?: 0) + 1)
        put("updatedAtClient", updatedAtClient.coerceAtLeast(0L))
        put("updatedAt", FieldValue.serverTimestamp())
      }
    if (remoteVersion == null) {
      docRef.set(basePayload + ("createdAt" to FieldValue.serverTimestamp())).await()
    } else {
      docRef.update(basePayload - "bookId").await()
    }
  }

  private suspend fun syncCollections(uid: String): Int =
    withTimeout(TIMEOUT_MS) {
      val colRef = userRoot(uid).collection("collections")
      val remoteDocs = colRef.get().await().documents.mapNotNull { it.toObject(RemoteCollectionDto::class.java) }
      val localCols = libraryDao.getCollectionsOnce()
      val localLinks = libraryDao.getAllCollectionBooksOnce()

      val localByName = localCols.associateBy { it.name.trim().lowercase() }
      val remoteByName = remoteDocs.associateBy { it.name.trim().lowercase() }
      var count = 0

      for (col in localCols) {
        val docId = sanitizeDocId("col_${col.name.trim().lowercase()}")
        val bookIds = localLinks.filter { it.collectionId == col.id }.map { it.bookId }.distinct().take(300)
        val remote = remoteByName[col.name.trim().lowercase()]
        if (remote == null) {
          colRef.document(docId).set(
            mapOf(
              "name" to col.name.take(120),
              "bookIds" to bookIds,
              "updatedAtClient" to maxOf(col.createdAt, System.currentTimeMillis()),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
          count++
        } else {
          val existingLocalBookIds = localLinks.filter { it.collectionId == col.id }.map { it.bookId }.toSet()
          val mergedIds = (bookIds + remote.bookIds).distinct().take(300)
          var nextOrder = (localLinks.filter { it.collectionId == col.id }.maxOfOrNull { it.sortOrder } ?: -1) + 1
          mergedIds.forEach { bid ->
            if (bid !in existingLocalBookIds) {
              libraryDao.addBookToCollection(CollectionBookEntity(collectionId = col.id, bookId = bid, sortOrder = nextOrder++))
            }
          }
          if (mergedIds.size != remote.bookIds.size) {
            colRef.document(remote.id).update(
              mapOf(
                "name" to col.name.take(120),
                "bookIds" to mergedIds,
                "updatedAtClient" to System.currentTimeMillis(),
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            ).await()
          }
          count++
        }
      }

      for (remote in remoteDocs) {
        if (remote.name.trim().lowercase() !in localByName && remote.name.isNotBlank()) {
          val newId = libraryDao.insertCollection(CollectionEntity(name = remote.name, createdAt = remote.updatedAtClient))
          remote.bookIds.forEachIndexed { idx, bid ->
            libraryDao.addBookToCollection(CollectionBookEntity(collectionId = newId, bookId = bid, sortOrder = idx))
          }
          count++
        }
      }
      count
    }

  private suspend fun syncBookmarks(uid: String): Int =
    withTimeout(TIMEOUT_MS) {
      val colRef = userRoot(uid).collection("bookmarks")
      val remoteDocs = colRef.get().await().documents.mapNotNull { it.toObject(RemoteBookmarkDto::class.java) }
      val localBms = libraryDao.getAllBookmarksOnce()
      val remoteKeys = remoteDocs.map { "${it.bookId}_${it.chapterIndex}_${it.pdfPage}" }.toSet()
      val localKeys = localBms.map { "${it.bookId}_${it.chapterIndex}_${it.pdfPage}" }.toSet()
      var count = 0

      for (bm in localBms) {
        val key = "${bm.bookId}_${bm.chapterIndex}_${bm.pdfPage}"
        if (key !in remoteKeys) {
          val docId = sanitizeDocId("bm_${bm.bookId}_${bm.chapterIndex}_${bm.pdfPage}")
          colRef.document(docId).set(
            mapOf(
              "bookId" to bm.bookId.take(160),
              "chapterIndex" to bm.chapterIndex.coerceAtLeast(0),
              "chapterTitle" to bm.chapterTitle.take(240),
              "scrollOffset" to bm.scrollOffset.coerceAtLeast(0),
              "pdfPage" to bm.pdfPage.coerceAtLeast(0),
              "snippet" to bm.snippet.take(1000),
              "updatedAtClient" to bm.createdAt,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
          count++
        }
      }
      for (remote in remoteDocs) {
        val key = "${remote.bookId}_${remote.chapterIndex}_${remote.pdfPage}"
        if (key !in localKeys) {
          libraryDao.insertBookmark(
            BookmarkEntity(
              bookId = remote.bookId,
              chapterIndex = remote.chapterIndex,
              chapterTitle = remote.chapterTitle,
              scrollOffset = remote.scrollOffset,
              pdfPage = remote.pdfPage,
              snippet = remote.snippet,
              createdAt = remote.updatedAtClient,
            ),
          )
          count++
        }
      }
      count
    }

  private suspend fun syncHighlights(uid: String): Int =
    withTimeout(TIMEOUT_MS) {
      val colRef = userRoot(uid).collection("highlights")
      val remoteDocs = colRef.get().await().documents.mapNotNull { it.toObject(RemoteHighlightDto::class.java) }
      val localHls = libraryDao.getAllHighlightsOnce()
      val remoteKeys = remoteDocs.map { "${it.bookId}_${it.chapterIndex}_${it.paragraphIndex}_${it.pdfPage}" }.toSet()
      val localKeys = localHls.map { "${it.bookId}_${it.chapterIndex}_${it.paragraphIndex}_${it.pdfPage}" }.toSet()
      var count = 0

      for (hl in localHls) {
        val key = "${hl.bookId}_${hl.chapterIndex}_${hl.paragraphIndex}_${hl.pdfPage}"
        if (key !in remoteKeys) {
          val docId = sanitizeDocId("hl_${hl.bookId}_${hl.chapterIndex}_${hl.paragraphIndex}_${hl.pdfPage}")
          colRef.document(docId).set(
            mapOf(
              "bookId" to hl.bookId.take(160),
              "chapterIndex" to hl.chapterIndex.coerceAtLeast(0),
              "paragraphIndex" to hl.paragraphIndex.coerceAtLeast(0),
              "pdfPage" to hl.pdfPage.coerceAtLeast(0),
              "selectedText" to hl.selectedText.take(2000).ifBlank { "Highlight" },
              "colorKey" to hl.colorKey.take(32).ifBlank { "amber" },
              "note" to hl.note.take(2000),
              "updatedAtClient" to hl.createdAt,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
          count++
        }
      }
      for (remote in remoteDocs) {
        val key = "${remote.bookId}_${remote.chapterIndex}_${remote.paragraphIndex}_${remote.pdfPage}"
        if (key !in localKeys) {
          libraryDao.insertHighlight(
            HighlightEntity(
              bookId = remote.bookId,
              chapterIndex = remote.chapterIndex,
              paragraphIndex = remote.paragraphIndex,
              pdfPage = remote.pdfPage,
              selectedText = remote.selectedText,
              colorKey = remote.colorKey,
              note = remote.note,
              createdAt = remote.updatedAtClient,
            ),
          )
          count++
        }
      }
      count
    }

  private suspend fun syncStudyMaterials(uid: String): Int =
    withTimeout(TIMEOUT_MS) {
      val colRef = userRoot(uid).collection("study_materials")
      val remoteDocs = colRef.get().await().documents.mapNotNull { it.toObject(RemoteStudyMaterialDto::class.java) }
      val remoteById = remoteDocs.associateBy { it.id }

      val localSummaries = libraryDao.getAllStudySummariesOnce()
      val localQuizzes = libraryDao.getAllStudyQuizzesOnce()
      val localFlashcards = libraryDao.getAllFlashcardsOnce()
      var count = 0

      // Summaries push/pull
      for (sum in localSummaries) {
        val docId = sanitizeDocId("sum_${sum.id}")
        val remote = remoteById[docId]
        if (remote == null) {
          val json =
            summaryPayloadAdapter.toJson(
              SyncSummaryPayloadJson(
                id = sum.id,
                chapterIndex = sum.chapterIndex,
                chapterTitle = sum.chapterTitle,
                depthLevel = sum.depthLevel,
                content = sum.content,
                keyTakeawaysJson = sum.keyTakeawaysJson,
                createdAt = sum.createdAt,
              ),
            )
          colRef.document(docId).set(
            mapOf(
              "bookId" to sum.bookId.take(160),
              "bookTitle" to sum.bookTitle.take(400),
              "materialType" to "SUMMARY",
              "level" to sum.depthLevel.take(48),
              "payloadJson" to json.take(64000),
              "updatedAtClient" to sum.createdAt,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
          count++
        }
      }
      for (remote in remoteDocs.filter { it.materialType == "SUMMARY" }) {
        val parsed = runCatching { summaryPayloadAdapter.fromJson(remote.payloadJson) }.getOrNull() ?: continue
        if (localSummaries.none { it.id == parsed.id }) {
          libraryDao.upsertStudySummary(
            StudySummaryEntity(
              id = parsed.id,
              bookId = remote.bookId,
              bookTitle = remote.bookTitle,
              chapterIndex = parsed.chapterIndex,
              chapterTitle = parsed.chapterTitle,
              depthLevel = parsed.depthLevel,
              content = parsed.content,
              keyTakeawaysJson = parsed.keyTakeawaysJson,
              createdAt = parsed.createdAt,
            ),
          )
          count++
        }
      }

      // Quizzes push/pull
      for (quiz in localQuizzes) {
        val docId = sanitizeDocId("quiz_${quiz.id}")
        val remote = remoteById[docId]
        val json =
          quizPayloadAdapter.toJson(
            SyncQuizPayloadJson(
              id = quiz.id,
              title = quiz.title,
              difficulty = quiz.difficulty,
              questionsJson = quiz.questionsJson,
              bestScore = quiz.bestScore,
              totalQuestions = quiz.totalQuestions,
              attempts = quiz.attempts,
              createdAt = quiz.createdAt,
            ),
          )
        if (remote == null) {
          colRef.document(docId).set(
            mapOf(
              "bookId" to quiz.bookId.take(160),
              "bookTitle" to quiz.bookTitle.take(400),
              "materialType" to "QUIZ",
              "level" to quiz.difficulty.take(48),
              "payloadJson" to json.take(64000),
              "updatedAtClient" to quiz.createdAt,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
          count++
        }
      }
      for (remote in remoteDocs.filter { it.materialType == "QUIZ" }) {
        val parsed = runCatching { quizPayloadAdapter.fromJson(remote.payloadJson) }.getOrNull() ?: continue
        val existing = localQuizzes.firstOrNull { it.id == parsed.id }
        if (existing == null || parsed.bestScore > existing.bestScore) {
          libraryDao.upsertStudyQuiz(
            StudyQuizEntity(
              id = parsed.id,
              bookId = remote.bookId,
              bookTitle = remote.bookTitle,
              title = parsed.title,
              difficulty = parsed.difficulty,
              questionsJson = parsed.questionsJson,
              bestScore = maxOf(existing?.bestScore ?: 0, parsed.bestScore),
              totalQuestions = parsed.totalQuestions,
              attempts = maxOf(existing?.attempts ?: 0, parsed.attempts),
              createdAt = parsed.createdAt,
            ),
          )
          count++
        }
      }

      // Flashcards grouped by bookId
      localFlashcards.groupBy { it.bookId }.forEach { (bookId, cards) ->
        val docId = sanitizeDocId("cards_$bookId")
        val remote = remoteById[docId]
        val latestLocalReview = cards.maxOfOrNull { maxOf(it.lastReviewedAt, it.nextReviewAt) } ?: 0L
        if (remote == null || remote.updatedAtClient < latestLocalReview) {
          val deckJson =
            flashcardDeckAdapter.toJson(
              SyncFlashcardDeckJson(
                cards =
                  cards.map { c ->
                    SyncFlashcardItemJson(
                      id = c.id,
                      front = c.front,
                      back = c.back,
                      chapterRef = c.chapterRef,
                      masteryState = c.masteryState,
                      repetitions = c.repetitions,
                      easeFactor = c.easeFactor,
                      intervalDays = c.intervalDays,
                      nextReviewAt = c.nextReviewAt,
                      lastReviewedAt = c.lastReviewedAt,
                    )
                  },
              ),
            )
          val payload =
            mapOf(
              "bookId" to bookId.take(160),
              "bookTitle" to (cards.firstOrNull()?.bookTitle ?: "Book").take(400),
              "materialType" to "FLASHCARD_SET",
              "level" to "SPACED_REP",
              "payloadJson" to deckJson.take(64000),
              "updatedAtClient" to latestLocalReview.coerceAtLeast(1L),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          if (remote == null) {
            colRef.document(docId).set(payload + ("createdAt" to FieldValue.serverTimestamp())).await()
          } else {
            colRef.document(docId).update(payload - "bookId" - "materialType").await()
          }
          count++
        }
      }
      for (remote in remoteDocs.filter { it.materialType == "FLASHCARD_SET" }) {
        val deck = runCatching { flashcardDeckAdapter.fromJson(remote.payloadJson) }.getOrNull() ?: continue
        val localForBook = localFlashcards.filter { it.bookId == remote.bookId }.associateBy { it.id }
        val toSave =
          deck.cards.mapNotNull { rc ->
            val lc = localForBook[rc.id]
            if (lc == null || rc.lastReviewedAt > lc.lastReviewedAt) {
              FlashcardEntity(
                id = rc.id,
                bookId = remote.bookId,
                bookTitle = remote.bookTitle,
                front = rc.front,
                back = rc.back,
                chapterRef = rc.chapterRef,
                masteryState = rc.masteryState,
                repetitions = rc.repetitions,
                easeFactor = rc.easeFactor,
                intervalDays = rc.intervalDays,
                nextReviewAt = rc.nextReviewAt,
                lastReviewedAt = rc.lastReviewedAt,
              )
            } else null
          }
        if (toSave.isNotEmpty()) {
          libraryDao.upsertFlashcards(toSave)
          count++
        }
      }

      count
    }
}
