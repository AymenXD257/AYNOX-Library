package com.example.core.ai.local

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs

data class LocalModelSpec(
  val id: String,
  val displayName: String,
  val family: String,
  val descriptionEn: String,
  val descriptionAr: String,
  val descriptionFr: String,
  val downloadUrl: String,
  val fileName: String,
  val sizeBytes: Long,
  val sha256: String,
  val quantization: String,
  val minRamMb: Int,
  val supportedLanguages: List<String>,
  val recommendedFor: String,
) {
  val sizeMb: Int get() = (sizeBytes / (1024L * 1024L)).toInt()
}

sealed class ModelTransferStatus {
  data object Idle : ModelTransferStatus()
  data class Downloading(
    val bytesRead: Long,
    val totalBytes: Long,
    val progress: Float,
  ) : ModelTransferStatus()

  data class Paused(
    val bytesRead: Long,
    val totalBytes: Long,
    val progress: Float,
  ) : ModelTransferStatus()

  data object Verifying : ModelTransferStatus()

  data class Installed(
    val filePath: String,
    val sizeBytes: Long,
  ) : ModelTransferStatus()

  data class Failed(val message: String) : ModelTransferStatus()
  data object Cancelled : ModelTransferStatus()
}

data class DeviceAiCapabilities(
  val totalRamMb: Int,
  val availableRamMb: Int,
  val availableStorageBytes: Long,
  val totalStorageBytes: Long,
  val supportedAbis: List<String>,
) {
  val availableStorageMb: Long get() = availableStorageBytes / (1024L * 1024L)
  val totalStorageMb: Long get() = totalStorageBytes / (1024L * 1024L)
}

object DeviceAiCapabilityInspector {
  fun inspect(context: Context): DeviceAiCapabilities {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    runCatching { am?.getMemoryInfo(memInfo) }
    val totalRamMb =
      if (memInfo.totalMem > 0L) (memInfo.totalMem / (1024L * 1024L)).toInt() else 4096
    val availRamMb =
      if (memInfo.availMem > 0L) (memInfo.availMem / (1024L * 1024L)).toInt() else 2048

    val stat = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
    val availStorage = stat?.availableBytes ?: 0L
    val totalStorage = stat?.totalBytes ?: 0L
    return DeviceAiCapabilities(
      totalRamMb = totalRamMb,
      availableRamMb = availRamMb,
      availableStorageBytes = availStorage,
      totalStorageBytes = totalStorage,
      supportedAbis = Build.SUPPORTED_ABIS.toList(),
    )
  }
}

object CuratedLocalModels {
  val catalog: List<LocalModelSpec> =
    listOf(
      LocalModelSpec(
        id = "qwen3_0_6b_int4",
        displayName = "Qwen3 0.6B (Fast Compact)",
        family = "Qwen3 LiteRT-LM",
        descriptionEn = "Lightweight multilingual model for offline chat, summaries, and study Q&A on most Android devices.",
        descriptionAr = "نموذج خفيف متعدد اللغات للمحادثة دون إنترنت وتلخيص الكتب وأسئلة الدراسة.",
        descriptionFr = "Modèle léger multilingue pour discussions hors ligne, résumés et questions d'étude.",
        downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        sizeBytes = 343_490_560L,
        sha256 = "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0",
        quantization = "INT4 Dynamic",
        minRamMb = 2048,
        supportedLanguages = listOf("en", "ar", "fr"),
        recommendedFor = "Balanced speed & size",
      ),
      LocalModelSpec(
        id = "qwen3_0_6b_q8",
        displayName = "Qwen3 0.6B (Q8 Precision)",
        family = "Qwen3 LiteRT-LM",
        descriptionEn = "Higher-precision 8-bit weights for cleaner Arabic, French, and English study explanations.",
        descriptionAr = "أوزان بدقة 8 بت لشرح أدق بالعربية والفرنسية والإنجليزية دون اتصال.",
        descriptionFr = "Poids quantifiés 8 bits pour des explications plus précises en arabe, français et anglais.",
        downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm",
        fileName = "Qwen3-0.6B.litertlm",
        sizeBytes = 613_722_264L,
        sha256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108",
        quantization = "Q8",
        minRamMb = 3072,
        supportedLanguages = listOf("en", "ar", "fr"),
        recommendedFor = "Cleaner multilingual explanations",
      ),
      LocalModelSpec(
        id = "qwen2_5_1_5b_q8",
        displayName = "Qwen2.5 1.5B Instruct",
        family = "Qwen2.5 LiteRT-LM",
        descriptionEn = "Stronger general reasoning, longer 4K book context window, and structured study exercises.",
        descriptionAr = "استيعاب أعمق وسياق أكبر لملخصات الكتب والتمارين الدراسية بالعربية والفرنسية والإنجليزية.",
        descriptionFr = "Meilleur raisonnement général, fenêtre 4K et exercices structurés pour vos livres.",
        downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        sizeBytes = 1_597_922_856L,
        sha256 = "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e",
        quantization = "Q8 (4K ctx)",
        minRamMb = 4096,
        supportedLanguages = listOf("en", "ar", "fr"),
        recommendedFor = "Book summaries & quizzes",
      ),
      LocalModelSpec(
        id = "deepseek_r1_1_5b_q8",
        displayName = "DeepSeek-R1 1.5B (Math & Code)",
        family = "DeepSeek-R1 LiteRT-LM",
        descriptionEn = "Distilled reasoning model tuned for mathematics proofs, algebra, calculus, and programming.",
        descriptionAr = "نموذج استدلال محلي متخصص في الرياضيات والبرمجة والتمارين العلمية خطوة بخطوة.",
        descriptionFr = "Modèle de raisonnement dédié aux mathématiques, algèbre, analyse et programmation.",
        downloadUrl = "https://huggingface.co/litert-community/DeepSeek-R1-Distill-Qwen-1.5B/resolve/main/DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm",
        fileName = "DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm",
        sizeBytes = 1_833_451_520L,
        sha256 = "69b35f01759eed765641ab4af589bbe98131fd2825662a086d9037409b8c1295",
        quantization = "Q8 (Reasoning)",
        minRamMb = 4096,
        supportedLanguages = listOf("en", "ar", "fr"),
        recommendedFor = "Mathematics & Programming",
      ),
    )

  fun findById(id: String): LocalModelSpec? = catalog.firstOrNull { it.id == id }
}
