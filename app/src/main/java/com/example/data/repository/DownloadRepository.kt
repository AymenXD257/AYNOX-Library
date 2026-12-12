package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.NetworkModule
import com.example.core.network.executeCancellable
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.CachedBookEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.DownloadedBookFormatEntity
import com.example.data.local.LibraryDao
import com.example.data.provider.ArchiveMetadataResolver
import com.example.data.provider.BookProvider
import com.example.data.provider.OpdsPremiumProvider
import com.example.reader.EpubParser
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

@Immutable
sealed class DownloadStatus {
  data object Queued : DownloadStatus()
  data class Downloading(
    val bytesRead: Long,
    val totalBytes: Long,
    val progress: Float,
    val supportsResume: Boolean = false,
  ) : DownloadStatus()
  data class Paused(
    val bytesRead: Long,
    val totalBytes: Long,
    val progress: Float,
    val supportsResume: Boolean,
  ) : DownloadStatus()
  data class Completed(val localPath: String) : DownloadStatus()
  data class Failed(
    val message: String,
    val fallbackUrl: String? = null,
  ) : DownloadStatus()
  data object Cancelled : DownloadStatus()
}

sealed interface DeleteFormatResult {
  data class Deleted(
    val format: String,
    val remainingFormatsCount: Int,
  ) : DeleteFormatResult

  data class BlockedInReader(val format: String) : DeleteFormatResult

  data object NotFound : DeleteFormatResult
}

@Immutable
data class DownloadTaskInfo(
  val book: BookItem,
  val option: BookDownloadOption,
  val status: DownloadStatus,
)

