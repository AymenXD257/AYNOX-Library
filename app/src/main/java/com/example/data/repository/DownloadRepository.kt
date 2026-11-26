package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.NetworkModule
import com.example.data.local.DownloadedBookEntity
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

data class DownloadTaskInfo(
  val book: BookItem,
  val option: BookDownloadOption,
  val status: DownloadStatus,
)

class DownloadRepository(
  private val context: Context,
  private val client: OkHttpClient,
  private val libraryDao: LibraryDao,
  private val providers: List<BookProvider>,
  private val scope: CoroutineScope,
) {
  private val booksDir: File
    get() = File(context.filesDir, "books").apply { if (!exists()) mkdirs() }

  private val coversDir: File
    get() = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }

  private val activeJobs = ConcurrentHashMap<String, Job>()
  private val pauseRequested = ConcurrentHashMap<String, Boolean>()
  private val _tasks = MutableStateFlow<Map<String, DownloadTaskInfo>>(emptyMap())
  val tasks: StateFlow<Map<String, DownloadTaskInfo>> = _tasks.asStateFlow()

  val downloadedBooks: Flow<List<DownloadedBookEntity>> = libraryDao.observeDownloadedBooks()

  suspend fun isBookDownloaded(bookId: String): Boolean {
    val existing = libraryDao.getDownloadedBook(bookId) ?: return false
    val file = File(existing.localFilePath)
    return file.exists() && file.length() > 0L
  }

  fun startDownload(
    book: BookItem,
    option: BookDownloadOption,
    isResume: Boolean = false,
  ) {
    val currentJob = activeJobs[book.id]
    if (currentJob?.isActive == true) {
      return // Duplicate in-flight download prevention
    }
    pauseRequested[book.id] = false

    val job =
      scope.launch(Dispatchers.IO) {
        var activeOption = option
        try {
          val normalizedUrl = normalizeUrl(option.url)
          if (!NetworkModule.isSafeHttpUrl(normalizedUrl)) {
            throw IllegalArgumentException("Unsupported or unsafe download URL.")
          }
          val existingById = libraryDao.getDownloadedBook(book.id)
          if (existingById != null && File(existingById.localFilePath).let { it.exists() && it.length() > 0L }) {
            updateTask(book, activeOption, DownloadStatus.Completed(existingById.localFilePath))
            return@launch
          }
          val existingByUrl = libraryDao.getDownloadedBookBySourceUrl(normalizedUrl)
          if (existingByUrl != null && File(existingByUrl.localFilePath).let { it.exists() && it.length() > 0L }) {
            if (existingByUrl.bookId != book.id) {
              registerReusedDownload(book, activeOption, existingByUrl, normalizedUrl)
            }
            updateTask(book, activeOption, DownloadStatus.Completed(existingByUrl.localFilePath))
            return@launch
          }

          updateTask(book, activeOption, DownloadStatus.Queued)

          val provider = providers.firstOrNull { it.descriptor.id == book.providerId }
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
          val existingByResolvedUrl =
            if (resolvedNormalizedUrl != normalizedUrl) {
              libraryDao.getDownloadedBookBySourceUrl(resolvedNormalizedUrl)
            } else null
          if (existingByResolvedUrl != null && File(existingByResolvedUrl.localFilePath).let { it.exists() && it.length() > 0L }) {
            if (existingByResolvedUrl.bookId != book.id) {
              registerReusedDownload(book, resolvedOption, existingByResolvedUrl, resolvedNormalizedUrl)
            }
            updateTask(book, resolvedOption, DownloadStatus.Completed(existingByResolvedUrl.localFilePath))
            return@launch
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
            val existingByHash = libraryDao.getDownloadedBookByHash(fileHash)
            val effectiveFile =
              if (existingByHash != null &&
                existingByHash.bookId != book.id &&
                File(existingByHash.localFilePath).let { it.exists() && it.length() > 0L }
              ) {
                targetFinalFile.delete()
                File(existingByHash.localFilePath)
              } else {
                targetFinalFile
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
                format = activeOption.format.name,
                localFilePath = effectiveFile.absolutePath,
                coverUrl = book.coverUrl,
                fileSizeBytes = effectiveFile.length(),
                downloadedAt = System.currentTimeMillis(),
                isRtl = book.isRtlLanguage,
                subtitle = book.subtitle,
                publisher = book.publisher,
                isbn = book.isbn13 ?: book.isbn10,
                description = book.description,
                subjects = book.subjects.joinToString("|"),
                isImported = false,
                fileHash = fileHash,
                sourceUrl = normalizeUrl(activeOption.url),
                isDrmProtected = book.isDrmProtected,
              ),
            )
            updateTask(book, activeOption, DownloadStatus.Completed(effectiveFile.absolutePath))
          } catch (c: CancellationException) {
            val wasPaused = pauseRequested[book.id] == true
            if (wasPaused) {
              val prev = _tasks.value[book.id]?.status as? DownloadStatus.Downloading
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
          pauseRequested.remove(book.id)
          activeJobs.remove(book.id)
        }
      }

    activeJobs[book.id] = job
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
    var restartedAfter416 = false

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

      if (existingPartSize > 0L) {
        reqBuilder.header("Range", "bytes=$existingPartSize-")
        val validator = readResumeValidator(metaFile, currentOption.url)
        if (!validator.isNullOrBlank()) {
          reqBuilder.header("If-Range", validator)
        }
      }
      if (provider is OpdsPremiumProvider) {
        provider.buildAuthHeaders().forEach { (k, v) -> reqBuilder.header(k, v) }
      }

      var retryNextOption = false
      client.newCall(reqBuilder.build()).execute().use { res ->
        // HTTP 416 Range Not Satisfiable (stale partial length or upstream file size changed):
        // cleanly restart from byte 0 once instead of failing permanently.
        if (res.code == 416 && existingPartSize > 0L && !restartedAfter416) {
          restartedAfter416 = true
          shouldRestartClean = true
          retryNextOption = true
          return@use
        }

        if ((res.code == 404 || res.code == 401 || res.code == 403) &&
          (ArchiveMetadataResolver.isArchiveOrgUrl(currentOption.url) ||
            book.providerId == "internet_archive" ||
            ArchiveMetadataResolver.extractArchiveIdentifier(currentOption.url) != null)
        ) {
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
                  failedHttpCode = res.code,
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
            retryNextOption = true
            return@use
          }
        }

        if (!res.isSuccessful) {
          throw NetworkErrorMapper.fromHttpCode(res.code, book.providerName)
        }

        val body = res.body ?: throw IllegalStateException("Empty response body")
        val contentType = res.header("Content-Type")?.lowercase().orEmpty()
        val dispositionName = extractDispositionFilename(res.header("Content-Disposition"))
        val effectiveOption = reconcileOptionFromHeaders(currentOption, contentType, dispositionName)

        val expectsBinaryBook =
          effectiveOption.format == BookFormat.EPUB || effectiveOption.format == BookFormat.PDF
        if (expectsBinaryBook && isNonBookPayloadContentType(contentType)) {
          throw IllegalStateException(
            "Server returned ${contentType.substringBefore(';')} instead of a ${effectiveOption.format.label} file.",
          )
        }

        val isPartial = res.code == 206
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

        body.byteStream().use { input ->
          FileOutputStream(partFile, isPartial).use { output ->
            while (true) {
              coroutineContext.ensureActive()
              val read = input.read(buffer)
              if (read == -1) break
              coroutineContext.ensureActive()
              output.write(buffer, 0, read)
              bytesRead += read
              val now = System.currentTimeMillis()
              if (bytesRead - lastEmitBytes >= 32 * 1024L || now - lastEmitAtMs >= 100L) {
                lastEmitBytes = bytesRead
                lastEmitAtMs = now
                val progress = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f) else -1f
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
        return StreamingTransferOutcome(effectiveOption)
      }
      if (!retryNextOption) break
    }

    throw IllegalStateException("Download did not complete cleanly.")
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
    pauseRequested[bookId] = true
    activeJobs[bookId]?.cancel()
    activeJobs.remove(bookId)
  }

  fun resumeDownload(bookId: String) {
    val task = _tasks.value[bookId] ?: return
    startDownload(task.book, task.option, isResume = true)
  }

  fun cancelDownload(bookId: String) {
    pauseRequested[bookId] = false
    val job = activeJobs.remove(bookId)
    if (job != null) {
      job.cancel()
    } else {
      _tasks.value[bookId]?.let {
        cleanupPartAndMeta(it.book, it.option)
        updateTask(it.book, it.option, DownloadStatus.Cancelled)
      }
    }
  }

  fun retryDownload(bookId: String) {
    val task = _tasks.value[bookId] ?: return
    startDownload(task.book, task.option, isResume = false)
  }

  fun dismissTask(bookId: String) {
    _tasks.update { it - bookId }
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
              downloadedAt = System.currentTimeMillis(),
              isRtl = resolvedRtl,
              isImported = true,
              fileHash = hash,
            )
          libraryDao.upsertDownloadedBook(entity)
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

  suspend fun deleteDownloadedBook(book: DownloadedBookEntity) =
    withContext(Dispatchers.IO) {
      libraryDao.deleteDownloadedBook(book.bookId)
      if (!libraryDao.isFavorite(book.bookId)) {
        libraryDao.removeBookFromAllCollections(book.bookId)
      }
      if (libraryDao.countDownloadedBooksByFilePath(book.localFilePath) == 0) {
        runCatching { File(book.localFilePath).delete() }
      }
      book.coverUrl?.takeIf { it.startsWith("file:") }?.let { uriStr ->
        if (libraryDao.countDownloadedBooksByCoverUrl(uriStr) == 0) {
          runCatching { File(uriStr.toUri().path.orEmpty()).delete() }
        }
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
        _tasks.value
          .filterValues {
            it.status is DownloadStatus.Downloading ||
              it.status is DownloadStatus.Queued ||
              it.status is DownloadStatus.Paused
          }
          .entries
          .map { (id, info) -> sanitizeFilename("${id}_${info.book.title}", info.option.format.extension) }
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
            bmp.eraseColor(android.graphics.Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            destFile.parentFile?.mkdirs()
            FileOutputStream(destFile).use { out ->
              bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
            destFile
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
    existing: DownloadedBookEntity,
    normalizedUrl: String,
  ) {
    val file = File(existing.localFilePath)
    libraryDao.upsertDownloadedBook(
      DownloadedBookEntity(
        bookId = book.id,
        title = book.title,
        authors = book.authors.joinToString(", "),
        language = book.language,
        providerId = book.providerId,
        providerName = book.providerName,
        tier = book.tier.name,
        format = option.format.name,
        localFilePath = existing.localFilePath,
        coverUrl = book.coverUrl ?: existing.coverUrl,
        fileSizeBytes = file.length(),
        downloadedAt = System.currentTimeMillis(),
        isRtl = book.isRtlLanguage,
        subtitle = book.subtitle,
        publisher = book.publisher,
        isbn = book.isbn13 ?: book.isbn10,
        description = book.description,
        subjects = book.subjects.joinToString("|"),
        isImported = false,
        fileHash = existing.fileHash,
        sourceUrl = normalizedUrl,
        isDrmProtected = book.isDrmProtected || existing.isDrmProtected,
      ),
    )
  }

  private fun updateTask(book: BookItem, option: BookDownloadOption, status: DownloadStatus) {
    _tasks.update { current ->
      current + (book.id to DownloadTaskInfo(book = book, option = option, status = status))
    }
  }

  private fun cleanupPartAndMeta(book: BookItem, option: BookDownloadOption) {
    val safeName = sanitizeFilename("${book.id}_${book.title}", option.format.extension)
    val part = File(booksDir, "$safeName.part")
    if (part.exists()) part.delete()
    val meta = File(booksDir, "$safeName.part.meta")
    if (meta.exists()) meta.delete()
  }

  companion object {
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
        mime == "application/xml"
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
      val lowerName = dispositionName?.lowercase().orEmpty()
      val detectedFormat =
        when {
          contentTypeLower.contains("application/pdf") || lowerName.endsWith(".pdf") -> BookFormat.PDF
          contentTypeLower.contains("application/epub+zip") || lowerName.endsWith(".epub") -> BookFormat.EPUB
          else -> null
        }
      return if (detectedFormat != null && detectedFormat != option.format && option.format != BookFormat.PDF && option.format != BookFormat.EPUB) {
        option.copy(format = detectedFormat, label = detectedFormat.label)
      } else {
        option
      }
    }

    internal fun validateDownloadedFile(file: File, format: BookFormat) {
      if (!file.exists() || file.length() < 16L) {
        file.delete()
        throw IllegalStateException("Downloaded file is empty or incomplete.")
      }
      val header = ByteArray(1024)
      val read = file.inputStream().use { it.read(header) }
      if (read < 4) {
        file.delete()
        throw IllegalStateException("Downloaded file header is invalid.")
      }
      val headText = String(header, 0, read, Charsets.UTF_8)
      val trimmedLower = headText.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
      val looksLikeHtml =
        trimmedLower.startsWith("<!doctype html") ||
          trimmedLower.startsWith("<html") ||
          trimmedLower.startsWith("<!doctype") ||
          trimmedLower.startsWith("<head")
      val looksLikeJsonOrXmlError =
        trimmedLower.startsWith("{\"error") ||
          trimmedLower.startsWith("{\"message") ||
          trimmedLower.startsWith("<?xml")

      when (format) {
        BookFormat.EPUB -> {
          val isPkZipHeader = header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
          if (looksLikeHtml || looksLikeJsonOrXmlError || !isPkZipHeader) {
            file.delete()
            throw IllegalStateException(
              if (looksLikeHtml) "Server returned an HTML page instead of an EPUB book."
              else "Invalid EPUB archive (expected ZIP container).",
            )
          }
          val hasValidZipEntries =
            runCatching {
              ZipInputStream(file.inputStream().buffered()).use { zis ->
                var entries = 0
                while (zis.nextEntry != null) {
                  entries++
                  if (entries >= 1) break
                }
                entries >= 1
              }
            }.getOrDefault(false)
          if (!hasValidZipEntries) {
            file.delete()
            throw IllegalStateException("Downloaded EPUB archive is corrupted or truncated.")
          }
        }
        BookFormat.PDF -> {
          if (looksLikeHtml || looksLikeJsonOrXmlError || !headText.contains("%PDF-")) {
            file.delete()
            throw IllegalStateException(
              if (looksLikeHtml) "Server returned an HTML page instead of a PDF file."
              else "Invalid PDF header received from server.",
            )
          }
        }
        BookFormat.TXT -> {
          if (looksLikeHtml || looksLikeJsonOrXmlError) {
            file.delete()
            throw IllegalStateException("Server returned a web/error page instead of plain text.")
          }
        }
        else -> Unit
      }
    }
  }
}
