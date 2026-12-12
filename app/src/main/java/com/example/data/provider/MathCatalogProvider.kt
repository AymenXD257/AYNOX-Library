package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.FormatFilter
import com.example.core.model.LanguageFilter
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONTokener

enum class MathCatalogKind {
  OEIS_JSON,
  CULTUREMATH_RSS,
  DLMF_HTML_INDEX,
  PAULS_MATH_NOTES,
  STACKS_PROJECT_INDEX,
  HTML_PDF_INDEX,
}

data class MathCatalogConfig(
  val descriptor: ProviderDescriptor,
  val kind: MathCatalogKind,
  val endpointUrl: String,
  val authorLabel: String,
  val defaultSubject: String = "Mathematics",
  val defaultLanguage: String = "en",
  val curatedEntries: List<DirectBookEntry> = emptyList(),
  val extraCoursePaths: List<String> = emptyList(),
)

/**
 * Specialized adapter for verified mathematics sources including:
 * - OEIS integer sequence JSON search API (`oeis.org/search?fmt=json`)
 * - CultureMath ENS Paris RSS feed (`culturemath.ens.fr/rss.xml`)
 * - NIST Digital Library of Mathematical Functions (`dlmf.nist.gov`)
 * - Paul's Online Math Notes (`tutorial.math.lamar.edu`)
 * - Columbia Stacks Project (`stacks.math.columbia.edu`)
 * - University & author open PDF indexes (Axler, Boyd, Lebl, Milne, Open Logic Project, Stitz-Zeager, OpenMathBooks, Evan Chen)
 */
