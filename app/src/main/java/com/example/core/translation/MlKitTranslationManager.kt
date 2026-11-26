package com.example.core.translation

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

data class TranslationLanguageOption(
  val code: String,
  val englishName: String,
  val nativeName: String,
  val isRtl: Boolean = false,
  val estimatedSizeMb: Int = 30,
)

enum class LanguagePackStatus {
  NOT_DOWNLOADED,
  DOWNLOADING,
  DOWNLOADED,
  ERROR,
}

data class LanguagePackState(
  val option: TranslationLanguageOption,
  val status: LanguagePackStatus = LanguagePackStatus.NOT_DOWNLOADED,
  val errorMessage: String? = null,
)

sealed interface TranslationOutcome {
  data class Success(
    val translatedText: String,
    val sourceLangCode: String,
    val targetLangCode: String,
    val targetIsRtl: Boolean,
    val fromCache: Boolean = false,
  ) : TranslationOutcome

  data class MissingLanguagePack(
    val missingLangCodes: List<String>,
    val message: String,
    val estimatedTotalMb: Int = missingLangCodes.size * 30,
    val requiresOnlineToDownload: Boolean = false,
  ) : TranslationOutcome

  data class Failure(
    val message: String,
  ) : TranslationOutcome
}

interface MlKitTranslatorBackend {
  suspend fun getDownloadedLanguageCodes(): Set<String>
  suspend fun downloadModel(langCode: String, requireWifi: Boolean)
  suspend fun deleteModel(langCode: String)
  suspend fun translateSegment(text: String, sourceLangCode: String, targetLangCode: String, downloadIfNeeded: Boolean): String
}

class DefaultMlKitTranslatorBackend : MlKitTranslatorBackend {
  private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }

  private fun toMlKitCode(code: String): String =
    TranslateLanguage.fromLanguageTag(code) ?: code.lowercase()

  override suspend fun getDownloadedLanguageCodes(): Set<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val models = modelManager.getDownloadedModels(TranslateRemoteModel::class.java).awaitTask()
        models.map { it.language }.toSet()
      }.getOrDefault(emptySet())
    }

  override suspend fun downloadModel(langCode: String, requireWifi: Boolean) {
    withContext(Dispatchers.IO) {
      val model = TranslateRemoteModel.Builder(toMlKitCode(langCode)).build()
      val conditions =
        DownloadConditions.Builder().apply {
          if (requireWifi) requireWifi()
        }.build()
      modelManager.download(model, conditions).awaitTask()
    }
  }

  override suspend fun deleteModel(langCode: String) {
    withContext(Dispatchers.IO) {
      val model = TranslateRemoteModel.Builder(toMlKitCode(langCode)).build()
      modelManager.deleteDownloadedModel(model).awaitTask()
    }
  }

  override suspend fun translateSegment(
    text: String,
    sourceLangCode: String,
    targetLangCode: String,
    downloadIfNeeded: Boolean,
  ): String =
    withContext(Dispatchers.IO) {
      val src = toMlKitCode(sourceLangCode)
      val dst = toMlKitCode(targetLangCode)
      val options =
        TranslatorOptions.Builder()
          .setSourceLanguage(src)
          .setTargetLanguage(dst)
          .build()
      val client = Translation.getClient(options)
      try {
        if (downloadIfNeeded) {
          client.downloadModelIfNeeded(DownloadConditions.Builder().build()).awaitTask()
        }
        client.translate(text).awaitTask()
      } finally {
        client.close()
      }
    }
}

