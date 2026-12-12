package com.example.reader

import com.example.core.model.BookItem
import java.io.File
import java.io.StringReader
import java.net.URLDecoder
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

data class ReaderParagraph(
  val index: Int,
  val text: String,
  val isHeading: Boolean = false,
  val headingLevel: Int = 0,
  val isQuote: Boolean = false,
)

data class ReaderChapter(
  val index: Int,
  val title: String,
  val paragraphs: List<ReaderParagraph>,
  val isRtl: Boolean = false,
)

data class ParsedBookDocument(
  val title: String,
  val author: String,
  val language: String,
  val isRtl: Boolean,
  val chapters: List<ReaderChapter>,
)

data class InBookSearchMatch(
  val chapterIndex: Int,
  val chapterTitle: String,
  val paragraphIndex: Int,
  val snippet: String,
)

data class ProgressiveEpubResult(
  val initialDocument: ParsedBookDocument,
  val loadRemaining: (suspend () -> ParsedBookDocument)? = null,
)

object EpubParser {

  private data class EpubCacheKey(
    val path: String,
    val lastModified: Long,
    val length: Long,
  )

  private val documentCache =
    object : LinkedHashMap<EpubCacheKey, ParsedBookDocument>(4, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<EpubCacheKey, ParsedBookDocument>?): Boolean =
        size > 2
    }

  private fun cacheKey(file: File): EpubCacheKey =
    EpubCacheKey(file.absolutePath, file.lastModified(), file.length())

  private fun getCachedDocument(file: File): ParsedBookDocument? {
    val key = cacheKey(file)
    return synchronized(documentCache) { documentCache[key] }
  }

  private fun putCachedDocument(file: File, doc: ParsedBookDocument) {
    val key = cacheKey(file)
    synchronized(documentCache) {
      documentCache[key] = doc
    }
  }

  suspend fun parseProgressive(
    file: File,
    targetChapterHint: Int = 0,
  ): ProgressiveEpubResult {
    getCachedDocument(file)?.let { cached ->
      return ProgressiveEpubResult(initialDocument = cached, loadRemaining = null)
    }
    return withContext(Dispatchers.IO) {
      getCachedDocument(file)?.let { cached ->
        return@withContext ProgressiveEpubResult(initialDocument = cached, loadRemaining = null)
      }
      val initialChapterTarget = (targetChapterHint.coerceAtLeast(0) + 3).coerceIn(3, 8)
      ZipFile(file).use { zip ->
        val opfPath = findOpfPath(zip) ?: error("Invalid EPUB: missing container.xml rootfile")
        val opfEntry = findZipEntry(zip, opfPath) ?: error("Invalid EPUB: missing OPF package ($opfPath)")
        val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
        val opfXml = readZipTextBounded(zip, opfEntry, MAX_METADATA_ENTRY_CHARS)
        val pkg = parseOpfPackage(opfXml)
        val tocTitles = loadTocTitles(zip, opfDir, pkg)

        val initialChapters = mutableListOf<ReaderChapter>()
        var nextSpineIndex = pkg.spineIds.size
        for (idx in pkg.spineIds.indices) {
          val chapter = parseSpineChapter(zip, opfDir, pkg, tocTitles, pkg.spineIds[idx], initialChapters.size)
          if (chapter != null) {
            initialChapters += chapter
            if (initialChapters.size >= initialChapterTarget) {
              nextSpineIndex = idx + 1
              break
            }
          }
        }

        if (initialChapters.isEmpty()) {
          error("No readable chapters found inside EPUB archive.")
        }

        val hasRemaining = nextSpineIndex < pkg.spineIds.size
        val initialDoc = buildDocument(file, pkg, initialChapters)
        if (!hasRemaining) {
          putCachedDocument(file, initialDoc)
          return@withContext ProgressiveEpubResult(initialDocument = initialDoc, loadRemaining = null)
        }

        val capturedChapters = initialChapters.toList()
        val loader: suspend () -> ParsedBookDocument = {
          withContext(Dispatchers.IO) {
            getCachedDocument(file) ?: run {
              ZipFile(file).use { bgZip ->
                val allChapters = ArrayList<ReaderChapter>(pkg.spineIds.size)
                allChapters.addAll(capturedChapters)
                for (idx in nextSpineIndex until pkg.spineIds.size) {
                  val chapter = parseSpineChapter(bgZip, opfDir, pkg, tocTitles, pkg.spineIds[idx], allChapters.size)
                  if (chapter != null) {
                    allChapters += chapter
                  }
                }
                buildDocument(file, pkg, allChapters).also { putCachedDocument(file, it) }
              }
            }
          }
        }
        ProgressiveEpubResult(initialDocument = initialDoc, loadRemaining = loader)
      }
    }
  }

  suspend fun parse(file: File): ParsedBookDocument {
    getCachedDocument(file)?.let { return it }
    return withContext(Dispatchers.IO) {
      getCachedDocument(file)?.let { return@withContext it }
      ZipFile(file).use { zip ->
        val opfPath = findOpfPath(zip) ?: error("Invalid EPUB: missing container.xml rootfile")
        val opfEntry = findZipEntry(zip, opfPath) ?: error("Invalid EPUB: missing OPF package ($opfPath)")
        val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
        val opfXml = readZipTextBounded(zip, opfEntry, MAX_METADATA_ENTRY_CHARS)
        val pkg = parseOpfPackage(opfXml)
        val tocTitles = loadTocTitles(zip, opfDir, pkg)

        val chapters = ArrayList<ReaderChapter>(pkg.spineIds.size)
        for (itemId in pkg.spineIds) {
          val chapter = parseSpineChapter(zip, opfDir, pkg, tocTitles, itemId, chapters.size)
          if (chapter != null) {
            chapters += chapter
          }
        }

        if (chapters.isEmpty()) {
          error("No readable chapters found inside EPUB archive.")
        }

        buildDocument(file, pkg, chapters).also { putCachedDocument(file, it) }
      }
    }
  }

  private fun loadTocTitles(
    zip: ZipFile,
    opfDir: String,
    pkg: OpfPackage,
  ): Map<String, String> {
    val tocTitles = mutableMapOf<String, String>()
    val ncxHref =
      pkg.manifest.values.firstOrNull {
        it.mediaType.contains("ncx", ignoreCase = true) || it.href.endsWith(".ncx", true)
      }?.href
    if (ncxHref != null) {
      val fullNcxPath = resolveRelativePath(opfDir, ncxHref)
      findZipEntry(zip, fullNcxPath)?.let { ncxEntry ->
        val ncxXml = readZipTextBounded(zip, ncxEntry, MAX_METADATA_ENTRY_CHARS)
        tocTitles.putAll(parseNcxTitles(ncxXml, fullNcxPath.substringBeforeLast('/', "")))
      }
    }
    val navHref =
      pkg.manifest.values.firstOrNull { it.properties.contains("nav") }?.href
    if (navHref != null) {
      val fullNavPath = resolveRelativePath(opfDir, navHref)
      findZipEntry(zip, fullNavPath)?.let { navEntry ->
        val navXml = readZipTextBounded(zip, navEntry, MAX_METADATA_ENTRY_CHARS)
        tocTitles.putAll(parseNavTitles(navXml, fullNavPath.substringBeforeLast('/', "")))
      }
    }
    return tocTitles
  }

  private fun parseSpineChapter(
    zip: ZipFile,
    opfDir: String,
    pkg: OpfPackage,
    tocTitles: Map<String, String>,
    itemId: String,
    chapterIndex: Int,
  ): ReaderChapter? {
    val item = pkg.manifest[itemId] ?: return null
    if (!item.mediaType.contains("html", ignoreCase = true) &&
      !item.href.endsWith(".xhtml", true) &&
      !item.href.endsWith(".html", true) &&
      !item.href.endsWith(".htm", true)
    ) {
      return null
    }
    val entryPath = resolveRelativePath(opfDir, item.href)
    val entry = findZipEntry(zip, entryPath) ?: return null
    val html = readZipTextBounded(zip, entry, MAX_CHAPTER_ENTRY_CHARS)
    val extracted = extractParagraphsFromHtml(html)
    if (extracted.isEmpty()) return null
    val tocTitle =
      tocTitles[entryPath]
        ?: tocTitles[item.href]
        ?: extracted.firstOrNull { it.isHeading }?.text
        ?: "Chapter ${chapterIndex + 1}"
    val chapterRtl =
      pkg.isRtl ||
        html.contains("dir=\"rtl\"", ignoreCase = true) ||
        extracted.take(3).any { BookItem.containsArabicScript(it.text) }
    return ReaderChapter(
      index = chapterIndex,
      title = tocTitle.take(100),
      paragraphs = extracted,
      isRtl = chapterRtl,
    )
  }

  private fun buildDocument(
    file: File,
    pkg: OpfPackage,
    chapters: List<ReaderChapter>,
  ): ParsedBookDocument {
    val docRtl =
      pkg.isRtl ||
        pkg.language.lowercase().startsWith("ar") ||
        BookItem.containsArabicScript(pkg.title) ||
        chapters.any { it.isRtl }

    return ParsedBookDocument(
      title = pkg.title.ifBlank { file.nameWithoutExtension },
      author = pkg.author.ifBlank { "Unknown Author" },
      language = pkg.language.ifBlank { if (docRtl) "ar" else "en" },
      isRtl = docRtl,
      chapters = chapters,
    )
  }

  data class ImportedEpubMetadata(
    val title: String,
    val author: String,
    val language: String,
    val isRtl: Boolean,
    val coverPath: String?,
  )

  suspend fun extractMetadataAndCover(
    file: File,
    coverDestFile: File,
  ): ImportedEpubMetadata? =
    withContext(Dispatchers.IO) {
      runCatching {
        ZipFile(file).use { zip ->
          val opfPath = findOpfPath(zip) ?: return@runCatching null
          val opfEntry = findZipEntry(zip, opfPath) ?: return@runCatching null
          val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
          val opfXml = readZipTextBounded(zip, opfEntry, MAX_METADATA_ENTRY_CHARS)
          val pkg = parseOpfPackage(opfXml)

          val coverItem =
            pkg.manifest.values.firstOrNull { it.properties.contains("cover-image", ignoreCase = true) }
              ?: pkg.manifest.values.firstOrNull {
                it.id.contains("cover", ignoreCase = true) && it.mediaType.startsWith("image/")
              }
              ?: pkg.manifest.values.firstOrNull {
                it.href.contains("cover", ignoreCase = true) && it.mediaType.startsWith("image/")
              }

          var savedCoverPath: String? = null
          if (coverItem != null) {
            val coverZipPath = resolveRelativePath(opfDir, coverItem.href)
            findZipEntry(zip, coverZipPath)?.let { imgEntry ->
              coverDestFile.parentFile?.mkdirs()
              zip.getInputStream(imgEntry).use { inp ->
                coverDestFile.outputStream().use { out -> inp.copyTo(out) }
              }
              if (coverDestFile.exists() && coverDestFile.length() > 0L) {
                savedCoverPath = coverDestFile.absolutePath
              }
            }
          }

          val isRtl =
            pkg.isRtl ||
              pkg.language.lowercase().startsWith("ar") ||
              BookItem.containsArabicScript(pkg.title)

          ImportedEpubMetadata(
            title = pkg.title.ifBlank { file.nameWithoutExtension },
            author = pkg.author.ifBlank { "Local Device Import" },
            language = pkg.language.ifBlank { if (isRtl) "ar" else "en" },
            isRtl = isRtl,
            coverPath = savedCoverPath,
          )
        }
      }.getOrNull()
    }

  fun searchInDocument(
    doc: ParsedBookDocument,
    query: String,
    maxMatches: Int = 60,
  ): List<InBookSearchMatch> {
    val term = query.trim()
    if (term.isEmpty()) return emptyList()
    val matches = mutableListOf<InBookSearchMatch>()
    for (chapter in doc.chapters) {
      for (p in chapter.paragraphs) {
        if (p.text.contains(term, ignoreCase = true)) {
          matches +=
            InBookSearchMatch(
              chapterIndex = chapter.index,
              chapterTitle = chapter.title,
              paragraphIndex = p.index,
              snippet = buildSnippet(p.text, term),
            )
          if (matches.size >= maxMatches) return matches
        }
      }
    }
    return matches
  }

  private fun buildSnippet(text: String, term: String): String {
    val idx = text.indexOf(term, ignoreCase = true)
    if (idx < 0) return text.take(140)
    val start = (idx - 40).coerceAtLeast(0)
    val end = (idx + term.length + 80).coerceAtMost(text.length)
    val prefix = if (start > 0) "…" else ""
    val suffix = if (end < text.length) "…" else ""
    return prefix + text.substring(start, end) + suffix
  }

  private const val MAX_METADATA_ENTRY_CHARS = 1 * 1024 * 1024
  private const val MAX_CHAPTER_ENTRY_CHARS = 4 * 1024 * 1024

  private fun readZipTextBounded(zip: ZipFile, entry: java.util.zip.ZipEntry, maxChars: Int): String {
    val sb = StringBuilder()
    val buf = CharArray(8192)
    zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { reader ->
      while (sb.length < maxChars) {
        val toRead = minOf(buf.size, maxChars - sb.length)
        val n = reader.read(buf, 0, toRead)
        if (n <= 0) break
        sb.append(buf, 0, n)
      }
    }
    return sb.toString()
  }

  private fun findZipEntry(zip: ZipFile, path: String) =
    zip.getEntry(path)
      ?: runCatching { URLDecoder.decode(path, "UTF-8") }.getOrNull()?.let { zip.getEntry(it) }
      ?: zip.entries().asSequence().firstOrNull { it.name.equals(path, ignoreCase = true) }

  private fun findOpfPath(zip: ZipFile): String? {
    val container = findZipEntry(zip, "META-INF/container.xml") ?: return null
    val xml = readZipTextBounded(zip, container, MAX_METADATA_ENTRY_CHARS)
    val parser = XmlPullParserFactory.newInstance().newPullParser()
    parser.setInput(StringReader(xml))
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (event == XmlPullParser.START_TAG && parser.name.equals("rootfile", ignoreCase = true)) {
        val fullPath = parser.getAttributeValue(null, "full-path")
        if (!fullPath.isNullOrBlank()) return fullPath
      }
      event = parser.next()
    }
    return null
  }

  private data class ManifestEntry(
    val id: String,
    val href: String,
    val mediaType: String,
    val properties: String,
  )

  private data class OpfPackage(
    val title: String,
    val author: String,
    val language: String,
    val isRtl: Boolean,
    val manifest: Map<String, ManifestEntry>,
    val spineIds: List<String>,
  )

  private fun parseOpfPackage(xml: String): OpfPackage {
    val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
    val parser = factory.newPullParser()
    parser.setInput(StringReader(xml))

    var title = ""
    var author = ""
    var language = ""
    var isRtl = false
    val manifest = LinkedHashMap<String, ManifestEntry>()
    val spineIds = mutableListOf<String>()

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (event == XmlPullParser.START_TAG) {
        when (parser.name?.lowercase()) {
          "title" -> if (title.isBlank()) title = parser.nextText().trim()
          "creator" -> if (author.isBlank()) author = parser.nextText().trim()
          "language" -> if (language.isBlank()) language = parser.nextText().trim()
          "spine" -> {
            val ppd = parser.getAttributeValue(null, "page-progression-direction")
            if (ppd.equals("rtl", ignoreCase = true)) isRtl = true
          }
          "item" -> {
            val id = parser.getAttributeValue(null, "id").orEmpty()
            val href = parser.getAttributeValue(null, "href").orEmpty()
            val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
            val props = parser.getAttributeValue(null, "properties").orEmpty()
            if (id.isNotBlank() && href.isNotBlank()) {
              manifest[id] = ManifestEntry(id, href, mediaType, props)
            }
          }
          "itemref" -> {
            val idref = parser.getAttributeValue(null, "idref").orEmpty()
            if (idref.isNotBlank()) spineIds += idref
          }
        }
      }
      event = parser.next()
    }
    return OpfPackage(title, author, language, isRtl, manifest, spineIds)
  }

  private fun parseNcxTitles(xml: String, baseDir: String): Map<String, String> {
    val map = mutableMapOf<String, String>()
    runCatching {
      val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
      val parser = factory.newPullParser()
      parser.setInput(StringReader(xml))
      var currentTitle = ""
      var event = parser.eventType
      while (event != XmlPullParser.END_DOCUMENT) {
        if (event == XmlPullParser.START_TAG) {
          when (parser.name?.lowercase()) {
            "text" -> currentTitle = parser.nextText().trim()
            "content" -> {
              val src = parser.getAttributeValue(null, "src")?.substringBefore('#').orEmpty()
              if (src.isNotBlank() && currentTitle.isNotBlank()) {
                val resolved = resolveRelativePath(baseDir, src)
                map.putIfAbsent(resolved, currentTitle)
                map.putIfAbsent(src, currentTitle)
              }
            }
          }
        }
        event = parser.next()
      }
    }
    return map
  }

  private val navLinkRegex =
    Regex("""<a[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val bodyRegex =
    Regex("""<body[^>]*>(.*?)</body>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val bibmathArticleRegex =
    Regex("""<article[^>]*id\s*=\s*["']contenugauche["'][^>]*>(.*?)</article>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val mainBlockRegex =
    Regex("""<main\b[^>]*>(.*?)</main>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val scriptRegex =
    Regex("""<script[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val styleRegex =
    Regex("""<style[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val commentRegex = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
  private val chromeTagRegex =
    Regex("""<(nav|header|footer|aside|noscript)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val bibmathChromeRegex =
    Regex("""<div[^>]*class\s*=\s*["']?chemin["']?[^>]*>.*?</div>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val bibmathUiButtonsRegex =
    Regex("""<a[^>]*>(?:\s|&nbsp;)*\[(?:Ajouter à ma feuille d'exos|Signaler une erreur|Copier le lien)\](?:\s|&nbsp;)*</a>""", RegexOption.IGNORE_CASE)
  private val bibmathRaterRegex =
    Regex("""<span[^>]*\b(?:id\s*=\s*["']?rater\d+|class\s*=\s*["']?h1rater)["']?[^>]*>.*?</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val bibmathSectionLabelLinkRegex =
    Regex("""<a[^>]*class\s*=\s*["']?lienexo["']?[^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val tableRegex =
    Regex("""<table\b[^>]*>(.*?)</table>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val trRegex =
    Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val tdRegex =
    Regex("""<t[dh]\b[^>]*>(.*?)</t[dh]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val imgAltRegex =
    Regex("""<img\b[^>]*alt\s*=\s*["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
  private val mathProtectedRegex =
    Regex("""\$\$.*?\$\$|\\\[.*?\\\]|\\\(.*?\\\)|(?<!\\)\$[^$\n]{1,320}(?<!\\)\$""", RegexOption.DOT_MATCHES_ALL)
  private val displayMathBlockRegex =
    Regex("""(\$\$.*?\$\$|\\\[.*?\\\])""", RegexOption.DOT_MATCHES_ALL)
  private val doubleNewlineRegex = Regex("""\n{2,}""")
  private val brTagRegex = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
  private val realHtmlTagRegex =
    Regex("""<(?:!--[\s\S]*?--|!\[CDATA\[[\s\S]*?\]\]|!DOCTYPE[^>]*|/?[a-zA-Z][a-zA-Z0-9:-]*(?:\s+[^>]*)?/?)>""")
  private val spacesTabsRegex = Regex("""[ \t]+""")
  private val newlineWhitespaceRegex = Regex("""[ \t]*\n[ \t]*""")
  private val numericEntityRegex = Regex("""&#(x?[0-9a-fA-F]+);""")

  private val namedHtmlEntities: Map<String, String> =
    mapOf(
      "nbsp" to " ",
      "amp" to "&",
      "lt" to "<",
      "gt" to ">",
      "quot" to "\"",
      "apos" to "'",
      "eacute" to "é",
      "egrave" to "è",
      "ecirc" to "ê",
      "euml" to "ë",
      "Eacute" to "É",
      "Egrave" to "È",
      "Ecirc" to "Ê",
      "agrave" to "à",
      "acirc" to "â",
      "auml" to "ä",
      "Agrave" to "À",
      "Acirc" to "Â",
      "ccedil" to "ç",
      "Ccedil" to "Ç",
      "icirc" to "î",
      "iuml" to "ï",
      "ocirc" to "ô",
      "ouml" to "ö",
      "oelig" to "œ",
      "OElig" to "Œ",
      "ugrave" to "ù",
      "ucirc" to "û",
      "uuml" to "ü",
      "laquo" to "«",
      "raquo" to "»",
      "rsquo" to "’",
      "lsquo" to "‘",
      "ldquo" to "“",
      "rdquo" to "”",
      "hellip" to "…",
      "ndash" to "–",
      "mdash" to "—",
      "times" to "×",
      "divide" to "÷",
      "minus" to "−",
      "plusmn" to "±",
      "le" to "≤",
      "ge" to "≥",
      "ne" to "≠",
      "asymp" to "≈",
      "equiv" to "≡",
      "infin" to "∞",
      "rarr" to "→",
      "larr" to "←",
      "harr" to "↔",
      "rArr" to "⇒",
      "hArr" to "⇔",
      "forall" to "∀",
      "exist" to "∃",
      "isin" to "∈",
      "notin" to "∉",
      "sub" to "⊂",
      "cup" to "∪",
      "cap" to "∩",
      "empty" to "∅",
      "sum" to "∑",
      "prod" to "∏",
      "int" to "∫",
      "radic" to "√",
      "pi" to "π",
      "alpha" to "α",
      "beta" to "β",
      "gamma" to "γ",
      "delta" to "δ",
      "Delta" to "Δ",
      "theta" to "θ",
      "lambda" to "λ",
      "sigma" to "σ",
      "omega" to "ω",
      "Omega" to "Ω",
      "deg" to "°",
      "euro" to "€",
    )

  private fun parseNavTitles(xml: String, baseDir: String): Map<String, String> {
    val map = mutableMapOf<String, String>()
    for (m in navLinkRegex.findAll(xml)) {
      val href = m.groupValues[1].substringBefore('#').trim()
      val label = stripHtmlTags(m.groupValues[2]).trim()
      if (href.isNotBlank() && label.isNotBlank()) {
        val resolved = resolveRelativePath(baseDir, href)
        map.putIfAbsent(resolved, label)
        map.putIfAbsent(href, label)
      }
    }
    return map
  }

  internal fun extractParagraphsFromHtml(html: String): List<ReaderParagraph> {
    var content = bibmathArticleRegex.find(html)?.groupValues?.getOrNull(1)
    if (content == null) {
      val bodyOpenIdx = html.indexOf("<body", ignoreCase = true)
      val bodyContent =
        if (bodyOpenIdx >= 0) {
          val tagEnd = html.indexOf('>', bodyOpenIdx)
          val bodyCloseIdx = html.lastIndexOf("</body>", ignoreCase = true)
          if (tagEnd >= 0 && bodyCloseIdx > tagEnd) {
            html.substring(tagEnd + 1, bodyCloseIdx)
          } else {
            bodyRegex.find(html)?.groupValues?.getOrNull(1) ?: html
          }
        } else {
          html
        }
      val hasSiteChrome =
        bodyContent.contains("<nav", ignoreCase = true) ||
          bodyContent.contains("<header", ignoreCase = true)
      content =
        if (hasSiteChrome) {
          mainBlockRegex.find(bodyContent)?.groupValues?.getOrNull(1) ?: bodyContent
        } else {
          bodyContent
        }
    }

    if (content.contains("<!--")) content = content.replace(commentRegex, "")
    if (content.contains("<script", ignoreCase = true)) content = content.replace(scriptRegex, "")
    if (content.contains("<style", ignoreCase = true)) content = content.replace(styleRegex, "")
    if (content.contains("<nav", ignoreCase = true) || content.contains("<header", ignoreCase = true) ||
      content.contains("<footer", ignoreCase = true) || content.contains("<aside", ignoreCase = true)
    ) {
      content = content.replace(chromeTagRegex, "")
    }
    if (content.contains("chemin", ignoreCase = true)) {
      content = content.replace(bibmathChromeRegex, "")
    }
    content = content.replace(bibmathUiButtonsRegex, "")
    if (content.contains("rater", ignoreCase = true)) {
      content = content.replace(bibmathRaterRegex, "")
    }
    if (content.contains("lienexo", ignoreCase = true)) {
      content = content.replace(bibmathSectionLabelLinkRegex) { m ->
        val lbl = stripHtmlTags(m.groupValues[1])
        if (lbl.isBlank()) "" else "\n§H4§ $lbl\n"
      }
    }

    // Format tables cleanly row-by-row (important for Bibm@th Formulaire & reference sheets)
    if (content.contains("<table", ignoreCase = true)) {
      content =
        content.replace(tableRegex) { tableMatch ->
          val tableHtml = tableMatch.groupValues[1]
          val rows =
            trRegex.findAll(tableHtml).mapNotNull { rowMatch ->
              val cells =
                tdRegex.findAll(rowMatch.groupValues[1]).mapNotNull { cellMatch ->
                  var cellHtml = cellMatch.groupValues[1]
                  cellHtml =
                    cellHtml.replace(imgAltRegex) { im ->
                      val alt = im.groupValues[1].trim()
                      if (alt.isBlank() || "fleche" in alt.lowercase()) "" else " $alt "
                    }
                  stripHtmlTags(cellHtml).takeIf { it.isNotBlank() }
                }.toList()
              if (cells.isEmpty()) null else cells.joinToString("  |  ")
            }.toList()
          if (rows.isEmpty()) "" else "\n\n" + rows.joinToString("\n\n") + "\n\n"
        }
    }

    // Insert clean structural markers for headings, theorems, quotes, and lists (supports unclosed <li>)
    var marked =
      content
        .replace(Regex("""<div[^>]*class\s*=\s*["']?titrepartie["']?[^>]*>(.*?)</div>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) {
          "\n\n§H2§ ${it.groupValues[1]}\n\n"
        }
        .replace(Regex("""<div[^>]*class\s*=\s*["']?titreexo["']?[^>]*>(.*?)</div>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) {
          "\n\n§H3§ ${it.groupValues[1]}\n\n"
        }
        .replace(Regex("""<div[^>]*class\s*=\s*["']?(?:theo|prop|defi)["']?[^>]*>(.*?)</div>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) {
          "\n\n§QUOTE§ ${it.groupValues[1]}\n\n"
        }
        .replace(Regex("""<h1\b[^>]*>(.*?)</h1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) {
          "\n\n§H1§ ${it.groupValues[1]}\n\n"
        }
        .replace(Regex("""<h2\b[^>]*>(.*?)</h2>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) {
          "\n\n§H2§ ${it.groupValues[1]}\n\n"
        }
        .replace(Regex("""<h([34])\b[^>]*>(.*?)</h\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) {
          "\n\n§H${it.groupValues[1]}§ ${it.groupValues[2]}\n\n"
        }
        .replace(Regex("""<blockquote\b[^>]*>(.*?)</blockquote>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) {
          "\n\n§QUOTE§ ${it.groupValues[1]}\n\n"
        }
        .replace(Regex("""<li\b[^>]*>""", RegexOption.IGNORE_CASE), "\n\n• ")
        .replace(Regex("""</(?:li|ul|ol|p|div|section|article|blockquote)>""", RegexOption.IGNORE_CASE), "\n\n")
        .replace(Regex("""<(?:p|hr)\b[^>]*>""", RegexOption.IGNORE_CASE), "\n\n")
        .replace(displayMathBlockRegex) { "\n\n${it.groupValues[1].trim()}\n\n" }

    val stripped = stripHtmlTags(marked)
    val paragraphs = mutableListOf<ReaderParagraph>()
    for (rawBlock in stripped.split(doubleNewlineRegex)) {
      val trimmed = rawBlock.trim()
      if (trimmed.isBlank()) continue
      val (isHeading, headingLevel, isQuote, cleanText) =
        when {
          trimmed.startsWith("§H1§") -> Quad(true, 1, false, trimmed.removePrefix("§H1§").trim())
          trimmed.startsWith("§H2§") -> Quad(true, 2, false, trimmed.removePrefix("§H2§").trim())
          trimmed.startsWith("§H3§") -> Quad(true, 3, false, trimmed.removePrefix("§H3§").trim())
          trimmed.startsWith("§H4§") -> Quad(true, 4, false, trimmed.removePrefix("§H4§").trim())
          trimmed.startsWith("§QUOTE§") -> Quad(false, 0, true, trimmed.removePrefix("§QUOTE§").trim())
          else -> Quad(false, 0, false, trimmed)
        }
      if (cleanText.isBlank() || cleanText == "•") continue
      paragraphs +=
        ReaderParagraph(
          index = paragraphs.size,
          text = cleanText,
          isHeading = isHeading,
          headingLevel = headingLevel,
          isQuote = isQuote,
        )
    }
    return paragraphs
  }

  private data class Quad(
    val isHeading: Boolean,
    val headingLevel: Int,
    val isQuote: Boolean,
    val text: String,
  )

  private fun stripHtmlTags(raw: String): String {
    var out = raw
    if (out.contains('<')) {
      if (out.contains("<br", ignoreCase = true)) {
        out = out.replace(brTagRegex, "\n")
      }
      if (out.contains('<')) {
        // Protect TeX math expressions ($x < y$, $$...$$) so '<' inequalities are never stripped
        if (out.contains('$') || out.contains("\\[") || out.contains("\\(")) {
          val protectedMath = ArrayList<String>(4)
          val tokenized =
            out.replace(mathProtectedRegex) { m ->
              val token = "\uFFF0M${protectedMath.size}\uFFF1"
              protectedMath += m.value
              token
            }
          val stripped = tokenized.replace(realHtmlTagRegex, " ")
          out =
            if (protectedMath.isEmpty()) stripped
            else {
              var restored = stripped
              for (idx in protectedMath.indices) {
                restored = restored.replace("\uFFF0M$idx\uFFF1", protectedMath[idx])
              }
              restored
            }
        } else {
          out = out.replace(realHtmlTagRegex, " ")
        }
      }
    }
    if (out.contains('&')) {
      out =
        out.replace(Regex("""&([a-zA-Z]+);""")) { m ->
          namedHtmlEntities[m.groupValues[1]] ?: m.value
        }
      if (out.contains("&#")) {
        out =
          out.replace(numericEntityRegex) { m ->
            val codeSpec = m.groupValues[1]
            val code =
              if (codeSpec.startsWith("x", ignoreCase = true)) {
                codeSpec.drop(1).toIntOrNull(16)
              } else {
                codeSpec.toIntOrNull(10)
              }
            if (code != null && code in 32..0x10FFFF) {
              String(Character.toChars(code))
            } else {
              m.value
            }
          }
      }
    }
    if (out.contains("  ") || out.contains('\t')) {
      out = out.replace(spacesTabsRegex, " ")
    }
    if (out.contains('\n')) {
      out = out.replace(newlineWhitespaceRegex, "\n")
    }
    return out.trim()
  }

  private fun resolveRelativePath(baseDir: String, href: String): String {
    val cleanHref = href.substringBefore('#').trimStart('/')
    if (baseDir.isBlank()) return cleanHref
    val combined = "$baseDir/$cleanHref"
    val stack = mutableListOf<String>()
    for (part in combined.split('/')) {
      when {
        part.isBlank() || part == "." -> Unit
        part == ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        else -> stack += part
      }
    }
    return stack.joinToString("/")
  }
}
