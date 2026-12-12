package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderTier
import com.example.core.network.CoverUrlHelper
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node

object OpdsAtomParser {

  fun parseAtomFeed(
    xml: String,
    feedBaseUrl: String,
    providerId: String,
    providerName: String,
    tier: ProviderTier,
    defaultLanguage: String = "en",
  ): List<BookItem> {
    val trimmedXml = xml.trim()
    if (trimmedXml.isBlank() || (!trimmedXml.startsWith("<") && !trimmedXml.contains("<feed"))) {
      return emptyList()
    }

    val factory =
      DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
      }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(trimmedXml.toByteArray(Charsets.UTF_8)))
    val entries = doc.getElementsByTagNameNS("*", "entry")
    val nodeList = if (entries.length > 0) entries else doc.getElementsByTagName("entry")

    val books = mutableListOf<BookItem>()
    for (i in 0 until nodeList.length) {
      val entry = nodeList.item(i) as? Element ?: continue
      var id = ""
      var title = ""
      var summary = ""
      var language = defaultLanguage
      var issued: String? = null
      var publisher: String? = null
      var priceText: String? = null
      var buyUrl: String? = null
      var alternateUrl: String? = null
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
          "summary", "content" -> if (summary.isBlank()) summary = el.textContent.trim().replace(Regex("<[^>]+>"), " ").trim()
          "language" -> language = el.textContent.trim().take(2).lowercase().ifBlank { defaultLanguage }
          "publisher" -> if (publisher == null) publisher = el.textContent.trim().takeIf { it.isNotBlank() }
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
                rel.contains("alternate") && type.contains("html") ->
                  if (alternateUrl == null) alternateUrl = resolved
                rel.contains("acquisition") || type.contains("epub") || type.contains("pdf") || type.contains("text/plain") -> {
                  when {
                    type.contains("epub") || resolved.endsWith(".epub", true) ->
                      downloads += BookDownloadOption(BookFormat.EPUB, resolved, "application/epub+zip", "EPUB")
                    type.contains("pdf") || resolved.endsWith(".pdf", true) ->
                      downloads += BookDownloadOption(BookFormat.PDF, resolved, "application/pdf", "PDF")
                    type.contains("text/plain") || resolved.endsWith(".txt", true) ->
                      downloads += BookDownloadOption(BookFormat.TXT, resolved, "text/plain", "TXT")
                  }
                }
              }
            }
          }
        }
      }

      if (title.isBlank() && downloads.isEmpty()) continue
      val isFree = tier == ProviderTier.FREE || priceText == null || priceText.contains("0.00")
      val bestCoverUrl =
        CoverUrlHelper.selectBestCoverUrl(
          candidates = fullCoverCandidates + thumbCoverCandidates,
          baseUrl = feedBaseUrl,
        )
      books +=
        BookItem(
          id = "${providerId}_${(id.ifBlank { title }).hashCode().toUInt()}",
          providerId = providerId,
          providerName = providerName,
          tier = tier,
          title = title.ifBlank { "OPDS Volume" },
          authors = authors.ifEmpty { listOf(providerName) },
          publisher = publisher,
          description = summary.takeIf { it.isNotBlank() },
          subjects = subjects.distinct().take(5),
          language = language,
          publishedDate = issued,
          coverUrl = bestCoverUrl,
          downloadOptions = downloads.distinctBy { it.url },
          previewUrl = alternateUrl ?: buyUrl,
          buyUrl = buyUrl,
          formattedPrice = priceText,
          isFree = isFree,
          isDrmProtected = !isFree && downloads.isEmpty(),
          accessLabel =
            when {
              priceText != null && !isFree -> "$providerName • $priceText"
              downloads.isNotEmpty() -> "$providerName • Open OPDS"
              else -> "$providerName • Online Catalog"
            },
        )
    }
    return books
  }

  fun parseReadiumOpdsJson(
    json: String,
    feedBaseUrl: String,
    providerId: String,
    providerName: String,
    tier: ProviderTier = ProviderTier.FREE,
  ): List<BookItem> {
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
    val pubs = root.optJSONArray("publications") ?: return emptyList()
    val books = mutableListOf<BookItem>()
    for (i in 0 until pubs.length()) {
      val pub = pubs.optJSONObject(i) ?: continue
      val meta = pub.optJSONObject("metadata") ?: continue
      val title = meta.optString("title").trim()
      if (title.isBlank()) continue
      val authors = extractReadiumContributors(meta.opt("author"))
      val subjects = mutableListOf<String>()
      val subjArr = meta.optJSONArray("subject")
      if (subjArr != null) {
        for (s in 0 until subjArr.length()) {
          val obj = subjArr.optJSONObject(s)
          val name = obj?.optString("name")?.trim().orEmpty().ifBlank { subjArr.optString(s).trim() }
          if (name.isNotBlank()) subjects += name
        }
      }
      val language = meta.optString("language", "en").take(2).lowercase().ifBlank { "en" }
      val identifier = meta.optString("identifier", "$providerId:$i:$title")
      val description = meta.optString("description").trim().takeIf { it.isNotBlank() }
      val published = meta.optString("published").trim().take(10).takeIf { it.isNotBlank() }

      val coverCandidates = mutableListOf<String>()
      val imagesArr = pub.optJSONArray("images")
      if (imagesArr != null) {
        val sized = mutableListOf<Pair<Int, String>>()
        for (imgIdx in 0 until imagesArr.length()) {
          val imgObj = imagesArr.optJSONObject(imgIdx) ?: continue
          val href = resolveUrl(feedBaseUrl, imgObj.optString("href"))
          if (href.isNotBlank()) {
            val w = imgObj.optInt("width", 0)
            sized += (w to href)
          }
        }
        sized.sortedByDescending { it.first }.forEach { coverCandidates += it.second }
      }

      val downloads = mutableListOf<BookDownloadOption>()
      var previewUrl: String? = null
      val linksArr = pub.optJSONArray("links")
      if (linksArr != null) {
        for (l in 0 until linksArr.length()) {
          val link = linksArr.optJSONObject(l) ?: continue
          val href = resolveUrl(feedBaseUrl, link.optString("href"))
          if (href.isBlank()) continue
          val type = link.optString("type").lowercase()
          val rel = link.optString("rel").lowercase()
          when {
            rel.contains("image") || rel.contains("thumbnail") || rel.contains("cover") || type.startsWith("image/") ->
              coverCandidates += href
            type.contains("epub") || href.endsWith(".epub", true) ->
              downloads += BookDownloadOption(BookFormat.EPUB, href, "application/epub+zip", "EPUB")
            type.contains("pdf") || href.endsWith(".pdf", true) ->
              downloads += BookDownloadOption(BookFormat.PDF, href, "application/pdf", "PDF")
            rel.contains("alternate") || type.contains("text/html") ->
              if (previewUrl == null) previewUrl = href
          }
        }
      }

      books +=
        BookItem(
          id = "${providerId}_${identifier.hashCode().toUInt()}",
          providerId = providerId,
          providerName = providerName,
          tier = tier,
          title = title,
          authors = authors.ifEmpty { listOf(providerName) },
          description = description,
          subjects = subjects.distinct().take(5),
          language = language,
          publishedDate = published,
          coverUrl = CoverUrlHelper.selectBestCoverUrl(coverCandidates, baseUrl = feedBaseUrl),
          downloadOptions = downloads.distinctBy { it.url },
          previewUrl = previewUrl,
          isFree = tier == ProviderTier.FREE,
          accessLabel = if (downloads.isNotEmpty()) "$providerName • OPDS" else "$providerName • Online",
        )
    }
    return books
  }

  private fun extractReadiumContributors(raw: Any?): List<String> =
    when (raw) {
      is String -> listOf(raw.trim()).filter { it.isNotBlank() }
      is JSONObject -> listOfNotNull(raw.optString("name").trim().takeIf { it.isNotBlank() })
      is org.json.JSONArray -> {
        val out = mutableListOf<String>()
        for (i in 0 until raw.length()) {
          when (val item = raw.opt(i)) {
            is String -> if (item.isNotBlank()) out += item.trim()
            is JSONObject -> item.optString("name").trim().takeIf { it.isNotBlank() }?.let { out += it }
          }
        }
        out
      }
      else -> emptyList()
    }

  fun resolveUrl(baseUrl: String, href: String): String {
    val clean = href.trim()
    if (clean.isBlank()) return ""
    if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
    val base = baseUrl.toHttpUrlOrNull() ?: return clean
    return base.resolve(clean)?.toString() ?: clean
  }
}
