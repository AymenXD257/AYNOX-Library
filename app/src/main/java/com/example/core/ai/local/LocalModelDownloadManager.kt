package com.example.core.ai.local

import android.content.Context
import com.example.core.network.executeCancellable
import com.example.data.local.LibraryDao
import com.example.data.local.LocalAiModelEntity
import com.example.data.local.PreferencesStore
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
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

/**
 * Manual-only local AI model manager.
 * - Never auto-downloads models on startup or background triggers.
 * - Supports Range pause/resume, cancellation, HTTP error rejection,
 *   pre-install SHA-256 checksum & size verification, selection, and deletion.
 */
class LocalModelDownloadManager(
  private val context: Context,
  private val client: OkHttpClient,
  private val libraryDao: LibraryDao,
  private val preferencesStore: PreferencesStore,
  private val scope: CoroutineScope,
  private val storageDirOverride: File? = null,
) {
  val modelsDir: File
    get() = (storageDirOverride ?: File(context.filesDir, "local_ai_models")).apply {
      if (!exists()) mkdirs()
    }

  private val activeJobs = ConcurrentHashMap<String, Job>()
  private val pauseFlags = ConcurrentHashMap<String, Boolean>()

  private val _transfers = MutableStateFlow<Map<String, ModelTransferStatus>>(emptyMap())
  val transfers: StateFlow<Map<String, ModelTransferStatus>> = _transfers.asStateFlow()

  val installedModels: Flow<List<LocalAiModelEntity>> = libraryDao.observeLocalAiModels()

  init {
    scope.launch(Dispatchers.IO) {
      reconcileInstalledModels()
    }
  }

  suspend fun reconcileInstalledModels() =
    withContext(Dispatchers.IO) {
      val entities = libraryDao.getLocalAiModelsOnce()
      for (entity in entities) {
        val f = File(entity.filePath)
        if (!f.exists() || f.length() <= 0L) {
          libraryDao.deleteLocalAiModel(entity.modelId)
          if (preferencesStore.getCurrentAppPreferences().selectedLocalAiModelId == entity.modelId) {
            preferencesStore.setSelectedLocalAiModelId(null)
          }
        } else {
          updateTransfer(entity.modelId, ModelTransferStatus.Installed(f.absolutePath, f.length()))
        }
      }
    }

  fun startDownload(
    spec: LocalModelSpec,
    isResume: Boolean = false,
  ) {
    val running = activeJobs[spec.id]
    if (running?.isActive == true) return
    pauseFlags[spec.id] = false

    val job =
      scope.launch(Dispatchers.IO) {
        val finalFile = File(modelsDir, spec.fileName)
        val partFile = File(modelsDir, "${spec.fileName}.part")
        try {
          if (finalFile.exists() && finalFile.length() == spec.sizeBytes && verifyFileIntegrity(finalFile, spec)) {
            registerInstalledEntity(spec, finalFile)
            updateTransfer(spec.id, ModelTransferStatus.Installed(finalFile.absolutePath, finalFile.length()))
            return@launch
          }

          val caps = DeviceAiCapabilityInspector.inspect(context)
          val alreadyDownloadedBytes = if (isResume && partFile.exists()) partFile.length() else 0L
          val remainingNeeded = (spec.sizeBytes - alreadyDownloadedBytes).coerceAtLeast(0L) + 32L * 1024L * 1024L
          if (caps.availableStorageBytes in 1 until remainingNeeded) {
            updateTransfer(
              spec.id,
              ModelTransferStatus.Failed(
                "Not enough storage (${caps.availableStorageMb} MB free, requires ${spec.sizeMb} MB).",
              ),
            )
            return@launch
          }

          if (!isResume && partFile.exists()) {
            partFile.delete()
          }

          streamModelFile(spec, partFile, attemptResume = isResume)

          updateTransfer(spec.id, ModelTransferStatus.Verifying)
          if (!verifyFileIntegrity(partFile, spec)) {
            partFile.delete()
            throw IllegalStateException("Checksum verification failed for ${spec.displayName}. Deleted corrupted partial file.")
          }

          if (finalFile.exists()) finalFile.delete()
          if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
          }

          registerInstalledEntity(spec, finalFile)
          updateTransfer(spec.id, ModelTransferStatus.Installed(finalFile.absolutePath, finalFile.length()))
        } catch (c: CancellationException) {
          val paused = pauseFlags[spec.id] == true
          if (paused && partFile.exists() && partFile.length() > 0L) {
            val prev = _transfers.value[spec.id] as? ModelTransferStatus.Downloading
            val bytes = prev?.bytesRead ?: partFile.length()
            val total = prev?.totalBytes ?: spec.sizeBytes
            val progress = if (total > 0L) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f
            updateTransfer(spec.id, ModelTransferStatus.Paused(bytes, total, progress))
          } else {
            if (partFile.exists()) partFile.delete()
            updateTransfer(spec.id, ModelTransferStatus.Cancelled)
          }
          throw c
        } catch (t: Throwable) {
          if (partFile.exists()) partFile.delete()
          updateTransfer(
            spec.id,
            ModelTransferStatus.Failed(t.localizedMessage ?: "Model download failed"),
          )
        } finally {
          pauseFlags.remove(spec.id)
          activeJobs.remove(spec.id)
        }
      }

    activeJobs[spec.id] = job
  }

  private suspend fun streamModelFile(
    spec: LocalModelSpec,
    partFile: File,
    attemptResume: Boolean,
  ) {
    var existingBytes = if (attemptResume && partFile.exists()) partFile.length() else 0L
    var restartFromZero = false

    for (attempt in 0..1) {
      if (restartFromZero) {
        existingBytes = 0L
        if (partFile.exists()) partFile.delete()
        restartFromZero = false
      }

      if (!com.example.core.network.NetworkModule.isSafeHttpUrl(spec.downloadUrl)) {
        throw IllegalArgumentException("Unsupported or unsafe model download URL.")
      }
      val reqBuilder =
        Request.Builder()
          .url(spec.downloadUrl)
          .header("Accept", "application/octet-stream, */*;q=0.8")
          .get()
      if (existingBytes > 0L) {
        reqBuilder.header("Range", "bytes=$existingBytes-")
      }

      val activeJob = coroutineContext[Job]
      val shouldRestart =
        client.newCall(reqBuilder.build()).executeCancellable { res ->
          if (res.code == 416 && existingBytes > 0L && attempt == 0) {
            return@executeCancellable true
          }
          if (!res.isSuccessful) {
            throw IllegalStateException("Download server returned HTTP ${res.code}")
          }

          val contentType = res.header("Content-Type")?.lowercase().orEmpty()
          if (contentType.contains("text/html") || contentType.contains("application/json")) {
            throw IllegalStateException("Server returned $contentType instead of model binary.")
          }

          val body = res.body ?: throw IllegalStateException("Empty response body")
          val isPartial = res.code == 206
          val startOffset = if (isPartial) existingBytes else 0L
          if (!isPartial && partFile.exists()) {
            partFile.delete()
          }

          val contentLen = body.contentLength()
          val totalBytes =
            when {
              contentLen > 0L -> startOffset + contentLen
              spec.sizeBytes > 0L -> spec.sizeBytes
              else -> -1L
            }

          var bytesRead = startOffset
          var lastEmitBytes = bytesRead
          var lastEmitTime = System.currentTimeMillis()
          val buffer = ByteArray(32 * 1024)

          updateTransfer(
            spec.id,
            ModelTransferStatus.Downloading(
              bytesRead = bytesRead,
              totalBytes = totalBytes,
              progress = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f,
            ),
          )

          body.byteStream().use { inp ->
            FileOutputStream(partFile, isPartial).use { out ->
              while (true) {
                activeJob?.ensureActive()
                val read = inp.read(buffer)
                if (read == -1) break
                activeJob?.ensureActive()
                out.write(buffer, 0, read)
                bytesRead += read
                val now = System.currentTimeMillis()
                if (bytesRead - lastEmitBytes >= 128 * 1024L || now - lastEmitTime >= 120L) {
                  lastEmitBytes = bytesRead
                  lastEmitTime = now
                  updateTransfer(
                    spec.id,
                    ModelTransferStatus.Downloading(
                      bytesRead = bytesRead,
                      totalBytes = totalBytes,
                      progress = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f,
                    ),
                  )
                }
              }
              out.flush()
            }
          }
          false
        }
      if (shouldRestart) {
        restartFromZero = true
      } else {
        return
      }
    }
  }

  fun pauseDownload(modelId: String) {
    pauseFlags[modelId] = true
    activeJobs[modelId]?.cancel()
    activeJobs.remove(modelId)
  }

  fun resumeDownload(modelId: String) {
    val spec = CuratedLocalModels.findById(modelId) ?: return
    startDownload(spec, isResume = true)
  }

  fun cancelDownload(modelId: String) {
    pauseFlags[modelId] = false
    val job = activeJobs.remove(modelId)
    if (job != null) {
      job.cancel()
    } else {
      val spec = CuratedLocalModels.findById(modelId)
      if (spec != null) {
        val part = File(modelsDir, "${spec.fileName}.part")
        if (part.exists()) part.delete()
      }
      updateTransfer(modelId, ModelTransferStatus.Cancelled)
    }
  }

  suspend fun selectModel(modelId: String) =
    withContext(Dispatchers.IO) {
      val entity = libraryDao.getLocalAiModel(modelId) ?: return@withContext
      val file = File(entity.filePath)
      if (!file.exists()) return@withContext
      libraryDao.markLocalAiModelSelected(modelId)
      preferencesStore.setSelectedLocalAiModelId(modelId)
    }

  suspend fun deleteModel(modelId: String) =
    withContext(Dispatchers.IO) {
      pauseFlags[modelId] = false
      activeJobs.remove(modelId)?.cancel()

      val existing = libraryDao.getLocalAiModel(modelId)
      existing?.filePath?.let { path ->
        runCatching { File(path).delete() }
      }
      CuratedLocalModels.findById(modelId)?.let { spec ->
        runCatching { File(modelsDir, spec.fileName).delete() }
        runCatching { File(modelsDir, "${spec.fileName}.part").delete() }
      }
      libraryDao.deleteLocalAiModel(modelId)

      val remaining = libraryDao.getLocalAiModelsOnce()
      val nextSelected = remaining.firstOrNull { it.isSelected } ?: remaining.firstOrNull()
      if (nextSelected != null) {
        libraryDao.markLocalAiModelSelected(nextSelected.modelId)
        preferencesStore.setSelectedLocalAiModelId(nextSelected.modelId)
      } else {
        preferencesStore.setSelectedLocalAiModelId(null)
      }
      updateTransfer(modelId, ModelTransferStatus.Idle)
    }

  suspend fun getActiveInstalledModel(): LocalAiModelEntity? =
    withContext(Dispatchers.IO) {
      val selected = libraryDao.getSelectedLocalAiModel()
      val candidate = selected ?: libraryDao.getLocalAiModelsOnce().firstOrNull()
      if (candidate != null && File(candidate.filePath).let { it.exists() && it.length() > 0L }) {
        candidate
      } else {
        null
      }
    }

  private suspend fun registerInstalledEntity(spec: LocalModelSpec, file: File) {
    val existingSelected = libraryDao.getSelectedLocalAiModel()
    val shouldSelect = existingSelected == null || existingSelected.modelId == spec.id
    if (shouldSelect) {
      libraryDao.clearSelectedLocalAiModel()
    }
    libraryDao.upsertLocalAiModel(
      LocalAiModelEntity(
        modelId = spec.id,
        displayName = spec.displayName,
        fileName = spec.fileName,
        filePath = file.absolutePath,
        fileSizeBytes = file.length(),
        sha256 = spec.sha256,
        quantization = spec.quantization,
        minRamMb = spec.minRamMb,
        languagesCsv = spec.supportedLanguages.joinToString(","),
        isSelected = shouldSelect,
        installedAt = System.currentTimeMillis(),
      ),
    )
    if (shouldSelect) {
      preferencesStore.setSelectedLocalAiModelId(spec.id)
    }
  }

  private fun updateTransfer(modelId: String, status: ModelTransferStatus) {
    _transfers.update { it + (modelId to status) }
  }

  companion object {
    fun computeSha256(file: File): String {
      val digest = MessageDigest.getInstance("SHA-256")
      val buf = ByteArray(32 * 1024)
      file.inputStream().use { inp ->
        while (true) {
          val n = inp.read(buf)
          if (n == -1) break
          digest.update(buf, 0, n)
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyFileIntegrity(file: File, spec: LocalModelSpec): Boolean {
      if (!file.exists() || file.length() < 64L) return false
      if (spec.sizeBytes > 0L && file.length() != spec.sizeBytes) {
        return false
      }
      val head = ByteArray(64)
      val read = file.inputStream().use { it.read(head) }
      if (read <= 0) return false
      val prefixLower = String(head, 0, read, Charsets.UTF_8).trimStart().lowercase()
      if (prefixLower.startsWith("<!doctype") || prefixLower.startsWith("<html") || prefixLower.startsWith("{")) {
        return false
      }
      val expectedSha = spec.sha256.trim().lowercase()
      if (expectedSha.isNotBlank()) {
        return computeSha256(file).equals(expectedSha, ignoreCase = true)
      }
      return true
    }
  }
}
