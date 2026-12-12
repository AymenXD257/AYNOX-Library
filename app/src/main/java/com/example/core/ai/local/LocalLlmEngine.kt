package com.example.core.ai.local

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val TAG = "AynoxLocalLlm"

enum class LocalInferenceRuntimeState {
  NO_MODEL_SELECTED,
  READY,
  LOADING,
  RUNNING,
  LOW_RAM_GUARDRAIL,
  UNSUPPORTED_DEVICE_OR_ERROR,
}

data class LocalEngineStatusSnapshot(
  val state: LocalInferenceRuntimeState = LocalInferenceRuntimeState.NO_MODEL_SELECTED,
  val loadedModelId: String? = null,
  val loadedModelName: String? = null,
  val note: String? = null,
)

data class LocalChatTurn(
  val isUser: Boolean,
  val text: String,
)

sealed class LocalLlmStreamEvent {
  data class Loading(val modelName: String) : LocalLlmStreamEvent()
  data class Thinking(val modelName: String, val previewChunk: String = "") : LocalLlmStreamEvent()
  data class Delta(val deltaText: String, val accumulatedText: String) : LocalLlmStreamEvent()
  data class Completed(val fullText: String) : LocalLlmStreamEvent()
}

internal data class LocalLlmChunk(
  val text: String = "",
  val thought: String = "",
)

internal data class LocalConversationRequest(
  val systemInstruction: String,
  val initialMessages: List<LocalChatTurn>,
  val temperature: Double,
  val topP: Double,
  val topK: Int,
  val maxOutputTokens: Int,
  val enableThinking: Boolean,
)

internal interface LocalLlmConversationHandle : AutoCloseable {
  fun isAlive(): Boolean
  fun cancelProcess()
  fun sendMessageStream(userMessage: String): Flow<LocalLlmChunk>
}

internal interface LocalLlmEngineHandle : AutoCloseable {
  fun initialize()
  fun createConversation(request: LocalConversationRequest): LocalLlmConversationHandle
}

internal interface LocalLlmBackendFactory {
  fun createEngine(
    modelPath: String,
    maxNumTokens: Int,
    cacheDir: String,
  ): LocalLlmEngineHandle
}

private object LiteRtNativePreloader {
  @Volatile
  private var attemptedSystemLoad = false

  fun ensureLoaded() {
    if (attemptedSystemLoad) return
    synchronized(this) {
      if (attemptedSystemLoad) return
      attemptedSystemLoad = true
      try {
        System.loadLibrary("litertlm_jni")
      } catch (_: UnsatisfiedLinkError) {
        // Fallback to LiteRT-LM's NativeLibraryLoader / LocalLlmEngine's ABI error handling
      }
    }
  }
}

/**
 * Compatibility bridge between LiteRT-LM 0.17.1 (`Qwen3DataProcessor::MessageToTemplateInput`
 * unwrapping single-text message parts into a plain string) and 0.18+ `.litertlm` model artifacts
 * (`Qwen3-0.6B`, `Qwen2.5-1.5B-Instruct`) whose embedded Jinja `format_content` macro only handles
 * lists of typed parts (`for item in content`), which otherwise evaluates `format_content(str)` to
 * `""` and strips every system and user turn from the prompt.
 */
internal object LitertLmTemplateCompat {
  private const val MACRO_START = "{%- macro format_content(content) -%}"
  private const val MACRO_END = "{%- endmacro -%}"
  private const val UNIVERSAL_FORMAT_CONTENT_MACRO =
    "{%- macro format_content(content) -%}\n" +
      "    {%- if content is string -%}\n" +
      "        {{- content -}}\n" +
      "    {%- elif content is sequence -%}\n" +
      "        {%- for item in content -%}\n" +
      "            {%- if item['type'] == 'text' -%}\n" +
      "                {{- item['text'] -}}\n" +
      "            {%- elif item['type'] == 'tool_response' -%}\n" +
      "                {%- if item['response'] is mapping or item['response'] is sequence -%}\n" +
      "                    {{- item['response'] | tojson -}}\n" +
      "                {%- else -%}\n" +
      "                    {{- item['response'] | string -}}\n" +
      "                {%- endif -%}\n" +
      "            {%- endif -%}\n" +
      "        {%- endfor -%}\n" +
      "    {%- endif -%}\n" +
      "{%- endmacro -%}"

  fun resolveCompatiblePromptTemplate(modelFile: File): String? {
    if (!modelFile.exists() || !modelFile.isFile || modelFile.length() < 64L) return null
    val headerBytes =
      runCatching {
        RandomAccessFile(modelFile, "r").use { raf ->
          val len = minOf(modelFile.length(), 65_536L).toInt()
          ByteArray(len).also { raf.readFully(it) }
        }
      }.getOrNull() ?: return null
    return resolveCompatiblePromptTemplateFromHeader(headerBytes)
  }

