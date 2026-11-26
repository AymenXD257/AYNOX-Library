package com.example.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor

sealed class NetworkFailure(
  val userMessage: String,
  val isRateLimit: Boolean = false,
  val isOfflineOrDns: Boolean = false,
  val isAuthError: Boolean = false,
) : Exception(userMessage) {
  class OfflineOrDns(msg: String) : NetworkFailure(msg, isOfflineOrDns = true)
  class Timeout(msg: String) : NetworkFailure(msg)
  class TlsCertificate(msg: String) : NetworkFailure(msg)
  class RateLimited(msg: String) : NetworkFailure(msg, isRateLimit = true)
  class Unauthorized(msg: String) : NetworkFailure(msg, isAuthError = true)
  class HttpStatus(val code: Int, msg: String) : NetworkFailure(msg)
  class ParseError(msg: String) : NetworkFailure(msg)
}

object NetworkErrorMapper {
  fun map(t: Throwable, providerName: String): NetworkFailure {
    if (t is NetworkFailure) return t
    return when (t) {
      is UnknownHostException ->
        NetworkFailure.OfflineOrDns("$providerName unreachable (DNS / offline)")
      is SocketTimeoutException ->
        NetworkFailure.Timeout("$providerName timed out. Check connection and retry.")
      is SSLHandshakeException ->
        NetworkFailure.TlsCertificate("$providerName TLS/SSL verification failed.")
      is IOException ->
        NetworkFailure.OfflineOrDns("$providerName network error: ${t.localizedMessage ?: "I/O failure"}")
      else ->
        NetworkFailure.ParseError("$providerName response error: ${t.localizedMessage ?: "Unexpected error"}")
    }
  }

  fun fromHttpCode(code: Int, providerName: String): NetworkFailure =
    when (code) {
      401, 403 -> NetworkFailure.Unauthorized("$providerName access restricted or authorization required (HTTP $code)")
      404 -> NetworkFailure.HttpStatus(404, "$providerName file or item not found (HTTP 404)")
      429 -> NetworkFailure.RateLimited("$providerName rate limit reached (HTTP 429). Retry shortly.")
      in 500..599 -> NetworkFailure.HttpStatus(code, "$providerName server temporarily unavailable (HTTP $code)")
      else -> NetworkFailure.HttpStatus(code, "$providerName returned HTTP $code")
    }
}

class RetryBackoffInterceptor(
  private val maxRetries: Int = 2,
  private val initialDelayMs: Long = 350L,
) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val request = chain.request()
    var attempt = 0
    var delayMs = initialDelayMs
    var lastException: IOException? = null

    while (attempt <= maxRetries) {
      try {
        val response = chain.proceed(request)
        val retryableCode = response.code == 429 || response.code == 502 || response.code == 503 || response.code == 504
        if (!retryableCode || attempt == maxRetries) {
          return response
        }
        val retryAfterSeconds = response.header("Retry-After")?.toLongOrNull()
        response.close()
        val sleepMs = if (retryAfterSeconds != null && retryAfterSeconds in 1..10) {
          retryAfterSeconds * 1000L
        } else {
          delayMs
        }
        Thread.sleep(sleepMs)
        delayMs *= 2
        attempt++
      } catch (e: IOException) {
        lastException = e
        if (attempt == maxRetries || e is SSLHandshakeException) {
          throw e
        }
        try {
          Thread.sleep(delayMs)
        } catch (_: InterruptedException) {
          Thread.currentThread().interrupt()
          throw e
        }
        delayMs *= 2
        attempt++
      }
    }
    throw lastException ?: IOException("Request failed after $maxRetries retries")
  }
}

suspend fun <T> executeWithRetry(
  providerName: String,
  maxAttempts: Int = 2,
  initialDelayMs: Long = 300L,
  block: suspend () -> T,
): T {
  var currentDelay = initialDelayMs
  var lastFailure: Throwable? = null
  repeat(maxAttempts) { attempt ->
    try {
      return block()
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      lastFailure = t
      val mapped = NetworkErrorMapper.map(t, providerName)
      val shouldRetry =
        attempt < maxAttempts - 1 &&
          !mapped.isAuthError &&
          mapped !is NetworkFailure.ParseError &&
          t !is SSLHandshakeException
      if (!shouldRetry) throw mapped
      delay(currentDelay)
      currentDelay *= 2
    }
  }
  throw NetworkErrorMapper.map(lastFailure ?: IllegalStateException("Unknown error"), providerName)
}

