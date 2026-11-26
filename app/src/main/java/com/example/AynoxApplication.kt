package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.core.ai.AiUsageManager
import com.example.core.ai.local.LocalAiAssistantClient
import com.example.core.ai.local.LocalLlmEngine
import com.example.core.ai.local.LocalModelDownloadManager
import com.example.core.model.BookItem
import com.example.core.network.NetworkConnectivityObserver
import com.example.core.network.NetworkModule
import com.example.core.translation.MlKitTranslationManager
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesStore
import com.example.data.provider.BookProvider
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.remote.GoogleAuthManager
import com.example.data.repository.AiAssistantRepository
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.DownloadRepository
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.LibraryCollectionsRepository
import com.example.data.repository.ReaderRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
  val appContext: Application = application
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  val moshi = NetworkModule.createMoshi()
  val okHttpClient =
    NetworkModule.createOkHttpClient(
      cacheDir = application.cacheDir.resolve("http_cache"),
    )
  val downloadOkHttpClient = NetworkModule.createDownloadOkHttpClient()
  val connectivityObserver = NetworkConnectivityObserver(application)
  val database = AppDatabase.create(application)
  val libraryDao = database.libraryDao()
  val preferencesStore = PreferencesStore(application)

  val firebaseAuth: FirebaseAuth by lazy { Firebase.auth }
  val firestore: FirebaseFirestore by lazy {
    FirebaseFirestore.getInstance(application.getString(R.string.firestore_database_id))
  }
  val googleAuthManager: GoogleAuthManager by lazy {
    GoogleAuthManager(application, firebaseAuth)
  }
  val firestoreSyncRepository: FirestoreSyncRepository by lazy {
    FirestoreSyncRepository(firestore, firebaseAuth, libraryDao, preferencesStore, moshi)
  }

  val aiUsageManager: AiUsageManager by lazy { AiUsageManager(libraryDao) }
  val mlKitTranslationManager: MlKitTranslationManager by lazy { MlKitTranslationManager() }

  val opdsProvider =
    OpdsPremiumProvider(
      client = okHttpClient,
      configProvider = { preferencesStore.getCurrentOpdsConfig() },
    )

  val providers: List<BookProvider> =
    VerifiedSourceRegistry.createAllProviders(
      client = okHttpClient,
      moshi = moshi,
      opdsPremiumProvider = opdsProvider,
    )

  val searchRepository =
    BookSearchRepository(
      providers = providers,
      libraryDao = libraryDao,
      moshi = moshi,
      disabledProviderIdsProvider = { preferencesStore.getCurrentAppPreferences().disabledProviderIds },
    )
  val downloadRepository =
    DownloadRepository(
      context = application,
      client = downloadOkHttpClient,
      libraryDao = libraryDao,
      providers = providers,
      scope = appScope,
    )
  val readerRepository: ReaderRepository by lazy { ReaderRepository(libraryDao) }
  val collectionsRepository = LibraryCollectionsRepository(application, libraryDao, moshi, preferencesStore)
  val localModelDownloadManager: LocalModelDownloadManager by lazy {
    LocalModelDownloadManager(
      context = application,
      client = downloadOkHttpClient,
      libraryDao = libraryDao,
      preferencesStore = preferencesStore,
      scope = appScope,
    )
  }

  @Volatile private var localLlmEngineCreated = false
  val localLlmEngine: LocalLlmEngine by lazy {
    localLlmEngineCreated = true
    LocalLlmEngine(application)
  }
  val localAiAssistantClient: LocalAiAssistantClient by lazy {
    LocalAiAssistantClient(localModelDownloadManager, localLlmEngine)
  }

  val aiAssistantRepository: AiAssistantRepository by lazy {
    AiAssistantRepository(
      aiClient = localAiAssistantClient,
      searchRepository = searchRepository,
      moshi = moshi,
      libraryDao = libraryDao,
      usageManager = aiUsageManager,
    )
  }

  init {
    downloadRepository.pruneStaleTempFilesAsync()
  }

  internal fun isLocalLlmInitialized(): Boolean = localLlmEngineCreated

  // In-memory store so Compose Navigation can look up full BookItem details by bookId
  private val selectedBooks = ConcurrentHashMap<String, BookItem>()

  fun rememberBook(book: BookItem) {
    selectedBooks[book.id] = book
  }

  fun rememberBooks(books: List<BookItem>) {
    books.forEach { selectedBooks[it.id] = it }
  }

  fun getBook(bookId: String): BookItem? = selectedBooks[bookId]

  fun getAllRememberedBooks(): List<BookItem> = selectedBooks.values.toList()
}

class AynoxApplication : Application(), ImageLoaderFactory {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }

  override fun newImageLoader(): ImageLoader =
    ImageLoader.Builder(this)
      .okHttpClient(container.okHttpClient)
      .memoryCache {
        MemoryCache.Builder(this)
          .maxSizePercent(0.15)
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(cacheDir.resolve("coil_cover_cache"))
          .maxSizeBytes(24L * 1024L * 1024L)
          .build()
      }
      .crossfade(false)
      .build()
  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (!::container.isInitialized) return
    @Suppress("DEPRECATION")
    val isModerateOrBackground =
      level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
        level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
    if (isModerateOrBackground) {
      container.searchRepository.clearInMemoryCaches()
    }
    @Suppress("DEPRECATION")
    if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL && container.isLocalLlmInitialized()) {
      container.appScope.launch {
        container.localLlmEngine.unloadIfIdle()
      }
    }
  }

  override fun onLowMemory() {
    super.onLowMemory()
    if (!::container.isInitialized) return
    container.searchRepository.clearInMemoryCaches()
    if (container.isLocalLlmInitialized()) {
      container.appScope.launch {
        container.localLlmEngine.unloadIfIdle()
      }
    }
  }
}