class MathCatalogProvider(
  private val client: OkHttpClient,
  private val config: MathCatalogConfig,
) : BookProvider {

  override val descriptor: ProviderDescriptor = config.descriptor

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    if (query.tierScope == ProviderTier.PREMIUM) {
      return emptyOnlineResult(startMs, "Free open mathematics library")
    }
    if (query.language != LanguageFilter.ALL &&
      descriptor.supportedLanguages.isNotEmpty() &&
      query.language.code !in descriptor.supportedLanguages
    ) {
      return emptyOnlineResult(startMs, "Filtered by language")
    }

    return try {
      val cleanQ = query.query.trim().ifBlank { descriptor.primaryCategory.defaultQuery }
      val matched =
        executeWithRetry(descriptor.name, maxAttempts = 2) {
          withContext(Dispatchers.IO) {
            when (config.kind) {
              MathCatalogKind.OEIS_JSON -> searchOeis(cleanQ, query)
              else -> {
                val catalog = loadOrFetchSessionCatalog()
                filterLocalCatalog(catalog, query)
              }
            }
          }
        }

      val pageSize = 20
      val (paged, hasMore) =
        if (config.kind == MathCatalogKind.OEIS_JSON) {
          matched.take(pageSize) to (matched.size >= 10)
        } else {
          val offset = ((query.page - 1).coerceAtLeast(0)) * pageSize
          val slice =
            if (offset >= matched.size) emptyList()
            else matched.subList(offset, (offset + pageSize).coerceAtMost(matched.size))
          slice to (offset + slice.size < matched.size)
        }

      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = paged,
        hasMore = hasMore,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${matched.size} mathematics entries (${elapsed}ms)",
            resultCount = matched.size,
            latencyMs = elapsed,
          ),
      )
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val failure = NetworkErrorMapper.map(t, descriptor.name)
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

  private suspend fun loadOrFetchSessionCatalog(): List<BookItem> {
    sessionCache[descriptor.id]?.let { return it }
    val items =
      when (config.kind) {
        MathCatalogKind.OEIS_JSON -> emptyList()
        MathCatalogKind.CULTUREMATH_RSS -> fetchCultureMathRss()
        MathCatalogKind.DLMF_HTML_INDEX -> fetchDlmfIndex()
        MathCatalogKind.PAULS_MATH_NOTES -> fetchPaulsMathNotes()
        MathCatalogKind.STACKS_PROJECT_INDEX -> fetchStacksProjectIndex()
        MathCatalogKind.HTML_PDF_INDEX -> fetchHtmlPdfIndex()
      }
    val deduped = items.distinctBy { it.id }
    if (deduped.isNotEmpty()) {
      sessionCache[descriptor.id] = deduped
    }
    return deduped
  }

  private suspend fun searchOeis(cleanQ: String, query: SearchQuery): List<BookItem> {
    if (query.formatFilter == FormatFilter.PDF || query.formatFilter == FormatFilter.EPUB) {
      return emptyList()
    }
    val startOffset = ((query.page - 1).coerceAtLeast(0)) * 10
    val url =
      config.endpointUrl.toHttpUrl().newBuilder()
        .addQueryParameter("fmt", "json")
        .addQueryParameter("q", cleanQ)
        .apply {
          if (startOffset > 0) addQueryParameter("start", startOffset.toString())
        }
        .build()
    return parseOeisJson(httpGet(url.toString()))
  }

  internal fun parseOeisJson(raw: String): List<BookItem> {
    val trimmed = raw.trimStart('\uFEFF').trim()
    if (trimmed.isBlank() || trimmed == "null") return emptyList()
    val parsed = JSONTokener(trimmed).nextValue()
    val arr =
      when (parsed) {
        is JSONArray -> parsed
        is org.json.JSONObject -> parsed.optJSONArray("results") ?: return emptyList()
        else -> return emptyList()
      }
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val number = obj.optInt("number", -1)
      if (number < 0) continue
      val aId = "A" + number.toString().padStart(6, '0')
      val name = obj.optString("name").trim()
      if (name.isBlank()) continue
      val dataPreview = obj.optString("data").trim().take(120)
      val authorRaw =
        obj.optString("author")
          .replace(Regex("""_([^_]+)_"""), "$1")
          .replace(Regex("""[{}<>]"""), " ")
          .replace(Regex("""\s+"""), " ")
          .trim()
      val formulas = obj.optJSONArray("formula")?.let { fArr ->
        (0 until fArr.length().coerceAtMost(2)).mapNotNull { fArr.optString(it).trim().takeIf(String::isNotBlank) }
      }.orEmpty()
      val desc =
        buildString {
          if (dataPreview.isNotBlank()) append("Terms: ").append(dataPreview)
          if (formulas.isNotEmpty()) {
            if (isNotEmpty()) append(" • ")
            append("Formulas: ").append(formulas.joinToString("; "))
          }
        }.ifBlank { "OEIS integer sequence $aId" }
      val sequenceUrl = "https://oeis.org/$aId"
      out +=
        BookItem(
          id = "${descriptor.id}_$aId",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = "$aId — $name",
          authors = listOf(authorRaw.ifBlank { config.authorLabel }),
          publisher = "OEIS Foundation",
          description = desc,
          subjects = listOf("Number Theory", "Combinatorics", "Integer Sequences", "Discrete Mathematics"),
          language = "en",
          downloadOptions = emptyList(),
          previewUrl = sequenceUrl,
          isFree = true,
          accessLabel = "OEIS • Sequence Entry",
        )
    }
    return out
  }

  private suspend fun fetchCultureMathRss(): List<BookItem> {
    val xml = httpGet(config.endpointUrl)
    return parseCultureMathRss(xml)
  }

  internal fun parseCultureMathRss(xml: String): List<BookItem> =
    ExpansionXmlParsers.parseRssCatalog(
      xml = xml,
      descriptor = descriptor,
      defaultSubject = config.defaultSubject,
      defaultLanguage = config.defaultLanguage,
    ).map { item ->
      val articleUrl = item.previewUrl?.takeIf { it.startsWith("http") }
      val updatedDownloads =
        if (item.downloadOptions.isEmpty() && articleUrl != null) {
          listOf(BookDownloadOption(BookFormat.HTML, articleUrl, "text/html", "Article (HTML)"))
        } else {
          item.downloadOptions
        }
      item.copy(
        subjects = (item.subjects + listOf("Mathématiques", "Culture scientifique", "ENS")).distinct().take(5),
        downloadOptions = updatedDownloads,
        accessLabel = "CultureMath ENS • Article HTML",
      )
    }

  private suspend fun fetchDlmfIndex(): List<BookItem> {
    val html = httpGet(config.endpointUrl)
    val parsed = parseDlmfHtmlIndex(html, config.endpointUrl)
    return if (parsed.isNotEmpty()) parsed else curatedToBookItems()
  }

  internal fun parseDlmfHtmlIndex(html: String, baseUrl: String): List<BookItem> {
    val resolvedBase = baseUrl.toHttpUrlOrNull() ?: return emptyList()
    val linkRegex = Regex("""<a[^>]+href=["'](\./(\d+(?:\.\d+)?))["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val out = mutableListOf<BookItem>()
    val seenUrls = HashSet<String>()
    for (m in linkRegex.findAll(html)) {
      val rel = m.groupValues[1]
      val code = m.groupValues[2]
      val rawTitle = stripTags(m.groupValues[3])
      if (rawTitle.length < 3) continue
      val absUrl = resolvedBase.resolve(rel)?.toString() ?: continue
      if (!seenUrls.add(absUrl)) continue
      val displayTitle =
        if ('.' in code) "DLMF §$code — $rawTitle" else "DLMF Chapter $code — $rawTitle"
      out +=
        BookItem(
          id = "${descriptor.id}_${absUrl.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = displayTitle,
          authors = listOf(config.authorLabel),
          publisher = "NIST (National Institute of Standards and Technology)",
          description = "NIST Digital Library of Mathematical Functions • Reference chapter $code: $rawTitle",
          subjects = listOf("Special Functions", "Mathematical Analysis", "Formulas & Identities", "Applied Mathematics"),
          language = "en",
          downloadOptions = listOf(BookDownloadOption(BookFormat.HTML, absUrl, "text/html", "HTML Chapter")),
          previewUrl = absUrl,
          isFree = true,
          accessLabel = "NIST DLMF • Reference HTML",
        )
    }
    return out
  }

  private suspend fun fetchPaulsMathNotes(): List<BookItem> {
    val base = config.endpointUrl.toHttpUrlOrNull() ?: return curatedToBookItems()
    val coursePaths =
      config.extraCoursePaths.ifEmpty {
        listOf(
          "/Classes/Alg/Alg.aspx",
          "/Classes/CalcI/CalcI.aspx",
          "/Classes/CalcII/CalcII.aspx",
          "/Classes/CalcIII/CalcIII.aspx",
          "/Classes/DE/DE.aspx",
        )
      }
    val collected = mutableListOf<BookItem>()
    var anyPageSucceeded = false
    var firstFailure: Throwable? = null
    for (path in coursePaths) {
      val pageUrl = base.resolve(path)?.toString() ?: continue
      try {
        val html = httpGet(pageUrl)
        anyPageSucceeded = true
        collected += parsePaulsCourseHtml(html, base.toString(), courseLabelForPath(path))
      } catch (c: CancellationException) {
        throw c
      } catch (t: Throwable) {
        if (firstFailure == null) firstFailure = t
      }
    }
    if (!anyPageSucceeded && firstFailure != null) {
      throw firstFailure
    }
    val deduped = collected.distinctBy { it.previewUrl ?: it.id }
    return if (deduped.isNotEmpty()) deduped else curatedToBookItems()
  }

  internal fun parsePaulsCourseHtml(
    html: String,
    baseUrl: String,
    courseSubject: String,
  ): List<BookItem> {
    val resolvedBase = baseUrl.toHttpUrlOrNull() ?: return emptyList()
    val linkRegex = Regex("""<a[^>]+href=["'](/Classes/[^"']+\.aspx)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val out = mutableListOf<BookItem>()
    val seenUrls = HashSet<String>()
    for (m in linkRegex.findAll(html)) {
      val rel = m.groupValues[1]
      if (rel.endsWith("Alg.aspx", ignoreCase = true) ||
        rel.endsWith("CalcI.aspx", ignoreCase = true) ||
        rel.endsWith("CalcII.aspx", ignoreCase = true) ||
        rel.endsWith("CalcIII.aspx", ignoreCase = true) ||
        rel.endsWith("DE.aspx", ignoreCase = true)
      ) {
        continue
      }
      val absUrl = resolvedBase.resolve(rel)?.toString() ?: continue
      if (!seenUrls.add(absUrl)) continue
      val innerHtml = m.groupValues[2]
      val cleanedText = stripTags(innerHtml)
      if (cleanedText.length < 4 || cleanedText.endsWith("▸") || cleanedText.equals("Chapter overview", ignoreCase = true)) continue
      val parts = cleanedText.split(Regex("""\s{2,}|\n"""), limit = 2)
      val rawTitle = parts.first().trim()
      if (rawTitle.length < 3 || rawTitle.length > 140) continue
      val desc = parts.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() } ?: "$courseSubject • Paul's Online Math Notes lesson"
      out +=
        BookItem(
          id = "${descriptor.id}_${absUrl.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = "$courseSubject: $rawTitle",
          authors = listOf(config.authorLabel),
          publisher = "Lamar University Mathematics",
          description = desc,
          subjects = listOf(courseSubject, "Mathematics", "Worked Examples", "Calculus & Algebra").distinct(),
          language = "en",
          downloadOptions = listOf(BookDownloadOption(BookFormat.HTML, absUrl, "text/html", "Lesson (HTML)")),
          previewUrl = absUrl,
          isFree = true,
          accessLabel = "Paul's Math Notes • HTML Lesson",
        )
    }
    return out
  }

  private suspend fun fetchStacksProjectIndex(): List<BookItem> {
    val html = httpGet(config.endpointUrl)
    val base = config.endpointUrl.toHttpUrlOrNull() ?: return curatedToBookItems()
    val curated = curatedToBookItems()
    val parsed = parseStacksBrowseHtml(html, base.toString())
    return (curated + parsed).distinctBy { it.previewUrl ?: it.id }
  }

  internal fun parseStacksBrowseHtml(html: String, baseUrl: String): List<BookItem> {
    val resolvedBase = baseUrl.toHttpUrlOrNull() ?: return emptyList()
    val linkRegex = Regex("""<a[^>]+href=["'](/tag/[A-Z0-9]+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val out = mutableListOf<BookItem>()
    val seen = HashSet<String>()
    for (m in linkRegex.findAll(html)) {
      val rel = m.groupValues[1]
      val title = stripTags(m.groupValues[2])
      if (title.length < 3) continue
      val absUrl = resolvedBase.resolve(rel)?.toString() ?: continue
      if (!seen.add(absUrl)) continue
      val tag = rel.substringAfterLast('/')
      out +=
        BookItem(
          id = "${descriptor.id}_${tag.lowercase()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = "Stacks Project ($tag) — $title",
          authors = listOf(config.authorLabel),
          publisher = "Columbia University Mathematics",
          description = "Stacks Project open algebraic geometry reference section $tag: $title",
          subjects = listOf("Algebraic Geometry", "Commutative Algebra", "Schemes & Stacks", "Graduate Mathematics"),
          language = "en",
          downloadOptions = listOf(BookDownloadOption(BookFormat.HTML, absUrl, "text/html", "Section (HTML)")),
          previewUrl = absUrl,
          isFree = true,
          accessLabel = "Stacks Project • Reference HTML",
        )
    }
    return out
  }

  private suspend fun fetchHtmlPdfIndex(): List<BookItem> {
    val curated = curatedToBookItems()
    val html = httpGet(config.endpointUrl)
    val live = parseHtmlPdfIndex(html, config.endpointUrl)
    if (curated.isEmpty()) return live
    val curatedUrls = curated.mapNotNull { it.downloadOptions.firstOrNull()?.url ?: it.previewUrl }.toSet()
    val extraLive =
      live.filter { item ->
        val u = item.downloadOptions.firstOrNull()?.url ?: item.previewUrl
        u != null && u !in curatedUrls
      }
    return curated + extraLive
  }

  internal fun parseHtmlPdfIndex(html: String, baseUrl: String): List<BookItem> {
    val resolvedBase = baseUrl.toHttpUrlOrNull() ?: return emptyList()
    val linkRegex = Regex("""<a[^>]+href=["']([^"']+\.pdf(?:\?[^"']*)?)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val out = mutableListOf<BookItem>()
    val seenUrls = HashSet<String>()
    for (m in linkRegex.findAll(html)) {
      val rawHref = m.groupValues[1].trim()
      val absUrl = resolvedBase.resolve(rawHref)?.toString() ?: continue
      val lowerUrl = absUrl.lowercase()
      if ("debug" in lowerUrl || !seenUrls.add(absUrl)) continue
      val anchorText = stripTags(m.groupValues[2]).trim()
      val fallbackName =
        absUrl.substringAfterLast('/').substringBefore('?').substringBeforeLast('.')
          .replace('_', ' ').replace('-', ' ').trim()
      val title =
        when {
          anchorText.length >= 4 && !anchorText.equals("pdf", ignoreCase = true) && !anchorText.equals("download", ignoreCase = true) ->
            anchorText
          fallbackName.isNotBlank() -> "${descriptor.name}: $fallbackName"
          else -> continue
        }
      out +=
        BookItem(
          id = "${descriptor.id}_${absUrl.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf(config.authorLabel),
          publisher = descriptor.name,
          description = "${descriptor.tagline} ($fallbackName)",
          subjects = listOf(config.defaultSubject, "Mathematics", "Open Textbook").distinct(),
          language = config.defaultLanguage,
          downloadOptions = listOf(BookDownloadOption(BookFormat.PDF, absUrl, "application/pdf", "PDF")),
          previewUrl = absUrl,
          isFree = true,
          accessLabel = "${descriptor.name} • Direct PDF",
        )
    }
    return out
  }

  private fun curatedToBookItems(): List<BookItem> =
    config.curatedEntries.map { entry ->
      val lower = entry.url.lowercase()
      val inferredFormat =
        entry.format
          ?: when {
            lower.endsWith(".pdf") || lower.contains(".pdf?") -> BookFormat.PDF
            lower.endsWith(".epub") || lower.contains(".epub?") -> BookFormat.EPUB
            else -> BookFormat.HTML
          }
      val downloads =
        when (inferredFormat) {
          BookFormat.PDF -> listOf(BookDownloadOption(BookFormat.PDF, entry.url, "application/pdf", "PDF", entry.fileSizeBytes))
          BookFormat.EPUB -> listOf(BookDownloadOption(BookFormat.EPUB, entry.url, "application/epub+zip", "EPUB", entry.fileSizeBytes))
          BookFormat.HTML -> listOf(BookDownloadOption(BookFormat.HTML, entry.url, "text/html", "HTML", entry.fileSizeBytes))
          else -> emptyList()
        }
      BookItem(
        id = "${descriptor.id}_${entry.url.hashCode().toUInt()}",
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = ProviderTier.FREE,
        title = entry.title,
        authors = listOf(config.authorLabel),
        publisher = descriptor.name,
        description = entry.description ?: descriptor.tagline,
        subjects = listOfNotNull(config.defaultSubject, entry.subject, "Mathematics").distinct(),
        language = config.defaultLanguage,
        coverUrl = entry.coverUrl,
        downloadOptions = downloads,
        previewUrl = entry.url,
        isFree = true,
        fileSizeBytes = entry.fileSizeBytes,
        accessLabel =
          when (inferredFormat) {
            BookFormat.PDF -> "${descriptor.name} • Direct PDF"
            BookFormat.EPUB -> "${descriptor.name} • Direct EPUB"
            else -> "${descriptor.name} • Open HTML"
          },
      )
    }

  private fun filterLocalCatalog(items: List<BookItem>, query: SearchQuery): List<BookItem> {
    val formatFiltered =
      when (query.formatFilter) {
        FormatFilter.ALL -> items
        else -> items.filter { item -> item.downloadOptions.any { it.format == query.formatFilter.format } }
      }
    return SearchRanker.filterCatalogItems(
      items = formatFiltered,
      query = query,
      maxItems = 40,
    )
  }

  private suspend fun httpGet(url: String): String {
    val req =
      Request.Builder()
        .url(url)
        .header("User-Agent", "AYNOX-Library/1.0")
        .header("Accept", "application/json, application/xml, text/xml, application/rss+xml, text/html, */*")
        .get()
        .build()
    return client.newCall(req).executeCancellable { res ->
      if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
      res.body?.string().orEmpty().trimStart('\uFEFF')
    }
  }

  private fun courseLabelForPath(path: String): String =
    when {
      "/Alg/" in path -> "College Algebra"
      "/CalcI/" in path -> "Calculus I"
      "/CalcII/" in path -> "Calculus II"
      "/CalcIII/" in path -> "Calculus III"
      "/DE/" in path -> "Differential Equations"
      else -> config.defaultSubject
    }

  private fun stripTags(raw: String): String =
    raw
      .replace(Regex("<[^>]+>"), " ")
      .replace("&nbsp;", " ")
      .replace("&amp;", "&")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace(Regex("\\s+"), " ")
      .trim()

  companion object {
    private val sessionCache = ConcurrentHashMap<String, List<BookItem>>()

    fun clearSessionCache() {
      sessionCache.clear()
    }
  }
}
