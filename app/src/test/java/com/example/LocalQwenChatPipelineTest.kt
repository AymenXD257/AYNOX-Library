package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.local.LitertLmTemplateCompat
import com.example.core.ai.local.LocalAiAssistantClient
import com.example.core.ai.local.LocalAiChatEvent
import com.example.core.ai.local.LocalAssistantMode
import com.example.core.ai.local.LocalChatTurn
import com.example.core.ai.local.LocalConversationRequest
import com.example.core.ai.local.LocalInferenceRuntimeState
import com.example.core.ai.local.LocalLlmBackendFactory
import com.example.core.ai.local.LocalLlmChunk
import com.example.core.ai.local.LocalLlmConversationHandle
import com.example.core.ai.local.LocalLlmEngine
import com.example.core.ai.local.LocalLlmEngineHandle
import com.example.core.ai.local.LocalLlmStreamEvent
import com.example.core.ai.local.LocalModelDownloadManager
import com.example.core.ai.local.ThinkingTagStreamFilter
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.network.NetworkModule
import com.example.data.local.AppDatabase
import com.example.data.local.LocalAiModelEntity
import com.example.data.local.PreferencesStore
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.AiAssistantChatMode
import com.example.ui.viewmodel.AiAssistantViewModel
import com.example.ui.viewmodel.AiWorkspaceTab
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalQwenChatPipelineTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  private fun setNetworkOnline(online: Boolean) {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val activeNet = cm.activeNetwork
    val shadowCm = Shadows.shadowOf(cm)
    if (online) {
      val caps = ShadowNetworkCapabilities.newInstance()
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
      if (activeNet != null) {
        shadowCm.setNetworkCapabilities(activeNet, caps)
        shadowCm.networkCallbacks.forEach { cb ->
          cb.onAvailable(activeNet)
          cb.onCapabilitiesChanged(activeNet, caps)
        }
      }
    } else if (activeNet != null) {
      shadowCm.networkCallbacks.forEach { cb -> cb.onLost(activeNet) }
    }
  }

  private fun waitForConditionMain(
    timeoutMs: Long = 4_000L,
    description: () -> String = { "condition" },
    predicate: () -> Boolean,
  ) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
      if (predicate()) return
      Thread.sleep(20L)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(40L, TimeUnit.MILLISECONDS)
    assertTrue("Timed out waiting for ${description()}", predicate())
  }

  @Test
  fun `ThinkingTagStreamFilter strips split think blocks cleanly while preserving visible answer tokens`() {
    val filter = ThinkingTagStreamFilter()
    val chunks = listOf("<thi", "nk>Internal", " reasoning", "</th", "ink>\n\n", "Linear equation: ", "2x + 3 = 7 -> x = 2.")
    val emittedVisible = StringBuilder()
    val emittedThought = StringBuilder()

    chunks.forEach { part ->
      val step = filter.push(part)
      emittedVisible.append(step.visibleDelta)
      emittedThought.append(step.thoughtDelta)
    }
    val tail = filter.flush()
    emittedVisible.append(tail.visibleDelta)
    emittedThought.append(tail.thoughtDelta)

    assertEquals("Linear equation: 2x + 3 = 7 -> x = 2.", emittedVisible.toString().trim())
    assertEquals("Internal reasoning", emittedThought.toString().trim())
  }

  @Test
  fun `LocalLlmEngine reuses conversations, seeds history, configures Qwen ThinkingConfig and maxNumTokens, and supports cancel`() = runBlocking {
    val tmpDir = File(context.cacheDir, "fake_qwen_${System.currentTimeMillis()}").apply { mkdirs() }
    val modelFile = File(tmpDir, "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm").apply { writeBytes(ByteArray(2048) { 1 }) }
    val largeModelFile = File(tmpDir, "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm").apply { writeBytes(ByteArray(2048) { 2 }) }

    val observedMaxTokens = mutableListOf<Int>()
    val capturedRequests = mutableListOf<LocalConversationRequest>()
    val capturedUserInputs = mutableListOf<String>()
    val conversationCreateCount = AtomicInteger(0)
    val cancelCalled = AtomicBoolean(false)
    var aliveFlag = true

    val fakeFactory =
      object : LocalLlmBackendFactory {
        override fun createEngine(modelPath: String, maxNumTokens: Int, cacheDir: String): LocalLlmEngineHandle {
          observedMaxTokens.add(maxNumTokens)
          return object : LocalLlmEngineHandle {
            override fun initialize() = Unit

            override fun createConversation(request: LocalConversationRequest): LocalLlmConversationHandle {
              conversationCreateCount.incrementAndGet()
              capturedRequests.add(request)
              return object : LocalLlmConversationHandle {
                override fun isAlive(): Boolean = aliveFlag

                override fun cancelProcess() {
                  cancelCalled.set(true)
                }

                override fun sendMessageStream(userMessage: String): Flow<LocalLlmChunk> =
                  flow {
                    capturedUserInputs.add(userMessage)
                    if (userMessage.contains("SLOW_CANCEL")) {
                      emit(LocalLlmChunk(thought = "thinking step..."))
                      delay(40L)
                      emit(LocalLlmChunk(text = "Partial"))
                      delay(500L)
                    } else {
                      emit(LocalLlmChunk(text = "<think>draft</think>"))
                      emit(LocalLlmChunk(text = "Answer to: "))
                      emit(LocalLlmChunk(text = userMessage))
                    }
                  }

                override fun close() = Unit
              }
            }

            override fun close() = Unit
          }
        }
      }

    val engine = LocalLlmEngine(context, fakeFactory)
    try {
      // Turn 1
      val ev1 =
        engine.streamCompletion(
          modelId = "qwen3_0_6b_int4",
          modelName = "Qwen3 0.6B",
          modelPath = modelFile.absolutePath,
          minRamMb = 1024,
          systemInstruction = "Be concise.",
          userPrompt = "Explain basic algebra with an example.",
          conversationHistory = emptyList(),
          sessionKey = "chat1",
        ).toList()

      assertTrue(ev1.any { it is LocalLlmStreamEvent.Delta })
      val completed1 = ev1.filterIsInstance<LocalLlmStreamEvent.Completed>().single()
      assertEquals("Answer to: Explain basic algebra with an example.", completed1.fullText)
      assertEquals(listOf(2048), observedMaxTokens)
      assertFalse("Thinking should default to disabled for clean direct answers", capturedRequests.first().enableThinking)
      assertEquals(1, conversationCreateCount.get())

      // Turn 2 with matching prior history reuses active alive conversation without recreating KV cache!
      val historyAfterTurn1 =
        listOf(
          LocalChatTurn(isUser = true, text = "Explain basic algebra with an example."),
          LocalChatTurn(isUser = false, text = completed1.fullText),
        )
      val ev2 =
        engine.streamCompletion(
          modelId = "qwen3_0_6b_int4",
          modelName = "Qwen3 0.6B",
          modelPath = modelFile.absolutePath,
          minRamMb = 1024,
          systemInstruction = "Be concise.",
          userPrompt = "Now give another example.",
          conversationHistory = historyAfterTurn1,
          sessionKey = "chat1",
        ).toList()

      assertEquals(1, conversationCreateCount.get())
      val completed2 = ev2.filterIsInstance<LocalLlmStreamEvent.Completed>().single()
      assertEquals("Answer to: Now give another example.", completed2.fullText)

      // If conversation dies, recreating it seeds full multi-turn initialMessages cleanly
      aliveFlag = false
      val ev3 =
        engine.streamCompletion(
          modelId = "qwen3_0_6b_int4",
          modelName = "Qwen3 0.6B",
          modelPath = modelFile.absolutePath,
          minRamMb = 1024,
          systemInstruction = "Be concise.",
          userPrompt = "Summarize both examples.",
          conversationHistory =
            historyAfterTurn1 +
              listOf(
                LocalChatTurn(isUser = true, text = "Now give another example."),
                LocalChatTurn(isUser = false, text = completed2.fullText),
              ),
          sessionKey = "chat1",
        ).toList()
      assertEquals(2, conversationCreateCount.get())
      assertEquals(4, capturedRequests.last().initialMessages.size)
      assertTrue(ev3.any { it is LocalLlmStreamEvent.Completed })

      // 4K context model selects 4096 maxNumTokens
      aliveFlag = true
      engine.generateCompletion(
        modelId = "qwen2_5_1_5b_q8",
        modelName = "Qwen2.5 1.5B",
        modelPath = largeModelFile.absolutePath,
        minRamMb = 1024,
        systemInstruction = "Sys",
        userPrompt = "Test 4k context",
      ).getOrThrow()
      assertEquals(listOf(2048, 4096), observedMaxTokens)

      // Cancellation invokes cancelProcess cleanly and leaves engine READY
      val cancelJob =
        launch {
          runCatching {
            engine.streamCompletion(
              modelId = "qwen2_5_1_5b_q8",
              modelName = "Qwen2.5 1.5B",
              modelPath = largeModelFile.absolutePath,
              minRamMb = 1024,
              systemInstruction = "Sys",
              userPrompt = "SLOW_CANCEL",
              sessionKey = "cancel_test",
            ).toList()
          }
        }
      delay(80L)
      engine.cancelActiveGeneration()
      cancelJob.cancel()
      cancelJob.join()
      assertTrue("cancelActiveGeneration must call conversation.cancelProcess()", cancelCalled.get())
      assertEquals(LocalInferenceRuntimeState.READY, engine.status.value.state)
    } finally {
      engine.close()
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun `LocalAiAssistantClient streams Qwen responses offline across EN AR FR and surfaces real active-model errors instead of faking replies`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val tmpDir = File(context.filesDir, "qwen_client_${System.currentTimeMillis()}").apply { mkdirs() }
    val modelFile = File(tmpDir, "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm").apply { writeBytes(ByteArray(1024) { 3 }) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var failMode: Throwable? = null
    val recordedInitialHistorySizes = mutableListOf<Int>()

    val fakeFactory =
      object : LocalLlmBackendFactory {
        override fun createEngine(modelPath: String, maxNumTokens: Int, cacheDir: String): LocalLlmEngineHandle =
          object : LocalLlmEngineHandle {
            override fun initialize() {
              failMode?.let { throw it }
            }

            override fun createConversation(request: LocalConversationRequest): LocalLlmConversationHandle {
              recordedInitialHistorySizes.add(request.initialMessages.size)
              return object : LocalLlmConversationHandle {
                override fun isAlive(): Boolean = false

                override fun cancelProcess() = Unit

                override fun sendMessageStream(userMessage: String): Flow<LocalLlmChunk> =
                  flow {
                    failMode?.let { throw it }
                    val reply =
                      when {
                        userMessage.any { it in '\u0600'..'\u06FF' } ->
                          "المعادلة من الدرجة الأولى هي معادلة على الشكل ax + b = 0، مثال: 2x - 6 = 0 إذن x = 3."
                        userMessage.contains("premier degré", ignoreCase = true) ->
                          "Une équation du premier degré a la forme ax + b = 0, par exemple 3x + 6 = 0 donne x = -2."
                        userMessage.contains("another example", ignoreCase = true) ->
                          "Follow-up example (history=${request.initialMessages.size}): 5x - 10 = 0 gives x = 2."
                        else ->
                          "Basic algebra solves equations for unknown variables, e.g. 2x + 4 = 10 -> x = 3."
                      }
                    emit(LocalLlmChunk(text = reply.take(24)))
                    emit(LocalLlmChunk(text = reply.drop(24)))
                  }

                override fun close() = Unit
              }
            }

            override fun close() = Unit
          }
      }

    try {
      setNetworkOnline(false)
      val manager =
        LocalModelDownloadManager(
          context = context,
          client = NetworkModule.createOkHttpClient(),
          libraryDao = db.libraryDao(),
          preferencesStore = PreferencesStore(context),
          scope = scope,
          storageDirOverride = tmpDir,
        )
      db.libraryDao().upsertLocalAiModel(
        LocalAiModelEntity(
          modelId = "qwen3_0_6b_int4",
          displayName = "Qwen3 0.6B (Fast Compact)",
          fileName = modelFile.name,
          filePath = modelFile.absolutePath,
          fileSizeBytes = modelFile.length(),
          sha256 = "dummy",
          quantization = "INT4 Dynamic",
          minRamMb = 1024,
          languagesCsv = "en,ar,fr",
          isSelected = true,
        ),
      )

      val engine = LocalLlmEngine(context, fakeFactory)
      val client = LocalAiAssistantClient(manager, engine)

      // 1. English + follow-up
      val enEvents =
        client.streamLocalChatTurn(
          userPrompt = "Explain basic algebra with an example.",
          mode = LocalAssistantMode.GENERAL_OFFLINE,
        ).toList()
      val enFinal = enEvents.filterIsInstance<LocalAiChatEvent.Completed>().single()
      assertTrue(enFinal.usedNativeWeights)
      assertTrue(enFinal.fullText.contains("2x + 4 = 10"))

      val followEvents =
        client.streamLocalChatTurn(
          userPrompt = "Now give another example.",
          history =
            listOf(
              LocalChatTurn(true, "Explain basic algebra with an example."),
              LocalChatTurn(false, enFinal.fullText),
            ),
        ).toList()
      val followFinal = followEvents.filterIsInstance<LocalAiChatEvent.Completed>().single()
      assertTrue("Follow-up must receive prior turns (history=2)", followFinal.fullText.contains("history=2"))

      // 2. Arabic offline
      val arFinal =
        client.streamLocalChatTurn("اشرح لي المعادلات من الدرجة الأولى.", languageHint = "ar")
          .toList()
          .filterIsInstance<LocalAiChatEvent.Completed>()
          .single()
      assertTrue(arFinal.fullText.contains("ax + b = 0"))

      // 3. French offline
      val frFinal =
        client.streamLocalChatTurn("Explique les équations du premier degré.", languageHint = "fr")
          .toList()
          .filterIsInstance<LocalAiChatEvent.Completed>()
          .single()
      assertTrue(frFinal.fullText.contains("ax + b = 0"))

      // 4. Active model error MUST surface explicitly instead of canned fallback!
      failMode = UnsatisfiedLinkError("liblitertlm_jni.so missing on host JVM")
      val failEvents = client.streamLocalChatTurn("Hello Qwen").toList()
      val failed = failEvents.filterIsInstance<LocalAiChatEvent.Failed>().singleOrNull()
      assertNotNull("Active model error must emit Failed, never fake canned reply", failed)
      assertTrue(failed!!.message.contains("Native LiteRT-LM runtime is unavailable"))

      engine.close()
    } finally {
      db.close()
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun `AiAssistantScreen sends Qwen prompt immediately, enters Local Chat mode when model is installed, and surfaces real error with Retry instead of faking response`() {
    setNetworkOnline(false)
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val dummyModel = File(container.localModelDownloadManager.modelsDir, "Qwen3-0.6B_ui_test.litertlm").apply {
      writeBytes(ByteArray(1024) { 7 })
    }

    try {
      runBlocking {
        container.libraryDao.upsertLocalAiModel(
          LocalAiModelEntity(
            modelId = "qwen3_0_6b_int4",
            displayName = "Qwen3 0.6B (Fast Compact)",
            fileName = dummyModel.name,
            filePath = dummyModel.absolutePath,
            fileSizeBytes = dummyModel.length(),
            sha256 = "ui_test",
            quantization = "INT4 Dynamic",
            minRamMb = 1024,
            languagesCsv = "en,ar,fr",
            isSelected = true,
          ),
        )
      }

      val vm = AiAssistantViewModel(container)
      vm.selectWorkspaceTab(AiWorkspaceTab.DISCOVERY)
      waitForConditionMain(3_000L, { "ViewModel auto-switches to LOCAL_CHAT when Qwen is installed" }) {
        vm.uiState.value.chatMode == AiAssistantChatMode.LOCAL_CHAT
      }

      composeRule.setContent {
        CompositionLocalProvider(LocalAynoxStrings provides EnglishStrings) {
          AynoxLibraryTheme {
            AiAssistantScreen(
              viewModel = vm,
              onBack = {},
              onOpenBookDetail = {},
              onOpenReader = {},
            )
          }
        }
      }
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("ai_mode_local_chat").assertIsDisplayed()

      val prompt = "Explain basic algebra with an example."
      composeRule.onNodeWithTag("ai_prompt_input").performTextInput(prompt)
      composeRule.onNodeWithTag("ai_send_btn").performClick()

      waitForConditionMain(4_000L, { "User prompt rendered and thinking finished with explicit error on JVM" }) {
        !vm.uiState.value.isThinking && vm.uiState.value.messages.any { it.isError }
      }
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("ai_user_bubble").assertIsDisplayed()
      composeRule.onNodeWithText(prompt).assertIsDisplayed()
      composeRule.onNodeWithTag("ai_error_bubble").assertIsDisplayed()
      composeRule.onNodeWithTag("ai_retry_btn").assertIsDisplayed()
    } finally {
      runBlocking {
        container.localLlmEngine.unloadModel()
        container.libraryDao.deleteLocalAiModel("qwen3_0_6b_int4")
      }
      dummyModel.delete()
    }
  }

  @Test
  fun `LocalLlmEngine normalizes alternating history, strips Qwen control tokens, estimates EN AR FR tokens, and retries once on empty output`() = runBlocking {
    val tmpDir = File(context.cacheDir, "qwen_retry_${System.currentTimeMillis()}").apply { mkdirs() }
    val modelFile = File(tmpDir, "Qwen3-0.6B_retry.litertlm").apply { writeBytes(ByteArray(1024) { 4 }) }
    val attempts = AtomicInteger(0)

    val retryFakeFactory =
      object : LocalLlmBackendFactory {
        override fun createEngine(modelPath: String, maxNumTokens: Int, cacheDir: String): LocalLlmEngineHandle =
          object : LocalLlmEngineHandle {
            override fun initialize() = Unit

            override fun createConversation(request: LocalConversationRequest): LocalLlmConversationHandle =
              object : LocalLlmConversationHandle {
                override fun isAlive(): Boolean = false
                override fun cancelProcess() = Unit

                override fun sendMessageStream(userMessage: String): Flow<LocalLlmChunk> =
                  flow {
                    val call = attempts.incrementAndGet()
                    if (call == 1) {
                      emit(LocalLlmChunk(text = "<think>internal only</think><|im_end|>"))
                    } else {
                      emit(LocalLlmChunk(text = "<|im_start|>assistant\n"))
                      emit(LocalLlmChunk(text = "Result: 2x = 8 so x = 4.<|im_end|>"))
                    }
                  }

                override fun close() = Unit
              }

            override fun close() = Unit
          }
      }

    val engine = LocalLlmEngine(context, retryFakeFactory)
    try {
      // Multilingual token estimation
      val arTokens = engine.estimateTokenCount("اشرح لي المعادلات الرياضية خطوة بخطوة")
      val frTokens = engine.estimateTokenCount("Expliquez les équations linéaires simplement.")
      val enTokens = engine.estimateTokenCount("Solve 2x = 8 step by step.")
      assertTrue(arTokens > 8)
      assertTrue(frTokens > 8)
      assertTrue(enTokens > 4)

      // Alternating history normalization drops leading assistant turns, merges consecutive roles, and drops trailing user turn
      val normalized =
        engine.normalizeAlternatingHistory(
          listOf(
            LocalChatTurn(isUser = false, text = "Stray opener"),
            LocalChatTurn(isUser = true, text = "Q1 part A"),
            LocalChatTurn(isUser = true, text = "Q1 part B"),
            LocalChatTurn(isUser = false, text = "A1"),
            LocalChatTurn(isUser = true, text = "Unanswered trailing user turn"),
          ),
        )
      assertEquals(2, normalized.size)
      assertTrue(normalized[0].isUser)
      assertTrue(normalized[0].text.contains("Q1 part A") && normalized[0].text.contains("Q1 part B"))
      assertFalse(normalized[1].isUser)
      assertEquals("A1", normalized[1].text)

      // Control token sanitization
      val sanitized =
        ThinkingTagStreamFilter.sanitizeFinalVisibleText("stale preamble</think><|im_start|>assistant\nClean answer<|im_end|>")
      assertEquals("Clean answer", sanitized)

      // Empty visible first pass triggers 1 automatic recovery retry and returns real clean result
      val events =
        engine.streamCompletion(
          modelId = "qwen3_0_6b_int4",
          modelName = "Qwen3 0.6B",
          modelPath = modelFile.absolutePath,
          minRamMb = 1024,
          systemInstruction = "Answer concisely.",
          userPrompt = "Solve 2x = 8",
          conversationHistory = normalized,
          sessionKey = "retry_test",
        ).toList()

      assertEquals(2, attempts.get())
      val completed = events.filterIsInstance<LocalLlmStreamEvent.Completed>().single()
      assertEquals("Result: 2x = 8 so x = 4.", completed.fullText)
    } finally {
      engine.close()
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun `AiAssistantViewModel defaults to DISCOVERY tab ready for local AI chat`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val container = (app as AynoxApplication).container
    val vm = AiAssistantViewModel(container)
    assertEquals(AiWorkspaceTab.DISCOVERY, vm.activeTab.value)
  }

  @Test
  fun `LiteRT-LM 0_17_1 and kotlinx-coroutines 1_11_0 binary ABI includes SendChannel close_default and NativeLibraryLoader`() {
    val sendChannelClass = Class.forName("kotlinx.coroutines.channels.SendChannel")
    val closeDefault =
      sendChannelClass.getMethod(
        "close\$default",
        sendChannelClass,
        Throwable::class.java,
        Int::class.javaPrimitiveType,
        Any::class.java,
      )
    assertTrue(
      "SendChannel.close\$default must be static and return boolean",
      java.lang.reflect.Modifier.isStatic(closeDefault.modifiers) &&
        closeDefault.returnType == Boolean::class.javaPrimitiveType,
    )

    val loaderClass = Class.forName("com.google.ai.edge.litertlm.NativeLibraryLoader")
    val nativeCheckLoaded = loaderClass.getDeclaredMethod("nativeCheckLoaded")
    assertTrue(
      "NativeLibraryLoader.nativeCheckLoaded must be declared",
      java.lang.reflect.Modifier.isNative(nativeCheckLoaded.modifiers),
    )

    assertNotNull(Class.forName("com.google.ai.edge.litertlm.Conversation"))
    assertNotNull(Class.forName("com.google.ai.edge.litertlm.ThinkingConfig"))
  }

  @Test
  fun `ThinkingTagStreamFilter strips split im_end control tokens across chunks and trims leading newlines after think`() {
    val filter = ThinkingTagStreamFilter()
    val chunks = listOf("<think>\n\n</thi", "nk>\n\n", "Hello! How can I ", "help you today?<|im_", "end|>")
    val deltas = mutableListOf<String>()
    val visible = StringBuilder()

    chunks.forEach { part ->
      val step = filter.push(part)
      if (step.visibleDelta.isNotEmpty()) {
        deltas.add(step.visibleDelta)
        visible.append(step.visibleDelta)
      }
    }
    val tail = filter.flush()
    if (tail.visibleDelta.isNotEmpty()) {
      deltas.add(tail.visibleDelta)
      visible.append(tail.visibleDelta)
    }

    assertEquals("Hello! How can I help you today?", visible.toString())
    assertTrue("No intermediate delta may leak partial control token fragments", deltas.none { it.contains("|im_") || it.contains("<|") })
    assertFalse("Visible answer must not start with blank lines", visible.toString().startsWith("\n"))
  }

  @Test
  fun `LocalLlmEngine applies Qwen3 non-thinking (0_7, 0_8, 20) and thinking (0_6, 0_95, 20) sampling baselines`() = runBlocking {
    val tmpDir = File(context.cacheDir, "qwen_sampling_${System.currentTimeMillis()}").apply { mkdirs() }
    val modelFile = File(tmpDir, "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm").apply { writeBytes(ByteArray(1024) { 5 }) }
    val requests = mutableListOf<LocalConversationRequest>()

    val factory =
      object : LocalLlmBackendFactory {
        override fun createEngine(modelPath: String, maxNumTokens: Int, cacheDir: String): LocalLlmEngineHandle =
          object : LocalLlmEngineHandle {
            override fun initialize() = Unit

            override fun createConversation(request: LocalConversationRequest): LocalLlmConversationHandle {
              requests.add(request)
              return object : LocalLlmConversationHandle {
                override fun isAlive(): Boolean = false
                override fun cancelProcess() = Unit
                override fun sendMessageStream(userMessage: String): Flow<LocalLlmChunk> =
                  flow {
                    if (request.enableThinking) {
                      emit(LocalLlmChunk(text = "<think>step</think>Thoughtful answer."))
                    } else {
                      emit(LocalLlmChunk(text = "Direct answer."))
                    }
                  }

                override fun close() = Unit
              }
            }

            override fun close() = Unit
          }
      }

    val engine = LocalLlmEngine(context, factory)
    try {
      val nonThinkingDone =
        engine.streamCompletion(
          modelId = "qwen3_0_6b_int4",
          modelName = "Qwen3 0.6B",
          modelPath = modelFile.absolutePath,
          minRamMb = 1024,
          systemInstruction = LocalAiAssistantClient.AYNOX_BASE_SYSTEM_PROMPT,
          userPrompt = "hi",
          sessionKey = "non_think",
          enableThinking = false,
        ).toList().filterIsInstance<LocalLlmStreamEvent.Completed>().single()

      assertEquals("Direct answer.", nonThinkingDone.fullText)
      assertEquals(0.7, requests[0].temperature, 0.0001)
      assertEquals(0.8, requests[0].topP, 0.0001)
      assertEquals(20, requests[0].topK)
      assertFalse(requests[0].enableThinking)

      val thinkingDone =
        engine.streamCompletion(
          modelId = "qwen3_0_6b_int4",
          modelName = "Qwen3 0.6B",
          modelPath = modelFile.absolutePath,
          minRamMb = 1024,
          systemInstruction = LocalAiAssistantClient.AYNOX_BASE_SYSTEM_PROMPT,
          userPrompt = "explain basic algebra",
          sessionKey = "think",
          enableThinking = true,
        ).toList().filterIsInstance<LocalLlmStreamEvent.Completed>().single()

      assertEquals("Thoughtful answer.", thinkingDone.fullText)
      assertEquals(0.6, requests[1].temperature, 0.0001)
      assertEquals(0.95, requests[1].topP, 0.0001)
      assertEquals(20, requests[1].topK)
      assertTrue(requests[1].enableThinking)
    } finally {
      engine.close()
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun `LocalAiAssistantClient uses friendly direct system prompt without uncertainty apology triggers across EN AR FR prompts`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val tmpDir = File(context.filesDir, "qwen_prompts_${System.currentTimeMillis()}").apply { mkdirs() }
    val modelFile = File(tmpDir, "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm").apply { writeBytes(ByteArray(1024) { 9 }) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val capturedRequests = mutableListOf<LocalConversationRequest>()
    val capturedPrompts = mutableListOf<String>()

    val fakeFactory =
      object : LocalLlmBackendFactory {
        override fun createEngine(modelPath: String, maxNumTokens: Int, cacheDir: String): LocalLlmEngineHandle =
          object : LocalLlmEngineHandle {
            override fun initialize() = Unit

            override fun createConversation(request: LocalConversationRequest): LocalLlmConversationHandle {
              capturedRequests.add(request)
              return object : LocalLlmConversationHandle {
                override fun isAlive(): Boolean = false
                override fun cancelProcess() = Unit
                override fun sendMessageStream(userMessage: String): Flow<LocalLlmChunk> =
                  flow {
                    capturedPrompts.add(userMessage)
                    val reply =
                      when {
                        userMessage.equals("hi", ignoreCase = true) ->
                          "Hi there! How can I help you today?"
                        userMessage.contains("who are you", ignoreCase = true) ->
                          "I'm AYNOX AI, your offline multilingual assistant."
                        userMessage.equals("help me", ignoreCase = true) ->
                          "Sure—tell me what topic or question you'd like help with, like math, studying, or a book."
                        userMessage.contains("algebra", ignoreCase = true) ->
                          "Basic algebra uses letters like x for unknown numbers, for example 2x + 3 = 7 means x = 2."
                        userMessage.any { it in '\u0600'..'\u06FF' } ->
                          "المعادلة من الدرجة الأولى تكون على الشكل ax + b = 0، مثل 2x + 4 = 0 وحلها x = -2."
                        userMessage.contains("premier degré", ignoreCase = true) ->
                          "Une équation du premier degré s'écrit ax + b = 0, par exemple 2x - 8 = 0 donne x = 4."
                        else ->
                          "Follow-up response with ${request.initialMessages.size} prior turns."
                      }
                    emit(LocalLlmChunk(text = "<think>\n\n</think>\n\n$reply<|im_end|>"))
                  }

                override fun close() = Unit
              }
            }

            override fun close() = Unit
          }
      }

    try {
      val manager =
        LocalModelDownloadManager(
          context = context,
          client = NetworkModule.createOkHttpClient(),
          libraryDao = db.libraryDao(),
          preferencesStore = PreferencesStore(context),
          scope = scope,
          storageDirOverride = tmpDir,
        )
      val entity =
        LocalAiModelEntity(
          modelId = "qwen3_0_6b_int4",
          displayName = "Qwen3 0.6B (Fast Compact)",
          fileName = modelFile.name,
          filePath = modelFile.absolutePath,
          fileSizeBytes = modelFile.length(),
          sha256 = "dummy",
          quantization = "INT4 Dynamic",
          minRamMb = 1024,
          languagesCsv = "en,ar,fr",
          isSelected = true,
        )
      db.libraryDao().upsertLocalAiModel(entity)

      val engine = LocalLlmEngine(context, fakeFactory)
      val client = LocalAiAssistantClient(manager, engine)

      val sysPrompt = client.buildChatSystemInstruction(entity, LocalAssistantMode.GENERAL_OFFLINE, "")
      assertEquals(LocalAiAssistantClient.AYNOX_BASE_SYSTEM_PROMPT, sysPrompt)
      assertFalse(sysPrompt.contains("not being able to assist you", ignoreCase = true))
      assertFalse(sysPrompt.contains("key context is genuinely missing", ignoreCase = true))
      assertFalse(sysPrompt.contains("inside AYNOX-Library", ignoreCase = true))

      val scenarios =
        listOf(
          "hi",
          "hello, who are you?",
          "help me",
          "explain basic algebra with an example",
          "اشرح لي المعادلات من الدرجة الأولى",
          "Explique les équations du premier degré.",
        )

      val history = mutableListOf<LocalChatTurn>()
      for (prompt in scenarios) {
        val completed =
          client.streamLocalChatTurn(
            userPrompt = prompt,
            history = history.toList(),
            mode = LocalAssistantMode.GENERAL_OFFLINE,
          ).toList().filterIsInstance<LocalAiChatEvent.Completed>().single()
        assertFalse(completed.fullText.contains("not being able to assist you", ignoreCase = true))
        assertFalse(completed.fullText.contains("<think>"))
        assertFalse(completed.fullText.contains("<|im_end|>"))
        history.add(LocalChatTurn(isUser = true, text = prompt))
        history.add(LocalChatTurn(isUser = false, text = completed.fullText))
      }

      val followUp =
        client.streamLocalChatTurn(
          userPrompt = "Can you verify that?",
          history = history.toList(),
          mode = LocalAssistantMode.GENERAL_OFFLINE,
        ).toList().filterIsInstance<LocalAiChatEvent.Completed>().single()
      assertTrue(followUp.fullText.contains("prior turns"))

      assertTrue(capturedRequests.all { it.temperature == 0.7 && it.topP == 0.8 && it.topK == 20 && !it.enableThinking })
      assertEquals(scenarios + "Can you verify that?", capturedPrompts)
      engine.close()
    } finally {
      db.close()
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun `LitertLmTemplateCompat patches Qwen3 0_18+ format_content macro for LiteRT-LM 0_17_1 string inputs without altering legacy models`() {
    val qwen3MainTemplate =
      """
      {%- macro format_content(content) -%}
          {%- for item in content -%}
              {%- if item['type'] == 'text' -%}
                  {{- item['text'] -}}
              {%- elif item['type'] == 'tool_response' -%}
                  {{- item['response'] | string -}}
              {%- endif -%}
          {%- endfor -%}
      {%- endmacro -%}
      {%- for message in messages -%}
          {{- '<|im_start|>' + message['role'] + '\n' + format_content(message['content']) + '<|im_end|>\n' -}}
      {%- endfor -%}
      {%- if add_generation_prompt -%}
          {{- '<|im_start|>assistant\n' -}}
          {%- if not enable_thinking | default(true) -%}
              {{- '<think>\n\n</think>\n\n' -}}
          {%- endif -%}
      {%- endif -%}
      """.trimIndent()

    val tplBytes = qwen3MainTemplate.toByteArray(Charsets.UTF_8)
    val len = tplBytes.size
    // Encode protobuf field #7 wire tag (0x3A) + 2-byte varint length + trailing protobuf byte 'B'
    val varint = byteArrayOf(((len and 0x7F) or 0x80).toByte(), (len ushr 7).toByte())
    val header = ByteArray(128) + byteArrayOf(0x3A) + varint + tplBytes + byteArrayOf('B'.code.toByte(), 0x08)

    val extracted = LitertLmTemplateCompat.extractEmbeddedJinjaTemplate(header)
    assertEquals(qwen3MainTemplate, extracted)

    val patched = LitertLmTemplateCompat.resolveCompatiblePromptTemplateFromHeader(header)
    assertNotNull(patched)
    assertTrue(patched!!.contains("{%- if content is string -%}"))
    assertTrue(patched.contains("{{- content -}}"))
    assertTrue(patched.contains("{%- elif content is sequence -%}"))
    assertTrue(patched.contains("enable_thinking"))
    assertTrue(patched.contains("<think>\\n\\n</think>\\n\\n"))

    // Legacy template already supporting `content is string` needs no override
    val alreadyCompatible = header.copyOf().let {
      val patchedHeader = ByteArray(16) + byteArrayOf(0x3A) +
        byteArrayOf(((patched.length and 0x7F) or 0x80).toByte(), (patched.length ushr 7).toByte()) +
        patched.toByteArray(Charsets.UTF_8)
      patchedHeader
    }
    assertEquals(null, LitertLmTemplateCompat.resolveCompatiblePromptTemplateFromHeader(alreadyCompatible))

    // Non-format_content templates (e.g. DeepSeek-R1) stay untouched
    val deepSeekHeader = "<｜User｜>{{ message.content }}<｜Assistant｜>".toByteArray(Charsets.UTF_8)
    assertEquals(null, LitertLmTemplateCompat.resolveCompatiblePromptTemplateFromHeader(deepSeekHeader))
  }
}
