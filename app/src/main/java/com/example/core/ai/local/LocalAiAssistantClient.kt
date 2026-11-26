package com.example.core.ai.local

import com.example.core.ai.BookRagEngine
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.LocalAiModelEntity
import com.example.data.repository.AiAssistantClient
import com.example.data.repository.AiSchemaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONArray
import org.json.JSONObject

enum class LocalAssistantMode {
  GENERAL_OFFLINE,
  MATH_HELPER,
  CODE_HELPER,
  EXPLAIN_TEXT,
  STUDY_EXERCISES,
}

sealed class LocalAiChatEvent {
  data class LoadingModel(val modelName: String) : LocalAiChatEvent()
  data class Thinking(val modelName: String) : LocalAiChatEvent()
  data class ContentDelta(val accumulatedText: String, val modelName: String) : LocalAiChatEvent()
  data class Completed(
    val fullText: String,
    val modelName: String?,
    val usedNativeWeights: Boolean,
  ) : LocalAiChatEvent()

  data class Failed(val message: String, val cause: Throwable? = null) : LocalAiChatEvent()
}

/**
 * 100% on-device AI Assistant execution client.
 * Never makes cloud AI network calls:
 * 1. If a downloaded & verified LiteRT-LM model is selected, runs real local streaming neural
 *    inference via [LocalLlmEngine] and surfaces any real load/inference error explicitly.
 * 2. When no downloaded neural weights are installed/selected, runs deterministic on-device
 *    RAG + multilingual study synthesis without calling external APIs.
 */
