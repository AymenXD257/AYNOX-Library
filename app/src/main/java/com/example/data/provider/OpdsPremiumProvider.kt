package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeCancellable
import com.example.core.network.executeWithRetry
import com.example.data.local.OpdsServerConfig
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Official OPDS 1.2 Atom catalog client supporting user-configured Premium,
 * Institutional, or Calibre Content Servers with Basic Auth or Bearer tokens.
 */
class OpdsPremiumProvider(
  private val client: OkHttpClient,
  private val configProvider: suspend () -> OpdsServerConfig,
) : BookProvider {

  override val descriptor =
    ProviderDescriptor(
      id = "opds_premium",
      name = "Custom OPDS Server",
      tier = ProviderTier.PREMIUM,
      tagline = "Connect your paid, university, or Calibre OPDS catalog with credentials",
      supportedLanguages = listOf("ar", "en", "fr", "es", "de"),
      supportsIsbn = false,
      requiresAuth = true,
      authNote = "Supports HTTP Basic Auth or Bearer token for authorized OPDS feeds",
    )

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    val config = configProvider()
    if (!config.isEnabled || config.catalogUrl.isBlank()) {
      return ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        hasMore = false,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.AUTH_REQUIRED,
            message = "Configure an OPDS catalog URL & credentials to browse this server.",
          ),
      )
    }

    return try {
      val parsedBooks =
        executeWithRetry(config.serverName.ifBlank { descriptor.name }) {
          withContext(Dispatchers.IO) {
            val baseHttpUrl =
              config.catalogUrl.trim().toHttpUrlOrNull()
                ?: throw IllegalArgumentException("Invalid OPDS URL")
            val targetUrl =
              if (query.query.isNotBlank()) {
                baseHttpUrl.newBuilder().addQueryParameter("q", query.query.trim()).build()
              } else {
                baseHttpUrl
              }

            val reqBuilder = Request.Builder().url(targetUrl).get()
            applyAuthHeader(reqBuilder, targetUrl, config)

            client.newCall(reqBuilder.build()).executeCancellable { res ->
              if (!res.isSuccessful) {
                throw NetworkErrorMapper.fromHttpCode(res.code, config.serverName.ifBlank { descriptor.name })
              }
              val xml = res.body?.string().orEmpty()
              parseAtomFeed(xml, targetUrl.toString(), config.serverName.ifBlank { descriptor.name })
            }
          }
        }

      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = config.serverName.ifBlank { descriptor.name },
        tier = descriptor.tier,
        items = parsedBooks,
        hasMore = false,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = config.serverName.ifBlank { descriptor.name },
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${parsedBooks.size} OPDS items (${elapsed}ms)",
            resultCount = parsedBooks.size,
            latencyMs = elapsed,
          ),
      )
    } catch (t: Throwable) {
      val failure = NetworkErrorMapper.map(t, descriptor.name)
      val state =
        when {
          failure.isAuthError -> ProviderStatusState.AUTH_REQUIRED
          failure.isRateLimit -> ProviderStatusState.RATE_LIMITED
          failure.isOfflineOrDns -> ProviderStatusState.OFFLINE
          else -> ProviderStatusState.ERROR
        }
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        hasMore = false,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = state,
            message = failure.userMessage,
            latencyMs = System.currentTimeMillis() - startMs,
          ),
      )
    }
  }

  suspend fun buildAuthHeaders(): Map<String, String> {
    val config = configProvider()
    val map = mutableMapOf<String, String>()
    if (config.bearerToken.isNotBlank()) {
      map["Authorization"] = "Bearer ${config.bearerToken.trim()}"
    } else if (config.username.isNotBlank()) {
      map["Authorization"] = Credentials.basic(config.username.trim(), config.password)
    }
    return map
  }

  private fun applyAuthHeader(
    builder: Request.Builder,
    targetUrl: okhttp3.HttpUrl,
    config: OpdsServerConfig,
  ) {
    val hasCredentials = config.bearerToken.isNotBlank() || config.username.isNotBlank()
    if (!hasCredentials) return
    val isLoopback = targetUrl.host == "127.0.0.1" || targetUrl.host.equals("localhost", ignoreCase = true)
    if (!targetUrl.isHttps && !isLoopback) {
      throw IllegalStateException("Refusing to transmit OPDS credentials over unencrypted HTTP.")
    }
    if (config.bearerToken.isNotBlank()) {
      builder.header("Authorization", "Bearer ${config.bearerToken.trim()}")
    } else if (config.username.isNotBlank()) {
      builder.header("Authorization", Credentials.basic(config.username.trim(), config.password))
    }
  }

  internal fun parseAtomFeed(
    xml: String,
    feedBaseUrl: String,
    serverLabel: String,
  ): List<BookItem> {
    val trimmedXml = xml.trim()
    if (trimmedXml.isBlank()) return emptyList()

    val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(trimmedXml.toByteArray(Charsets.UTF_8)))
    val entries = doc.getElementsByTagNameNS("*", "entry")
    val nodeList = if (entries.length > 0) entries else doc.getElementsByTagName("entry")

    val books = mutableListOf<BookItem>()
    for (i in 0 until nodeList.length) {
      val entry = nodeList.item(i) as? Element ?: continue
      var id = ""
      var title = ""
      var summary = ""
      var language = "en"
      var issued: String? = null
      var priceText: String? = null
      var buyUrl: String? = null
      val fullCoverCandidates = mutableListOf<String>()
      val thumbCoverCandidates = mutableListOf<String>()
      val authors = mutableListOf<String>()
      val subjects = mutableListOf<String>()
      val downloads = mutableListOf<BookDownloadOption>()

      val children = entry.childNodes
      for (c in 0 until children.length) {
        val child = children.item(c)
        if (child.nodeType != Node.ELEMENT_NODE) continue
        val el = child as Element
        val tag = (el.localName ?: el.tagName).lowercase()
        when (tag) {
          "id" -> id = el.textContent.trim()
          "title" -> title = el.textContent.trim()
          "summary", "content" -> if (summary.isBlank()) summary = el.textContent.trim()
          "language" -> language = el.textContent.trim().take(2).ifBlank { "en" }
          "issued", "published", "updated" -> if (issued == null) issued = el.textContent.trim().take(10)
          "author" -> {
            val names = el.getElementsByTagNameNS("*", "name")
            val fallbackNames = if (names.length > 0) names else el.getElementsByTagName("name")
            for (n in 0 until fallbackNames.length) {
              val authorName = fallbackNames.item(n).textContent.trim()
              if (authorName.isNotBlank()) authors += authorName
            }
          }
          "category" -> {
            val label = el.getAttribute("label").ifBlank { el.getAttribute("term") }
            if (label.isNotBlank()) subjects += label
          }
          "price" -> {
            val currency = el.getAttribute("currencycode")
            val amount = el.textContent.trim()
            if (amount.isNotBlank()) priceText = "$currency $amount".trim()
          }
          "link" -> {
            val rel = el.getAttribute("rel").lowercase()
            val type = el.getAttribute("type").lowercase()
            val href = el.getAttribute("href")
            val resolved = resolveUrl(feedBaseUrl, href)
            if (resolved.isNotBlank()) {
              when {
                rel.contains("image") || rel.contains("thumbnail") || type.startsWith("image/") -> {
                  if ("thumbnail" in rel) {
                    thumbCoverCandidates += resolved
                  } else {
                    fullCoverCandidates += resolved
                  }
                }
                rel.contains("buy") ->
                  buyUrl = resolved
                rel.contains("acquisition") || type.contains("epub") || type.contains("pdf") -> {
                  when {
                    type.contains("epub") || resolved.endsWith(".epub", true) ->
                      downloads += BookDownloadOption(BookFormat.EPUB, resolved, "application/epub+zip", "EPUB")
                    type.contains("pdf") || resolved.endsWith(".pdf", true) ->
                      downloads += BookDownloadOption(BookFormat.PDF, resolved, "application/pdf", "PDF")
                  }
                }
              }
            }
          }
        }
      }

      val isFree = priceText == null || priceText.contains("0.00")
      val bestCoverUrl =
        CoverUrlHelper.selectBestCoverUrl(
          candidates = fullCoverCandidates + thumbCoverCandidates,
          baseUrl = feedBaseUrl,
        )
      books +=
        BookItem(
          id = "opds_${(id.ifBlank { title }).hashCode()}",
          providerId = descriptor.id,
          providerName = serverLabel,
          tier = ProviderTier.PREMIUM,
          title = title.ifBlank { "OPDS Volume" },
          authors = authors.ifEmpty { listOf("OPDS Catalog Author") },
          description = summary.takeIf { it.isNotBlank() },
          subjects = subjects.take(5),
          language = language,
          publishedDate = issued,
          coverUrl = bestCoverUrl,
          downloadOptions = downloads.toList(),
          buyUrl = buyUrl,
          previewUrl = buyUrl,
          formattedPrice = priceText,
          isFree = isFree,
          isDrmProtected = !isFree && downloads.isEmpty(),
          accessLabel =
            if (priceText != null) "$serverLabel • $priceText"
            else "$serverLabel • Authorized OPDS",
        )
    }
    return books
  }

  private fun resolveUrl(baseUrl: String, href: String): String {
    if (href.isBlank()) return ""
    if (href.startsWith("http://") || href.startsWith("https://")) return href
    val base = baseUrl.toHttpUrlOrNull() ?: return href
    return base.resolve(href)?.toString() ?: href
  }
}