class DownloadRepository private constructor(
  private val context: Context,
  private val client: OkHttpClient,
  private val libraryDao: LibraryDao,
  private val providersSupplier: () -> List<BookProvider>,
  private val scope: CoroutineScope,
  private val onActiveCountChanged: (Int) -> Unit = {},
) {
  constructor(
    context: Context,
    client: OkHttpClient,
    libraryDao: LibraryDao,
    providers: List<BookProvider>,
    scope: CoroutineScope,
  ) : this(context, client, libraryDao, { providers }, scope, {})

  private val resolvedProviders: List<BookProvider> by lazy { providersSupplier() }
  private val fallbackMoshi by lazy { NetworkModule.createMoshi() }
  private val bookAdapter by lazy { fallbackMoshi.adapter(BookItem::class.java) }

  private val booksDir: File
    get() = File(context.filesDir, "books").apply { if (!exists()) mkdirs() }

  private val coversDir: File
    get() = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }

  private data class OpenReaderHandle(
    val sessionId: String,
    val bookId: String,
    val format: String,
    val canonicalPath: String,
  )

  private val activeJobs = ConcurrentHashMap<String, Job>()
  private val pauseRequested = ConcurrentHashMap<String, Boolean>()
  private val _tasks = MutableStateFlow<Map<String, DownloadTaskInfo>>(emptyMap())
  val tasks: StateFlow<Map<String, DownloadTaskInfo>> = _tasks.asStateFlow()

  private val _formatTasks = MutableStateFlow<Map<String, DownloadTaskInfo>>(emptyMap())
  val formatTasks: StateFlow<Map<String, DownloadTaskInfo>> = _formatTasks.asStateFlow()

  private val openReaderSessions = ConcurrentHashMap<String, OpenReaderHandle>()
  private val _openReaderKeys = MutableStateFlow<Set<String>>(emptySet())
  val openReaderKeys: StateFlow<Set<String>> = _openReaderKeys.asStateFlow()
  @Volatile private var lastReportedActiveCount = -1

  val downloadedBooks: Flow<List<DownloadedBookEntity>> = libraryDao.observeDownloadedBooks()
  val downloadedFormats: Flow<List<DownloadedBookFormatEntity>> = libraryDao.observeAllDownloadedFormats()

  fun observeFormatsForBook(bookId: String): Flow<List<DownloadedBookFormatEntity>> =
    libraryDao.observeDownloadedFormatsForBook(bookId)

  suspend fun getFormatsForBook(bookId: String): List<DownloadedBookFormatEntity> =
    withContext(Dispatchers.IO) {
      val explicit = libraryDao.getDownloadedFormatsForBook(bookId)
      if (explicit.isNotEmpty()) {
        explicit
      } else {
        val legacy = libraryDao.getDownloadedBook(bookId)
        if (legacy != null && legacy.localFilePath.isNotBlank()) {
          listOf(legacy.toFormatEntity())
        } else {
          emptyList()
        }
      }
    }

  suspend fun isBookDownloaded(bookId: String): Boolean {
    val formats = libraryDao.getDownloadedFormatsForBook(bookId)
    if (formats.any { File(it.localFilePath).let { f -> f.exists() && f.length() > 0L } }) {
      return true
    }
    val existing = libraryDao.getDownloadedBook(bookId) ?: return false
    val file = File(existing.localFilePath)
    return file.exists() && file.length() > 0L
  }

  suspend fun isFormatDownloaded(bookId: String, format: String): Boolean {
    val normFormat = format.uppercase()
    val entry = libraryDao.getDownloadedFormat(bookId, normFormat)
    if (entry != null) {
      return File(entry.localFilePath).let { it.exists() && it.length() > 0L }
    }
    val legacy = libraryDao.getDownloadedBook(bookId) ?: return false
    return legacy.format.equals(normFormat, ignoreCase = true) &&
      File(legacy.localFilePath).let { it.exists() && it.length() > 0L }
  }

  fun registerOpenReaderFile(
    sessionId: String,
    bookId: String,
    format: String,
    filePath: String,
  ) {
    val normFormat = format.uppercase()
    val canonical = canonicalPathOrAbsolute(filePath)
    openReaderSessions[sessionId] =
      OpenReaderHandle(
        sessionId = sessionId,
        bookId = bookId,
        format = normFormat,
        canonicalPath = canonical,
      )
    publishOpenReaderKeys()
  }

  fun unregisterOpenReaderFile(sessionId: String) {
    if (openReaderSessions.remove(sessionId) != null) {
      publishOpenReaderKeys()
    }
  }

  fun isFormatOpenInReader(
    bookId: String,
    format: String,
    filePath: String? = null,
  ): Boolean {
    val normFormat = format.uppercase()
    val canonical = filePath?.takeIf { it.isNotBlank() }?.let(::canonicalPathOrAbsolute)
    return openReaderSessions.values.any { h ->
      (h.bookId == bookId && h.format == normFormat) ||
        (canonical != null && h.canonicalPath.isNotBlank() && h.canonicalPath == canonical)
    }
  }

  fun isFileOpenInReader(filePath: String): Boolean {
    if (filePath.isBlank()) return false
    val canonical = canonicalPathOrAbsolute(filePath)
    return openReaderSessions.values.any { h -> h.canonicalPath.isNotBlank() && h.canonicalPath == canonical }
  }

  fun isBookOpenInReader(
    bookId: String,
    filePaths: Collection<String> = emptyList(),
  ): Boolean {
    val canonicalPaths = filePaths.filter { it.isNotBlank() }.map(::canonicalPathOrAbsolute).toSet()
    return openReaderSessions.values.any { h ->
      h.bookId == bookId || (h.canonicalPath.isNotBlank() && h.canonicalPath in canonicalPaths)
    }
  }

  private fun publishOpenReaderKeys() {
    val next = buildSet {
      openReaderSessions.values.forEach { h ->
        add(formatTaskKey(h.bookId, h.format))
        if (h.canonicalPath.isNotBlank()) add(h.canonicalPath)
      }
    }
    _openReaderKeys.value = next
  }

  fun startDownload(
    book: BookItem,
    option: BookDownloadOption,
    isResume: Boolean = false,
  ) {
    val initialKey = formatTaskKey(book.id, option.format.name)
    val currentJob = activeJobs[initialKey]
    if (currentJob?.isActive == true) {
      return // Duplicate in-flight download prevention for the same book + format
    }
    pauseRequested[initialKey] = false

    val job =
      scope.launch(Dispatchers.IO) {
        var activeOption = option
        var activeKey = initialKey
        try {
          val normalizedUrl = normalizeUrl(option.url)
          if (!NetworkModule.isSafeHttpUrl(normalizedUrl)) {
            throw IllegalArgumentException("Unsupported or unsafe download URL.")
          }
          val initialFormatName = option.format.name.uppercase()
          val existingLegacyBook = libraryDao.getDownloadedBook(book.id)
          if (existingLegacyBook != null && existingLegacyBook.localFilePath.isNotBlank()) {
            // Backfill legacy primary format into downloaded_book_formats so adding a second format never orphans it
            if (libraryDao.getDownloadedFormat(book.id, existingLegacyBook.format.uppercase()) == null) {
              libraryDao.upsertDownloadedFormat(existingLegacyBook.toFormatEntity())
            }
          }

          val existingByFormat = libraryDao.getDownloadedFormat(book.id, initialFormatName)
          if (existingByFormat != null && File(existingByFormat.localFilePath).let { it.exists() && it.length() > 0L }) {
            val effectiveBook =
              enrichBookWithLocalCoverIfNeeded(
                book = book,
                file = File(existingByFormat.localFilePath),
                format = activeOption.format,
              )
            ensureDownloadedBookRowForFormat(effectiveBook, existingByFormat)
            updateTask(effectiveBook, activeOption, DownloadStatus.Completed(existingByFormat.localFilePath))
            return@launch
          }

          val existingFormatByUrl = libraryDao.getDownloadedFormatBySourceUrl(normalizedUrl)
          val existingBookByUrl =
            if (existingFormatByUrl == null) libraryDao.getDownloadedBookBySourceUrl(normalizedUrl) else null
          val reusableUrlPath = existingFormatByUrl?.localFilePath ?: existingBookByUrl?.localFilePath
          val reusableUrlFormat = existingFormatByUrl?.format ?: existingBookByUrl?.format
          val reusableUrlBookId = existingFormatByUrl?.bookId ?: existingBookByUrl?.bookId
          val reusableUrlHash = existingFormatByUrl?.fileHash ?: existingBookByUrl?.fileHash
          val reusableUrlDrm = existingFormatByUrl?.isDrmProtected ?: existingBookByUrl?.isDrmProtected ?: false
          if (reusableUrlPath != null &&
            reusableUrlFormat.equals(initialFormatName, ignoreCase = true) &&
            File(reusableUrlPath).let { it.exists() && it.length() > 0L }
          ) {
            if (reusableUrlBookId != book.id || existingByFormat == null) {
              registerReusedDownload(
                book = book,
                option = activeOption,
                reusedPath = reusableUrlPath,
                reusedHash = reusableUrlHash,
                reusedDrm = reusableUrlDrm,
                normalizedUrl = normalizedUrl,
              )
            }
            updateTask(book, activeOption, DownloadStatus.Completed(reusableUrlPath))
            return@launch
          }

          updateTask(book, activeOption, DownloadStatus.Queued)

          val provider = resolvedProviders.firstOrNull { it.descriptor.id == book.providerId }
          val providerResolved = provider?.resolveDownloadOption(book, option) ?: option
          val resolvedOption =
            if (provider == null && ArchiveMetadataResolver.isArchiveOrgUrl(option.url)) {
              val iaId =
                ArchiveMetadataResolver.extractArchiveIdentifier(option.url)
                  ?: ArchiveMetadataResolver.extractArchiveIdentifier(book.previewUrl.orEmpty())
              val baseHost = ArchiveMetadataResolver.extractBaseHost(option.url) ?: "https://archive.org"
              if (iaId != null) {
                ArchiveMetadataResolver.resolveArchiveOption(client, baseHost, iaId, option)
              } else {
                providerResolved
              }
            } else {
              providerResolved
            }
          activeOption = resolvedOption

          val resolvedNormalizedUrl = normalizeUrl(resolvedOption.url)
          val resolvedFormatName = resolvedOption.format.name.uppercase()
          if (resolvedNormalizedUrl != normalizedUrl) {
            val existingFmtResolved = libraryDao.getDownloadedFormatBySourceUrl(resolvedNormalizedUrl)
            val existingBookResolved =
              if (existingFmtResolved == null) libraryDao.getDownloadedBookBySourceUrl(resolvedNormalizedUrl) else null
            val resolvedPath = existingFmtResolved?.localFilePath ?: existingBookResolved?.localFilePath
            val resolvedFmt = existingFmtResolved?.format ?: existingBookResolved?.format
            val resolvedBookId = existingFmtResolved?.bookId ?: existingBookResolved?.bookId
            val resolvedHash = existingFmtResolved?.fileHash ?: existingBookResolved?.fileHash
            val resolvedDrm = existingFmtResolved?.isDrmProtected ?: existingBookResolved?.isDrmProtected ?: false
            if (resolvedPath != null &&
              resolvedFmt.equals(resolvedFormatName, ignoreCase = true) &&
              File(resolvedPath).let { it.exists() && it.length() > 0L }
            ) {
              if (resolvedBookId != book.id || libraryDao.getDownloadedFormat(book.id, resolvedFormatName) == null) {
                registerReusedDownload(
                  book = book,
                  option = resolvedOption,
                  reusedPath = resolvedPath,
                  reusedHash = resolvedHash,
                  reusedDrm = resolvedDrm,
                  normalizedUrl = resolvedNormalizedUrl,
                )
              }
              updateTask(book, resolvedOption, DownloadStatus.Completed(resolvedPath))
              return@launch
            }
          }

          val safeName = sanitizeFilename("${book.id}_${book.title}", resolvedOption.format.extension)
          val finalFile = File(booksDir, safeName)
          val partFile = File(booksDir, "$safeName.part")
          val metaFile = File(booksDir, "$safeName.part.meta")

          if (!isResume) {
            if (partFile.exists()) partFile.delete()
            if (metaFile.exists()) metaFile.delete()
          }

          try {
            val transferOutcome =
              executeStreamingTransfer(
                book = book,
                option = resolvedOption,
                provider = provider,
                partFile = partFile,
                metaFile = metaFile,
                attemptResume = isResume,
              )

            activeOption = transferOutcome.effectiveOption
            activeKey = formatTaskKey(book.id, activeOption.format.name)
            validateDownloadedFile(partFile, activeOption.format)

            val targetSafeName = sanitizeFilename("${book.id}_${book.title}", activeOption.format.extension)
            val targetFinalFile =
              if (targetSafeName == safeName) finalFile else File(booksDir, targetSafeName)
            if (targetFinalFile.exists()) targetFinalFile.delete()
            if (!partFile.renameTo(targetFinalFile)) {
              partFile.copyTo(targetFinalFile, overwrite = true)
              partFile.delete()
            }
            if (metaFile.exists()) metaFile.delete()

            val fileHash = sha256(targetFinalFile)
            val existingFmtByHash = libraryDao.getDownloadedFormatByHash(fileHash)
            val existingBookByHash =
              if (existingFmtByHash == null) libraryDao.getDownloadedBookByHash(fileHash) else null
            val hashReusePath = existingFmtByHash?.localFilePath ?: existingBookByHash?.localFilePath
            val hashReuseBookId = existingFmtByHash?.bookId ?: existingBookByHash?.bookId
            val hashReuseFormat = existingFmtByHash?.format ?: existingBookByHash?.format
            val effectiveFile =
              if (hashReusePath != null &&
                (hashReuseBookId != book.id || !hashReuseFormat.equals(activeOption.format.name, ignoreCase = true)) &&
                File(hashReusePath).let { it.exists() && it.length() > 0L }
              ) {
                if (hashReusePath != targetFinalFile.absolutePath) {
                  targetFinalFile.delete()
                }
                File(hashReusePath)
              } else {
                targetFinalFile
              }

            val now = System.currentTimeMillis()
            val normalizedSourceUrl = normalizeUrl(activeOption.url)
            val effectiveBook =
              enrichBookWithLocalCoverIfNeeded(
                book = book,
                file = effectiveFile,
                format = activeOption.format,
              )
            val formatEntity =
              DownloadedBookFormatEntity(
                bookId = effectiveBook.id,
                format = activeOption.format.name.uppercase(),
                localFilePath = effectiveFile.absolutePath,
                fileSizeBytes = effectiveFile.length(),
                fileHash = fileHash,
                sourceUrl = normalizedSourceUrl,
                downloadedAt = now,
                isRtl = effectiveBook.isRtlLanguage,
                isImported = false,
                isDrmProtected = effectiveBook.isDrmProtected,
              )
            libraryDao.upsertDownloadedFormat(formatEntity)
            upsertDownloadedBookPreservingProgress(
              book = effectiveBook,
              formatEntity = formatEntity,
            )
            // Also index metadata in cached_books so online catalog details remain intact even if all formats are deleted later.
            preserveBookCatalogMetadata(effectiveBook)
            updateTask(effectiveBook, activeOption, DownloadStatus.Completed(effectiveFile.absolutePath))
          } catch (c: CancellationException) {
            val wasPaused = pauseRequested[initialKey] == true || pauseRequested[activeKey] == true
            if (wasPaused) {
              val prev =
                (_formatTasks.value[initialKey]?.status as? DownloadStatus.Downloading)
                  ?: (_formatTasks.value[activeKey]?.status as? DownloadStatus.Downloading)
              if (prev != null && prev.supportsResume) {
                updateTask(
                  book,
                  activeOption,
                  DownloadStatus.Paused(
                    bytesRead = prev.bytesRead,
                    totalBytes = prev.totalBytes,
                    progress = prev.progress,
                    supportsResume = true,
                  ),
                )
              } else {
                cleanupPartAndMeta(book, activeOption)
                updateTask(book, activeOption, DownloadStatus.Cancelled)
              }
            } else {
              cleanupPartAndMeta(book, activeOption)
              updateTask(book, activeOption, DownloadStatus.Cancelled)
            }
            throw c
          } catch (t: Throwable) {
            cleanupPartAndMeta(book, activeOption)
            throw t
          }
        } catch (c: CancellationException) {
          throw c
        } catch (t: Throwable) {
          cleanupPartAndMeta(book, activeOption)
          val failure = NetworkErrorMapper.map(t, book.providerName)
          updateTask(
            book,
            activeOption,
            DownloadStatus.Failed(
              message = failure.userMessage,
              fallbackUrl = book.previewUrl ?: book.buyUrl,
            ),
          )
        } finally {
          pauseRequested.remove(initialKey)
          pauseRequested.remove(activeKey)
          activeJobs.remove(initialKey)
        }
      }

    activeJobs[initialKey] = job
  }

  private data class StreamingTransferOutcome(
    val effectiveOption: BookDownloadOption,
  )

  private suspend fun executeStreamingTransfer(
    book: BookItem,
    option: BookDownloadOption,
    provider: BookProvider?,
    partFile: File,
    metaFile: File,
    attemptResume: Boolean,
  ): StreamingTransferOutcome {
    var existingPartSize = if (attemptResume && partFile.exists()) partFile.length() else 0L
    var shouldRestartClean = false
    var currentOption = option
    val triedUrls = LinkedHashSet<String>()
    val fallbackQueue = ArrayDeque<BookDownloadOption>()
    var queriedArchiveFallbacks = false
    var restartedAfterRangeFailure = false
    var forcePlainGet = false

    while (true) {
      if (shouldRestartClean) {
        existingPartSize = 0L
        if (partFile.exists()) partFile.delete()
        if (metaFile.exists()) metaFile.delete()
        shouldRestartClean = false
      }
      triedUrls += currentOption.url
      if (!NetworkModule.isSafeHttpUrl(currentOption.url)) {
        throw IllegalArgumentException("Blocked unsafe download URL scheme.")
      }

      val reqBuilder =
        Request.Builder()
          .url(currentOption.url)
          .header("Accept", "application/pdf, application/epub+zip, application/octet-stream, */*;q=0.8")
          .get()

      val sentRangeHeader = existingPartSize > 0L && !forcePlainGet
      if (sentRangeHeader) {
        reqBuilder.header("Range", "bytes=$existingPartSize-")
        val validator = readResumeValidator(metaFile, currentOption.url)
        if (!validator.isNullOrBlank()) {
          reqBuilder.header("If-Range", validator)
        }
      }
      if (provider is OpdsPremiumProvider) {
        provider.buildAuthHeaders().forEach { (k, v) -> reqBuilder.header(k, v) }
      }

      val activeJob = coroutineContext[Job]
      val attemptOutcome =
        client.newCall(reqBuilder.build()).executeCancellable { res ->
          // HTTP 416 Range Not Satisfiable (or broken server rejecting Range on resume):
          // close response first and cleanly restart from byte 0 without Range once.
          if (sentRangeHeader && !restartedAfterRangeFailure && res.code in setOf(400, 416, 500, 501)) {
            return@executeCancellable TransferAttemptOutcome.RetryWithoutRange
          }

          if ((res.code == 404 || res.code == 401 || res.code == 403) &&
            (ArchiveMetadataResolver.isArchiveOrgUrl(currentOption.url) ||
              book.providerId == "internet_archive" ||
              ArchiveMetadataResolver.extractArchiveIdentifier(currentOption.url) != null)
          ) {
            // Return code and exit executeCancellable first so the CDN/upstream Response & socket
            // close immediately BEFORE fetching Internet Archive metadata fallback candidates.
            return@executeCancellable TransferAttemptOutcome.ArchiveFallbackFailure(res.code)
          }

          if (!res.isSuccessful) {
            throw NetworkErrorMapper.fromHttpCode(res.code, book.providerName)
          }

          val body = res.body ?: throw IllegalStateException("Empty response body")
          val contentType = res.header("Content-Type")?.lowercase().orEmpty()
          val dispositionName = extractDispositionFilename(res.header("Content-Disposition"))
          val effectiveOption = reconcileOptionFromHeaders(currentOption, contentType, dispositionName)

          val isPartial = res.code == 206 && sentRangeHeader
          val headerMismatch = isUnsupportedContentTypeForFormat(effectiveOption.format, contentType, dispositionName)
          if (headerMismatch) {
            if (isPartial && !restartedAfterRangeFailure) {
              return@executeCancellable TransferAttemptOutcome.RetryWithoutRange
            }
            throw IllegalStateException(
              "Server returned ${contentType.substringBefore(';').ifBlank { dispositionName ?: "unsupported payload" }} instead of a ${effectiveOption.format.label} file.",
            )
          }

          val contentRangeHeader = res.header("Content-Range")
          val acceptRanges = res.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
          val supportsResume = isPartial || acceptRanges || !contentRangeHeader.isNullOrBlank()
          val startOffset = if (isPartial) existingPartSize else 0L
          if (!isPartial && partFile.exists()) {
            partFile.delete()
          }

          saveResumeValidator(metaFile, currentOption.url, res)

          val totalFromContentRange = parseContentRangeTotal(contentRangeHeader)
          val contentLen = body.contentLength()
          val totalBytes =
            when {
              totalFromContentRange != null && totalFromContentRange > 0L -> totalFromContentRange
              contentLen > 0L -> startOffset + contentLen
              effectiveOption.fileSizeBytes != null && effectiveOption.fileSizeBytes > 0L -> effectiveOption.fileSizeBytes
              else -> -1L
            }

          var bytesRead = startOffset
          var lastEmitBytes = bytesRead
          var lastEmitAtMs = System.currentTimeMillis()
          var lastEmitProgress = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f) else -1f
          val buffer = ByteArray(16 * 1024)

          updateTask(
            book,
            effectiveOption,
            DownloadStatus.Downloading(
              bytesRead = bytesRead,
              totalBytes = totalBytes,
              progress = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f) else -1f,
              supportsResume = supportsResume,
            ),
          )

          var rangeBodyRejected = false
          body.byteStream().use { input ->
            val firstChunkLen =
              if (isPartial && !restartedAfterRangeFailure &&
                (effectiveOption.format == BookFormat.EPUB || effectiveOption.format == BookFormat.PDF)
              ) {
                val n = input.read(buffer)
                if (n > 0) {
                  val headCheck = String(buffer, 0, n.coerceAtMost(512), Charsets.ISO_8859_1)
                    .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
                    .lowercase()
                  if (headCheck.startsWith("<br") ||
                    headCheck.startsWith("<b>fatal error") ||
                    headCheck.startsWith("fatal error:") ||
                    headCheck.startsWith("<!doctype") ||
                    headCheck.startsWith("<html")
                  ) {
                    rangeBodyRejected = true
                    0
                  } else {
                    n
                  }
                } else {
                  0
                }
              } else {
                0
              }
            if (rangeBodyRejected) {
              return@executeCancellable TransferAttemptOutcome.RetryWithoutRange
            }
            FileOutputStream(partFile, isPartial).use { output ->
              if (firstChunkLen > 0) {
                output.write(buffer, 0, firstChunkLen)
                bytesRead += firstChunkLen
              }
              while (true) {
                activeJob?.ensureActive()
                val read = input.read(buffer)
                if (read == -1) break
                activeJob?.ensureActive()
                output.write(buffer, 0, read)
                bytesRead += read
                val now = System.currentTimeMillis()
                val progress = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f) else -1f
                val shouldEmit =
                  now - lastEmitAtMs >= 160L &&
                    (
                      bytesRead - lastEmitBytes >= 64 * 1024L ||
                        progress < 0f ||
                        kotlin.math.abs(progress - lastEmitProgress) >= 0.02f
                      )
                if (shouldEmit) {
                  lastEmitBytes = bytesRead
                  lastEmitAtMs = now
                  lastEmitProgress = progress
                  updateTask(
                    book,
                    effectiveOption,
                    DownloadStatus.Downloading(
                      bytesRead = bytesRead,
                      totalBytes = totalBytes,
                      progress = progress,
                      supportsResume = supportsResume,
                    ),
                  )
                }
              }
              output.flush()
            }
          }

          updateTask(
            book,
            effectiveOption,
            DownloadStatus.Downloading(
              bytesRead = bytesRead,
              totalBytes = totalBytes,
              progress = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f) else 1f,
              supportsResume = supportsResume,
            ),
          )
          TransferAttemptOutcome.Completed(effectiveOption)
        }

      when (attemptOutcome) {
        is TransferAttemptOutcome.Completed -> return StreamingTransferOutcome(attemptOutcome.effectiveOption)
        TransferAttemptOutcome.RetryWithoutRange -> {
          restartedAfterRangeFailure = true
          forcePlainGet = true
          shouldRestartClean = true
        }
        is TransferAttemptOutcome.ArchiveFallbackFailure -> {
          if (!queriedArchiveFallbacks) {
            queriedArchiveFallbacks = true
            val iaId =
              ArchiveMetadataResolver.extractArchiveIdentifier(currentOption.url)
                ?: ArchiveMetadataResolver.extractArchiveIdentifier(book.previewUrl.orEmpty())
                ?: book.id.takeIf { it.startsWith("ia_") }?.removePrefix("ia_")
            val baseHost = ArchiveMetadataResolver.extractBaseHost(currentOption.url) ?: "https://archive.org"
            if (!iaId.isNullOrBlank()) {
              val fallbacks =
                ArchiveMetadataResolver.fetchFallbackCandidatesAfterHttpFailure(
                  client = client,
                  baseHostUrl = baseHost,
                  identifier = iaId,
                  option = currentOption,
                  failedHttpCode = attemptOutcome.statusCode,
                )
              fallbacks.forEach { cand ->
                if (cand.url !in triedUrls && fallbackQueue.none { it.url == cand.url }) {
                  fallbackQueue.addLast(cand)
                }
              }
            }
          }
          if (fallbackQueue.isNotEmpty()) {
            currentOption = fallbackQueue.removeFirst()
            shouldRestartClean = existingPartSize > 0L
          } else {
            throw NetworkErrorMapper.fromHttpCode(attemptOutcome.statusCode, book.providerName)
          }
        }
      }
    }

    throw IllegalStateException("Download did not complete cleanly.")
  }

  private sealed interface TransferAttemptOutcome {
    data class Completed(val effectiveOption: BookDownloadOption) : TransferAttemptOutcome
    data object RetryWithoutRange : TransferAttemptOutcome
    data class ArchiveFallbackFailure(val statusCode: Int) : TransferAttemptOutcome
  }

  private fun readResumeValidator(metaFile: File, url: String): String? {
    if (!metaFile.exists()) return null
    return runCatching {
      val props = Properties()
      metaFile.inputStream().use { props.load(it) }
      if (props.getProperty("url") != normalizeUrl(url)) return null
      props.getProperty("etag")?.takeIf { it.isNotBlank() && !it.startsWith("W/") }
        ?: props.getProperty("lastModified")?.takeIf { it.isNotBlank() }
    }.getOrNull()
  }

  private fun saveResumeValidator(metaFile: File, url: String, response: Response) {
    runCatching {
      val props = Properties()
      props.setProperty("url", normalizeUrl(url))
      response.header("ETag")?.let { props.setProperty("etag", it) }
      response.header("Last-Modified")?.let { props.setProperty("lastModified", it) }
      FileOutputStream(metaFile).use { props.store(it, null) }
    }
  }

  fun pauseDownload(bookId: String) {
    activeJobs.keys
      .filter { it == bookId || it.startsWith("$bookId::") }
      .forEach { key ->
        pauseRequested[key] = true
        activeJobs.remove(key)?.cancel()
      }
  }

  fun pauseDownloadFormat(bookId: String, format: String) {
    val key = formatTaskKey(bookId, format)
    pauseRequested[key] = true
    activeJobs.remove(key)?.cancel()
  }

  fun resumeDownload(bookId: String) {
    val task =
      _tasks.value[bookId]
        ?: _formatTasks.value.entries.firstOrNull { it.key.startsWith("$bookId::") }?.value
        ?: return
    startDownload(task.book, task.option, isResume = true)
  }

  fun resumeDownloadFormat(bookId: String, format: String) {
    val task = _formatTasks.value[formatTaskKey(bookId, format)] ?: return
    startDownload(task.book, task.option, isResume = true)
  }

  fun cancelDownload(bookId: String) {
    val matchingJobKeys = activeJobs.keys.filter { it == bookId || it.startsWith("$bookId::") }
    if (matchingJobKeys.isNotEmpty()) {
      matchingJobKeys.forEach { key ->
        pauseRequested[key] = false
        activeJobs.remove(key)?.cancel()
      }
    } else {
      _formatTasks.value.entries
        .filter { it.key.startsWith("$bookId::") }
        .forEach { (_, task) ->
          cleanupPartAndMeta(task.book, task.option)
          updateTask(task.book, task.option, DownloadStatus.Cancelled)
        }
      _tasks.value[bookId]?.let {
        cleanupPartAndMeta(it.book, it.option)
        updateTask(it.book, it.option, DownloadStatus.Cancelled)
      }
    }
  }

  fun cancelDownloadFormat(bookId: String, format: String) {
    val key = formatTaskKey(bookId, format)
    pauseRequested[key] = false
    val job = activeJobs.remove(key)
    if (job != null) {
      job.cancel()
    } else {
      _formatTasks.value[key]?.let {
        cleanupPartAndMeta(it.book, it.option)
        updateTask(it.book, it.option, DownloadStatus.Cancelled)
      }
    }
  }

  fun retryDownload(bookId: String) {
    val task =
      _tasks.value[bookId]
        ?: _formatTasks.value.entries.firstOrNull { it.key.startsWith("$bookId::") }?.value
        ?: return
    startDownload(task.book, task.option, isResume = false)
  }

  fun retryDownloadFormat(bookId: String, format: String) {
    val task = _formatTasks.value[formatTaskKey(bookId, format)] ?: return
    startDownload(task.book, task.option, isResume = false)
  }

  fun dismissTask(bookId: String) {
    _tasks.update { it - bookId }
    _formatTasks.update { current -> current.filterKeys { !it.startsWith("$bookId::") } }
  }

  fun dismissFormatTask(bookId: String, format: String) {
    val key = formatTaskKey(bookId, format)
    _formatTasks.update { it - key }
    _tasks.update { current ->
      val existing = current[bookId]
      if (existing != null && existing.option.format.name.equals(format, ignoreCase = true)) {
        val replacement = _formatTasks.value.entries.firstOrNull { it.key.startsWith("$bookId::") }?.value
        if (replacement != null) current + (bookId to replacement) else current - bookId
      } else {
        current
      }
    }
  }

  suspend fun importLocalBook(uri: Uri): Result<DownloadedBookEntity> =
    withContext(Dispatchers.IO) {
      runCatching {
        val resolver = context.contentResolver
        var displayName = "Imported Book"
        resolver.query(uri, null, null, null, null)?.use { cursor ->
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0 && cursor.moveToFirst()) {
            displayName = cursor.getString(idx) ?: displayName
          }
        }
        val lower = displayName.lowercase()
        val mime = resolver.getType(uri)?.lowercase().orEmpty()
        val format =
          when {
            lower.endsWith(".epub") || mime.contains("epub") -> BookFormat.EPUB
            lower.endsWith(".pdf") || mime.contains("pdf") -> BookFormat.PDF
            lower.endsWith(".html") || lower.endsWith(".htm") || mime.contains("html") -> BookFormat.HTML
            else -> BookFormat.TXT
          }
        val bookId = "local_${System.currentTimeMillis()}"
        val destFile = File(booksDir, sanitizeFilename(bookId, format.extension))
        val coverFile = File(coversDir, "${bookId}_cover.jpg")
        try {
          resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output -> input.copyTo(output) }
          } ?: throw IllegalStateException("Unable to read selected file")

          validateDownloadedFile(destFile, format)

          val hash = sha256(destFile)
          val duplicate = libraryDao.getDownloadedBookByHash(hash)
          if (duplicate != null && File(duplicate.localFilePath).exists()) {
            throw IllegalStateException("Already in My Library as '${duplicate.title}'")
          }

          val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { "Imported Book" }
          var resolvedTitle = fallbackTitle
          var resolvedAuthor = "Local Device Import"
          var resolvedLang = if (BookItem.containsArabicScript(fallbackTitle)) "ar" else "en"
          var resolvedRtl = BookItem.containsArabicScript(fallbackTitle)
          var coverUriString: String? = null

          if (format == BookFormat.EPUB) {
            val meta = EpubParser.extractMetadataAndCover(destFile, coverFile)
            if (meta != null) {
              resolvedTitle = meta.title.ifBlank { fallbackTitle }
              resolvedAuthor = meta.author
              resolvedLang = meta.language
              resolvedRtl = meta.isRtl
              coverUriString = meta.coverPath?.let { Uri.fromFile(File(it)).toString() }
            }
          } else if (format == BookFormat.PDF) {
            coverUriString = renderPdfFirstPageCover(destFile, coverFile)?.let { Uri.fromFile(it).toString() }
          }

          val now = System.currentTimeMillis()
          val entity =
            DownloadedBookEntity(
              bookId = bookId,
              title = resolvedTitle,
              authors = resolvedAuthor,
              language = resolvedLang,
              providerId = "local_import",
              providerName = "Device File",
              tier = "FREE",
              format = format.name,
              localFilePath = destFile.absolutePath,
              coverUrl = coverUriString,
              fileSizeBytes = destFile.length(),
              downloadedAt = now,
              isRtl = resolvedRtl,
              isImported = true,
              fileHash = hash,
            )
          libraryDao.upsertDownloadedBook(entity)
          libraryDao.upsertDownloadedFormat(entity.toFormatEntity())
          entity
        } catch (t: Throwable) {
          runCatching { destFile.delete() }
          runCatching { coverFile.delete() }
          throw t
        }
      }
    }

  suspend fun exportBookToUri(book: DownloadedBookEntity, destUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val src = File(book.localFilePath)
        require(src.exists()) { "Downloaded book file missing from device storage." }
        context.contentResolver.openOutputStream(destUri)?.use { out ->
          src.inputStream().use { inp -> inp.copyTo(out) }
        } ?: throw IllegalStateException("Cannot write to destination URI")
        Unit
      }
    }

  suspend fun deleteDownloadedFormat(
    bookId: String,
    format: String,
  ): DeleteFormatResult =
    withContext(Dispatchers.IO) {
      val normFormat = format.uppercase()
      val existingFormats = libraryDao.getDownloadedFormatsForBook(bookId).toMutableList()
      val legacyBook = libraryDao.getDownloadedBook(bookId)

      // Backfill legacy row into downloaded_book_formats if not yet indexed there
      if (legacyBook != null &&
        legacyBook.localFilePath.isNotBlank() &&
        existingFormats.none { it.format.equals(legacyBook.format, ignoreCase = true) }
      ) {
        val backfilled = legacyBook.toFormatEntity()
        libraryDao.upsertDownloadedFormat(backfilled)
        existingFormats.add(backfilled)
      }

      val targetFormat =
        existingFormats.firstOrNull { it.format.equals(normFormat, ignoreCase = true) }
          ?: return@withContext DeleteFormatResult.NotFound

      if (isFormatOpenInReader(bookId, normFormat, targetFormat.localFilePath)) {
        return@withContext DeleteFormatResult.BlockedInReader(normFormat)
      }

      // Cancel any active/paused download for this exact format & clean partial files
      val key = formatTaskKey(bookId, normFormat)
      pauseRequested[key] = false
      activeJobs.remove(key)?.cancel()
      cleanupPartAndMetaForBookTitle(
        bookId = bookId,
        title = legacyBook?.title,
        formatExtension = BookFormat.entries.firstOrNull { it.name.equals(normFormat, true) }?.extension ?: normFormat.lowercase(),
      )
      dismissFormatTask(bookId, normFormat)

      // Preserve catalog metadata in cached_books (including download URLs if not already cached)
      if (legacyBook != null) {
        preserveCatalogMetadataFromLocalRecord(legacyBook, existingFormats)
      }

      // Delete only the requested format row
      libraryDao.deleteDownloadedFormat(bookId, normFormat)
      val remainingFormats = libraryDao.getDownloadedFormatsForBook(bookId)

      // Update or remove primary downloaded_books row without touching bookmarks, highlights, sessions, favorites, or collections
      if (remainingFormats.isNotEmpty()) {
        val promoted =
          remainingFormats.sortedWith(
            compareByDescending<DownloadedBookFormatEntity> { it.lastReadAt }
              .thenByDescending { it.downloadedAt },
          ).first()
        if (legacyBook == null || legacyBook.format.equals(normFormat, ignoreCase = true)) {
          val baseBook = legacyBook ?: buildPlaceholderDownloadedBook(bookId, promoted)
          libraryDao.upsertDownloadedBook(
            baseBook.copy(
              format = promoted.format,
              localFilePath = promoted.localFilePath,
              fileSizeBytes = promoted.fileSizeBytes,
              fileHash = promoted.fileHash,
              sourceUrl = promoted.sourceUrl,
              downloadedAt = promoted.downloadedAt,
              lastReadAt = promoted.lastReadAt,
              currentChapterIndex = promoted.currentChapterIndex,
              currentScrollOffset = promoted.currentScrollOffset,
              currentPdfPage = promoted.currentPdfPage,
              totalChaptersOrPages = promoted.totalChaptersOrPages,
              progressPercent = promoted.progressPercent,
              isRtl = promoted.isRtl,
              isImported = promoted.isImported,
              isDrmProtected = promoted.isDrmProtected,
            ),
          )
        }
      } else {
        libraryDao.deleteDownloadedBook(bookId)
      }

      // Reference-counted physical file deletion across both tables and active reader sessions
      deletePhysicalFileIfUnreferenced(targetFormat.localFilePath)

      // Clean up local cover file ONLY when zero formats remain and nothing else references it
      if (remainingFormats.isEmpty()) {
        legacyBook?.coverUrl?.takeIf { it.startsWith("file:") }?.let { uriStr ->
          val isFavorited = libraryDao.isFavorite(bookId)
          if (!isFavorited && libraryDao.countDownloadedBooksByCoverUrl(uriStr) == 0) {
            runCatching { File(uriStr.toUri().path.orEmpty()).delete() }
          }
        }
      }

      DeleteFormatResult.Deleted(
        format = normFormat,
        remainingFormatsCount = remainingFormats.size,
      )
    }

  suspend fun deleteDownloadedBook(book: DownloadedBookEntity): Boolean =
    withContext(Dispatchers.IO) {
      val formats = libraryDao.getDownloadedFormatsForBook(book.bookId)
      val allPaths =
        buildSet {
          if (book.localFilePath.isNotBlank()) add(book.localFilePath)
          formats.forEach { if (it.localFilePath.isNotBlank()) add(it.localFilePath) }
        }
      if (isBookOpenInReader(book.bookId, allPaths)) {
        return@withContext false
      }

      // Cancel all active format transfers for this book
      activeJobs.keys
        .filter { it == book.bookId || it.startsWith("${book.bookId}::") }
        .forEach { key ->
          pauseRequested[key] = false
          activeJobs.remove(key)?.cancel()
        }
      dismissTask(book.bookId)
      formats.forEach { fmt ->
        val ext = BookFormat.entries.firstOrNull { it.name.equals(fmt.format, true) }?.extension ?: fmt.format.lowercase()
        cleanupPartAndMetaForBookTitle(book.bookId, book.title, ext)
      }

      libraryDao.deleteAllFormatsForBook(book.bookId)
      libraryDao.deleteDownloadedBook(book.bookId)
      if (!libraryDao.isFavorite(book.bookId)) {
        libraryDao.removeBookFromAllCollections(book.bookId)
      }
      allPaths.forEach { path -> deletePhysicalFileIfUnreferenced(path) }
      book.coverUrl?.takeIf { it.startsWith("file:") }?.let { uriStr ->
        if (libraryDao.countDownloadedBooksByCoverUrl(uriStr) == 0) {
          runCatching { File(uriStr.toUri().path.orEmpty()).delete() }
        }
      }
      true
    }

  private suspend fun deletePhysicalFileIfUnreferenced(filePath: String) {
    if (filePath.isBlank()) return
    if (isFileOpenInReader(filePath)) return
    val remainingFormatRefs = libraryDao.countDownloadedFormatsByFilePath(filePath)
    val remainingBookRefs = libraryDao.countDownloadedBooksByFilePath(filePath)
    if (remainingFormatRefs == 0 && remainingBookRefs == 0) {
      runCatching {
        val f = File(filePath)
        if (f.exists()) f.delete()
      }
    }
  }

  private suspend fun preserveBookCatalogMetadata(book: BookItem) {
    runCatching {
      val existing = libraryDao.getCachedBook(book.id)
      val json = bookAdapter.toJson(book)
      val entry =
        CachedBookEntity(
          bookId = book.id,
          title = book.title,
          normalizedTitle = SearchTextNormalizer.normalize(book.title),
          authors = book.authors.joinToString(", "),
          normalizedAuthors = SearchTextNormalizer.normalize(book.authors.joinToString(" ")),
          subjects = book.subjects.joinToString(" | "),
          language = book.language,
          providerId = book.providerId,
          bookJson = json,
          cachedAt = System.currentTimeMillis(),
        )
      // Preserve richer existing cached entry if incoming BookItem lacks downloadOptions and existing has them
      if (existing != null && book.downloadOptions.isEmpty()) {
        libraryDao.upsertCachedBooks(listOf(existing.copy(cachedAt = System.currentTimeMillis())))
      } else {
        libraryDao.upsertCachedBooks(listOf(entry))
      }
    }
  }

  private suspend fun preserveCatalogMetadataFromLocalRecord(
    book: DownloadedBookEntity,
    knownFormats: List<DownloadedBookFormatEntity>,
  ) {
    runCatching {
      val existing = libraryDao.getCachedBook(book.bookId)
      if (existing != null) {
        libraryDao.upsertCachedBooks(listOf(existing.copy(cachedAt = System.currentTimeMillis())))
        return@runCatching
      }
      val reconstructedOptions =
        knownFormats.mapNotNull { fmt ->
          val url = fmt.sourceUrl?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
          val enumFormat =
            BookFormat.entries.firstOrNull { it.name.equals(fmt.format, true) } ?: return@mapNotNull null
          BookDownloadOption(
            format = enumFormat,
            url = url,
            mimeType = mimeTypeForFormat(enumFormat),
            label = enumFormat.label,
            fileSizeBytes = fmt.fileSizeBytes,
          )
        }
      val synthesizedBook =
        BookItem(
          id = book.bookId,
          providerId = book.providerId,
          providerName = book.providerName,
          tier = runCatching { ProviderTier.valueOf(book.tier) }.getOrDefault(ProviderTier.FREE),
          title = book.title,
          authors = book.authors.split(",").map { it.trim() }.filter { it.isNotEmpty() },
          subtitle = book.subtitle,
          publisher = book.publisher,
          isbn13 = book.isbn,
          description = book.description,
          subjects = book.subjects.split("|").map { it.trim() }.filter { it.isNotEmpty() },
          language = book.language,
          coverUrl = book.coverUrl,
          downloadOptions = reconstructedOptions,
          isFree = book.tier != ProviderTier.PREMIUM.name,
          isDrmProtected = book.isDrmProtected,
          fileSizeBytes = book.fileSizeBytes,
        )
      preserveBookCatalogMetadata(synthesizedBook)
    }
  }

  fun pruneStaleTempFilesAsync(maxAgeMs: Long = 7L * 24L * 60L * 60L * 1000L) {
    scope.launch(Dispatchers.IO) {
      pruneStaleTempFiles(maxAgeMs)
    }
  }

  suspend fun pruneStaleTempFiles(maxAgeMs: Long = 7L * 24L * 60L * 60L * 1000L): Int =
    withContext(Dispatchers.IO) {
      val dir = File(context.filesDir, "books")
      if (!dir.exists()) return@withContext 0
      val cutoff = System.currentTimeMillis() - maxAgeMs.coerceAtLeast(0L)
      val protectedPrefixes =
        (_tasks.value.values + _formatTasks.value.values)
          .filter {
            it.status is DownloadStatus.Downloading ||
              it.status is DownloadStatus.Queued ||
              it.status is DownloadStatus.Paused
          }
          .map { info -> sanitizeFilename("${info.book.id}_${info.book.title}", info.option.format.extension) }
          .toSet()

      var removed = 0
      dir.listFiles()?.forEach { file ->
        val name = file.name
        val isTemp = name.endsWith(".part") || name.endsWith(".part.meta")
        if (isTemp && file.lastModified() <= cutoff) {
          val baseName = name.removeSuffix(".part.meta").removeSuffix(".part")
          if (baseName !in protectedPrefixes && runCatching { file.delete() }.getOrDefault(false)) {
            removed++
          }
        }
      }
      removed
    }

  private fun renderPdfFirstPageCover(pdfFile: File, destFile: File): File? =
    runCatching {
      ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
          if (renderer.pageCount <= 0) return null
          renderer.openPage(0).use { page ->
            val targetW = 360
            val targetH = ((targetW.toFloat() / page.width) * page.height).toInt().coerceIn(360, 640)
            val bmp = createBitmap(targetW, targetH)
            try {
              bmp.eraseColor(android.graphics.Color.WHITE)
              page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              destFile.parentFile?.mkdirs()
              FileOutputStream(destFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
              }
              destFile
            } finally {
              if (!bmp.isRecycled) bmp.recycle()
            }
          }
        }
      }
    }.getOrNull()

  private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buf = ByteArray(16 * 1024)
    file.inputStream().use { inp ->
      while (true) {
        val r = inp.read(buf)
        if (r == -1) break
        digest.update(buf, 0, r)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }

  private suspend fun registerReusedDownload(
    book: BookItem,
    option: BookDownloadOption,
    reusedPath: String,
    reusedHash: String?,
    reusedDrm: Boolean,
    normalizedUrl: String,
  ) {
    val file = File(reusedPath)
    val effectiveBook = enrichBookWithLocalCoverIfNeeded(book, file, option.format)
    val formatEntity =
      DownloadedBookFormatEntity(
        bookId = effectiveBook.id,
        format = option.format.name.uppercase(),
        localFilePath = reusedPath,
        fileSizeBytes = file.length(),
        fileHash = reusedHash,
        sourceUrl = normalizedUrl,
        downloadedAt = System.currentTimeMillis(),
        isRtl = effectiveBook.isRtlLanguage,
        isImported = false,
        isDrmProtected = effectiveBook.isDrmProtected || reusedDrm,
      )
    libraryDao.upsertDownloadedFormat(formatEntity)
    upsertDownloadedBookPreservingProgress(book = effectiveBook, formatEntity = formatEntity)
    preserveBookCatalogMetadata(effectiveBook)
  }

  private suspend fun ensureDownloadedBookRowForFormat(
    book: BookItem,
    formatEntity: DownloadedBookFormatEntity,
  ) {
    val existing = libraryDao.getDownloadedBook(book.id)
    if (existing == null) {
      upsertDownloadedBookPreservingProgress(book = book, formatEntity = formatEntity)
    } else {
      val bestCover = choosePreservedDownloadedCover(existing.coverUrl, book.coverUrl)
      if (bestCover != existing.coverUrl) {
        libraryDao.upsertDownloadedBook(existing.copy(coverUrl = bestCover))
      }
    }
  }

  private suspend fun enrichBookWithLocalCoverIfNeeded(
    book: BookItem,
    file: File,
    format: BookFormat,
  ): BookItem {
    val normalizedIncoming =
      CoverUrlHelper.normalizeCoverUrl(book.coverUrl)?.takeIf { uri ->
        !uri.startsWith("file:") || localFileUriExists(uri)
      }
    if (normalizedIncoming != null) {
      return if (normalizedIncoming == book.coverUrl) book else book.copy(coverUrl = normalizedIncoming)
    }

    val existingDbCover =
      CoverUrlHelper.normalizeCoverUrl(libraryDao.getDownloadedBook(book.id)?.coverUrl)?.takeIf { uri ->
        !uri.startsWith("file:") || localFileUriExists(uri)
      }
    if (existingDbCover != null) {
      return book.copy(coverUrl = existingDbCover)
    }

    val extractedUri = extractLocalCoverIfSupported(book.id, file, format)
    return if (extractedUri != null) book.copy(coverUrl = extractedUri) else book
  }

  private suspend fun extractLocalCoverIfSupported(
    bookId: String,
    file: File,
    format: BookFormat,
  ): String? {
    if (format != BookFormat.EPUB && format != BookFormat.PDF) return null
    if (!file.exists() || file.length() <= 0L) return null
    val coverFile = File(coversDir, sanitizeFilename("${bookId}_cover", "jpg"))
    val savedFile: File? =
      when (format) {
        BookFormat.EPUB -> {
          val meta = EpubParser.extractMetadataAndCover(file, coverFile)
          meta?.coverPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
        }
        BookFormat.PDF -> {
          renderPdfFirstPageCover(file, coverFile)?.takeIf { it.exists() && it.length() > 0L }
        }
        else -> null
      }
    return savedFile?.let { Uri.fromFile(it).toString() }
  }

  private fun localFileUriExists(uriString: String): Boolean {
    val path = runCatching { uriString.toUri().path }.getOrNull().orEmpty()
    return path.isNotBlank() && File(path).let { it.exists() && it.length() > 0L }
  }

  private fun choosePreservedDownloadedCover(
    existingCover: String?,
    incomingCover: String?,
  ): String? {
    val existingValid =
      CoverUrlHelper.normalizeCoverUrl(existingCover)?.takeIf { uri ->
        !uri.startsWith("file:") || localFileUriExists(uri)
      }
    val incomingValid =
      CoverUrlHelper.normalizeCoverUrl(incomingCover)?.takeIf { uri ->
        !uri.startsWith("file:") || localFileUriExists(uri)
      }
    if (existingValid != null && existingValid.startsWith("file:")) {
      return existingValid
    }
    return CoverUrlHelper.selectBestCoverUrl(listOf(existingValid, incomingValid))
  }

  private suspend fun upsertDownloadedBookPreservingProgress(
    book: BookItem,
    formatEntity: DownloadedBookFormatEntity,
  ) {
    val existing = libraryDao.getDownloadedBook(book.id)
    val preservedCover = choosePreservedDownloadedCover(existing?.coverUrl, book.coverUrl)
    if (existing != null) {
      // Keep reading progress, favorite, status, and primary format intact when adding another format;
      // update primary format details only if missing or matching, and always backfill missing/better covers.
      val existingFileValid = existing.localFilePath.isNotBlank() && File(existing.localFilePath).exists()
      if (!existingFileValid || existing.format.equals(formatEntity.format, ignoreCase = true)) {
        libraryDao.upsertDownloadedBook(
          existing.copy(
            format = formatEntity.format,
            localFilePath = formatEntity.localFilePath,
            fileSizeBytes = formatEntity.fileSizeBytes,
            fileHash = formatEntity.fileHash,
            sourceUrl = formatEntity.sourceUrl,
            downloadedAt = formatEntity.downloadedAt,
            coverUrl = preservedCover,
            subtitle = book.subtitle ?: existing.subtitle,
            publisher = book.publisher ?: existing.publisher,
            description = book.description ?: existing.description,
            isDrmProtected = existing.isDrmProtected || formatEntity.isDrmProtected,
          ),
        )
      } else {
        val nextSubtitle = existing.subtitle ?: book.subtitle
        val nextPublisher = existing.publisher ?: book.publisher
        val nextDescription = existing.description ?: book.description
        val nextDrm = existing.isDrmProtected || formatEntity.isDrmProtected
        if (preservedCover != existing.coverUrl ||
          nextSubtitle != existing.subtitle ||
          nextPublisher != existing.publisher ||
          nextDescription != existing.description ||
          nextDrm != existing.isDrmProtected
        ) {
          libraryDao.upsertDownloadedBook(
            existing.copy(
              coverUrl = preservedCover,
              subtitle = nextSubtitle,
              publisher = nextPublisher,
              description = nextDescription,
              isDrmProtected = nextDrm,
            ),
          )
        }
      }
      return
    }

    libraryDao.upsertDownloadedBook(
      DownloadedBookEntity(
        bookId = book.id,
        title = book.title,
        authors = book.authors.joinToString(", "),
        language = book.language,
        providerId = book.providerId,
        providerName = book.providerName,
        tier = book.tier.name,
        format = formatEntity.format,
        localFilePath = formatEntity.localFilePath,
        coverUrl = preservedCover,
        fileSizeBytes = formatEntity.fileSizeBytes,
        downloadedAt = formatEntity.downloadedAt,
        isRtl = book.isRtlLanguage,
        subtitle = book.subtitle,
        publisher = book.publisher,
        isbn = book.isbn13 ?: book.isbn10,
        description = book.description,
        subjects = book.subjects.joinToString("|"),
        isImported = formatEntity.isImported,
        fileHash = formatEntity.fileHash,
        sourceUrl = formatEntity.sourceUrl,
        isDrmProtected = formatEntity.isDrmProtected,
      ),
    )
  }

  private fun buildPlaceholderDownloadedBook(
    bookId: String,
    format: DownloadedBookFormatEntity,
  ): DownloadedBookEntity =
    DownloadedBookEntity(
      bookId = bookId,
      title = bookId,
      authors = "",
      language = "en",
      providerId = "unknown",
      providerName = "AYNOX",
      tier = "FREE",
      format = format.format,
      localFilePath = format.localFilePath,
      coverUrl = null,
      fileSizeBytes = format.fileSizeBytes,
      downloadedAt = format.downloadedAt,
      lastReadAt = format.lastReadAt,
      currentChapterIndex = format.currentChapterIndex,
      currentScrollOffset = format.currentScrollOffset,
      currentPdfPage = format.currentPdfPage,
      totalChaptersOrPages = format.totalChaptersOrPages,
      progressPercent = format.progressPercent,
      isRtl = format.isRtl,
      isImported = format.isImported,
      fileHash = format.fileHash,
      sourceUrl = format.sourceUrl,
      isDrmProtected = format.isDrmProtected,
    )

  private fun DownloadedBookEntity.toFormatEntity(): DownloadedBookFormatEntity =
    DownloadedBookFormatEntity(
      bookId = bookId,
      format = format.uppercase(),
      localFilePath = localFilePath,
      fileSizeBytes = fileSizeBytes,
      fileHash = fileHash,
      sourceUrl = sourceUrl,
      downloadedAt = downloadedAt,
      lastReadAt = lastReadAt,
      currentChapterIndex = currentChapterIndex,
      currentScrollOffset = currentScrollOffset,
      currentPdfPage = currentPdfPage,
      totalChaptersOrPages = totalChaptersOrPages,
      progressPercent = progressPercent,
      isRtl = isRtl,
      isImported = isImported,
      isDrmProtected = isDrmProtected,
    )

  private fun updateTask(book: BookItem, option: BookDownloadOption, status: DownloadStatus) {
    val taskInfo = DownloadTaskInfo(book = book, option = option, status = status)
    val fKey = formatTaskKey(book.id, option.format.name)
    var activeCount = 0
    _formatTasks.update { current ->
      val next = current + (fKey to taskInfo)
      activeCount = next.values.count { it.status is DownloadStatus.Downloading || it.status is DownloadStatus.Queued }
      next
    }
    _tasks.update { current ->
      current + (book.id to taskInfo)
    }
    if (activeCount != lastReportedActiveCount) {
      lastReportedActiveCount = activeCount
      onActiveCountChanged(activeCount)
    }
  }

  private fun cleanupPartAndMeta(book: BookItem, option: BookDownloadOption) {
    cleanupPartAndMetaForBookTitle(book.id, book.title, option.format.extension)
  }

  private fun cleanupPartAndMetaForBookTitle(
    bookId: String,
    title: String?,
    formatExtension: String,
  ) {
    val safeTitle = title?.takeIf { it.isNotBlank() } ?: return
    val safeName = sanitizeFilename("${bookId}_$safeTitle", formatExtension)
    val part = File(booksDir, "$safeName.part")
    if (part.exists()) runCatching { part.delete() }
    val meta = File(booksDir, "$safeName.part.meta")
    if (meta.exists()) runCatching { meta.delete() }
  }

  private fun canonicalPathOrAbsolute(path: String): String =
    runCatching { File(path).canonicalPath }.getOrElse { File(path).absolutePath }

  private fun mimeTypeForFormat(format: BookFormat): String =
    when (format) {
      BookFormat.PDF -> "application/pdf"
      BookFormat.EPUB -> "application/epub+zip"
      BookFormat.HTML -> "text/html"
      BookFormat.TXT -> "text/plain"
      else -> "application/octet-stream"
    }

  companion object {
    fun formatTaskKey(bookId: String, format: String): String =
      "$bookId::${format.uppercase()}"

    fun lazy(
      context: Context,
      client: OkHttpClient,
      libraryDao: LibraryDao,
      providersSupplier: () -> List<BookProvider>,
      scope: CoroutineScope,
      onActiveCountChanged: (Int) -> Unit = {},
    ): DownloadRepository =
      DownloadRepository(
        context = context,
        client = client,
        libraryDao = libraryDao,
        providersSupplier = providersSupplier,
        scope = scope,
        onActiveCountChanged = onActiveCountChanged,
      )

    fun normalizeUrl(raw: String): String =
      raw.trim()
        .substringBefore('#')
        .replace(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
        .trimEnd('/')

    fun sanitizeFilename(base: String, extension: String): String {
      val clean =
        base
          .replace(Regex("[^a-zA-Z0-9._-]"), "_")
          .replace(Regex("_+"), "_")
          .trim('_')
          .take(64)
          .ifBlank { "aynox_book_${System.currentTimeMillis()}" }
      val ext = extension.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "bin" }
      return "$clean.$ext"
    }

    internal fun isNonBookPayloadContentType(contentTypeLower: String): Boolean {
      val mime = contentTypeLower.substringBefore(';').trim()
      return mime == "text/html" ||
        mime == "application/xhtml+xml" ||
        mime == "application/json" ||
        mime == "application/problem+json" ||
        mime == "text/xml" ||
        mime == "application/xml" ||
        "officedocument" in mime ||
        "msword" in mime ||
        "vnd.ms-" in mime ||
        "opendocument" in mime ||
        mime.startsWith("video/") ||
        mime.startsWith("audio/") ||
        mime.startsWith("image/")
    }

    internal fun isUnsupportedContentTypeForFormat(
      format: BookFormat,
      contentTypeLower: String,
      dispositionName: String? = null,
    ): Boolean {
      val mime = contentTypeLower.substringBefore(';').trim()
      val disp = dispositionName?.lowercase().orEmpty()
      val isBinaryMediaOrOffice =
        mime.startsWith("video/") ||
          mime.startsWith("audio/") ||
          mime.startsWith("image/") ||
          "officedocument" in mime ||
          "msword" in mime ||
          "vnd.ms-" in mime ||
          "opendocument" in mime ||
          listOf(".docx", ".doc", ".odt", ".pptx", ".ppt", ".xlsx", ".xls", ".mp4", ".mp3", ".webm", ".djvu", ".djv", ".exe", ".iso")
            .any { disp.endsWith(it) }
      if (isBinaryMediaOrOffice) return true

      return when (format) {
        BookFormat.PDF, BookFormat.EPUB ->
          mime == "text/html" ||
            mime == "application/xhtml+xml" ||
            mime == "application/json" ||
            mime == "application/problem+json" ||
            mime == "text/xml" ||
            mime == "application/xml"
        BookFormat.TXT ->
          mime == "text/html" ||
            mime == "application/xhtml+xml" ||
            mime == "application/json" ||
            mime == "application/problem+json" ||
            mime == "text/xml" ||
            mime == "application/xml" ||
            mime == "application/pdf" ||
            mime == "application/epub+zip" ||
            mime == "application/zip"
        BookFormat.HTML ->
          mime == "application/json" ||
            mime == "application/problem+json" ||
            mime == "text/xml" ||
            mime == "application/xml" ||
            mime == "application/pdf" ||
            mime == "application/epub+zip" ||
            mime == "application/zip"
        else -> false
      }
    }

    internal fun extractDispositionFilename(header: String?): String? {
      if (header.isNullOrBlank()) return null
      val utf8Match = Regex("""filename\*\s*=\s*UTF-8''([^;\r\n]+)""", RegexOption.IGNORE_CASE).find(header)
      if (utf8Match != null) {
        return runCatching { java.net.URLDecoder.decode(utf8Match.groupValues[1].trim(), "UTF-8") }.getOrNull()
      }
      val quoted = Regex("""filename\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE).find(header)
      if (quoted != null) return quoted.groupValues[1].trim()
      val plain = Regex("""filename\s*=\s*([^;\r\n]+)""", RegexOption.IGNORE_CASE).find(header)
      return plain?.groupValues?.getOrNull(1)?.trim()?.trim('"')
    }

    internal fun parseContentRangeTotal(contentRange: String?): Long? {
      if (contentRange.isNullOrBlank()) return null
      val totalPart = contentRange.substringAfter('/', "").trim()
      if (totalPart.isBlank() || totalPart == "*") return null
      return totalPart.toLongOrNull()?.takeIf { it > 0L }
    }

    internal fun reconcileOptionFromHeaders(
      option: BookDownloadOption,
      contentTypeLower: String,
      dispositionName: String?,
    ): BookDownloadOption {
      val cleanMime = contentTypeLower.substringBefore(';').trim()
      val lowerName = dispositionName?.lowercase().orEmpty()
      val detectedFormat =
        when {
          cleanMime.contains("application/pdf") || lowerName.endsWith(".pdf") -> BookFormat.PDF
          cleanMime.contains("application/epub+zip") || lowerName.endsWith(".epub") -> BookFormat.EPUB
          else -> null
        }
      val effectiveFormat =
        if (detectedFormat != null && detectedFormat != option.format && option.format != BookFormat.PDF && option.format != BookFormat.EPUB) {
          detectedFormat
        } else {
          option.format
        }
      val cleanFilename = dispositionName?.trim()?.takeIf { it.isNotBlank() }
      val updatedLabel =
        when {
          effectiveFormat != option.format ->
            if (cleanFilename != null) "$cleanFilename (${effectiveFormat.label})" else effectiveFormat.label
          cleanFilename != null && option.label.equals(option.format.label, ignoreCase = true) ->
            "$cleanFilename (${effectiveFormat.label})"
          else -> option.label
        }
      val updatedMime =
        if (cleanMime.isNotBlank() &&
          cleanMime != "application/octet-stream" &&
          cleanMime != "binary/octet-stream" &&
          (option.mimeType.isBlank() || option.mimeType == "application/octet-stream" || effectiveFormat != option.format)
        ) {
          cleanMime
        } else {
          option.mimeType
        }
      return if (effectiveFormat != option.format || updatedLabel != option.label || updatedMime != option.mimeType) {
        option.copy(format = effectiveFormat, mimeType = updatedMime, label = updatedLabel)
      } else {
        option
      }
    }

    internal fun validateDownloadedFile(file: File, format: BookFormat) {
      if (!file.exists() || file.length() < 16L) {
        file.delete()
        throw IllegalStateException("Downloaded file is empty or incomplete.")
      }
      val header = ByteArray(4096)
      val read = file.inputStream().use { it.read(header) }
      if (read < 4) {
        file.delete()
        throw IllegalStateException("Downloaded file header is invalid.")
      }
      val headText = String(header, 0, read, Charsets.UTF_8)
      val latinHead = String(header, 0, read, Charsets.ISO_8859_1)
      val trimmedLower = headText.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
      val lowerChunk = latinHead.lowercase()

      val isPdfMagic = latinHead.take(1024).contains("%PDF-")
      val isPkZip = header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
      val isMp4 = read >= 12 && header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() && header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
      val isRiff = read >= 12 && latinHead.startsWith("RIFF")
      val isOgg = latinHead.startsWith("OggS")
      val isFlac = latinHead.startsWith("fLaC")
      val isId3OrMp3 = latinHead.startsWith("ID3") || (header[0] == 0xFF.toByte() && (header[1].toInt() and 0xE0) == 0xE0)
      val isWebmOrMkv = header[0] == 0x1A.toByte() && header[1] == 0x45.toByte() && header[2] == 0xDF.toByte() && header[3] == 0xA3.toByte()
      val isDjvu = latinHead.startsWith("AT&TFORM")
      val isPng = header[0] == 0x89.toByte() && latinHead.drop(1).startsWith("PNG")
      val isJpeg = header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()
      val isGif = latinHead.startsWith("GIF87a") || latinHead.startsWith("GIF89a")
      val isMediaOrImageBinary =
        isMp4 || isRiff || isOgg || isFlac || isId3OrMp3 || isWebmOrMkv || isDjvu || isPng || isJpeg || isGif
      val hasNulByte = (0 until read).any { header[it] == 0.toByte() }

      val looksLikeHtml =
        trimmedLower.startsWith("<!doctype") ||
          trimmedLower.startsWith("<html") ||
          trimmedLower.startsWith("<head") ||
          trimmedLower.startsWith("<body") ||
          (trimmedLower.startsWith("<br") && "fatal error" in trimmedLower) ||
          (trimmedLower.startsWith("<b") && "fatal error" in trimmedLower)
      val looksLikeJson =
        trimmedLower.startsWith("{") ||
          (trimmedLower.startsWith("[") && ("\"error\"" in lowerChunk || "\"message\"" in lowerChunk || "\":" in lowerChunk))
      val looksLikeXml =
        trimmedLower.startsWith("<?xml") ||
          trimmedLower.startsWith("<feed") ||
          trimmedLower.startsWith("<rss") ||
          trimmedLower.startsWith("<oai-pmh") ||
          trimmedLower.startsWith("<error")
      val looksLikeWafOrErrorPage =
        "cf-browser-verification" in lowerChunk ||
          "just a moment..." in lowerChunk ||
          "attention required! | cloudflare" in lowerChunk ||
          "enable javascript and cookies to continue" in lowerChunk ||
          ("access denied" in lowerChunk && ("cloudflare" in lowerChunk || "403 forbidden" in lowerChunk || "akamai" in lowerChunk || "imperva" in lowerChunk)) ||
          "<b>fatal error</b>" in lowerChunk ||
          "fatal error:" in lowerChunk ||
          "<title>404 not found</title>" in lowerChunk ||
          "<title>403 forbidden</title>" in lowerChunk ||
          "sign in to continue" in lowerChunk ||
          "log in to continue" in lowerChunk ||
          ("<input" in lowerChunk && "type=\"password\"" in lowerChunk)

      when (format) {
        BookFormat.EPUB -> {
          if (looksLikeHtml || looksLikeJson || looksLikeXml || isMediaOrImageBinary || !isPkZip) {
            file.delete()
            throw IllegalStateException(
              when {
                looksLikeHtml -> "Server returned an HTML page instead of an EPUB book."
                isMediaOrImageBinary -> "Server returned media/image data instead of an EPUB book."
                else -> "Invalid EPUB archive (expected ZIP container)."
              },
            )
          }
          var entries = 0
          var hasEpubMarker = false
          var hasOfficeMarker = false
          val validZip =
            runCatching {
              ZipInputStream(file.inputStream().buffered()).use { zis ->
                while (true) {
                  val entry = zis.nextEntry ?: break
                  val name = entry.name.lowercase()
                  entries++
                  if (name == "mimetype" || name == "meta-inf/container.xml" || name.endsWith(".opf")) {
                    hasEpubMarker = true
                  }
                  if (name.startsWith("word/") || name.startsWith("xl/") || name.startsWith("ppt/") || name == "[content_types].xml") {
                    hasOfficeMarker = true
                  }
                  if (entries >= 12) break
                }
                entries >= 1
              }
            }.getOrDefault(false)
          if (!validZip) {
            file.delete()
            throw IllegalStateException("Downloaded EPUB archive is corrupted or truncated.")
          }
          if (hasOfficeMarker && !hasEpubMarker) {
            file.delete()
            throw IllegalStateException("Downloaded file is an Office/ZIP archive rather than an EPUB book.")
          }
        }
        BookFormat.PDF -> {
          if (looksLikeHtml || looksLikeJson || looksLikeXml || isMediaOrImageBinary || !isPdfMagic) {
            file.delete()
            throw IllegalStateException(
              if (looksLikeHtml) "Server returned an HTML page instead of a PDF file."
              else "Invalid PDF header received from server.",
            )
          }
        }
        BookFormat.TXT -> {
          if (looksLikeHtml || looksLikeJson || looksLikeXml || isPdfMagic || isPkZip || isMediaOrImageBinary || hasNulByte) {
            file.delete()
            throw IllegalStateException("Server returned binary or markup data instead of plain text.")
          }
        }
        BookFormat.HTML -> {
          val isXhtmlDocument = looksLikeXml && ("<html" in lowerChunk || "xhtml" in lowerChunk)
          val hasHtmlTags =
            looksLikeHtml ||
              "<html" in lowerChunk ||
              "<body" in lowerChunk ||
              "<article" in lowerChunk ||
              "<main" in lowerChunk ||
              "<p>" in lowerChunk ||
              "<p " in lowerChunk ||
              "<div" in lowerChunk ||
              "<h1" in lowerChunk ||
              "<section" in lowerChunk
          if (isPdfMagic || isPkZip || isMediaOrImageBinary || hasNulByte || looksLikeJson ||
            (looksLikeXml && !isXhtmlDocument) || looksLikeWafOrErrorPage || !hasHtmlTags
          ) {
            file.delete()
            throw IllegalStateException(
              when {
                isPdfMagic || isPkZip || isMediaOrImageBinary || hasNulByte ->
                  "Server returned a binary or archive file instead of an HTML book."
                looksLikeWafOrErrorPage ->
                  "Server returned a login, challenge, or error page instead of readable HTML."
                looksLikeJson || (looksLikeXml && !isXhtmlDocument) ->
                  "Server returned API XML/JSON data instead of readable HTML."
                else ->
                  "Response did not contain valid HTML book content."
              },
            )
          }
        }
        else -> Unit
      }
    }
  }
}