  internal fun resolveCompatiblePromptTemplateFromHeader(headerBytes: ByteArray): String? {
    val rawTemplate = extractEmbeddedJinjaTemplate(headerBytes) ?: return null
    return patchTemplateIfNeeded(rawTemplate)
  }

  internal fun extractEmbeddedJinjaTemplate(headerBytes: ByteArray): String? {
    val needle = MACRO_START.toByteArray(Charsets.UTF_8)
    val startIdx = indexOfBytes(headerBytes, needle)
    if (startIdx < 0) return null

    // LlmMetadata protobuf field #7 (`jinja_prompt_template`, wire tag 0x3A + varint length) precedes startIdx
    val protobufLen = decodePrecedingProtobufStringLength(headerBytes, startIdx, fieldTag = 0x3A)
    if (protobufLen != null && protobufLen > needle.size && startIdx + protobufLen <= headerBytes.size) {
      return String(headerBytes, startIdx, protobufLen, Charsets.UTF_8)
    }

    // Fallback boundary scan up to the last Jinja closing tag before trailing binary protobuf bytes
    val headerText = String(headerBytes, startIdx, headerBytes.size - startIdx, Charsets.UTF_8)
    val genPromptIdx = headerText.indexOf("add_generation_prompt")
    if (genPromptIdx < 0) return null
    val endIfTag = "{%- endif -%}"
    val endIdx = headerText.indexOf(endIfTag, genPromptIdx)
    if (endIdx < 0) return null
    return headerText.substring(0, endIdx + endIfTag.length)
  }

  internal fun patchTemplateIfNeeded(template: String): String? {
    val macroStartIdx = template.indexOf(MACRO_START)
    if (macroStartIdx < 0) return null
    val macroEndIdx = template.indexOf(MACRO_END, macroStartIdx)
    if (macroEndIdx < 0) return null
    val macroBody = template.substring(macroStartIdx, macroEndIdx + MACRO_END.length)
    if (macroBody.contains("content is string")) return null
    return buildString(template.length + 128) {
      append(template, 0, macroStartIdx)
      append(UNIVERSAL_FORMAT_CONTENT_MACRO)
      append(template, macroEndIdx + MACRO_END.length, template.length)
    }
  }

  private fun decodePrecedingProtobufStringLength(
    bytes: ByteArray,
    stringStart: Int,
    fieldTag: Int,
  ): Int? {
    for (varintBytes in 1..4) {
      val tagPos = stringStart - varintBytes - 1
      if (tagPos < 0) break
      if ((bytes[tagPos].toInt() and 0xFF) != fieldTag) continue
      var value = 0
      var shift = 0
      var valid = true
      for (i in 0 until varintBytes) {
        val b = bytes[tagPos + 1 + i].toInt() and 0xFF
        val isLast = (i == varintBytes - 1)
        if ((b and 0x80) != 0 && isLast) {
          valid = false
          break
        }
        if ((b and 0x80) == 0 && !isLast) {
          valid = false
          break
        }
        value = value or ((b and 0x7F) shl shift)
        shift += 7
      }
      if (valid && value > 0) return value
    }
    return null
  }

  private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
    if (needle.isEmpty() || haystack.size < needle.size) return -1
    outer@ for (i in 0..(haystack.size - needle.size)) {
      for (j in needle.indices) {
        if (haystack[i + j] != needle[j]) continue@outer
      }
      return i
    }
    return -1
  }
}

