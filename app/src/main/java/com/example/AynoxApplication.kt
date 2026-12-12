package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.pm.ApplicationInfo
import android.os.StrictMode
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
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
import com.example.data.local.OpdsServerConfig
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
import com.example.core.filter.IslamicContentFilter
import com.example.core.recommendation.RecommendationEngine
import com.example.core.search.QueryUnderstandingEngine
import com.example.core.search.SearchRanker
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class AppContainer(application: Application) {
  val appContext: Application = application
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  val moshi = NetworkModule.createMoshi()
  private val cachedOpdsConfig = AtomicReference<OpdsServerConfig?>(null)
  @Volatile private var okHttpClientCreated = false
  val okHttpClient by lazy {
    okHttpClientCreated = true
    NetworkModule.createOkHttpClient(
      cacheDir = application.cacheDir.resolve("http_cache"),
    )
  }
  val downloadOkHttpClient by lazy { NetworkModule.createDownloadOkHttpClient() }
  val imageOkHttpClient by lazy {
    NetworkModule.createImageOkHttpClient(
      opdsConfigProvider = { cachedOpdsConfig.get() },
    )
  }
  val connectivityObserver by lazy { NetworkConnectivityObserver(application) }
  val database by lazy { AppDatabase.create(application) }
  val libraryDao by lazy { database.libraryDao() }
  val preferencesStore by lazy { PreferencesStore(application) }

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

  val opdsProvider: OpdsPremiumProvider by lazy {
    OpdsPremiumProvider(
      client = okHttpClient,
      configProvider = {
        preferencesStore.getCurrentOpdsConfig().also { cachedOpdsConfig.set(it) }
      },
    )
  }

  val providers: List<BookProvider> by lazy {
    VerifiedSourceRegistry.createAllProviders(
      client = okHttpClient,
      moshi = moshi,
      opdsPremiumProvider = opdsProvider,
    )
  }

  @Volatile private var searchRepositoryCreated = false
  val searchRepository: BookSearchRepository by lazy {
    searchRepositoryCreated = true
    BookSearchRepository.lazy(
      providersSupplier = { providers },
      libraryDao = libraryDao,
      moshi = moshi,
      disabledProviderIdsProvider = { preferencesStore.getCurrentAppPreferences().disabledProviderIds },
    )
  }

  val activeDownloadsCountFlow = kotlinx.coroutines.flow.MutableStateFlow(0)

  val downloadRepository: DownloadRepository by lazy {
    DownloadRepository.lazy(
      context = application,
      client = downloadOkHttpClient,
      libraryDao = libraryDao,
      providersSupplier = { providers },
      scope = appScope,
      onActiveCountChanged = { count -> activeDownloadsCountFlow.value = count },
    )
  }
  val readerRepository: ReaderRepository by lazy { ReaderRepository(libraryDao) }
  val collectionsRepository: LibraryCollectionsRepository by lazy {
    LibraryCollectionsRepository(
      context = application,
      libraryDao = libraryDao,
      moshi = moshi,
      preferencesStore = preferencesStore,
      onClearNetworkAndImageCaches = { clearNetworkAndImageCaches() },
    )
  }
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
    appScope.launch(Dispatchers.IO) {
      preferencesStore.opdsConfig.collect { cfg ->
        cachedOpdsConfig.set(cfg)
      }
    }
    appScope.launch(Dispatchers.IO) {
      kotlinx.coroutines.delay(1_500L)
      val booksDir = application.filesDir.resolve("books")
      if (booksDir.exists()) {
        downloadRepository.pruneStaleTempFiles()
      }
    }
  }

  internal fun isLocalLlmInitialized(): Boolean = localLlmEngineCreated
  internal fun isSearchRepositoryInitialized(): Boolean = searchRepositoryCreated

  @coil.annotation.ExperimentalCoilApi
  fun clearNetworkAndImageCaches() {
    if (okHttpClientCreated) {
      runCatching { okHttpClient.cache?.evictAll() }
    }
    runCatching {
      val loader = Coil.imageLoader(appContext)
      loader.memoryCache?.clear()
      loader.diskCache?.clear()
    }
  }

  private val activeSearchCount = AtomicInteger(0)
  private val activeSearchState = MutableStateFlow(false)

  fun beginUserSearch() {
    if (activeSearchCount.incrementAndGet() > 0) {
      activeSearchState.value = true
    }
  }

  fun endUserSearch() {
    if (activeSearchCount.updateAndGet { (it - 1).coerceAtLeast(0) } == 0) {
      activeSearchState.value = false
    }
  }

  fun isUserSearchActive(): Boolean = activeSearchCount.get() > 0

  suspend fun awaitIfUserSearchActive(maxWaitMs: Long = 300L) {
    if (activeSearchCount.get() <= 0) return
    withTimeoutOrNull(maxWaitMs) {
      activeSearchState.first { !it }
    }
  }

  // In-memory store so Compose Navigation can look up full BookItem details by bookId
  private val selectedBooks = ConcurrentHashMap<String, BookItem>()

  fun rememberBook(book: BookItem) {
    if (selectedBooks.size > 1_200 && !selectedBooks.containsKey(book.id)) {
      val iterator = selectedBooks.keys.iterator()
      var removed = 0
      while (iterator.hasNext() && removed < 200) {
        iterator.next()
        iterator.remove()
        removed++
      }
    }
    selectedBooks[book.id] = book
  }

  fun rememberBooks(books: List<BookItem>) {
    books.forEach { selectedBooks[it.id] = it }
  }

  fun getBook(bookId: String): BookItem? = selectedBooks[bookId]

  suspend fun getBookOrCached(bookId: String): BookItem? {
    selectedBooks[bookId]?.let { return it }
    val cached =
      kotlinx.coroutines.withContext(Dispatchers.IO) {
        libraryDao.getCachedBook(bookId)
      } ?: return null
    val parsed =
      runCatching { moshi.adapter(BookItem::class.java).fromJson(cached.bookJson) }.getOrNull()
    if (parsed != null) {
      selectedBooks[bookId] = parsed
    }
    return parsed
  }

  fun getAllRememberedBooks(): List<BookItem> = selectedBooks.values.toList()
}

