package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.FormatFilter
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.NetworkFailure
import com.example.core.network.executeWithRetry
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

sealed class GitHubCatalogSourceConfig(
  open val descriptor: ProviderDescriptor,
  open val defaultSubject: String,
  open val defaultLanguage: String,
) {
  data class GitHubTreePdfs(
    override val descriptor: ProviderDescriptor,
    val owner: String,
    val repo: String,
    val branch: String,
    val authorLabel: String,
    override val defaultSubject: String,
    override val defaultLanguage: String,
    val baseUrl: String = "https://api.github.com",
    val rawBaseUrl: String = "https://raw.githubusercontent.com",
  ) : GitHubCatalogSourceConfig(descriptor, defaultSubject, defaultLanguage)

  data class RawMarkdownLinks(
    override val descriptor: ProviderDescriptor,
    val rawMarkdownUrl: String,
    val authorLabel: String,
    override val defaultSubject: String,
    override val defaultLanguage: String,
  ) : GitHubCatalogSourceConfig(descriptor, defaultSubject, defaultLanguage)

  data class GitHubOrgRepos(
    override val descriptor: ProviderDescriptor,
    val org: String,
    val authorLabel: String,
    override val defaultSubject: String,
    override val defaultLanguage: String,
    val baseUrl: String = "https://api.github.com",
  ) : GitHubCatalogSourceConfig(descriptor, defaultSubject, defaultLanguage)
}

/**
 * Modular adapter for GitHub-hosted open educational book repositories including
 * Exo7 mathematics courses/exercises, EbookFoundation Free Programming Books,
 * Awesome Math, MIT OpenCourseWare repos, and Standard Ebooks GitHub repos.
 * Session-caches parsed indexes so repeated searches stay fast and respectful of API limits.
 */