internal class DefaultLiteRtLlmBackendFactory : LocalLlmBackendFactory {
  override fun createEngine(
    modelPath: String,
    maxNumTokens: Int,
    cacheDir: String,
  ): LocalLlmEngineHandle {
    LiteRtNativePreloader.ensureLoaded()
    val cfg =
      EngineConfig(
        modelPath = modelPath,
        backend = Backend.CPU(),
        maxNumTokens = maxNumTokens,
        cacheDir = cacheDir,
      )
    val engine = Engine(cfg)
    return object : LocalLlmEngineHandle {
      override fun initialize() {
        engine.initialize()
      }

      @OptIn(ExperimentalApi::class)
      override fun createConversation(request: LocalConversationRequest): LocalLlmConversationHandle {
        val systemContents =
          request.systemInstruction.trim().takeIf { it.isNotEmpty() }?.let { Contents.of(it) }
        val initialMsgs =
          request.initialMessages.mapNotNull { turn ->
            val trimmed = turn.text.trim()
            if (trimmed.isEmpty()) null
            else if (turn.isUser) Message.user(trimmed)
            else Message.model(trimmed)
          }
        val dynamicSeed = (System.currentTimeMillis() and 0x7FFFFFFFL).toInt().coerceAtLeast(1)
        val sampler =
          SamplerConfig(
            topK = request.topK,
            topP = request.topP,
            temperature = request.temperature,
            seed = dynamicSeed,
          )
        val extraContext = mapOf<String, Any>("enable_thinking" to request.enableThinking)
        val thinkingCfg = ThinkingConfig(enableThinking = request.enableThinking)

        val compatTemplate = LitertLmTemplateCompat.resolveCompatiblePromptTemplate(File(modelPath))
        val prevOverwrite =
          if (compatTemplate != null) ExperimentalFlags.overwritePromptTemplate else null
        if (compatTemplate != null) {
          ExperimentalFlags.overwritePromptTemplate = compatTemplate
        }

        val conversation: Conversation =
          try {
            try {
              engine.createConversation(
                ConversationConfig(
                  systemInstruction = systemContents,
                  initialMessages = initialMsgs,
                  samplerConfig = sampler,
                  extraContext = extraContext,
                  maxOutputToken = request.maxOutputTokens,
                  thinkingConfig = thinkingCfg,
                ),
              )
            } catch (c: CancellationException) {
              throw c
            } catch (t: Throwable) {
              runCatching {
                Log.w(TAG, "Retrying createConversation without ThinkingConfig: ${t.message}")
              }
              engine.createConversation(
                ConversationConfig(
                  systemInstruction = systemContents,
                  initialMessages = initialMsgs,
                  samplerConfig = sampler,
                  extraContext = extraContext,
                  maxOutputToken = request.maxOutputTokens,
                ),
              )
            }
          } finally {
            if (compatTemplate != null) {
              ExperimentalFlags.overwritePromptTemplate = prevOverwrite
            }
          }

        return object : LocalLlmConversationHandle {
          override fun isAlive(): Boolean = conversation.isAlive

          override fun cancelProcess() {
            runCatching { conversation.cancelProcess() }
          }

          override fun sendMessageStream(userMessage: String): Flow<LocalLlmChunk> =
            flow {
              val msgFlow =
                try {
                  conversation.sendMessageAsync(
                    Message.user(userMessage),
                    extraContext = extraContext,
                    thinkingConfig = thinkingCfg,
                  )
                } catch (c: CancellationException) {
                  throw c
                } catch (_: Throwable) {
                  conversation.sendMessageAsync(userMessage)
                }
              msgFlow.collect { message ->
                val textPart =
                  message.contents.contents
                    .filterIsInstance<Content.Text>()
                    .joinToString("") { it.text }
                val thoughtChannel =
                  message.channels["thought"]
                    ?: message.channels["thinking"]
                    ?: ""
                if (textPart.isNotEmpty() || thoughtChannel.isNotEmpty()) {
                  emit(LocalLlmChunk(text = textPart, thought = thoughtChannel))
                }
              }
            }

          override fun close() {
            conversation.close()
          }
        }
      }

      override fun close() {
        engine.close()
      }
    }
  }
}

/**
 * Stateful streaming filter that separates `<think>...</think>` reasoning spans
 * from user-visible assistant tokens even when tags split across chunk boundaries.
 */
internal class ThinkingTagStreamFilter {
  private val pending = StringBuilder()
  private val visibleAcc = StringBuilder()
  private val thoughtAcc = StringBuilder()
  private var insideThink = false

  data class StepResult(
    val visibleDelta: String,
    val thoughtDelta: String,
  )

  fun push(chunk: String): StepResult {
    if (chunk.isEmpty()) return StepResult("", "")
    pending.append(chunk)
    return drain(finalFlush = false)
  }

  fun flush(): StepResult = drain(finalFlush = true)

  fun fullVisibleText(): String = visibleAcc.toString()

  fun fullThoughtText(): String = thoughtAcc.toString()

  private fun drain(finalFlush: Boolean): StepResult {
    val visOut = StringBuilder()
    val thOut = StringBuilder()

    while (pending.isNotEmpty()) {
      val current = pending.toString()
      if (!insideThink) {
        val openIdx = current.indexOf("<think>", ignoreCase = true)
        if (openIdx >= 0) {
          if (openIdx > 0) {
            val before = stripControlTokens(current.substring(0, openIdx), partial = false)
            appendVisible(before, visOut)
          }
          pending.delete(0, openIdx + "<think>".length)
          insideThink = true
        } else {
          val safeKeep = if (finalFlush) 0 else partialKnownTagSuffixLength(current)
          val emitLen = current.length - safeKeep
          if (emitLen > 0) {
            val cleaned = stripControlTokens(current.substring(0, emitLen), partial = false)
            appendVisible(cleaned, visOut)
            pending.delete(0, emitLen)
          } else {
            break
          }
        }
      } else {
        val closeIdx = current.indexOf("</think>", ignoreCase = true)
        if (closeIdx >= 0) {
          if (closeIdx > 0) {
            val thPart = current.substring(0, closeIdx)
            thOut.append(thPart)
            thoughtAcc.append(thPart)
          }
          pending.delete(0, closeIdx + "</think>".length)
          insideThink = false
        } else {
          val safeKeep = if (finalFlush) 0 else partialTagSuffixLength(current, "</think>")
          val emitLen = current.length - safeKeep
          if (emitLen > 0) {
            val thPart = current.substring(0, emitLen)
            thOut.append(thPart)
            thoughtAcc.append(thPart)
            pending.delete(0, emitLen)
          } else {
            break
          }
        }
      }
    }

    return StepResult(
      visibleDelta = visOut.toString(),
      thoughtDelta = thOut.toString(),
    )
  }

