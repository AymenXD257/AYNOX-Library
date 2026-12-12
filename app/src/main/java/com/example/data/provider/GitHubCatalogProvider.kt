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
import com.example.core.network.executeCancellable
import com.example.core.network.executeWithRetry
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class DirectBookEntry(
  val title: String,
  val url: String,
  val format: BookFormat? = null,
  val description: String? = null,
  val coverUrl: String? = null,
  val subject: String? = null,
  val fileSizeBytes: Long? = null,
)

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
    val fallbackEntries: List<DirectBookEntry> = emptyList(),
  ) : GitHubCatalogSourceConfig(descriptor, defaultSubject, defaultLanguage)

  data class RawMarkdownLinks(
    override val descriptor: ProviderDescriptor,
    val rawMarkdownUrl: String,
    val authorLabel: String,
    override val defaultSubject: String,
    override val defaultLanguage: String,
    val webBaseUrl: String? = null,
    val fallbackEntries: List<DirectBookEntry> = emptyList(),
  ) : GitHubCatalogSourceConfig(descriptor, defaultSubject, defaultLanguage)

  data class GitHubReleaseAndBooks(
    override val descriptor: ProviderDescriptor,
    val owner: String,
    val repo: String,
    val branch: String,
    val authorLabel: String,
    override val defaultSubject: String,
    override val defaultLanguage: String,
    val fallbackEntries: List<DirectBookEntry> = emptyList(),
    val baseUrl: String = "https://api.github.com",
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
            is GitHubCatalogSourceConfig.GitHubReleaseAndBooks -> fetchReleaseAndFallbackBooks(config)
            is GitHubCatalogSourceConfig.GitHubOrgRepos -> fetchOrgRepos(config)
          }
        }
      }
    if (parsed.isNotEmpty()) {
      sessionCache[descriptor.id] = parsed
    }
    return parsed
  }

  private suspend fun fetchTreePdfs(cfg: GitHubCatalogSourceConfig.GitHubTreePdfs): List<BookItem> {
    val apiUrl = "${cfg.baseUrl.trimEnd('/')}/repos/${cfg.owner}/${cfg.repo}/git/trees/${cfg.branch}?recursive=1"
    val body =
      try {
        executeGet(apiUrl)
      } catch (t: Throwable) {
        if (cfg.fallbackEntries.isNotEmpty()) {
          return cfg.fallbackEntries.map { toDirectBookItem(cfg.descriptor, cfg.authorLabel, cfg.defaultSubject, cfg.defaultLanguage, it) }
        }
        throw t
      }
    val root = JSONObject(body)
    val tree = root.optJSONArray("tree") ?: return cfg.fallbackEntries.map {
      toDirectBookItem(cfg.descriptor, cfg.authorLabel, cfg.defaultSubject, cfg.defaultLanguage, it)
    }
    val results = mutableListOf<BookItem>()
    for (i in 0 until tree.length()) {
      val node = tree.optJSONObject(i) ?: continue
      if (node.optString("type") != "blob") continue
      val path = node.optString("path")
      if (!path.endsWith(".pdf", ignoreCase = true) && !path.endsWith(".epub", ignoreCase = true)) continue
      val lowerPath = path.lowercase()
      if ("/icons/" in lowerPath || "/fig/" in lowerPath || "/images/" in lowerPath || "/badge" in lowerPath ||
        lowerPath.endsWith("/cc.pdf") || lowerPath.endsWith("/by.pdf") || lowerPath.endsWith("/sa.pdf") ||
        "license" in lowerPath
      ) {
        continue
      }
      val size = node.optLong("size", 0L).takeIf { it > 0L }
      if (size != null && size < MIN_BOOK_BINARY_BYTES) continue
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
    if (results.isEmpty() && cfg.fallbackEntries.isNotEmpty()) {
      return cfg.fallbackEntries.map { toDirectBookItem(cfg.descriptor, cfg.authorLabel, cfg.defaultSubject, cfg.defaultLanguage, it) }
    }
    return results
  }

  private suspend fun fetchMarkdownLinks(cfg: GitHubCatalogSourceConfig.RawMarkdownLinks): List<BookItem> {
    val markdown =
      try {
        executeGet(cfg.rawMarkdownUrl)
      } catch (t: Throwable) {
        if (cfg.fallbackEntries.isNotEmpty()) {
          return cfg.fallbackEntries.map { toDirectBookItem(cfg.descriptor, cfg.authorLabel, cfg.defaultSubject, cfg.defaultLanguage, it) }
        }
        throw t
      }
    val parsed = parseMarkdownCatalog(markdown, cfg)
    if (parsed.isEmpty() && cfg.fallbackEntries.isNotEmpty()) {
      return cfg.fallbackEntries.map { toDirectBookItem(cfg.descriptor, cfg.authorLabel, cfg.defaultSubject, cfg.defaultLanguage, it) }
    }
    return parsed
  }

  internal fun parseMarkdownCatalog(
    markdown: String,
    cfg: GitHubCatalogSourceConfig.RawMarkdownLinks,
  ): List<BookItem> {
    // Strip markdown image badges `[![alt](img)](url)` or `![alt](img)` before extracting links
    val cleanedMarkdown =
      markdown
        .replace(Regex("""\[!\[[^\]]*\]\([^)]+\)\]\([^)]+\)"""), "")
        .replace(Regex("""!\[[^\]]*\]\([^)]+\)"""), "")
    val refMap = HashMap<String, String>()
    val refDefRegex = Regex("""^\s*\[([^\]]+)\]:\s*(\S+)""")
    cleanedMarkdown.lineSequence().forEach { line ->
      val m = refDefRegex.find(line)
      if (m != null) {
        val key = m.groupValues[1].trim().lowercase()
        val refUrl = resolveMarkdownTarget(m.groupValues[2].trim(), cfg.webBaseUrl)
        if (refUrl != null) refMap[key] = refUrl
      }
    }

    val inlineLinkRegex = Regex("""\[([^\]\n]{3,160})\]\(([^)\s]+)\)""")
    val refLinkRegex = Regex("""\[([^\]\n]{3,160})\]\[([^\]\n]{0,120})\]""")
    val results = mutableListOf<BookItem>()
    var currentHeading = cfg.defaultSubject
    val seenUrls = HashSet<String>()

    fun recordEntry(rawTitle: String, rawTarget: String) {
      val title = rawTitle.replace(Regex("[*_`]+"), "").trim()
      val url = resolveMarkdownTarget(rawTarget.trim(), cfg.webBaseUrl) ?: return
      if (title.length < 3 || isJunkBookLink(title, url) || !seenUrls.add(url)) return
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
          description = "Chapter / Section: $currentHeading",
          subjects = listOf(cfg.defaultSubject, currentHeading).distinct(),
          language = cfg.defaultLanguage,
          downloadOptions = downloadOptions,
          previewUrl = url,
          isFree = true,
          accessLabel =
            if (downloadOptions.isNotEmpty()) "${cfg.descriptor.name} • Direct ${downloadOptions.first().format.label}"
            else "${cfg.descriptor.name} • Open Chapter",
        )
    }

    cleanedMarkdown.lineSequence().forEach { line ->
      val trimmed = line.trim()
      if (refDefRegex.containsMatchIn(trimmed)) return@forEach
      if (trimmed.startsWith("#")) {
        val h = trimmed.trimStart('#').trim()
        if (h.length in 2..60 && !h.startsWith("<")) {
          currentHeading = h
        }
      } else {
        inlineLinkRegex.findAll(trimmed).forEach { match ->
          recordEntry(match.groupValues[1], match.groupValues[2])
        }
        refLinkRegex.findAll(trimmed).forEach { match ->
          val title = match.groupValues[1]
          val refKey = match.groupValues[2].trim().ifBlank { title.trim() }.lowercase()
          val resolved = refMap[refKey] ?: return@forEach
          recordEntry(title, resolved)
        }
      }
    }
    return results
  }

  private suspend fun fetchReleaseAndFallbackBooks(
    cfg: GitHubCatalogSourceConfig.GitHubReleaseAndBooks,
  ): List<BookItem> {
    val out = mutableListOf<BookItem>()
    val seenUrls = HashSet<String>()
    val apiUrl = "${cfg.baseUrl.trimEnd('/')}/repos/${cfg.owner}/${cfg.repo}/releases/latest"
    runCatching {
      val body = executeGet(apiUrl)
      val release = JSONObject(body)
      val tag = release.optString("tag_name").trim()
      val assets = release.optJSONArray("assets")
      if (assets != null) {
        for (i in 0 until assets.length()) {
          val a = assets.optJSONObject(i) ?: continue
          val name = a.optString("name").trim()
          val dlUrl = a.optString("browser_download_url").trim()
          if (!dlUrl.startsWith("http")) continue
          val lower = name.lowercase()
          val format =
            when {
              lower.endsWith(".pdf") -> BookFormat.PDF
              lower.endsWith(".epub") -> BookFormat.EPUB
              else -> continue
            }
          val size = a.optLong("size", 0L).takeIf { it > 0L }
          if (size != null && size < MIN_BOOK_BINARY_BYTES) continue
          if (!seenUrls.add(dlUrl)) continue
          val cleanTitle =
            name.substringBeforeLast('.')
              .replace('_', ' ')
              .replace('-', ' ')
              .replace(Regex("\\s+"), " ")
              .trim()
          val mime = if (format == BookFormat.PDF) "application/pdf" else "application/epub+zip"
          out +=
            BookItem(
              id = "${cfg.descriptor.id}_rel_${name.hashCode().toUInt()}",
              providerId = cfg.descriptor.id,
              providerName = cfg.descriptor.name,
              tier = ProviderTier.FREE,
              title = if (tag.isNotBlank()) "${cfg.descriptor.name} — $cleanTitle ($tag)" else cleanTitle,
              authors = listOf(cfg.authorLabel),
              publisher = cfg.descriptor.name,
              description = "${cfg.descriptor.tagline} • Release $tag ($name)",
              subjects = listOf(cfg.defaultSubject, "Open Textbook", "Release Edition").distinct(),
              language = cfg.defaultLanguage,
              downloadOptions = listOf(BookDownloadOption(format, dlUrl, mime, format.label, size)),
              previewUrl = "https://github.com/${cfg.owner}/${cfg.repo}/releases/latest",
              isFree = true,
              fileSizeBytes = size,
              accessLabel = "${cfg.descriptor.name} • Direct ${format.label}",
            )
        }
      }
    }
    cfg.fallbackEntries.forEach { entry ->
      if (seenUrls.add(entry.url)) {
        out += toDirectBookItem(cfg.descriptor, cfg.authorLabel, cfg.defaultSubject, cfg.defaultLanguage, entry)
      }
    }
    return out
  }

  private fun toDirectBookItem(
    descriptor: ProviderDescriptor,
    authorLabel: String,
    defaultSubject: String,
    defaultLanguage: String,
    entry: DirectBookEntry,
  ): BookItem {
    val lower = entry.url.lowercase()
    val inferredFormat =
      entry.format
        ?: when {
          lower.endsWith(".pdf") || lower.contains(".pdf?") -> BookFormat.PDF
          lower.endsWith(".epub") || lower.contains(".epub?") -> BookFormat.EPUB
          else -> null
        }
    val downloadOptions =
      when (inferredFormat) {
        BookFormat.PDF ->
          listOf(BookDownloadOption(BookFormat.PDF, entry.url, "application/pdf", "PDF", entry.fileSizeBytes))
        BookFormat.EPUB ->
          listOf(BookDownloadOption(BookFormat.EPUB, entry.url, "application/epub+zip", "EPUB", entry.fileSizeBytes))
        else -> emptyList()
      }
    return BookItem(
      id = "${descriptor.id}_${entry.url.hashCode().toUInt()}",
      providerId = descriptor.id,
      providerName = descriptor.name,
      tier = ProviderTier.FREE,
      title = entry.title,
      authors = listOf(authorLabel),
      publisher = descriptor.name,
      description = entry.description ?: descriptor.tagline,
      subjects = listOfNotNull(defaultSubject, entry.subject).distinct(),
      language = defaultLanguage,
      coverUrl = entry.coverUrl,
      downloadOptions = downloadOptions,
      previewUrl = entry.url,
      isFree = true,
      fileSizeBytes = entry.fileSizeBytes,
      accessLabel =
        if (downloadOptions.isNotEmpty()) "${descriptor.name} • Direct ${downloadOptions.first().format.label}"
        else "${descriptor.name} • Open Textbook",
    )
  }

  private fun resolveMarkdownTarget(rawTarget: String, webBaseUrl: String?): String? {
    val trimmed = rawTarget.trim().trim('<', '>')
    if (trimmed.isBlank() || trimmed.startsWith("#") || trimmed.startsWith("mailto:")) return null
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
    val base = webBaseUrl?.trimEnd('/') ?: return null
    val normalizedPath =
      trimmed.removePrefix("./").let { p ->
        if (p.endsWith(".md", ignoreCase = true)) "${p.substringBeforeLast('.')}.html" else p
      }
    return "$base/$normalizedPath"
  }

  private fun isJunkBookLink(title: String, url: String): Boolean {
    val lowerTitle = title.lowercase().trim()
    val lowerUrl = url.lowercase().trim()
    if (lowerTitle.startsWith("![") || lowerTitle.isBlank()) return true
    if (JUNK_TITLE_SUBSTRINGS.any { it in lowerTitle }) return true
    if (JUNK_URL_SUBSTRINGS.any { it in lowerUrl }) return true
    if (lowerUrl.endsWith(".svg") || lowerUrl.endsWith(".png") || lowerUrl.endsWith(".jpg") || lowerUrl.endsWith(".gif")) {
      return true
    }
    return false
  }

  private suspend fun fetchOrgRepos(cfg: GitHubCatalogSourceConfig.GitHubOrgRepos): List<BookItem> {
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
          downloadCount = null,
          likesCount = null,
          likesSource = null,
          starsCount = stars.takeIf { it > 0 },
          starsSource = if (stars > 0) "GitHub Stars" else null,
          accessLabel = "${cfg.descriptor.name} • Open Repository",
        )
    }
    return results
  }

  private suspend fun executeGet(url: String): String {
    val req =
      Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json, text/plain, */*")
        .get()
        .build()
    return client.newCall(req).executeCancellable { res ->
      if (res.code == 403 || res.code == 429) {
        val remaining = res.header("X-RateLimit-Remaining")
        if (res.code == 429 || remaining == "0") {
          throw NetworkFailure.RateLimited("${descriptor.name} GitHub rate limit reached (HTTP ${res.code})")
        }
      }
      if (!res.isSuccessful) {
        throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
      }
      res.body?.string().orEmpty()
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
    private const val MIN_BOOK_BINARY_BYTES = 40_000L

    private val JUNK_TITLE_SUBSTRINGS =
      listOf(
        "build status", "continuous integration", "license", "creative commons",
        "badge", "sponsor", "donate", "buy ", "purchase", "print edition",
        "open in colab", "binder", "pull request", "open an issue",
        "post an issue", "guidelines for contributions", "patreon", "paypal",
        "amazon", "shields.io",
      )

    private val JUNK_URL_SUBSTRINGS =
      listOf(
        "shields.io", "badgen.net", "travis-ci.", "circleci.com", "codecov.io",
        "/actions/workflows", "/issues", "/compare", "/pulls", "/stargazers",
        "/contributors", "amazon.", "amzn.to", "nostarch.com", "bookshop.org",
        "oreilly.com", "packtpub.com", "manning.com", "apress.com",
        "paypal.", "patreon.com", "opencollective.com", "buymeacoffee.com",
        "creativecommons.org", "mybinder.org", "colab.research.google.com",
        "groups.google.com", "zulipchat.com",
      )

    private val sessionCache = ConcurrentHashMap<String, List<BookItem>>()

    fun clearSessionCache() {
      sessionCache.clear()
    }
  }
}
