package com.example.data.provider

import com.example.core.model.AvailabilityFilter
import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookIdentityHelper
import com.example.core.model.BookItem
import com.example.core.model.FormatFilter
import com.example.core.model.LanguageFilter
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeCancellable
import com.example.core.search.QueryUnderstandingEngine
import com.example.core.search.SearchTextNormalizer
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Unified provider for Bibm@th (https://www.bibmath.net/), covering all 19 publicly
 * accessible educational sections (Collège, Seconde, Maths expertes, Grand Oral, Math Sup,
 * Math Spé, CAPES, Agrégation interne, BTS, Bibliothèque d'exercices, Bibliothèque de problèmes,
 * Automatismes, Dictionnaire, Biographies, Formulaire, Cryptographie, Jeux et énigmes,
 * Mathématiques au quotidien, and Dossiers).
 *
 * Note: `/trans/index.php` (Lexique français/anglais) currently returns HTTP 500 from Bibm@th
 * and is intentionally excluded rather than fabricating broken links.
 */
class BibMathProvider(
  private val client: OkHttpClient,
  private val baseUrl: String = OFFICIAL_URL,
  private val enableLiveProblemsFallback: Boolean = false,
) : BookProvider {

  override val descriptor: ProviderDescriptor =
    ProviderDescriptor(
      id = PROVIDER_ID,
      name = PROVIDER_NAME,
      tier = ProviderTier.FREE,
      tagline = "Cours, exercices corrigés, problèmes PDF, dictionnaire, formulaire & annales (Collège à Agrégation)",
      supportedLanguages = listOf("fr"),
      supportsIsbn = false,
      requiresAuth = false,
      authNote = "No authentication required (Bibm@th bundled index + open HTML/PDF endpoints)",
      primaryCategory = LibraryCategory.MATH_STATS,
      categories = setOf(LibraryCategory.MATH_STATS, LibraryCategory.FRENCH_LIBRARIES, LibraryCategory.OPEN_TEXTBOOKS),
      supportedFormats = listOf(BookFormat.PDF, BookFormat.HTML),
      accessType = SourceAccessType.OPEN_ACCESS,
      functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
      officialUrl = OFFICIAL_URL,
      adapterType = "BibMathProvider",
    )

  internal data class PdfAsset(
    val url: String,
    val label: String,
  )

  internal enum class EntryAccessMode {
    PDF,
    HTML,
    PREVIEW_ONLY,
  }

  internal data class CatalogEntry(
    val url: String,
    val title: String,
    val section: String,
    val level: String,
    val subjects: List<String>,
    val docType: String,
    val description: String,
    val access: EntryAccessMode,
    val pdfs: List<PdfAsset>,
  ) {
    val normTitle: String = SearchTextNormalizer.normalize(title)
    val normSection: String = SearchTextNormalizer.normalize("$section $level $docType")
    val normMeta: String = SearchTextNormalizer.normalize("${subjects.joinToString(" ")} $description")

    fun toBookItem(): BookItem {
      val cleanUrl = canonicalizeUrl(url)
      val id = "${PROVIDER_ID}_${BookIdentityHelper.fnv1a64Hex(cleanUrl)}"
      val options =
        when (access) {
          EntryAccessMode.PDF ->
            pdfs.map { pdf ->
              BookDownloadOption(
                format = BookFormat.PDF,
                url = canonicalizeUrl(pdf.url),
                mimeType = "application/pdf",
                label = pdf.label.ifBlank { "PDF" },
              )
            }.distinctBy { it.url }
          EntryAccessMode.HTML ->
            listOf(
              BookDownloadOption(
                format = BookFormat.HTML,
                url = cleanUrl,
                mimeType = "text/html",
                label = "Lire hors ligne (HTML)",
              ),
            )
          EntryAccessMode.PREVIEW_ONLY -> emptyList()
        }
      val accessLbl =
        when (access) {
          EntryAccessMode.PDF -> "Bibm@th • $section (PDF)"
          EntryAccessMode.HTML -> "Bibm@th • $section (HTML)"
          EntryAccessMode.PREVIEW_ONLY -> "Bibm@th • $section (Interactif Web)"
        }
      return BookItem(
        id = id,
        providerId = PROVIDER_ID,
        providerName = PROVIDER_NAME,
        tier = ProviderTier.FREE,
        title = title,
        authors = listOf("Bibm@th — $section"),
        subtitle = listOf(section, level).filter { it.isNotBlank() }.distinct().joinToString(" • "),
        publisher = "Bibm@th.net",
        description = listOfNotNull(docType.takeIf { it.isNotBlank() }, description.takeIf { it.isNotBlank() })
          .joinToString(" — ")
          .ifBlank { null },
        subjects = (listOf(section, "Mathématiques") + subjects).distinct().take(6),
        language = "fr",
        downloadOptions = options,
        previewUrl = cleanUrl,
        isFree = true,
        accessLabel = accessLbl,
        license = "Usage pédagogique libre (Bibm@th)",
      )
    }
  }

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    if (query.tierScope == ProviderTier.PREMIUM) {
      return ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Free French mathematics repository"),
      )
    }
    if (query.language != LanguageFilter.ALL && query.language != LanguageFilter.FRENCH) {
      return ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Filtered by language"),
      )
    }

    return try {
      val catalog = loadOrBuildCatalog()
      var ranked = rankCatalogEntries(catalog, query)
      if (ranked.isEmpty() && enableLiveProblemsFallback && query.query.isNotBlank()) {
        ranked = fetchLiveProblems(query.query.trim())
      }

      val filteredByFormat =
        when (query.formatFilter) {
          FormatFilter.ALL -> ranked
          else -> ranked.filter { item -> item.downloadOptions.any { it.format == query.formatFilter.format } }
        }.let { list ->
          when (query.availabilityFilter) {
            AvailabilityFilter.DOWNLOADABLE_ONLY -> list.filter { it.hasDownloadableFile }
            AvailabilityFilter.ONLINE_ONLY -> list.filter { !it.hasDownloadableFile && !it.previewUrl.isNullOrBlank() }
            else -> list
          }
        }

      val pageSize = 20
      val offset = ((query.page - 1).coerceAtLeast(0)) * pageSize
      val paged =
        if (offset >= filteredByFormat.size) emptyList()
        else filteredByFormat.subList(offset, (offset + pageSize).coerceAtMost(filteredByFormat.size))
      val elapsed = System.currentTimeMillis() - startMs

      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = paged,
        hasMore = offset + paged.size < filteredByFormat.size,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${filteredByFormat.size} Bibm@th items (${elapsed}ms)",
            resultCount = filteredByFormat.size,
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

  /**
   * Optional polite live search on Bibm@th `/pbs/index.php` (`action=rechercher`)
   * usable both at runtime fallback and in integration tests.
   */
  internal suspend fun fetchLiveProblems(keyword: String): List<BookItem> =
    withContext(Dispatchers.IO) {
      politeWaitForHost()
      val cleanBase = baseUrl.trimEnd('/')
      val body =
        FormBody.Builder()
          .add("action", "rechercher")
          .add("niveau", "0")
          .add("origine", "0")
          .add("type", "")
          .add("motscles", keyword)
          .build()
      val req =
        Request.Builder()
          .url("$cleanBase/pbs/index.php")
          .header("User-Agent", USER_AGENT)
          .post(body)
          .build()
      client.newCall(req).executeCancellable { res ->
        if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
        val html = res.body?.string().orEmpty()
        parseProblemsSearchHtml(html, cleanBase).map { it.toBookItem() }
      }
    }

  internal suspend fun fetchArticleSummary(url: String): ParsedHtmlArticle? =
    withContext(Dispatchers.IO) {
      politeWaitForHost()
      val req =
        Request.Builder()
          .url(url)
          .header("User-Agent", USER_AGENT)
          .get()
          .build()
      client.newCall(req).executeCancellable { res ->
        if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
        parseArticleDetailHtml(res.body?.string().orEmpty(), url)
      }
    }

  private fun rankCatalogEntries(
    catalog: List<CatalogEntry>,
    query: SearchQuery,
  ): List<BookItem> {
    val rawQ = query.query.trim()
    if (rawQ.isBlank()) {
      // Browse Bibm@th starting with top courses, exercises, problems, formulas & dictionary
      val featuredOrder =
        mapOf(
          "Math Sup" to 1,
          "Math Spé" to 2,
          "Bibliothèque d'exercices" to 3,
          "Bibliothèque de problèmes" to 4,
          "Formulaire de mathématiques" to 5,
          "CAPES" to 6,
          "Agrégation interne" to 7,
          "Dictionnaire de mathématiques" to 8,
        )
      return catalog
        .sortedWith(compareBy<CatalogEntry> { featuredOrder[it.section] ?: 20 }.thenBy { it.title })
        .take(120)
        .map { it.toBookItem() }
    }

    val understanding = QueryUnderstandingEngine.analyze(query)
    val normQ = understanding.normalizedEffective.ifBlank { SearchTextNormalizer.normalize(rawQ) }
    val queryTokens = expandMathTokens(normQ, understanding)
    val coreTokens = queryTokens.filter { it.length >= 2 && it !in SearchTextNormalizer.STOPWORDS }
    val wantsExercises =
      "exercice" in normQ || "exercices" in normQ || "corrige" in normQ || "corriges" in normQ || "bde" in normQ || "td" in coreTokens
    val wantsProblems =
      "probleme" in normQ || "problemes" in normQ || "concours" in normQ || "annales" in normQ || "pbs" in coreTokens
    val wantsCours =
      "cours" in normQ || "course" in normQ || "lecon" in normQ || "analyse 1" in normQ || "algebre 1" in normQ || "calculus 1" in normQ
    val wantsDict =
      "definition" in normQ || "theoreme" in normQ || "lemme" in normQ || "dictionnaire" in normQ

    val scored = ArrayList<Pair<CatalogEntry, Double>>(64)
    for (entry in catalog) {
      var score = 0.0
      if (entry.normTitle == normQ) {
        score += 180.0
      } else if (normQ.length >= 4 && entry.normTitle.contains(normQ)) {
        score += 95.0
      }

      var titleTokenHits = 0
      var sectionHits = 0
      var metaHits = 0
      for (tok in coreTokens) {
        if (SearchTextNormalizer.containsWordOrPhrase(entry.normTitle, tok)) {
          score += if (tok.length >= 5) 28.0 else 18.0
          titleTokenHits++
        } else if (tok.length >= 4 && entry.normTitle.contains(tok)) {
          score += 14.0
          titleTokenHits++
        } else if (SearchTextNormalizer.containsWordOrPhrase(entry.normSection, tok)) {
          score += 16.0
          sectionHits++
        } else if (SearchTextNormalizer.containsWordOrPhrase(entry.normMeta, tok)) {
          score += 12.0
          metaHits++
        }
      }

      val totalHits = titleTokenHits + sectionHits + metaHits
      if (totalHits == 0 && score == 0.0) continue
      // Require meaningful semantic overlap for multi-word queries unless an expanded math topic matches strongly
      if (titleTokenHits == 0 && sectionHits == 0 && metaHits < 2 && score < 20.0) continue

      if (wantsExercises && entry.section == "Bibliothèque d'exercices") score += 26.0
      if (wantsExercises && entry.docType.contains("Exercices", ignoreCase = true)) score += 16.0
      if (wantsProblems && entry.section == "Bibliothèque de problèmes") score += 26.0
      if (wantsCours && (entry.section == "Math Sup" || entry.section == "Math Spé") && entry.docType.contains("Cours", ignoreCase = true)) score += 24.0
      if (wantsDict && entry.section == "Dictionnaire de mathématiques") score += 18.0
      if ("bibmath" in normQ) score += 20.0

      when (entry.access) {
        EntryAccessMode.PDF -> score += 6.0
        EntryAccessMode.HTML -> score += 4.0
        EntryAccessMode.PREVIEW_ONLY -> Unit
      }
      scored += entry to score
    }

    return scored
      .sortedWith(compareByDescending<Pair<CatalogEntry, Double>> { it.second }.thenBy { it.first.title })
      .take(120)
      .map { it.first.toBookItem() }
  }

  private fun expandMathTokens(
    normQ: String,
    understanding: com.example.core.search.QueryUnderstanding,
  ): List<String> {
    val out = LinkedHashSet<String>()
    out += SearchTextNormalizer.extractWordsFromNormalized(normQ)
    out += understanding.distinctiveTerms
    for ((trigger, expansions) in MATH_SYNONYM_MAP) {
      if (trigger in normQ) {
        out += expansions
      }
    }
    return out.toList()
  }

  private fun politeWaitForHost() {
    val now = System.currentTimeMillis()
    val prev = lastRequestTimestampMs
    val elapsed = now - prev
    if (elapsed in 0 until MIN_REQUEST_INTERVAL_MS) {
      Thread.sleep(MIN_REQUEST_INTERVAL_MS - elapsed)
    }
    lastRequestTimestampMs = System.currentTimeMillis()
  }

  data class ParsedHtmlArticle(
    val title: String,
    val breadcrumbs: List<String>,
    val sectionLinks: List<Pair<String, String>>,
    val textLength: Int,
  )

  companion object {
    const val PROVIDER_ID = "bibmath_net"
    const val PROVIDER_NAME = "Bibm@th • Ressources Mathématiques"
    const val OFFICIAL_URL = "https://www.bibmath.net"
    private const val RESOURCE_NAME = "bibmath_catalog.json.gz"
    private const val USER_AGENT = "AYNOX-Library/1.0 (+https://www.bibmath.net/)"
    private const val MIN_REQUEST_INTERVAL_MS = 120L

    @Volatile private var lastRequestTimestampMs = 0L
    @Volatile private var cachedEntries: List<CatalogEntry>? = null
    private val loadMutex = Mutex()

    private val HTML_COMMENT_REGEX = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val SCRIPT_STYLE_REGEX = Regex("<(?:script|style)[^>]*>.*?</(?:script|style)>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val TAG_REGEX = Regex("<[^>]+>")
    private val WS_REGEX = Regex("\\s+")
    private val PROBLEME_SPLIT_REGEX = Regex("<div\\s+class=['\"]probleme['\"]>", RegexOption.IGNORE_CASE)
    private val ANCHOR_REGEX = Regex("<a[^>]*href\\s*=\\s*['\"]?([^'\">\\s]+)['\"]?[^>]*>(.*?)</a>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val COMPLEMENT_REGEX = Regex("<div\\s+class=['\"]complement['\"]>(.*?)</div>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ARTICLE_REGEX = Regex("<article[^>]*id=['\"]contenugauche['\"][^>]*>(.*?)</article>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val H1_REGEX = Regex("<h1[^>]*>(.*?)</h1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val CHEMIN_REGEX = Regex("<div[^>]*class=['\"]chemin['\"][^>]*>(.*?)</div>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private val MATH_SYNONYM_MAP: Map<String, List<String>> =
      mapOf(
        "analyse 1" to listOf("suites", "limites", "continuite", "derivees", "fonctions", "integrales", "mpsi", "analyse"),
        "analysis 1" to listOf("analyse", "suites", "limites", "continuite", "derivees", "integrales", "mpsi"),
        "calculus 1" to listOf("analyse", "derivees", "limites", "continuite", "integrales", "fonctions"),
        "algebre 1" to listOf("algebre", "logique", "ensembles", "polynomes", "complexes", "arithmetique", "groupes", "mpsi"),
        "algebra 1" to listOf("algebre", "logique", "ensembles", "polynomes", "groupes", "anneaux", "mpsi"),
        "linear algebra" to listOf("algebre", "lineaire", "matrices", "vectoriels", "determinants", "reduction"),
        "algebre lineaire" to listOf("lineaire", "matrices", "vectoriels", "applications", "determinants", "systemes", "reduction"),
        "math sup" to listOf("mpsi", "math", "sup", "pcsi"),
        "mpsi" to listOf("math", "sup", "mpsi", "pcsi"),
        "math spe" to listOf("math", "spe", "mathspe", "reduction", "series", "euclidien"),
        "graph theory" to listOf("graphes", "graphe", "connexe", "arbre", "eulerien"),
        "differential equations" to listOf("equations", "differentielles", "equadiff", "equadiffs"),
        "number theory" to listOf("arithmetique", "premiers", "congruence", "euclide"),
        "real analysis" to listOf("analyse", "suites", "series", "continuite", "integrales"),
        "discrete math" to listOf("denombrement", "logique", "ensembles", "graphes", "arithmetique"),
        "probability" to listOf("probabilites", "variables", "aleatoires", "lois"),
        "combinatorics" to listOf("denombrement", "combinatoire"),
      )

    internal suspend fun loadOrBuildCatalog(): List<CatalogEntry> {
      cachedEntries?.let { return it }
      return loadMutex.withLock {
        cachedEntries?.let { return@withLock it }
        withContext(Dispatchers.IO) {
          val stream =
            BibMathProvider::class.java.classLoader?.getResourceAsStream(RESOURCE_NAME)
              ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(RESOURCE_NAME)
              ?: throw IllegalStateException("Missing bundled Bibm@th catalog resource: $RESOURCE_NAME")
          parseCatalogGzipStream(stream).also { cachedEntries = it }
        }
      }
    }

    internal fun parseCatalogGzipStream(rawStream: InputStream): List<CatalogEntry> {
      val jsonText =
        GZIPInputStream(rawStream).bufferedReader(Charsets.UTF_8).use { it.readText() }
      val arr = JSONArray(jsonText)
      val out = ArrayList<CatalogEntry>(arr.length())
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val u = obj.optString("u").trim()
        val t = obj.optString("t").trim()
        val s = obj.optString("s").trim()
        if (u.isBlank() || t.isBlank() || s.isBlank()) continue
        val l = obj.optString("l").trim()
        val y = obj.optString("y").trim()
        val d = obj.optString("d").trim()
        val subjArr = obj.optJSONArray("k")
        val subjects =
          if (subjArr != null) {
            (0 until subjArr.length()).mapNotNull { subjArr.optString(it).trim().takeIf(String::isNotBlank) }
          } else {
            emptyList()
          }
        val pdfArr = obj.optJSONArray("p")
        val pdfs =
          if (pdfArr != null) {
            (0 until pdfArr.length()).mapNotNull { idx ->
              val pObj = pdfArr.optJSONObject(idx) ?: return@mapNotNull null
              val pu = pObj.optString("u").trim()
              if (pu.isBlank()) null else PdfAsset(pu, pObj.optString("l").trim().ifBlank { "PDF" })
            }
          } else {
            emptyList()
          }
        val mode =
          when (obj.optString("a").lowercase()) {
            "pdf" -> if (pdfs.isNotEmpty()) EntryAccessMode.PDF else EntryAccessMode.HTML
            "preview" -> EntryAccessMode.PREVIEW_ONLY
            else -> EntryAccessMode.HTML
          }
        out += CatalogEntry(u, t, s, l, subjects, y, d, mode, pdfs)
      }
      return out
    }

    internal fun parseProblemsSearchHtml(
      html: String,
      baseRootUrl: String = OFFICIAL_URL,
    ): List<CatalogEntry> {
      val cleaned = html.replace(HTML_COMMENT_REGEX, "")
      val art = ARTICLE_REGEX.find(cleaned)?.groupValues?.getOrNull(1) ?: cleaned
      val parts = PROBLEME_SPLIT_REGEX.split(art)
      if (parts.size <= 1) return emptyList()
      val baseObj = "${baseRootUrl.trimEnd('/')}/pbs/index.php".toHttpUrlOrNull() ?: return emptyList()
      val out = mutableListOf<CatalogEntry>()
      for (idx in 1 until parts.size) {
        val part = parts[idx]
        val beforeAnchor = part.substringBefore("<a", missingDelimiterValue = part)
        val title = stripHtmlClean(beforeAnchor)
        if (title.isBlank()) continue
        val compHtml = COMPLEMENT_REGEX.find(part)?.groupValues?.getOrNull(1).orEmpty()
        val compText = stripHtmlClean(compHtml)
        val beforeComp = part.substringBefore("<div class='complement'>").substringBefore("<div class=\"complement\">")
        val pdfs = mutableListOf<PdfAsset>()
        for (am in ANCHOR_REGEX.findAll(beforeComp)) {
          val href = am.groupValues[1].trim()
          val resolved = baseObj.resolve(href)?.toString() ?: continue
          if (!resolved.lowercase().contains(".pdf")) continue
          val lbl = stripHtmlClean(am.groupValues[2]).trim('[', ']', ' ')
          pdfs += PdfAsset(resolved, if (lbl.contains("pdf", true)) lbl else "${lbl.ifBlank { "Document" }} (PDF)")
        }
        if (pdfs.isEmpty()) continue
        out +=
          CatalogEntry(
            url = pdfs.first().url,
            title = title,
            section = "Bibliothèque de problèmes",
            level = "Prépa / Concours (PDF)",
            subjects = listOf("Bibliothèque de problèmes"),
            docType = "Problème de concours (PDF)",
            description = compText,
            access = EntryAccessMode.PDF,
            pdfs = pdfs,
          )
      }
      return out
    }

    internal fun parseArticleDetailHtml(
      html: String,
      pageUrl: String,
    ): ParsedHtmlArticle? {
      val cleaned = html.replace(HTML_COMMENT_REGEX, "").replace(SCRIPT_STYLE_REGEX, "")
      val art = ARTICLE_REGEX.find(cleaned)?.groupValues?.getOrNull(1) ?: return null
      val title = stripHtmlClean(H1_REGEX.find(art)?.groupValues?.getOrNull(1).orEmpty())
      val breadcrumbs =
        CHEMIN_REGEX.findAll(art)
          .map { stripHtmlClean(it.groupValues[1]) }
          .filter { it.isNotBlank() && !it.contains("S'identifier", ignoreCase = true) }
          .toList()
      val baseObj = pageUrl.toHttpUrlOrNull()
      val links =
        ANCHOR_REGEX.findAll(art).mapNotNull { m ->
          val href = m.groupValues[1].trim()
          if (href.startsWith("javascript:", true) || href.startsWith("#")) return@mapNotNull null
          val abs = baseObj?.resolve(href)?.toString() ?: href
          val lbl = stripHtmlClean(m.groupValues[2])
          if (lbl.isBlank()) null else abs to lbl
        }.toList()
      val textLen = stripHtmlClean(art).length
      return ParsedHtmlArticle(title, breadcrumbs, links, textLen)
    }

    internal fun canonicalizeUrl(raw: String): String {
      val trimmed = raw.trim().substringBefore('#')
      return trimmed
        .replace("http://www.bibmath.net", "https://www.bibmath.net")
        .replace("https://bibmath.net", "https://www.bibmath.net")
        .replace("/./", "/")
        .replace("quoi=./", "quoi=")
    }

    private fun stripHtmlClean(raw: String): String =
      raw
        .replace(TAG_REGEX, " ")
        .replace("&eacute;", "é")
        .replace("&Eacute;", "É")
        .replace("&egrave;", "è")
        .replace("&Egrave;", "È")
        .replace("&ecirc;", "ê")
        .replace("&agrave;", "à")
        .replace("&ccedil;", "ç")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&gt;", ">")
        .replace("&lt;", "<")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&times;", "×")
        .replace(WS_REGEX, " ")
        .trim()

    internal fun clearCacheForTest() {
      cachedEntries = null
      lastRequestTimestampMs = 0L
    }
  }
}