class AynoxApplication : Application(), ImageLoaderFactory {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    if (isDebuggable) {
      StrictMode.setVmPolicy(
        StrictMode.VmPolicy.Builder()
          .detectLeakedClosableObjects()
          .detectLeakedSqlLiteObjects()
          .penaltyLog()
          .build(),
      )
    }
    container = AppContainer(this)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun newImageLoader(): ImageLoader =
    ImageLoader.Builder(this)
      .components {
        add(SvgDecoder.Factory())
      }
      .okHttpClient {
        container.imageOkHttpClient
      }
      .fetcherDispatcher(Dispatchers.IO.limitedParallelism(6))
      .decoderDispatcher(Dispatchers.Default.limitedParallelism(3))
      .memoryCache {
        MemoryCache.Builder(this)
          .maxSizePercent(0.20)
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(cacheDir.resolve("coil_cover_cache"))
          .maxSizeBytes(48L * 1024L * 1024L)
          .build()
      }
      .respectCacheHeaders(false)
      .allowRgb565(true)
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
      IslamicContentFilter.clearCaches()
      RecommendationEngine.clearCaches()
      SearchRanker.clearCaches()
      QueryUnderstandingEngine.clearCaches()
      if (container.isSearchRepositoryInitialized()) {
        container.searchRepository.clearInMemoryCaches()
      }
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
    IslamicContentFilter.clearCaches()
    RecommendationEngine.clearCaches()
    SearchRanker.clearCaches()
    QueryUnderstandingEngine.clearCaches()
    if (container.isSearchRepositoryInitialized()) {
      container.searchRepository.clearInMemoryCaches()
    }
    if (container.isLocalLlmInitialized()) {
      container.appScope.launch {
        container.localLlmEngine.unloadIfIdle()
      }
    }
  }
}