  private fun appendVisible(chunk: String, visOut: StringBuilder) {
    if (chunk.isEmpty()) return
    val effective =
      if (visibleAcc.isEmpty() && visOut.isEmpty()) {
        chunk.trimStart('\r', '\n')
      } else {
        chunk
      }
    if (effective.isNotEmpty()) {
      visOut.append(effective)
      visibleAcc.append(effective)
    }
  }

  private fun partialKnownTagSuffixLength(text: String): Int {
    var best = partialTagSuffixLength(text, "<think>")
    for (tag in STREAM_CONTROL_TAGS) {
      best = maxOf(best, partialTagSuffixLength(text, tag))
    }
    return best
  }

  private fun partialTagSuffixLength(text: String, tag: String): Int {
    val maxCheck = minOf(text.length, tag.length - 1)
    for (len in maxCheck downTo 1) {
      val suffix = text.substring(text.length - len)
      if (tag.startsWith(suffix, ignoreCase = true)) {
        return len
      }
    }
    return 0
  }

  companion object {
    private val STREAM_CONTROL_TAGS =
      listOf(
        "<|im_end|>",
        "<|im_start|>assistant",
        "<|im_start|>user",
        "<|im_start|>system",
        "<|im_start|>",
        "<|endoftext|>",
        "<｜end▁of▁sentence｜>",
        "<｜Assistant｜>",
        "<｜User｜>",
      )

    private val CONTROL_TOKEN_REGEX =
      Regex(
        "<\\|im_end\\|>|<\\|im_start\\|>(?:assistant|user|system)?|<\\|endoftext\\|>|<｜end▁of▁sentence｜>|<｜Assistant｜>|<｜User｜>|</?think>",
        RegexOption.IGNORE_CASE,
      )

    fun sanitizeFinalVisibleText(raw: String): String {
      var text = raw
      val unmatchedClose = text.indexOf("</think>", ignoreCase = true)
      if (unmatchedClose >= 0 && text.indexOf("<think>", ignoreCase = true) !in 0 until unmatchedClose) {
        val afterClose = text.substring(unmatchedClose + "</think>".length).trim()
        if (afterClose.isNotEmpty()) {
          text = afterClose
        }
      }
      return text.replace(CONTROL_TOKEN_REGEX, "").trim()
    }

    internal fun stripControlTokens(raw: String, partial: Boolean): String {
      if (partial && (raw.endsWith("<") || raw.endsWith("<|") || raw.endsWith("<｜"))) {
        return raw
      }
      return raw
        .replace("<|im_end|>", "", ignoreCase = true)
        .replace("<|endoftext|>", "", ignoreCase = true)
        .replace("<｜end▁of▁sentence｜>", "", ignoreCase = true)
        .replace("<|im_start|>assistant", "", ignoreCase = true)
        .replace("<|im_start|>user", "", ignoreCase = true)
        .replace("<|im_start|>system", "", ignoreCase = true)
        .replace("<|im_start|>", "", ignoreCase = true)
        .replace("<｜Assistant｜>", "", ignoreCase = true)
        .replace("<｜User｜>", "", ignoreCase = true)
    }
  }
}

/**
 * Thread-safe LiteRT-LM native inference engine manager.
 * Serializes all native initialization, conversation reuse, streaming token generation,
 * and cancellation onto a dedicated single background thread with bounded token budgets.
 */