class LocalAiAssistantClient(
  private val modelManager: LocalModelDownloadManager,
  private val llmEngine: LocalLlmEngine,
) : AiAssistantClient {

  override val runsOfflineOnDevice: Boolean = true

  fun streamLocalChatTurn(
    userPrompt: String,
    history: List<LocalChatTurn> = emptyList(),
    mode: LocalAssistantMode = LocalAssistantMode.GENERAL_OFFLINE,
    languageHint: String = "",
    sessionKey: String = "local_chat",
  ): Flow<LocalAiChatEvent> =
    flow {
      val clean = userPrompt.trim()
      if (clean.isEmpty()) {
        emit(LocalAiChatEvent.Failed("Please enter a message."))
        return@flow
      }

      val active = modelManager.getActiveInstalledModel()
      if (active == null) {
        val fallback = synthesizeQuickStudyResponse("$clean\n[Mode:${mode.name} Lang:$languageHint]")
        emit(LocalAiChatEvent.Completed(fallback, modelName = null, usedNativeWeights = false))
        return@flow
      }

      val systemPrompt = buildChatSystemInstruction(active, mode, languageHint)
      val maxOut =
        if (active.modelId.contains("1_5b", ignoreCase = true) || active.fileName.contains("ekv4096", ignoreCase = true)) {
          896
        } else {
          560
        }
      try {
        llmEngine
          .streamCompletion(
            modelId = active.modelId,
            modelName = active.displayName,
            modelPath = active.filePath,
            minRamMb = active.minRamMb,
            systemInstruction = systemPrompt,
            userPrompt = clean,
            conversationHistory = history,
            sessionKey = "${sessionKey}_${mode.name}",
            maxOutputTokens = maxOut,
            temperature = if (mode == LocalAssistantMode.MATH_HELPER || mode == LocalAssistantMode.CODE_HELPER) 0.25 else 0.45,
            enableThinking = false,
          )
          .collect { ev ->
            when (ev) {
              is LocalLlmStreamEvent.Loading -> emit(LocalAiChatEvent.LoadingModel(ev.modelName))
              is LocalLlmStreamEvent.Thinking -> emit(LocalAiChatEvent.Thinking(ev.modelName))
              is LocalLlmStreamEvent.Delta -> emit(LocalAiChatEvent.ContentDelta(ev.accumulatedText, active.displayName))
              is LocalLlmStreamEvent.Completed ->
                emit(LocalAiChatEvent.Completed(ev.fullText, modelName = active.displayName, usedNativeWeights = true))
            }
          }
      } catch (c: CancellationException) {
        throw c
      } catch (t: Throwable) {
        val msg = t.localizedMessage?.takeIf { it.isNotBlank() } ?: "Local model inference failed."
        emit(LocalAiChatEvent.Failed(msg, t))
      }
    }

  override suspend fun generateStructuredGuidance(prompt: String): String {
    val active = modelManager.getActiveInstalledModel()
    if (active != null) {
      val sys =
        "You are AYNOX Local AI, running 100% offline. Respond in the user's language (English, Arabic, or French). Return valid JSON ONLY matching keys: assistantSummary (string), searchQueries (array of 2-4 strings), readingPathSteps (array of objects with stage, stepTitle, searchKeyword, rationale)."
      val res =
        llmEngine.generateCompletion(
          modelId = active.modelId,
          modelName = active.displayName,
          modelPath = active.filePath,
          minRamMb = active.minRamMb,
          systemInstruction = sys,
          userPrompt = prompt,
          sessionKey = "structured_guidance",
          maxOutputTokens = 640,
          temperature = 0.25,
        )
      val raw = res.getOrElse { throw it }
      val cleaned = extractJsonObject(raw)
      if (cleaned != null && runCatching { JSONObject(cleaned) }.isSuccess) {
        return cleaned
      }
      // Preserve Qwen's actual generated answer instead of discarding it for canned text
      val userReq = prompt.substringAfter("User Request:", prompt).trim()
      val topics = extractSearchTopics(userReq)
      return JSONObject()
        .put("assistantSummary", raw.trim())
        .put("searchQueries", JSONArray(topics))
        .put("readingPathSteps", JSONArray())
        .toString()
    }
    return synthesizeStructuredGuidance(prompt)
  }

  override suspend fun generateJson(prompt: String, schemaKind: AiSchemaKind): String {
    val active = modelManager.getActiveInstalledModel()
    if (active != null) {
      val schemaHint =
        when (schemaKind) {
          AiSchemaKind.ASK_BOOK ->
            """Return ONLY valid JSON: {"answer":"...","citedChunks":[{"chunkIndex":0,"quote":"..."}]}."""
          AiSchemaKind.STUDY_SUMMARY ->
            """Return ONLY valid JSON: {"summary":"...","keyTakeaways":["...","..."]}."""
          AiSchemaKind.STUDY_QUIZ ->
            """Return ONLY valid JSON: {"title":"...","questions":[{"prompt":"...","type":"MCQ","options":["A","B","C","D"],"correctAnswer":"A","explanation":"..."}]}."""
          AiSchemaKind.FLASHCARDS ->
            """Return ONLY valid JSON: {"cards":[{"front":"...","back":"...","chapterRef":"..."}]}."""
          AiSchemaKind.GENERIC_LITE ->
            """Return ONLY valid JSON."""
        }
      val maxJsonOut =
        if (active.modelId.contains("1_5b", ignoreCase = true) || active.fileName.contains("ekv4096", ignoreCase = true)) 768 else 512
      val res =
        llmEngine.generateCompletion(
          modelId = active.modelId,
          modelName = active.displayName,
          modelPath = active.filePath,
          minRamMb = active.minRamMb,
          systemInstruction = "You are AYNOX Local AI running offline on Android. Answer thoroughly and accurately. $schemaHint",
          userPrompt = prompt,
          sessionKey = "schema_${schemaKind.name}",
          maxOutputTokens = maxJsonOut,
          temperature = 0.25,
        )
      val raw = res.getOrElse { throw it }
      val cleaned = extractJsonObject(raw)
      if (cleaned != null && runCatching { JSONObject(cleaned) }.isSuccess) {
        return cleaned
      }
      return when (schemaKind) {
        AiSchemaKind.ASK_BOOK ->
          JSONObject().put("answer", raw.trim()).put("citedChunks", JSONArray()).toString()
        AiSchemaKind.STUDY_SUMMARY ->
          JSONObject().put("summary", raw.trim()).put("keyTakeaways", JSONArray()).toString()
        else -> throw IllegalStateException("${active.displayName} returned malformed JSON for ${schemaKind.name}.")
      }
    }
    return synthesizeSchemaJson(prompt, schemaKind)
  }

  override suspend fun generateQuickText(prompt: String): String {
    val active = modelManager.getActiveInstalledModel()
    if (active != null) {
      val res =
        llmEngine.generateCompletion(
          modelId = active.modelId,
          modelName = active.displayName,
          modelPath = active.filePath,
          minRamMb = active.minRamMb,
          systemInstruction = "You are AYNOX Local AI running on-device. Answer clearly and concisely in the same language as the user (Arabic, French, or English).",
          userPrompt = prompt,
          sessionKey = "quick_text",
          maxOutputTokens = 560,
          temperature = 0.4,
        )
      return res.getOrElse { throw it }.takeIf { it.isNotBlank() }
        ?: throw IllegalStateException("${active.displayName} returned an empty response.")
    }
    return synthesizeQuickStudyResponse(prompt)
  }

  override fun streamSummary(prompt: String): Flow<String> =
    flow {
      val active = modelManager.getActiveInstalledModel()
      if (active == null) {
        emit(synthesizeQuickStudyResponse(prompt))
        return@flow
      }
      llmEngine
        .streamCompletion(
          modelId = active.modelId,
          modelName = active.displayName,
          modelPath = active.filePath,
          minRamMb = active.minRamMb,
          systemInstruction = "You are AYNOX Local AI running on-device. Summarize clearly in the same language as the passage (Arabic, French, or English).",
          userPrompt = prompt,
          sessionKey = "stream_summary",
          maxOutputTokens = 640,
          temperature = 0.35,
          enableThinking = false,
        )
        .collect { ev ->
          if (ev is LocalLlmStreamEvent.Delta) {
            emit(ev.accumulatedText)
          } else if (ev is LocalLlmStreamEvent.Completed) {
            emit(ev.fullText)
          }
        }
    }

  suspend fun runOfflineStudyPrompt(
    userPrompt: String,
    mode: LocalAssistantMode,
    languageHint: String,
    history: List<LocalChatTurn> = emptyList(),
  ): Pair<String, Boolean> {
    val clean = userPrompt.trim()
    val active = modelManager.getActiveInstalledModel()
    if (active != null) {
      val systemPrompt = buildChatSystemInstruction(active, mode, languageHint)
      val maxOut =
        if (active.modelId.contains("1_5b", ignoreCase = true) || active.fileName.contains("ekv4096", ignoreCase = true)) {
          768
        } else {
          560
        }
      val res =
        llmEngine.generateCompletion(
          modelId = active.modelId,
          modelName = active.displayName,
          modelPath = active.filePath,
          minRamMb = active.minRamMb,
          systemInstruction = systemPrompt,
          userPrompt = clean,
          conversationHistory = history,
          sessionKey = "study_${mode.name}",
          maxOutputTokens = maxOut,
          temperature = 0.35,
        )
      val text = res.getOrElse { throw it }
      if (text.isNotBlank()) {
        return text to true
      }
      throw IllegalStateException("${active.displayName} returned an empty response.")
    }
    return synthesizeQuickStudyResponse("$clean\n[Mode:${mode.name} Lang:$languageHint]") to false
  }

  private fun buildChatSystemInstruction(
    active: LocalAiModelEntity,
    mode: LocalAssistantMode,
    languageHint: String,
  ): String {
    val langRule =
      when (languageHint.lowercase()) {
        "ar" -> "Respond naturally in clear Arabic (العربية) when asked in Arabic, or match the language of the user's message."
        "fr" -> "Respond naturally in clear French (français) when asked in French, or match the language of the user's message."
        else -> "Always reply naturally in the exact same language as the user's question (Arabic, French, or English)."
      }
    val modeRule =
      when (mode) {
        LocalAssistantMode.MATH_HELPER ->
          "Act as an expert mathematics tutor. State the relevant definition or formula, show clear step-by-step calculations, and check the final result."
        LocalAssistantMode.CODE_HELPER ->
          "Act as a practical software engineering tutor. Explain concepts clearly, write clean runnable code examples, and summarize edge cases and complexity."
        LocalAssistantMode.EXPLAIN_TEXT ->
          "Explain passages clearly in plain language, break down core arguments, and define difficult terminology."
        LocalAssistantMode.STUDY_EXERCISES ->
          "Generate 3 to 5 clear study practice questions tailored to the topic, along with concise answers or solution hints."
        LocalAssistantMode.GENERAL_OFFLINE ->
          "Answer questions directly, helpfully, and accurately using structured explanations and concrete examples. Only state you are unsure if key context is genuinely missing, and explain briefly what is needed."
      }
    return "You are AYNOX AI (${active.displayName.substringBefore(" (")}), a helpful offline assistant inside AYNOX-Library. $modeRule $langRule"
  }

  companion object {
    internal fun extractJsonObject(raw: String): String? {
      val cleaned =
        raw.trim()
          .replace(Regex("```json", RegexOption.IGNORE_CASE), "")
          .replace("```", "")
          .trim()
      val start = cleaned.indexOf('{')
      val end = cleaned.lastIndexOf('}')
      if (start < 0 || end <= start) return null
      return cleaned.substring(start, end + 1)
    }

    internal fun synthesizeStructuredGuidance(prompt: String): String {
      val userReq = prompt.substringAfter("User Request:", prompt).trim()
      val keywords = extractSearchTopics(userReq)
      val lang = detectLanguage(userReq)
      val summary =
        when (lang) {
          "ar" -> "تحليل محلي بدون إنترنت: إليك مواضيع ومسار دراسة مقترح لطلبك «$userReq» من مصادر AYNOX."
          "fr" -> "Analyse locale hors ligne : voici une sélection ciblée et un parcours d'étude pour « $userReq »."
          else -> "On-device study guidance for \"$userReq\": explore the structured steps below and matching AYNOX catalog books."
        }
      val steps =
        JSONArray().apply {
          val stages =
            when (lang) {
              "ar" -> listOf("الأساسيات", "التطبيق", "التعمق")
              "fr" -> listOf("Fondations", "Pratique", "Approfondissement")
              else -> listOf("Foundations", "Core Practice", "Advanced Mastery")
            }
          keywords.take(3).forEachIndexed { idx, kw ->
            put(
              JSONObject()
                .put("stage", stages.getOrElse(idx) { "Step ${idx + 1}" })
                .put("stepTitle", kw.replaceFirstChar { it.uppercase() })
                .put("searchKeyword", kw)
                .put("rationale", summaryForKeyword(kw, lang)),
            )
          }
        }
      return JSONObject()
        .put("assistantSummary", summary)
        .put("searchQueries", JSONArray(keywords))
        .put("readingPathSteps", steps)
        .toString()
    }

    internal fun synthesizeSchemaJson(prompt: String, kind: AiSchemaKind): String =
      when (kind) {
        AiSchemaKind.ASK_BOOK -> {
          val question = prompt.substringAfter("User Question:", "").trim()
          val excerptsSection = prompt.substringBefore("User Question:")
          val numberedLines =
            excerptsSection.lines().filter { it.trim().startsWith("[") && it.contains("]:") }
          val topExcerpts =
            numberedLines.mapIndexedNotNull { idx, line ->
              val content = line.substringAfter("]:").trim()
              if (content.isBlank()) null else idx to content
            }
          val combined = topExcerpts.joinToString(" ") { it.second }.take(380)
          val lang = detectLanguage(question.ifBlank { combined })
          val answer =
            if (combined.isNotBlank()) {
              when (lang) {
                "ar" -> "بناءً على المقاطع المستخرجة محلياً من الكتاب:\n$combined"
                "fr" -> "D'après les passages extraits localement du livre :\n$combined"
                else -> "Based on the retrieved book passages:\n$combined"
              }
            } else {
              "No matching passages were found in the supplied excerpt."
            }
          val citations =
            JSONArray().apply {
              topExcerpts.take(2).forEach { (idx, content) ->
                put(JSONObject().put("chunkIndex", idx).put("quote", content.take(140)))
              }
            }
          JSONObject().put("answer", answer).put("citedChunks", citations).toString()
        }

        AiSchemaKind.STUDY_SUMMARY -> {
          val excerpt = prompt.substringAfter("Excerpt:", prompt).trim()
          val sentences = splitMeaningfulSentences(excerpt)
          val summary =
            sentences.take(3).joinToString(" ").ifBlank { excerpt.take(280) }
          val takeaways = sentences.drop(1).take(4).ifEmpty { listOf(summary.take(120)) }
          JSONObject()
            .put("summary", summary)
            .put("keyTakeaways", JSONArray(takeaways))
            .toString()
        }

        AiSchemaKind.STUDY_QUIZ -> {
          val excerpt = prompt.substringAfter("Excerpt:", prompt).trim()
          val sentences = splitMeaningfulSentences(excerpt)
          val questions = JSONArray()
          sentences.take(3).forEachIndexed { idx, sentence ->
            val clean = sentence.take(150)
            val keyWord =
              clean.split(Regex("\\s+")).firstOrNull { it.length > 5 && it.all(Char::isLetter) }
                ?: "concept"
            questions.put(
              JSONObject()
                .put("prompt", "Which statement accurately reflects section ${idx + 1} of the text?")
                .put("type", "MCQ")
                .put(
                  "options",
                  JSONArray(
                    listOf(
                      clean.take(90),
                      "None of the concepts involving $keyWord appear here",
                      "The excerpt explicitly rejects $keyWord",
                      "Only unrelated metadata is discussed",
                    ),
                  ),
                )
                .put("correctAnswer", clean.take(90))
                .put("explanation", "Grounded directly in the book excerpt: \"$clean\""),
            )
          }
          if (questions.length() == 0) {
            questions.put(
              JSONObject()
                .put("prompt", "What is the primary topic discussed in the selected book excerpt?")
                .put("type", "SHORT_ANSWER")
                .put("options", JSONArray())
                .put("correctAnswer", excerpt.take(100))
                .put("explanation", "Extracted from local text."),
            )
          }
          JSONObject()
            .put("title", "Local Offline Study Check")
            .put("questions", questions)
            .toString()
        }

        AiSchemaKind.FLASHCARDS -> {
          val excerpt = prompt.substringAfter("Excerpt:", prompt).trim()
          val sentences = splitMeaningfulSentences(excerpt)
          val cards = JSONArray()
          sentences.take(5).forEachIndexed { idx, s ->
            val words = s.split(Regex("\\s+")).filter { it.length > 4 }
            val term = words.firstOrNull() ?: "Concept ${idx + 1}"
            cards.put(
              JSONObject()
                .put("front", "Explain the role of \"$term\" from the reading")
                .put("back", s.take(180))
                .put("chapterRef", "Local Excerpt #${idx + 1}"),
            )
          }
          JSONObject().put("cards", cards).toString()
        }

        AiSchemaKind.GENERIC_LITE -> synthesizeStructuredGuidance(prompt)
      }

    internal fun synthesizeQuickStudyResponse(prompt: String): String {
      val modeMatch = Regex("""\[Mode:([A-Z_]+)\s+Lang:([a-zA-Z]+)]""").find(prompt)
      val explicitMode = modeMatch?.groupValues?.getOrNull(1).orEmpty()
      val explicitLang = modeMatch?.groupValues?.getOrNull(2)?.lowercase().orEmpty()
      val cleanPrompt = prompt.substringBefore("[Mode:").trim()
      val passage = cleanPrompt.substringAfter("Passage:", "").trim()
      val lower = SearchTextNormalizer.normalize(cleanPrompt)
      val detectedLang = detectLanguage(cleanPrompt)
      val lang =
        when {
          cleanPrompt.any { it in '\u0600'..'\u06FF' } -> "ar"
          explicitLang in setOf("ar", "fr", "en") -> explicitLang
          else -> detectedLang
        }

      if (passage.isNotBlank()) {
        val sentences = splitMeaningfulSentences(passage)
        val core = sentences.take(2).joinToString(" ").ifBlank { passage.take(220) }
        val terms =
          passage
            .split(Regex("[\\s\\p{Punct}]+"))
            .filter { it.length >= 6 }
            .distinctBy { it.lowercase() }
            .take(4)
        return when (lang) {
          "ar" ->
            buildString {
              appendLine("الشرح المحلي للمقطع المختار:")
              appendLine(core)
              if (terms.isNotEmpty()) appendLine("\nأبرز المصطلحات: ${terms.joinToString("، ")}")
              append("\n(المحرك المحلي المدمج — قم بتثبيت نموذج LiteRT-LM من تبويب النماذج المحلية لتوليد أعمق)")
            }
          "fr" ->
            buildString {
              appendLine("Explication locale du passage :")
              appendLine(core)
              if (terms.isNotEmpty()) appendLine("\nTermes clés : ${terms.joinToString(", ")}")
              append("\n(Moteur local intégré — installez un modèle LiteRT-LM pour des réponses génératives complètes)")
            }
          else ->
            buildString {
              appendLine("On-device explanation:")
              appendLine(core)
              if (terms.isNotEmpty()) appendLine("\nKey terms: ${terms.joinToString(", ")}")
              append("\n(Built-in offline analyzer — install a downloadable LiteRT-LM model in Local Models for full generative reasoning)")
            }
        }
      }

      val isMath =
        explicitMode == LocalAssistantMode.MATH_HELPER.name ||
          lower.containsAny(
            "algebra", "algebre", "calculus", "analyse", "math", "equation", "derivative",
            "integral", "matrix", "linear", "theorem", "limit", "probability", "جبر", "تفاضل", "تكامل", "معادلة", "رياضيات",
          )
      val isCode =
        explicitMode == LocalAssistantMode.CODE_HELPER.name ||
          lower.containsAny(
            "code", "program", "kotlin", "python", "java", "algorithm", "algorithme", "complexity", "recursion",
            "array", "tree", "graph", "sql", "c++", "asd", "structure de donnees", "برمجة", "خوارزمية", "كود",
          )
      val isExercises =
        explicitMode == LocalAssistantMode.STUDY_EXERCISES.name ||
          lower.contains("study_exercises") ||
          lower.containsAny("exercise", "quiz", "practice", "تمرين", "تمارين", "exercice")

      if (isExercises) {
        return when (lang) {
          "ar" ->
            """
            تمارين مراجعة سريعة (وضع محلي دون إنترنت):
            1. صِغ التعريف الأساسي للمفهوم بأسلوبك في جملتين.
            2. حدد الشروط أو الفرضيات اللازمة لتطبيق القاعدة.
            3. حل مثالاً تطبيقياً ثم تحقق من الحالات الحدية.
            (لإنشاء أسئلة متقدمة مباشرة، قم بتثبيت نموذج Qwen أو DeepSeek-R1 في تبويب النماذج المحلية)
            """.trimIndent()
          "fr" ->
            """
            Exercices d'étude rapides (mode local hors ligne) :
            1. Reformulez la définition principale du concept en deux phrases claires.
            2. Listez les hypothèses ou conditions nécessaires à son application.
            3. Résolvez un exemple concret puis vérifiez les cas limites.
            (Installez un modèle local Qwen3 ou DeepSeek-R1 dans « Modèles locaux » pour des exercices génératifs sur mesure)
            """.trimIndent()
          else ->
            """
            Offline Study Exercises Checklist:
            1. State the core definition and theorem/concept in your own words.
            2. Identify every required precondition before applying the rule.
            3. Work through one concrete example and one edge case without notes.
            (Install a downloaded LiteRT-LM model in Local Models for custom generative problem sets.)
            """.trimIndent()
        }
      }

      if (isMath) {
        return when (lang) {
          "ar" ->
            """
            مساعد الرياضيات المحلي:
            • ابدأ بتحديد المعطيات والمجاهيل بوضوح وكتابة المجال الرياضي (ℝ، ℤ، ℂ).
            • للجبر الخطي والتحليل: تحقّق من الاستقلال الخطي أو النهايات والاتصال قبل الاشتقاق.
            • قسّم الحل إلى: 1) الصيغة العامة 2) التعويض المنظم 3) التحقق من النتيجة.
            (لحل المعادلات والاشتقاقات المعقدة خطوة بخطوة محلياً، نزّل نموذج DeepSeek-R1 1.5B من النماذج المحلية)
            """.trimIndent()
          "fr" ->
            """
            Assistant Mathématiques (hors ligne) :
            • Posez d'abord le domaine de définition et les hypothèses du problème.
            • En Algèbre / Analyse 1 : vérifiez les propriétés structurelles (linéarité, continuité, bornes) avant le calcul.
            • Découpez la preuve en : 1) Définition 2) Étapes algébriques 3) Vérification d'un cas particulier.
            (Téléchargez DeepSeek-R1 1.5B dans Modèles locaux pour des démonstrations détaillées.)
            """.trimIndent()
          else ->
            """
            Local Mathematics Guide (Offline):
            • Define variables, domain constraints, and target quantity before computing.
            • Algebra & Calculus workflow: simplify expressions -> apply core identity/rule -> verify boundary values.
            • Linear Algebra checks: confirm dimensions, invertibility (det != 0), and basis properties first.
            (Download DeepSeek-R1 1.5B in Local Models for full step-by-step neural math derivations.)
            """.trimIndent()
        }
      }

      if (isCode) {
        return when (lang) {
          "ar" ->
            """
            مساعد البرمجة المحلي:
            • حدد المدخلات والمخرجات وحالات الحافة (فارغ، عنصر واحد، قيم متطرفة).
            • اختر بنية البيانات المناسبة (HashMap لـ O(1)، شجرة متوازنة لـ O(log n)، طابور أو مكدس).
            • راجع التعقيد الزمني والمكاني قبل كتابة الكود النهائي.
            (نزّل نموذج DeepSeek-R1 1.5B أو Qwen2.5 1.5B من النماذج المحلية لكتابة وشرح الأكواد محلياً)
            """.trimIndent()
          "fr" ->
            """
            Assistant Programmation (hors ligne) :
            • Spécifiez les entrées, sorties et cas limites (tableau vide, taille 1, doublons).
            • Choisissez la structure adaptée (Table de hachage O(1), Pile/File, Arbre O(log n)).
            • Analysez toujours la complexité temporelle et spatiale de l'algorithme.
            (Installez DeepSeek-R1 1.5B ou Qwen2.5 1.5B dans Modèles locaux pour générer et déboguer du code hors ligne.)
            """.trimIndent()
          else ->
            """
            Local Programming Assistant (Offline):
            • Clarify input/output types and edge cases (empty input, single element, duplicates).
            • Pick the right data structure (HashMap for O(1) lookup, Stack/Queue for traversal, Binary Search O(log n)).
            • Verify time and space complexity before refactoring.
            (Download DeepSeek-R1 1.5B or Qwen2.5 1.5B in Local Models for full on-device code generation & debugging.)
            """.trimIndent()
        }
      }

      return when (lang) {
        "ar" -> "الوضع المحلي المدمج جاهز: اسأل عن كتبك المحمّلة، أو اختر تبويب «النماذج المحلية» لتحميل نموذج ذكاء اصطناعي يعمل بالكامل على جهازك دون اتصال."
        "fr" -> "Mode local prêt : posez vos questions sur vos livres téléchargés ou installez un modèle LiteRT-LM dans « Modèles locaux » pour une IA générative 100 % hors ligne."
        else -> "AYNOX Local AI is running offline without cloud calls. Ask about your downloaded books or download a LiteRT-LM model in the Local Models tab for full neural conversations."
      }
    }

    private fun detectLanguage(text: String): String {
      if (text.any { it in '\u0600'..'\u06FF' }) return "ar"
      val norm = " ${text.lowercase()} "
      val frHints =
        listOf(
          " le ", " la ", " les ", " des ", " un ", " une ", " pour ", " avec ", " dans ", " sur ",
          " comment ", " pourquoi ", " algèbre", " algebre", " algorithme", " analyse", " optimiser",
          " livre", " résumé", " expliquer", " exercice", " mathématiques", " mathematiques",
        )
      if (frHints.any { norm.contains(it) }) return "fr"
      return "en"
    }

    private fun extractSearchTopics(prompt: String): List<String> {
      val stop =
        setOf(
          "build", "a", "an", "the", "recommend", "suggest", "create", "reading", "path",
          "plan", "books", "book", "on", "about", "for", "with", "and", "of", "in",
          "beginner", "intermediate", "advanced", "daily", "minute", "please", "help",
          "accessible", "classic", "explain", "solve", "what", "is", "how",
        )
      val cleanTokens =
        prompt.split(Regex("[\\s\\p{Punct}]+"))
          .map { it.trim() }
          .filter { it.length >= 2 && it.lowercase() !in stop && !it.all(Char::isDigit) }
      val phrase = cleanTokens.take(3).joinToString(" ").ifBlank { prompt.take(40) }
      return buildList {
        if (phrase.isNotBlank()) add(phrase)
        cleanTokens.firstOrNull()?.takeIf { it != phrase }?.let { add(it) }
        cleanTokens.drop(1).firstOrNull()?.takeIf { it !in this }?.let { add(it) }
      }.distinct().ifEmpty { listOf("Mathematics", "Literature") }
    }

    private fun summaryForKeyword(keyword: String, lang: String): String =
      when (lang) {
        "ar" -> "يغطي المفاهيم الأساسية والتطبيقات العملية في $keyword."
        "fr" -> "Couvre les fondations et applications essentielles autour de $keyword."
        else -> "Builds core intuition and reference depth for $keyword."
      }

    private fun splitMeaningfulSentences(text: String): List<String> =
      text
        .replace(Regex("\\s+"), " ")
        .split(Regex("(?<=[.!?؟])\\s+"))
        .map { it.trim() }
        .filter { it.length >= 24 }

    private fun String.containsAny(vararg needles: String): Boolean = needles.any { this.contains(it) }
  }
}
