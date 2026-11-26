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

object EpubParser {

  suspend fun parse(file: File): ParsedBookDocument =
    withContext(Dispatchers.IO) {
      ZipFile(file).use { zip ->
        val opfPath = findOpfPath(zip) ?: error("Invalid EPUB: missing container.xml rootfile")
        val opfEntry = findZipEntry(zip, opfPath) ?: error("Invalid EPUB: missing OPF package ($opfPath)")
        val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
        val opfXml = readZipTextBounded(zip, opfEntry, MAX_METADATA_ENTRY_CHARS)
        val pkg = parseOpfPackage(opfXml)

        val tocTitles = mutableMapOf<String, String>()
        // Try EPUB2 NCX TOC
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
        // Try EPUB3 NAV TOC
        val navHref =
          pkg.manifest.values.firstOrNull { it.properties.contains("nav") }?.href
        if (navHref != null) {
          val fullNavPath = resolveRelativePath(opfDir, navHref)
          findZipEntry(zip, fullNavPath)?.let { navEntry ->
            val navXml = readZipTextBounded(zip, navEntry, MAX_METADATA_ENTRY_CHARS)
            tocTitles.putAll(parseNavTitles(navXml, fullNavPath.substringBeforeLast('/', "")))
          }
        }

        val chapters = mutableListOf<ReaderChapter>()
        pkg.spineIds.forEachIndexed { idx, itemId ->
          val item = pkg.manifest[itemId] ?: return@forEachIndexed
          if (!item.mediaType.contains("html", ignoreCase = true) &&
            !item.href.endsWith(".xhtml", true) &&
            !item.href.endsWith(".html", true) &&
            !item.href.endsWith(".htm", true)
          ) {
            return@forEachIndexed
          }
          val entryPath = resolveRelativePath(opfDir, item.href)
          val entry = findZipEntry(zip, entryPath) ?: return@forEachIndexed
          val html = readZipTextBounded(zip, entry, MAX_CHAPTER_ENTRY_CHARS)
          val extracted = extractParagraphsFromHtml(html)
          if (extracted.isNotEmpty()) {
            val tocTitle =
              tocTitles[entryPath]
                ?: tocTitles[item.href]
                ?: extracted.firstOrNull { it.isHeading }?.text
                ?: "Chapter ${chapters.size + 1}"
            val chapterRtl =
              pkg.isRtl ||
                html.contains("dir=\"rtl\"", ignoreCase = true) ||
                extracted.take(3).any { BookItem.containsArabicScript(it.text) }
            chapters +=
              ReaderChapter(
                index = chapters.size,
                title = tocTitle.take(100),
                paragraphs = extracted,
                isRtl = chapterRtl,
              )
          }
        }

        if (chapters.isEmpty()) {
          error("No readable chapters found inside EPUB archive.")
        }

        val docRtl =
          pkg.isRtl ||
            pkg.language.lowercase().startsWith("ar") ||
            BookItem.containsArabicScript(pkg.title) ||
            chapters.any { it.isRtl }

        ParsedBookDocument(
          title = pkg.title.ifBlank { file.nameWithoutExtension },
          author = pkg.author.ifBlank { "Unknown Author" },
          language = pkg.language.ifBlank { if (docRtl) "ar" else "en" },
          isRtl = docRtl,
          chapters = chapters,
        )
      }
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

  private fun parseNavTitles(xml: String, baseDir: String): Map<String, String> {
    val map = mutableMapOf<String, String>()
    val linkRegex = Regex("""<a[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    for (m in linkRegex.findAll(xml)) {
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
    val bodyContent =
      Regex("""<body[^>]*>(.*?)</body>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        .find(html)
        ?.groupValues
        ?.getOrNull(1)
        ?: html

    val cleaned =
      bodyContent
        .replace(Regex("""<script[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
        .replace(Regex("""<style[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")

    val blockRegex =
      Regex(
        """<(h1|h2|h3|h4|p|blockquote|li|div)\b[^>]*>(.*?)</\1>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
      )

    val paragraphs = mutableListOf<ReaderParagraph>()
    for (match in blockRegex.findAll(cleaned)) {
      val tag = match.groupValues[1].lowercase()
      val inner = match.groupValues[2]
      // Skip wrapper divs that contain nested paragraphs/headings
      if (tag == "div" && inner.contains("<p", ignoreCase = true)) continue
      val text = stripHtmlTags(inner).trim()
      if (text.isBlank()) continue
      val isHeading = tag.startsWith("h")
      val headingLevel = if (isHeading) tag.drop(1).toIntOrNull() ?: 1 else 0
      paragraphs +=
        ReaderParagraph(
          index = paragraphs.size,
          text = text,
          isHeading = isHeading,
          headingLevel = headingLevel,
          isQuote = tag == "blockquote",
        )
    }

    if (paragraphs.isEmpty()) {
      val fallbackText = stripHtmlTags(cleaned)
      fallbackText
        .split(Regex("""\n{2,}"""))
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .forEach { block ->
          paragraphs += ReaderParagraph(index = paragraphs.size, text = block)
        }
    }
    return paragraphs
  }

  private fun stripHtmlTags(raw: String): String =
    raw
      .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
      .replace(Regex("""<[^>]+>"""), " ")
      .replace("&nbsp;", " ")
      .replace("&amp;", "&")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&apos;", "'")
      .replace(Regex("""[ \t]+"""), " ")
      .replace(Regex("""\s*\n\s*"""), "\n")
      .trim()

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
