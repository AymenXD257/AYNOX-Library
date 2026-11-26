package com.example.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.base.FirestoreEmulatorTestBase
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.BookmarkEntity
import com.example.data.local.CollectionBookEntity
import com.example.data.local.CollectionEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.StudySummaryEntity
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class FirestoreSyncRuleTest : FirestoreEmulatorTestBase() {

  private lateinit var db: AppDatabase
  private lateinit var prefs: PreferencesStore
  private lateinit var syncRepo: FirestoreSyncRepository

  @Before
  fun initDeps() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    prefs = PreferencesStore(context)
    syncRepo = FirestoreSyncRepository(firestore, auth, db.libraryDao(), prefs, NetworkModule.createMoshi())
  }

  @After
  fun closeDb() {
    db.close()
  }

  private fun isPortOpen(port: Int): Boolean =
    runCatching {
      Socket().use { socket ->
        socket.connect(InetSocketAddress("127.0.0.1", port), 150)
      }
      true
    }.getOrDefault(false)

  private fun requireEmulators() {
    assumeTrue(
      "Firebase Auth (9099) & Firestore (8085) emulators must be running for emulator rule tests",
      isPortOpen(8085) && isPortOpen(9099),
    )
  }

  @Test
  fun `owner can sync library, collections, bookmarks, highlights, and study materials via emulator`() {
    requireEmulators()
    runBlocking {
    val uid = signInTestUser("alice_sync_${System.currentTimeMillis()}@aynox.test")
    val dao = db.libraryDao()

    dao.upsertDownloadedBook(
      DownloadedBookEntity(
        bookId = "gutendex:1342",
        title = "Pride and Prejudice",
        authors = "Jane Austen",
        language = "en",
        providerId = "gutendex",
        providerName = "Project Gutenberg",
        tier = "FREE",
        format = "EPUB",
        localFilePath = "/tmp/1342.epub",
        coverUrl = "https://example.org/cover.jpg",
        fileSizeBytes = 102400L,
        downloadedAt = 1000L,
        lastReadAt = 2000L,
        currentChapterIndex = 3,
        progressPercent = 0.42f,
        isFavorite = true,
      ),
    )
    val colId = dao.insertCollection(CollectionEntity(name = "Classics", createdAt = 1000L))
    dao.addBookToCollection(CollectionBookEntity(colId, "gutendex:1342", 1000L))
    dao.insertBookmark(BookmarkEntity(bookId = "gutendex:1342", chapterIndex = 3, chapterTitle = "Ch 3", scrollOffset = 0, pdfPage = 0, snippet = "Snippet"))
    dao.insertHighlight(HighlightEntity(bookId = "gutendex:1342", chapterIndex = 3, paragraphIndex = 1, pdfPage = 0, selectedText = "Memorable quote", colorKey = "amber", note = "Note"))
    dao.upsertStudySummary(StudySummaryEntity(id = "s1", bookId = "gutendex:1342", bookTitle = "Pride and Prejudice", chapterIndex = 3, chapterTitle = "Ch 3", depthLevel = "SHORT", content = "Summary text"))

    val result = withTimeout(15_000L) { syncRepo.syncAll(isOnline = true) }
    assertTrue("Expected syncAll to succeed: ${result.exceptionOrNull()}", result.isSuccess)
    assertTrue((result.getOrNull() ?: 0) >= 5)

    val remoteBook =
      withTimeout(8_000L) {
        firestore.collection("users").document(uid).collection("library").document("gutendex:1342").get().await()
      }
    assertTrue(remoteBook.exists())
    assertEquals("Pride and Prejudice", remoteBook.getString("title"))
    }
  }

  @Test
  fun `cross-user read and write are rejected with PERMISSION_DENIED`() {
    requireEmulators()
    runBlocking {
    val aliceUid = signInTestUser("alice_iso_${System.currentTimeMillis()}@aynox.test")
    withTimeout(8_000L) {
      firestore.collection("users").document(aliceUid).collection("collections").document("private_shelf").set(
        mapOf(
          "name" to "Private",
          "bookIds" to listOf("b1"),
          "updatedAtClient" to 1000L,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
    }

    auth.signOut()
    signInTestUser("bob_iso_${System.currentTimeMillis()}@aynox.test")

    val readResult = runCatching {
      withTimeout(8_000L) {
        firestore.collection("users").document(aliceUid).collection("collections").document("private_shelf").get().await()
      }
    }
    assertTrue(readResult.isFailure)
    assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, readResult.exceptionOrNull()?.unwrapFirestoreException()?.code)
    }
  }

  @Test
  fun `unauthenticated sync returns failure cleanly without touching Firestore`() = runBlocking {
    auth.signOut()
    val res = withTimeout(5_000L) { syncRepo.syncAll(isOnline = true) }
    assertTrue(res.isFailure)
    assertEquals(SyncStatusBadge.SIGNED_OUT, syncRepo.syncState.value.status)
  }

  @Test
  fun `conflict resolution prefers newer client timestamp and higher progress on ties`() {
    assertTrue(FirestoreSyncRepository.shouldAcceptRemote(localUpdatedAt = 100L, remoteUpdatedAt = 200L, localProgress = 0.8f, remoteProgress = 0.2f))
    assertFalse(FirestoreSyncRepository.shouldAcceptRemote(localUpdatedAt = 300L, remoteUpdatedAt = 200L, localProgress = 0.2f, remoteProgress = 0.9f))
    assertTrue(FirestoreSyncRepository.shouldAcceptRemote(localUpdatedAt = 200L, remoteUpdatedAt = 200L, localProgress = 0.3f, remoteProgress = 0.6f))
  }
}
