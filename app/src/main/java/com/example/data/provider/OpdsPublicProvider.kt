package com.example.data.provider

import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeCancellable
import com.example.core.network.executeWithRetry
import com.example.core.search.SearchRanker
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class OpdsPublicSourceConfig(
  val descriptor: ProviderDescriptor,
  val baseUrl: String,
  val queryParamName: String = "q",
  val extraParams: Map<String, String> = emptyMap(),
  val defaultLanguage: String = "en",
  val isReadiumJson: Boolean = false,
)

/**
 * Lightweight public OPDS 1.2 & Readium OPDS 2.0 adapter supporting open digital book catalogs
 * such as Unglue.it, Kiwix ZIM/PDF Library, and Ebooks Libres et Gratuits.
 */
class OpdsPublicProvider(
  private val client: OkHttpClient,
  private val config: OpdsPublicSourceConfig,
) : BookProvider {

  override val descriptor: ProviderDescriptor = config.descriptor

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    if (query.tierScope == ProviderTier.PREMIUM) {
      return ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Free OPDS catalog"),
      )
    }

    return try {
      val cleanQ = query.query.trim().ifBlank { descriptor.primaryCategory.defaultQuery }
      val books =
        if (config.queryParamName.isBlank()) {
          val cachedAll =
            staticFeedCache[descriptor.id]
              ?: executeWithRetry(descriptor.name) {
                fetchAndParse(cleanQ)
              }.also { if (it.isNotEmpty()) staticFeedCache[descriptor.id] = it }
          SearchRanker.filterCatalogItems(
            items = cachedAll,
            query = SearchQuery(query = cleanQ),
            maxItems = 20,
          )
        } else {
          executeWithRetry(descriptor.name) {
            fetchAndParse(cleanQ)
          }.take(20)
        }

      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = books,
        hasMore = false,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${books.size} OPDS items (${elapsed}ms)",
            resultCount = books.size,
            latencyMs = elapsed,
          ),
      )
    } catch (t: Throwable) {
      val failure = NetworkErrorMapper.map(t, descriptor.name)
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state =
              when {
                failure.isRateLimit -> ProviderStatusState.RATE_LIMITED
                failure.isOfflineOrDns -> ProviderStatusState.OFFLINE
                else -> ProviderStatusState.ERROR
              },
            message = failure.userMessage,
            latencyMs = System.currentTimeMillis() - startMs,
          ),
      )
    }
  }

  private suspend fun fetchAndParse(cleanQ: String): List<BookItem> =
    withContext(Dispatchers.IO) {
      val builder = config.baseUrl.toHttpUrl().newBuilder()
      config.extraParams.forEach { (k, v) -> builder.addQueryParameter(k, v) }
      if (config.queryParamName.isNotBlank()) {
        builder.addQueryParameter(config.queryParamName, cleanQ)
      }
      val targetUrl = builder.build()
      client.newCall(Request.Builder().url(targetUrl).get().build()).executeCancellable { res ->
        if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
        val body = res.body?.string().orEmpty()
        if (config.isReadiumJson || body.trimStart().startsWith("{")) {
          OpdsAtomParser.parseReadiumOpdsJson(
            json = body,
            feedBaseUrl = targetUrl.toString(),
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
          )
        } else {
          OpdsAtomParser.parseAtomFeed(
            xml = body,
            feedBaseUrl = targetUrl.toString(),
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            defaultLanguage = config.defaultLanguage,
          )
        }
      }
    }

  companion object {
    private val staticFeedCache = ConcurrentHashMap<String, List<BookItem>>()

    fun clearSessionCache() {
      staticFeedCache.clear()
    }
  }
}
