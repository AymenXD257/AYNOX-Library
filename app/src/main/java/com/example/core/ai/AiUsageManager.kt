package com.example.core.ai

import com.example.data.local.AiResponseCacheEntity
import com.example.data.local.AiUsageCounterEntity
import com.example.data.local.LibraryDao
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

enum class AiErrorKind {
  OFFLINE,
  QUOTA_EXCEEDED,
  BILLING_OR_TIER_UNAVAILABLE,
  APP_CHECK_OR_AUTH,
  NETWORK_TIMEOUT,
  MODEL_OVERLOADED,
  INVALID_RESPONSE,
  UNKNOWN,
}

data class AiDiagnosticError(
  val kind: AiErrorKind,
  val userMessage: String,
  val retryable: Boolean,
)

data class AiUsageSnapshot(
  val dateKey: String,
  val requestsUsed: Int,
  val dailyLimit: Int,
  val estimatedTokens: Int,
) {
  val remainingRequests: Int get() = (dailyLimit - requestsUsed).coerceAtLeast(0)
  val isQuotaReached: Boolean get() = requestsUsed >= dailyLimit
}

class AiUsageManager(
  private val libraryDao: LibraryDao?,
  val dailyRequestLimit: Int = 45,
) {
  fun todayDateKey(nowMs: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

  fun observeTodayUsage(): Flow<AiUsageSnapshot> {
    val dao = libraryDao ?: return flowOf(AiUsageSnapshot(todayDateKey(), 0, dailyRequestLimit, 0))
    val key = todayDateKey()
    return dao.observeAiUsageCounter(key).map { entity ->
      AiUsageSnapshot(
        dateKey = key,
        requestsUsed = entity?.requestCount ?: 0,
        dailyLimit = dailyRequestLimit,
        estimatedTokens = entity?.estimatedTokens ?: 0,
      )
    }
  }

  suspend fun getTodaySnapshot(): AiUsageSnapshot {
    val key = todayDateKey()
    val dao = libraryDao ?: return AiUsageSnapshot(key, 0, dailyRequestLimit, 0)
    val entity = dao.getAiUsageCounter(key)
    return AiUsageSnapshot(
      dateKey = key,
      requestsUsed = entity?.requestCount ?: 0,
      dailyLimit = dailyRequestLimit,
      estimatedTokens = entity?.estimatedTokens ?: 0,
    )
  }

  suspend fun canMakeRequest(): Boolean = !getTodaySnapshot().isQuotaReached

  suspend fun recordUsage(promptChars: Int, responseChars: Int) {
    val dao = libraryDao ?: return
    val key = todayDateKey()
    val current = dao.getAiUsageCounter(key)
    val estTokens = ((promptChars + responseChars) / 4).coerceAtLeast(1)
    dao.upsertAiUsageCounter(
      AiUsageCounterEntity(
        dateKey = key,
        requestCount = (current?.requestCount ?: 0) + 1,
        estimatedTokens = (current?.estimatedTokens ?: 0) + estTokens,
        lastUpdatedAt = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun getCachedPayload(cacheKey: String): String? {
    val dao = libraryDao ?: return null
    val now = System.currentTimeMillis()
    val entry = dao.getAiResponseCache(cacheKey) ?: return null
    return if (entry.expiresAt >= now) entry.payloadJson else null
  }

  suspend fun putCachedPayload(
    cacheKey: String,
    taskType: String,
    payloadJson: String,
    ttlMillis: Long = DEFAULT_AI_CACHE_TTL_MS,
  ) {
    val dao = libraryDao ?: return
    val now = System.currentTimeMillis()
    dao.pruneExpiredAiCache(now)
    dao.upsertAiResponseCache(
      AiResponseCacheEntity(
        cacheKey = cacheKey,
        taskType = taskType,
        payloadJson = payloadJson,
        createdAt = now,
        expiresAt = now + ttlMillis,
      ),
    )
  }

  fun buildCacheKey(taskType: String, vararg parts: String): String {
    val raw = buildString {
      append(taskType)
      parts.forEach {
        append('|')
        append(it.trim())
      }
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(32)
  }

  fun classifyError(t: Throwable): AiDiagnosticError {
    val msg = t.message.orEmpty()
    val lower = msg.lowercase(Locale.US)
    return when {
      t is TimeoutCancellationException || t is SocketTimeoutException || "timeout" in lower ->
        AiDiagnosticError(
          kind = AiErrorKind.NETWORK_TIMEOUT,
          userMessage = "AI request timed out. Check your connection or try a shorter passage.",
          retryable = true,
        )
      t is UnknownHostException || t is ConnectException || "unable to resolve host" in lower || "offline" in lower ->
        AiDiagnosticError(
          kind = AiErrorKind.OFFLINE,
          userMessage = "You appear to be offline. Search, reading, and cached study notes continue working.",
          retryable = true,
        )
      "free tier" in lower || "billing" in lower || "project-unavailable" in lower ->
        AiDiagnosticError(
          kind = AiErrorKind.BILLING_OR_TIER_UNAVAILABLE,
          userMessage =
            "Gemini AI free tier is unavailable on this Firebase project or region/account. " +
              "Verified book search, downloads, offline reading, and ML Kit translation remain fully active.",
          retryable = false,
        )
      "403" in lower || "appcheck" in lower || "app check" in lower || "attestation" in lower || "permission_denied" in lower ->
        AiDiagnosticError(
          kind = AiErrorKind.APP_CHECK_OR_AUTH,
          userMessage = "Firebase App Check attestation rejected this request. Ensure Google Play Services / debug token is active and retry.",
          retryable = false,
        )
      "429" in lower || "resource_exhausted" in lower || "quota" in lower || "rate limit" in lower ->
        AiDiagnosticError(
          kind = AiErrorKind.QUOTA_EXCEEDED,
          userMessage = "AI free-tier rate limit reached temporarily. Cached responses remain available; please try again shortly.",
          retryable = true,
        )
      "503" in lower || "unavailable" in lower || "overloaded" in lower ->
        AiDiagnosticError(
          kind = AiErrorKind.MODEL_OVERLOADED,
          userMessage = "Gemini service is temporarily busy. Please retry in a few moments.",
          retryable = true,
        )
      "json" in lower || "eof" in lower || "empty response" in lower ->
        AiDiagnosticError(
          kind = AiErrorKind.INVALID_RESPONSE,
          userMessage = "AI returned an incomplete response. Please try asking again.",
          retryable = true,
        )
      else ->
        AiDiagnosticError(
          kind = AiErrorKind.UNKNOWN,
          userMessage = msg.ifBlank { "AI service is currently unavailable. Local reading and search still work." },
          retryable = true,
        )
    }
  }

  companion object {
    const val DEFAULT_AI_CACHE_TTL_MS = 24L * 60L * 60L * 1000L
  }
}