object NetworkModule {
  fun isSafeHttpUrl(rawUrl: String): Boolean {
    val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
    val scheme = parsed.scheme.lowercase()
    return (scheme == "http" || scheme == "https") && parsed.host.isNotBlank()
  }

  fun createMoshi(): Moshi =
    Moshi.Builder()
      .addLast(KotlinJsonAdapterFactory())
      .build()

  fun createOkHttpClient(
    connectTimeoutSeconds: Long = 15L,
    readTimeoutSeconds: Long = 25L,
    writeTimeoutSeconds: Long = 25L,
    cacheDir: File? = null,
    cacheSizeBytes: Long = 10L * 1024L * 1024L,
  ): OkHttpClient {
    val userAgentInterceptor = Interceptor { chain ->
      val original = chain.request()
      val builder =
        original.newBuilder()
          .header("User-Agent", "AYNOX-Library/1.0 (Android; +https://aynox.library)")
      if (original.header("Accept") == null) {
        builder.header("Accept", "application/json, application/atom+xml, application/xml, */*")
      }
      chain.proceed(builder.build())
    }

    val dispatcher =
      okhttp3.Dispatcher().apply {
        maxRequests = 24
        maxRequestsPerHost = 6
      }

    val logging =
      HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.NONE
      }

    return OkHttpClient.Builder()
      .dispatcher(dispatcher)
      .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
      .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
      .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)
      .apply {
        if (cacheDir != null && cacheSizeBytes > 0L) {
          cacheDir.mkdirs()
          cache(Cache(cacheDir, cacheSizeBytes))
        }
      }
      .followRedirects(true)
      .followSslRedirects(true)
      .retryOnConnectionFailure(true)
      .addInterceptor(userAgentInterceptor)
      .addInterceptor(RetryBackoffInterceptor(maxRetries = 1, initialDelayMs = 200L))
      .addInterceptor(logging)
      .build()
  }

  /**
   * Dedicated streaming client for full book downloads and large local GGUF/LiteRT-LM model files.
   * Uses longer socket timeouts and avoids mutating Range / conditional CDN headers across hops.
   */
  fun createDownloadOkHttpClient(
    connectTimeoutSeconds: Long = 60L,
    readTimeoutSeconds: Long = 60L,
    writeTimeoutSeconds: Long = 60L,
  ): OkHttpClient {
    val headerInterceptor = Interceptor { chain ->
      val original = chain.request()
      val builder = original.newBuilder()
      if (original.header("User-Agent") == null) {
        builder.header("User-Agent", "AYNOX-Library/1.0 (Android; BookDownloader)")
      }
      if (original.header("Accept") == null) {
        builder.header("Accept", "application/pdf, application/epub+zip, application/octet-stream, */*;q=0.8")
      }
      chain.proceed(builder.build())
    }

    val dispatcher =
      okhttp3.Dispatcher().apply {
        maxRequests = 12
        maxRequestsPerHost = 4
      }

    return OkHttpClient.Builder()
      .dispatcher(dispatcher)
      .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
      .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
      .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .retryOnConnectionFailure(true)
      .addInterceptor(headerInterceptor)
      .addInterceptor(RetryBackoffInterceptor(maxRetries = 3, initialDelayMs = 450L))
      .build()
  }
}

class NetworkConnectivityObserver(context: Context) {
  private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
  private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
  val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

  private val callback =
    object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        _isOnline.value = true
      }

      override fun onLost(network: Network) {
        _isOnline.value = checkCurrentConnectivity()
      }

      override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
        _isOnline.value =
          capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
      }
    }

  init {
    try {
      val req = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()
      cm?.registerNetworkCallback(req, callback)
    } catch (_: Exception) {
      // Fallback safely on older/restricted environments such as Robolectric
      _isOnline.value = true
    }
  }

  private fun checkCurrentConnectivity(): Boolean {
    val manager = cm ?: return true
    return try {
      val active = manager.activeNetwork ?: return false
      val caps = manager.getNetworkCapabilities(active) ?: return false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
      true
    }
  }
}