class LocalLlmEngine internal constructor(
  private val context: Context,
  private val backendFactory: LocalLlmBackendFactory = DefaultLiteRtLlmBackendFactory(),
) : AutoCloseable {

  constructor(context: Context) : this(context, DefaultLiteRtLlmBackendFactory())

  private val inferenceDispatcher =
    Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "AynoxLocalLlmThread").apply { isDaemon = true }
    }.asCoroutineDispatcher()

  private val mutex = Mutex()
  private var activeEngine: LocalLlmEngineHandle? = null
  private var loadedModelPath: String? = null
  private var loadedModelId: String? = null
  private var loadedMaxNumTokens: Int = 2048

  @Volatile
  private var activeConversation: LocalLlmConversationHandle? = null
  private var activeConversationKey: String? = null
  private var activeConversationHistory: List<LocalChatTurn> = emptyList()

  private val _status = MutableStateFlow(LocalEngineStatusSnapshot())
  val status: StateFlow<LocalEngineStatusSnapshot> = _status.asStateFlow()

  fun cancelActiveGeneration() {
    activeConversation?.cancelProcess()
  }

  suspend fun resetConversation() {
    mutex.withLock {
      withContext(inferenceDispatcher) {
        invalidateConversationInternal()
      }
    }
  }

  suspend fun prepareModel(
    modelId: String,
    modelName: String,
    modelPath: String,
    minRamMb: Int,
  ): Result<Unit> =
    mutex.withLock {
      withContext(inferenceDispatcher) {
        try {
          ensureEngineReadyInternal(modelId, modelName, modelPath, minRamMb)
          _status.value =
            LocalEngineStatusSnapshot(
              state = LocalInferenceRuntimeState.READY,
              loadedModelId = modelId,
              loadedModelName = modelName,
            )
          Result.success(Unit)
        } catch (c: CancellationException) {
          throw c
        } catch (oom: OutOfMemoryError) {
          closeInternal()
          System.gc()
          val msg = "Device memory was exhausted while loading $modelName. Try a smaller INT4 model."
          _status.value =
            LocalEngineStatusSnapshot(
              state = LocalInferenceRuntimeState.LOW_RAM_GUARDRAIL,
              note = msg,
            )
          Result.failure(IllegalStateException(msg, oom))
        } catch (u: UnsatisfiedLinkError) {
          closeInternal()
          val msg = "Native LiteRT-LM runtime is unavailable on this device/ABI."
          _status.value =
            LocalEngineStatusSnapshot(
              state = LocalInferenceRuntimeState.UNSUPPORTED_DEVICE_OR_ERROR,
              loadedModelId = modelId,
              loadedModelName = modelName,
              note = msg,
            )
          Result.failure(IllegalStateException(msg, u))
        } catch (t: Throwable) {
          closeInternal()
          val msg = t.localizedMessage ?: "Failed to initialize $modelName"
          _status.value =
            LocalEngineStatusSnapshot(
              state = LocalInferenceRuntimeState.UNSUPPORTED_DEVICE_OR_ERROR,
              loadedModelId = modelId,
              loadedModelName = modelName,
              note = msg,
            )
          Result.failure(t)
        }
      }
    }

  fun streamCompletion(
    modelId: String,
    modelName: String,
    modelPath: String,
    minRamMb: Int,
    systemInstruction: String,
    userPrompt: String,
    conversationHistory: List<LocalChatTurn> = emptyList(),
    sessionKey: String = "default",
    maxOutputTokens: Int = 720,
    temperature: Double? = null,
    topP: Double? = null,
    topK: Int? = null,
    enableThinking: Boolean = false,
  ): Flow<LocalLlmStreamEvent> =
    flow {
      val cleanUser = userPrompt.trim()
      require(cleanUser.isNotEmpty()) { "Prompt must not be blank." }

      mutex.withLock {
        // Official Qwen3 baselines:
        // Non-thinking mode: temperature = 0.7, topP = 0.8, topK = 20 (minP = 0 default)
        // Thinking mode:     temperature = 0.6, topP = 0.95, topK = 20
        val effectiveTemp = temperature ?: if (enableThinking) 0.6 else 0.7
        val effectiveTopP = topP ?: if (enableThinking) 0.95 else 0.8
        val effectiveTopK = topK ?: 20

        val maxNumTokens = resolveMaxNumTokens(modelId, modelPath)
        val clampedMaxOut =
          maxOutputTokens.coerceIn(
            192,
            (maxNumTokens * 0.36f).toInt().coerceAtLeast(256),
          )
        val totalInputBudgetTokens = (maxNumTokens - clampedMaxOut - 48).coerceAtLeast(384)
        val systemTokenCap = (totalInputBudgetTokens * 0.22f).toInt().coerceIn(110, 380)
        val safeSystem = truncateToTokenBudget(systemInstruction.trim(), systemTokenCap)
        val systemTokens = estimateTokenCount(safeSystem)

        val userTokenCap = (totalInputBudgetTokens - systemTokens - 32).coerceAtLeast(180)
        val safeUser = truncateToTokenBudget(cleanUser, minOf(userTokenCap, (totalInputBudgetTokens * 0.56f).toInt().coerceAtLeast(220)))
        val userTokens = estimateTokenCount(safeUser)

        val historyTokenBudget = (totalInputBudgetTokens - systemTokens - userTokens - 24).coerceAtLeast(0)
        val normalizedHistory = normalizeAlternatingHistory(conversationHistory)
        val trimmedHistory = trimHistoryToTokenBudget(normalizedHistory, historyTokenBudget)

        val usedInputTokens = systemTokens + userTokens + trimmedHistory.sumOf { estimateTokenCount(it.text) + 6 }
        val effectiveMaxOut =
          minOf(
            clampedMaxOut,
            (maxNumTokens - usedInputTokens - 24).coerceAtLeast(192),
          )

        emit(LocalLlmStreamEvent.Loading(modelName))

        try {
          val engine = ensureEngineReadyInternal(modelId, modelName, modelPath, minRamMb)
          val conversationSignature =
            "${modelPath}::${sessionKey}::${safeSystem.hashCode()}::${enableThinking}::${effectiveTemp}::${effectiveTopP}::${effectiveTopK}"
          val existing = activeConversation
          val canReuse =
            existing != null &&
              existing.isAlive() &&
              activeConversationKey == conversationSignature &&
              activeConversationHistory == trimmedHistory

          val conversation =
            if (canReuse) {
              existing
            } else {
              invalidateConversationInternal()
              val created =
                engine.createConversation(
                  LocalConversationRequest(
                    systemInstruction = safeSystem,
                    initialMessages = trimmedHistory,
                    temperature = effectiveTemp,
                    topP = effectiveTopP,
                    topK = effectiveTopK,
                    maxOutputTokens = effectiveMaxOut,
                    enableThinking = enableThinking,
                  ),
                )
              activeConversation = created
              activeConversationKey = conversationSignature
              activeConversationHistory = trimmedHistory
              created
            }

          _status.value =
            LocalEngineStatusSnapshot(
              state = LocalInferenceRuntimeState.RUNNING,
              loadedModelId = modelId,
              loadedModelName = modelName,
            )

          suspend fun collectSingleAttempt(conv: LocalLlmConversationHandle): Pair<String, String> {
            val filter = ThinkingTagStreamFilter()
            var emittedThinkingBanner = false
            val visibleOut = StringBuilder()

            conv.sendMessageStream(safeUser).collect { chunk ->
              if (chunk.thought.isNotEmpty() && !emittedThinkingBanner) {
                emittedThinkingBanner = true
                emit(LocalLlmStreamEvent.Thinking(modelName, chunk.thought))
              }
              if (chunk.text.isNotEmpty()) {
                val step = filter.push(chunk.text)
                if (step.thoughtDelta.isNotEmpty() && !emittedThinkingBanner) {
                  emittedThinkingBanner = true
                  emit(LocalLlmStreamEvent.Thinking(modelName, step.thoughtDelta))
                }
                if (step.visibleDelta.isNotEmpty()) {
                  visibleOut.append(step.visibleDelta)
                  emit(
                    LocalLlmStreamEvent.Delta(
                      deltaText = step.visibleDelta,
                      accumulatedText = visibleOut.toString(),
                    ),
                  )
                }
              }
            }

            val tail = filter.flush()
            if (tail.visibleDelta.isNotEmpty()) {
              visibleOut.append(tail.visibleDelta)
              emit(
                LocalLlmStreamEvent.Delta(
                  deltaText = tail.visibleDelta,
                  accumulatedText = visibleOut.toString(),
                ),
              )
            }

            val finalVisible = ThinkingTagStreamFilter.sanitizeFinalVisibleText(visibleOut.toString())
            val fallbackThought = ThinkingTagStreamFilter.sanitizeFinalVisibleText(filter.fullThoughtText())
            return finalVisible to fallbackThought
          }

          var (finalVisible, fallbackThought) = collectSingleAttempt(conversation)

          // Automatic single recovery retry on a fresh Conversation if visible output is empty
          // (e.g. abrupt EOS or model emitted only internal <think> tokens without a user-facing answer)
          if (finalVisible.isEmpty()) {
            invalidateConversationInternal()
            val recoveryHistory = trimmedHistory.takeLast(2)
            val recoveredConv =
              engine.createConversation(
                LocalConversationRequest(
                  systemInstruction = safeSystem,
                  initialMessages = recoveryHistory,
                  temperature = 0.7,
                  topP = 0.8,
                  topK = 20,
                  maxOutputTokens = effectiveMaxOut,
                  enableThinking = false,
                ),
              )
            activeConversation = recoveredConv
            activeConversationKey = conversationSignature
            activeConversationHistory = recoveryHistory
            val (retryVisible, retryThought) = collectSingleAttempt(recoveredConv)
            finalVisible = retryVisible
            if (retryThought.isNotEmpty()) {
              fallbackThought = retryThought
            }
          }

          val resolved =
            when {
              finalVisible.isNotEmpty() -> finalVisible
              fallbackThought.isNotEmpty() -> fallbackThought
              else -> ""
            }

          if (resolved.isEmpty()) {
            invalidateConversationInternal()
            val msg = "$modelName returned an empty response."
            _status.value =
              LocalEngineStatusSnapshot(
                state = LocalInferenceRuntimeState.UNSUPPORTED_DEVICE_OR_ERROR,
                loadedModelId = modelId,
                loadedModelName = modelName,
                note = msg,
              )
            throw IllegalStateException(msg)
          }

          if (finalVisible.isEmpty() && fallbackThought.isNotEmpty()) {
            emit(LocalLlmStreamEvent.Delta(resolved, resolved))
          }

          activeConversationHistory =
            activeConversationHistory +
              LocalChatTurn(isUser = true, text = safeUser) +
              LocalChatTurn(isUser = false, text = resolved)
          _status.value =
            LocalEngineStatusSnapshot(
              state = LocalInferenceRuntimeState.READY,
              loadedModelId = modelId,
              loadedModelName = modelName,
            )
          emit(LocalLlmStreamEvent.Completed(resolved))
        } catch (c: CancellationException) {
          invalidateConversationInternal()
          _status.value =
            if (activeEngine != null) {
              LocalEngineStatusSnapshot(
                state = LocalInferenceRuntimeState.READY,
                loadedModelId = loadedModelId,
                loadedModelName = modelName,
              )
            } else {
              LocalEngineStatusSnapshot(state = LocalInferenceRuntimeState.NO_MODEL_SELECTED)
            }
          throw c
        } catch (u: UnsatisfiedLinkError) {
          closeInternal()
          val msg = "Native LiteRT-LM runtime is unavailable on this ABI/device."
          _status.value =
            LocalEngineStatusSnapshot(
              state = LocalInferenceRuntimeState.UNSUPPORTED_DEVICE_OR_ERROR,
              loadedModelId = modelId,
              loadedModelName = modelName,
              note = msg,
            )
          throw IllegalStateException(msg, u)
        } catch (oom: OutOfMemoryError) {
          closeInternal()
          System.gc()
          val msg = "Device memory was exhausted while running $modelName. Try a smaller INT4 model."
          _status.value =
            LocalEngineStatusSnapshot(
              state = LocalInferenceRuntimeState.LOW_RAM_GUARDRAIL,
              note = msg,
            )
          throw IllegalStateException(msg, oom)
        } catch (t: Throwable) {
          if (activeEngine == null) {
            closeInternal()
          } else {
            invalidateConversationInternal()
          }
          val msg = t.localizedMessage ?: "Local inference error"
          _status.value =
            LocalEngineStatusSnapshot(
              state = LocalInferenceRuntimeState.UNSUPPORTED_DEVICE_OR_ERROR,
              loadedModelId = loadedModelId ?: modelId,
              loadedModelName = modelName,
              note = msg,
            )
          throw t
        }
      }
    }.flowOn(inferenceDispatcher)

  suspend fun generateCompletion(
    modelId: String,
    modelName: String,
    modelPath: String,
    minRamMb: Int,
    systemInstruction: String,
    userPrompt: String,
    conversationHistory: List<LocalChatTurn> = emptyList(),
    sessionKey: String = "oneshot",
    maxOutputTokens: Int = 640,
    temperature: Double? = null,
    topP: Double? = null,
    topK: Int? = null,
  ): Result<String> =
    try {
      var finalAnswer: String? = null
      streamCompletion(
        modelId = modelId,
        modelName = modelName,
        modelPath = modelPath,
        minRamMb = minRamMb,
        systemInstruction = systemInstruction,
        userPrompt = userPrompt,
        conversationHistory = conversationHistory,
        sessionKey = sessionKey,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature,
        topP = topP,
        topK = topK,
        enableThinking = false,
      ).collect { event ->
        if (event is LocalLlmStreamEvent.Completed) {
          finalAnswer = event.fullText
        }
      }
      val text = finalAnswer?.trim().orEmpty()
      if (text.isEmpty()) Result.failure(IllegalStateException("Local model returned an empty response."))
      else Result.success(text)
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      Result.failure(t)
    }

  private fun ensureEngineReadyInternal(
    modelId: String,
    modelName: String,
    modelPath: String,
    minRamMb: Int,
  ): LocalLlmEngineHandle {
    val modelFile = File(modelPath)
    if (!modelFile.exists() || modelFile.length() <= 0L) {
      _status.value =
        LocalEngineStatusSnapshot(
          state = LocalInferenceRuntimeState.NO_MODEL_SELECTED,
          note = "Installed model file is missing from storage.",
        )
      throw IllegalStateException("Model file not found on disk: ${modelFile.name}")
    }

    val caps = DeviceAiCapabilityInspector.inspect(context)
    if (caps.totalRamMb > 0 && caps.totalRamMb + 256 < minRamMb) {
      val msg = "Device RAM (${caps.totalRamMb} MB) is below $modelName requirement ($minRamMb MB)."
      _status.value =
        LocalEngineStatusSnapshot(
          state = LocalInferenceRuntimeState.LOW_RAM_GUARDRAIL,
          loadedModelId = modelId,
          loadedModelName = modelName,
          note = msg,
        )
      throw IllegalStateException(msg)
    }

    val targetMaxTokens = resolveMaxNumTokens(modelId, modelPath)
    if (activeEngine != null && loadedModelPath == modelPath && loadedMaxNumTokens == targetMaxTokens) {
      return activeEngine!!
    }

    closeInternal()
    _status.value =
      LocalEngineStatusSnapshot(
        state = LocalInferenceRuntimeState.LOADING,
        loadedModelId = modelId,
        loadedModelName = modelName,
        note = "Loading $modelName weights…",
      )
    val cacheDir = File(context.cacheDir, "litert_lm_cache").apply { mkdirs() }
    val engine = backendFactory.createEngine(modelPath, targetMaxTokens, cacheDir.absolutePath)
    engine.initialize()
    activeEngine = engine
    loadedModelPath = modelPath
    loadedModelId = modelId
    loadedMaxNumTokens = targetMaxTokens
    return engine
  }

  private fun resolveMaxNumTokens(modelId: String, modelPath: String): Int =
    if (modelId.contains("1_5b", ignoreCase = true) || modelPath.contains("ekv4096", ignoreCase = true)) {
      4096
    } else {
      2048
    }

  internal fun estimateTokenCount(text: String): Int {
    if (text.isEmpty()) return 0
    var nonAsciiChars = 0
    for (ch in text) {
      if (ch.code > 127) nonAsciiChars++
    }
    val asciiChars = text.length - nonAsciiChars
    val asciiTokens = (asciiChars + 2) / 3
    val nonAsciiTokens = ((nonAsciiChars * 10) + 17) / 18
    return (asciiTokens + nonAsciiTokens).coerceAtLeast(1)
  }

  internal fun truncateToTokenBudget(text: String, maxTokens: Int): String {
    if (text.isEmpty() || maxTokens <= 0) return ""
    if (estimateTokenCount(text) <= maxTokens) return text
    var hi = text.length
    var lo = 0
    while (lo < hi) {
      val mid = (lo + hi + 1) ushr 1
      if (estimateTokenCount(text.substring(0, mid)) <= maxTokens) {
        lo = mid
      } else {
        hi = mid - 1
      }
    }
    return text.substring(0, lo).trimEnd()
  }

  internal fun normalizeAlternatingHistory(history: List<LocalChatTurn>): List<LocalChatTurn> {
    if (history.isEmpty()) return emptyList()
    val merged = ArrayList<LocalChatTurn>(history.size)
    for (raw in history) {
      val clean = raw.text.trim()
      if (clean.isEmpty()) continue
      if (merged.isEmpty() && !raw.isUser) continue
      val prev = merged.lastOrNull()
      if (prev != null && prev.isUser == raw.isUser) {
        merged[merged.lastIndex] = prev.copy(text = "${prev.text}\n$clean")
      } else {
        merged.add(LocalChatTurn(isUser = raw.isUser, text = clean))
      }
    }
    if (merged.lastOrNull()?.isUser == true) {
      merged.removeAt(merged.lastIndex)
    }
    return merged
  }

  private fun trimHistoryToTokenBudget(
    history: List<LocalChatTurn>,
    maxTokens: Int,
  ): List<LocalChatTurn> {
    if (history.isEmpty() || maxTokens <= 24) return emptyList()
    val kept = ArrayList<LocalChatTurn>(history.size)
    var totalTokens = 0
    // Step backward in user+assistant pairs so conversation stays properly paired
    var idx = history.lastIndex
    while (idx >= 1) {
      val assistantTurn = history[idx]
      val userTurn = history[idx - 1]
      if (!assistantTurn.isUser && userTurn.isUser) {
        val boundedUser = truncateToTokenBudget(userTurn.text, minOf(260, maxTokens / 2))
        val boundedAssistant = truncateToTokenBudget(assistantTurn.text, minOf(320, maxTokens / 2))
        val pairTokens = estimateTokenCount(boundedUser) + estimateTokenCount(boundedAssistant) + 12
        if (totalTokens + pairTokens > maxTokens && kept.isNotEmpty()) break
        if (pairTokens <= maxTokens || kept.isEmpty()) {
          kept.add(LocalChatTurn(isUser = false, text = boundedAssistant))
          kept.add(LocalChatTurn(isUser = true, text = boundedUser))
          totalTokens += pairTokens
        }
        idx -= 2
      } else {
        idx--
      }
    }
    return kept.asReversed()
  }

  suspend fun unloadModel() {
    mutex.withLock {
      withContext(inferenceDispatcher) {
        closeInternal()
        _status.value = LocalEngineStatusSnapshot(state = LocalInferenceRuntimeState.NO_MODEL_SELECTED)
      }
    }
  }

  suspend fun unloadIfIdle() {
    if (_status.value.state == LocalInferenceRuntimeState.RUNNING) return
    if (!mutex.tryLock()) return
    try {
      if (_status.value.state == LocalInferenceRuntimeState.RUNNING) return
      withContext(inferenceDispatcher) {
        if (activeEngine != null || activeConversation != null) {
          closeInternal()
          _status.value = LocalEngineStatusSnapshot(state = LocalInferenceRuntimeState.NO_MODEL_SELECTED)
        }
      }
    } finally {
      mutex.unlock()
    }
  }

  private fun invalidateConversationInternal() {
    runCatching { activeConversation?.close() }
    activeConversation = null
    activeConversationKey = null
    activeConversationHistory = emptyList()
  }

  private fun closeInternal() {
    invalidateConversationInternal()
    runCatching { activeEngine?.close() }
    activeEngine = null
    loadedModelPath = null
    loadedModelId = null
  }

  override fun close() {
    closeInternal()
    runCatching { inferenceDispatcher.close() }
  }
}