class GitHubCatalogProvider(
  private val client: OkHttpClient,
  private val config: GitHubCatalogSourceConfig,
) : BookProvider {

  override val descriptor: ProviderDescriptor = config.descriptor

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    if (query.tierScope == ProviderTier.PREMIUM) {
      return emptyOnlineResult(startMs, "Free open repository")
    }
    if (query.language != com.example.core.model.LanguageFilter.ALL &&
      descriptor.supportedLanguages.isNotEmpty() &&
      query.language.code !in descriptor.supportedLanguages
    ) {
      return emptyOnlineResult(startMs, "Filtered by language")
    }

    return try {
      val catalog = loadOrFetchCatalog()
      val matched = filterCatalog(catalog, query)
      val pageSize = 20
      val offset = ((query.page - 1).coerceAtLeast(0)) * pageSize
      val paged =
        if (offset >= matched.size) emptyList()
        else matched.subList(offset, (offset + pageSize).coerceAtMost(matched.size))
      val elapsed = System.currentTimeMillis() - startMs

      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = paged,
        hasMore = offset + paged.size < matched.size,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${matched.size} open resources (${elapsed}ms)",
            resultCount = matched.size,
            latencyMs = elapsed,
          ),
      )
    } catch (t: Throwable) {
      val failure = NetworkErrorMapper.map(t, descriptor.name)
      val state =
        when {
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

  private fun emptyOnlineResult(startMs: Long, msg: String): ProviderSearchResult =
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
          state = ProviderStatusState.ONLINE,
          message = msg,
          latencyMs = System.currentTimeMillis() - startMs,
        ),
    )

  private suspend fun loadOrFetchCatalog(): List<BookItem> {
    sessionCache[descriptor.id]?.let { return it }
    val parsed =
      executeWithRetry(descriptor.name, maxAttempts = 2) {
        withContext(Dispatchers.IO) {
          when (config) {
            is GitHubCatalogSourceConfig.GitHubTreePdfs -> fetchTreePdfs(config)
            is GitHubCatalogSourceConfig.RawMarkdownLinks -> fetchMarkdownLinks(config)
            is GitHubCatalogSourceConfig.GitHubOrgRepos -> fetchOrgRepos(config)
          }
        }
      }
    if (parsed.isNotEmpty()) {
      sessionCache[descriptor.id] = parsed
    }
    return parsed
  }

  private fun fetchTreePdfs(cfg: GitHubCatalogSourceConfig.GitHubTreePdfs): List<BookItem> {
    val apiUrl = "${cfg.baseUrl.trimEnd('/')}/repos/${cfg.owner}/${cfg.repo}/git/trees/${cfg.branch}?recursive=1"
    val body = executeGet(apiUrl)
    val root = JSONObject(body)
    val tree = root.optJSONArray("tree") ?: return emptyList()
    val results = mutableListOf<BookItem>()
    for (i in 0 until tree.length()) {
      val node = tree.optJSONObject(i) ?: continue
      if (node.optString("type") != "blob") continue
      val path = node.optString("path")
      if (!path.endsWith(".pdf", ignoreCase = true) && !path.endsWith(".epub", ignoreCase = true)) continue
      val size = node.optLong("size", 0L).takeIf { it > 0L }
      val fileName = path.substringAfterLast('/')
      val cleanTitle =
        fileName
          .substringBeforeLast('.')
          .replace('_', ' ')
          .replace('-', ' ')
          .replace(Regex("\\s+"), " ")
          .trim()
      val folderSubject =
        path.substringBeforeLast('/', "")
          .split('/')
          .filter { it.isNotBlank() && it != "pdf" && it != "pdfs" }
          .map { it.replace('_', ' ').replace('-', ' ') }
      val encodedPath = ArchiveMetadataResolver.encodePathSegments(path)
      val rawUrl = "${cfg.rawBaseUrl.trimEnd('/')}/${cfg.owner}/${cfg.repo}/${cfg.branch}/$encodedPath"
      val htmlUrl = "https://github.com/${cfg.owner}/${cfg.repo}/blob/${cfg.branch}/$encodedPath"
      val isPdf = path.endsWith(".pdf", ignoreCase = true)
      val format = if (isPdf) BookFormat.PDF else BookFormat.EPUB
      val mime = if (isPdf) "application/pdf" else "application/epub+zip"
      results +=
        BookItem(
          id = "${cfg.descriptor.id}_${path.hashCode().toUInt()}",
          providerId = cfg.descriptor.id,
          providerName = cfg.descriptor.name,
          tier = ProviderTier.FREE,
          title = cleanTitle.ifBlank { fileName },
          authors = listOf(cfg.authorLabel),
          publisher = cfg.descriptor.name,
          description = "${cfg.descriptor.tagline} • $path",
          subjects = (listOf(cfg.defaultSubject) + folderSubject).distinct().take(5),
          language = cfg.defaultLanguage,
          downloadOptions =
            listOf(
              BookDownloadOption(
                format = format,
                url = rawUrl,
                mimeType = mime,
                label = format.label,
                fileSizeBytes = size,
              ),
            ),
          previewUrl = htmlUrl,
          isFree = true,
          fileSizeBytes = size,
          accessLabel = "${cfg.descriptor.name} • Direct ${format.label}",
        )
    }
    return results
  }

  private fun fetchMarkdownLinks(cfg: GitHubCatalogSourceConfig.RawMarkdownLinks): List<BookItem> {
    val markdown = executeGet(cfg.rawMarkdownUrl)
    val linkRegex = Regex("""\[([^\]\n]{3,140})\]\((https?://[^)\s]+)\)""")
    val results = mutableListOf<BookItem>()
    var currentHeading = cfg.defaultSubject
    val seenUrls = HashSet<String>()

    markdown.lineSequence().forEach { line ->
      val trimmed = line.trim()
      if (trimmed.startsWith("#")) {
        val h = trimmed.trimStart('#').trim()
        if (h.length in 2..60 && !h.startsWith("<")) {
          currentHeading = h
        }
      } else {
        linkRegex.findAll(trimmed).forEach { match ->
          val title = match.groupValues[1].trim()
          val url = match.groupValues[2].trim()
          if (title.length < 3 || !seenUrls.add(url)) return@forEach
          val lowerUrl = url.lowercase()
          val downloadOptions =
            when {
              lowerUrl.endsWith(".pdf") || lowerUrl.contains(".pdf?") ->
                listOf(BookDownloadOption(BookFormat.PDF, url, "application/pdf", "PDF"))
              lowerUrl.endsWith(".epub") || lowerUrl.contains(".epub?") ->
                listOf(BookDownloadOption(BookFormat.EPUB, url, "application/epub+zip", "EPUB"))
              else -> emptyList()
            }
          results +=
            BookItem(
              id = "${cfg.descriptor.id}_${url.hashCode().toUInt()}",
              providerId = cfg.descriptor.id,
              providerName = cfg.descriptor.name,
              tier = ProviderTier.FREE,
              title = title,
              authors = listOf(cfg.authorLabel),
              description = "Category: $currentHeading",
              subjects = listOf(cfg.defaultSubject, currentHeading).distinct(),
              language = cfg.defaultLanguage,
              downloadOptions = downloadOptions,
              previewUrl = url,
              isFree = true,
              accessLabel =
                if (downloadOptions.isNotEmpty()) "${cfg.descriptor.name} • Direct ${downloadOptions.first().format.label}"
                else "${cfg.descriptor.name} • Web Resource",
            )
        }
      }
    }
    return results
  }

  private fun fetchOrgRepos(cfg: GitHubCatalogSourceConfig.GitHubOrgRepos): List<BookItem> {
    val apiUrl = "${cfg.baseUrl.trimEnd('/')}/orgs/${cfg.org}/repos?per_page=100&sort=updated"
    val arr = JSONArray(executeGet(apiUrl))
    val results = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val repo = arr.optJSONObject(i) ?: continue
      val name = repo.optString("name").trim()
      if (name.isBlank()) continue
      val fullName = repo.optString("full_name")
      val desc = repo.optString("description").trim().takeIf { it.isNotBlank() }
      val htmlUrl = repo.optString("html_url")
      val homepage = repo.optString("homepage").trim().takeIf { it.startsWith("http") }
      val updated = repo.optString("updated_at").take(10).takeIf { it.isNotBlank() }
      val stars = repo.optInt("stargazers_count", 0)
      val cleanTitle =
        name
          .replace('_', ' ')
          .replace('-', ' ')
          .replaceFirstChar { it.uppercase() }
      results +=
        BookItem(
          id = "${cfg.descriptor.id}_${fullName.hashCode().toUInt()}",
          providerId = cfg.descriptor.id,
          providerName = cfg.descriptor.name,
          tier = ProviderTier.FREE,
          title = cleanTitle,
          authors = listOf(cfg.authorLabel),
          description = desc ?: "${cfg.descriptor.name} repository ($fullName)",
          subjects = listOf(cfg.defaultSubject),
          language = cfg.defaultLanguage,
          publishedDate = updated,
          previewUrl = homepage ?: htmlUrl,
          isFree = true,
          downloadCount = stars,
          accessLabel = "${cfg.descriptor.name} • Open Repository",
        )
    }
    return results
  }

  private fun executeGet(url: String): String {
    val req =
      Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json, text/plain, */*")
        .get()
        .build()
    client.newCall(req).execute().use { res ->
      if (res.code == 403 || res.code == 429) {
        val remaining = res.header("X-RateLimit-Remaining")
        if (res.code == 429 || remaining == "0") {
          throw NetworkFailure.RateLimited("${descriptor.name} GitHub rate limit reached (HTTP ${res.code})")
        }
      }
      if (!res.isSuccessful) {
        throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
      }
      return res.body?.string().orEmpty()
    }
  }

  private fun filterCatalog(catalog: List<BookItem>, query: SearchQuery): List<BookItem> {
    val formatFiltered =
      when (query.formatFilter) {
        FormatFilter.ALL -> catalog
        else -> catalog.filter { item -> item.downloadOptions.any { it.format == query.formatFilter.format } }
      }
    return com.example.core.search.SearchRanker.filterCatalogItems(
      items = formatFiltered,
      query = query,
      maxItems = 25,
    )
  }

  companion object {
    private val sessionCache = ConcurrentHashMap<String, List<BookItem>>()

    fun clearSessionCache() {
      sessionCache.clear()
    }
  }
}