class MlKitTranslationManager(
  private val backend: MlKitTranslatorBackend = DefaultMlKitTranslatorBackend(),
) {
  val supportedLanguages: List<TranslationLanguageOption> =
    listOf(
      TranslationLanguageOption("en", "English", "English", isRtl = false, estimatedSizeMb = 30),
      TranslationLanguageOption("ar", "Arabic", "العربية", isRtl = true, estimatedSizeMb = 32),
      TranslationLanguageOption("fr", "French", "Français", isRtl = false, estimatedSizeMb = 30),
      TranslationLanguageOption("es", "Spanish", "Español", isRtl = false, estimatedSizeMb = 30),
      TranslationLanguageOption("de", "German", "Deutsch", isRtl = false, estimatedSizeMb = 30),
      TranslationLanguageOption("it", "Italian", "Italiano", isRtl = false, estimatedSizeMb = 30),
      TranslationLanguageOption("tr", "Turkish", "Türkçe", isRtl = false, estimatedSizeMb = 30),
      TranslationLanguageOption("pt", "Portuguese", "Português", isRtl = false, estimatedSizeMb = 30),
      TranslationLanguageOption("ru", "Russian", "Русский", isRtl = false, estimatedSizeMb = 32),
      TranslationLanguageOption("zh", "Chinese", "中文", isRtl = false, estimatedSizeMb = 35),
    )

  private val _packStates =
    MutableStateFlow(
      supportedLanguages.map { opt -> LanguagePackState(option = opt) },
    )
  val packStates: StateFlow<List<LanguagePackState>> = _packStates.asStateFlow()

  private val activeDownloads = mutableSetOf<String>()

  fun optionForCode(code: String): TranslationLanguageOption? =
    supportedLanguages.firstOrNull { it.code.equals(code, ignoreCase = true) }

  fun estimateStorageMb(langCodes: List<String>): Int =
    langCodes.distinct().sumOf { code -> optionForCode(code)?.estimatedSizeMb ?: 30 }

  fun installedEstimatedStorageMb(): Int =
    _packStates.value
      .filter { it.status == LanguagePackStatus.DOWNLOADED }
      .sumOf { it.option.estimatedSizeMb }

  suspend fun refreshDownloadedModels(): Set<String> {
    val downloaded = backend.getDownloadedLanguageCodes()
    _packStates.update { list ->
      list.map { item ->
        if (item.status == LanguagePackStatus.DOWNLOADING) item
        else {
          item.copy(
            status =
              if (item.option.code in downloaded) LanguagePackStatus.DOWNLOADED
              else LanguagePackStatus.NOT_DOWNLOADED,
            errorMessage = null,
          )
        }
      }
    }
    return downloaded
  }

  /**
   * Explicit user-triggered download only. Skips if already downloaded or actively downloading.
   */
  suspend fun downloadLanguagePack(
    langCode: String,
    requireWifi: Boolean = false,
  ): Result<Unit> {
    val normalized = langCode.trim().lowercase().take(2)
    val downloaded = refreshDownloadedModels()
    if (normalized in downloaded) {
      return Result.success(Unit)
    }
    if (!activeDownloads.add(normalized)) {
      return Result.success(Unit)
    }
    updatePackStatus(normalized, LanguagePackStatus.DOWNLOADING, null)
    return try {
      backend.downloadModel(normalized, requireWifi)
      updatePackStatus(normalized, LanguagePackStatus.DOWNLOADED, null)
      Result.success(Unit)
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val msg = t.localizedMessage ?: "Unable to download offline language pack."
      updatePackStatus(normalized, LanguagePackStatus.ERROR, msg)
      Result.failure(t)
    } finally {
      activeDownloads.remove(normalized)
    }
  }

  /**
   * Downloads only the explicit language codes requested/approved by the user.
   */
  suspend fun downloadLanguagePair(
    langCodes: List<String>,
    requireWifi: Boolean = false,
  ): Result<Unit> {
    val uniqueCodes = langCodes.map { it.trim().lowercase().take(2) }.filter { it.isNotBlank() }.distinct()
    val currentlyInstalled = refreshDownloadedModels()
    val pending = uniqueCodes.filter { it !in currentlyInstalled }
    for (code in pending) {
      val res = downloadLanguagePack(code, requireWifi = requireWifi)
      if (res.isFailure) return res
    }
    return Result.success(Unit)
  }

  suspend fun deleteLanguagePack(langCode: String): Result<Unit> {
    return try {
      backend.deleteModel(langCode)
      updatePackStatus(langCode, LanguagePackStatus.NOT_DOWNLOADED, null)
      Result.success(Unit)
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val msg = t.localizedMessage ?: "Unable to remove language pack."
      updatePackStatus(langCode, LanguagePackStatus.ERROR, msg)
      Result.failure(t)
    }
  }

  /**
   * Never downloads missing language packs automatically—even when online.
   * Always returns [TranslationOutcome.MissingLanguagePack] with exact MB requirements when packs are absent.
   */
  suspend fun translateText(
    text: String,
    sourceLangCode: String,
    targetLangCode: String,
    isOnline: Boolean,
  ): TranslationOutcome {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) {
      return TranslationOutcome.Failure("Select or open non-empty text to translate.")
    }
    val src = normalizeLangCode(sourceLangCode, trimmed)
    val dst = targetLangCode.lowercase().take(2)
    val targetOption = optionForCode(dst)

    if (src == dst) {
      return TranslationOutcome.Success(
        translatedText = trimmed,
        sourceLangCode = src,
        targetLangCode = dst,
        targetIsRtl = targetOption?.isRtl == true,
      )
    }

    val downloaded = refreshDownloadedModels()
    val missing = listOf(src, dst).distinct().filter { it !in downloaded }

    if (missing.isNotEmpty()) {
      val estMb = estimateStorageMb(missing)
      val names =
        missing.joinToString(" + ") { code ->
          val opt = optionForCode(code)
          "${opt?.englishName ?: code.uppercase()} (~${opt?.estimatedSizeMb ?: 30} MB)"
        }
      val hint =
        if (isOnline) "Tap Download Pair (~$estMb MB) to install on-device packs."
        else "Connect to the internet to download the selected pair (~$estMb MB)."
      return TranslationOutcome.MissingLanguagePack(
        missingLangCodes = missing,
        estimatedTotalMb = estMb,
        requiresOnlineToDownload = !isOnline,
        message = "Offline language pack required: $names. $hint",
      )
    }

    return try {
      // Preserve multi-paragraph structure & RTL boundaries by translating paragraph by paragraph
      val paragraphs = trimmed.split(Regex("\\n{2,}"))
      val translatedParagraphs =
        paragraphs.map { para ->
          val cleanPara = para.trim()
          if (cleanPara.isEmpty()) ""
          else {
            backend.translateSegment(
              text = cleanPara,
              sourceLangCode = src,
              targetLangCode = dst,
              downloadIfNeeded = false,
            ).trim()
          }
        }
      TranslationOutcome.Success(
        translatedText = translatedParagraphs.joinToString("\n\n"),
        sourceLangCode = src,
        targetLangCode = dst,
        targetIsRtl = targetOption?.isRtl == true,
      )
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      TranslationOutcome.Failure(t.localizedMessage ?: "Translation failed. Verify language packs and retry.")
    }
  }

  fun detectLikelySourceLanguage(sampleText: String, bookLanguageHint: String? = null): String {
    val arabicChars = sampleText.count { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }
    if (arabicChars >= 3) return "ar"
    val cyrillicChars = sampleText.count { it in '\u0400'..'\u04FF' }
    if (cyrillicChars >= 4) return "ru"
    val hint = bookLanguageHint?.lowercase()?.take(2).orEmpty()
    if (hint.isNotBlank() && optionForCode(hint) != null) return hint
    return "en"
  }

  private fun normalizeLangCode(sourceLangCode: String, sampleText: String): String {
    val cleaned = sourceLangCode.trim().lowercase().take(2)
    return if (cleaned.isBlank() || cleaned == "auto" || optionForCode(cleaned) == null) {
      detectLikelySourceLanguage(sampleText)
    } else {
      cleaned
    }
  }

  private fun updatePackStatus(
    langCode: String,
    status: LanguagePackStatus,
    errorMessage: String?,
  ) {
    _packStates.update { list ->
      list.map { item ->
        if (item.option.code.equals(langCode, ignoreCase = true)) {
          item.copy(status = status, errorMessage = errorMessage)
        } else {
          item
        }
      }
    }
  }
}

private suspend fun <T> Task<T>.awaitTask(): T =
  suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
      if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { error ->
      if (cont.isActive) cont.resumeWithException(error)
    }
    addOnCanceledListener {
      if (cont.isActive) cont.cancel()
    }
  }
