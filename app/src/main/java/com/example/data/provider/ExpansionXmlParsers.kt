package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

internal object ExpansionXmlParsers {

  fun parseSruDublinCore(
    xml: String,
    descriptor: ProviderDescriptor,
    defaultSubject: String,
    defaultLanguage: String,
  ): List<BookItem> {
    val trimmed = xml.trim()
    if (trimmed.isBlank() || !trimmed.startsWith("<")) return emptyList()
    val factory =
      DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
      }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(trimmed.toByteArray(Charsets.UTF_8)))
    val recordNodes = doc.getElementsByTagNameNS("*", "record")
    val fallbackNodes = if (recordNodes.length > 0) recordNodes else doc.getElementsByTagName("record")

    val out = mutableListOf<BookItem>()
    for (i in 0 until fallbackNodes.length) {
      val rec = fallbackNodes.item(i) as? Element ?: continue
      val titles = rec.getElementsByTagNameNS("*", "title")
      val title = if (titles.length > 0) titles.item(0).textContent.trim() else ""
      if (title.isBlank()) continue

      val creators = rec.getElementsByTagNameNS("*", "creator")
      val authors =
        (0 until creators.length)
          .mapNotNull { creators.item(it).textContent.trim().takeIf(String::isNotBlank) }
          .distinct()
          .ifEmpty { listOf(descriptor.name) }

      val subjectsEl = rec.getElementsByTagNameNS("*", "subject")
      val subjects =
        ((0 until subjectsEl.length).mapNotNull { subjectsEl.item(it).textContent.trim().takeIf(String::isNotBlank) } + defaultSubject)
          .distinct()
          .take(5)

      val descEl = rec.getElementsByTagNameNS("*", "description")
      val description = if (descEl.length > 0) descEl.item(0).textContent.trim().takeIf(String::isNotBlank) else null

      val pubEl = rec.getElementsByTagNameNS("*", "publisher")
      val publisher = if (pubEl.length > 0) pubEl.item(0).textContent.trim().takeIf(String::isNotBlank) else descriptor.name

      val dateEl = rec.getElementsByTagNameNS("*", "date")
      val date = if (dateEl.length > 0) dateEl.item(0).textContent.trim().take(10).takeIf(String::isNotBlank) else null

      val langEl = rec.getElementsByTagNameNS("*", "language")
      val lang =
        if (langEl.length > 0) {
          langEl.item(0).textContent.trim().lowercase().take(2).ifBlank { defaultLanguage }
        } else {
          defaultLanguage
        }

      val idEl = rec.getElementsByTagNameNS("*", "identifier")
      var previewUrl: String? = null
      val downloads = mutableListOf<BookDownloadOption>()
      for (k in 0 until idEl.length) {
        val raw = idEl.item(k).textContent.trim()
        val lower = raw.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) continue
        when {
          lower.endsWith(".pdf") || lower.contains(".pdf?") ->
            downloads += BookDownloadOption(BookFormat.PDF, raw, "application/pdf", "PDF")
          lower.endsWith(".epub") ->
            downloads += BookDownloadOption(BookFormat.EPUB, raw, "application/epub+zip", "EPUB")
          !lower.contains("openarchives.org") && !lower.contains("purl.org") && !lower.contains("w3.org") ->
            if (previewUrl == null) previewUrl = raw
        }
      }

      out +=
        BookItem(
          id = "${descriptor.id}_${(title + (date ?: "") + i).hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors,
          publisher = publisher ?: descriptor.name,
          description = description,
          subjects = subjects,
          language = lang,
          publishedDate = date,
          downloadOptions = downloads.distinctBy { it.url },
          previewUrl = previewUrl ?: descriptor.officialUrl,
          isFree = true,
          accessLabel = "${descriptor.name} • Library Catalog",
        )
    }
    return out
  }

  fun parseRssCatalog(
    xml: String,
    descriptor: ProviderDescriptor,
    defaultSubject: String,
    defaultLanguage: String,
  ): List<BookItem> {
    val trimmed = xml.trim()
    if (trimmed.isBlank() || !trimmed.startsWith("<")) return emptyList()
    val factory =
      DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
      }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(trimmed.toByteArray(Charsets.UTF_8)))
    val items = doc.getElementsByTagName("item")
    val out = mutableListOf<BookItem>()
    for (i in 0 until items.length) {
      val el = items.item(i) as? Element ?: continue
      val rawTitle = firstChildText(el, "title").orEmpty().trim()
      val rawDesc = firstChildText(el, "description").orEmpty().replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
      val link = firstChildText(el, "link")?.trim()?.takeIf { it.startsWith("http") }
      val pubDate = firstChildText(el, "pubDate")?.trim()?.take(16)?.takeIf { it.isNotBlank() }
      val creator =
        firstChildText(el, "creator")
          ?: firstChildText(el, "author")
          ?: descriptor.name

      // For PMLR feeds, item <title> is volume code ("v1") and <description> holds the volume title
      val displayTitle =
        if (descriptor.id == "pmlr_catalog" && rawDesc.isNotBlank() && rawTitle.length <= 6) {
          "PMLR $rawTitle — $rawDesc"
        } else {
          rawTitle
        }
      if (displayTitle.isBlank()) continue

      val downloads =
        if (link != null && link.lowercase().endsWith(".pdf")) {
          listOf(BookDownloadOption(BookFormat.PDF, link, "application/pdf", "PDF"))
        } else {
          emptyList()
        }
      val coverUrl = extractRssCoverUrl(el, firstChildText(el, "description").orEmpty())

      out +=
        BookItem(
          id = "${descriptor.id}_${(link ?: displayTitle).hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = displayTitle,
          authors = listOf(creator),
          publisher = descriptor.name,
          description = rawDesc.takeIf { it.isNotBlank() && it != displayTitle },
          subjects = listOf(defaultSubject),
          language = defaultLanguage,
          publishedDate = pubDate,
          coverUrl = coverUrl,
          downloadOptions = downloads,
          previewUrl = link ?: descriptor.officialUrl,
          isFree = true,
          accessLabel = "${descriptor.name} • Open Catalog",
        )
    }
    return out
  }

  private fun extractRssCoverUrl(itemEl: Element, rawHtmlDesc: String): String? {
    val thumbNodes = itemEl.getElementsByTagNameNS("*", "thumbnail")
    if (thumbNodes.length > 0) {
      val url = (thumbNodes.item(0) as? Element)?.getAttribute("url")
      com.example.core.network.CoverUrlHelper.normalizeCoverUrl(url)?.let { return it }
    }
    val mediaNodes = itemEl.getElementsByTagNameNS("*", "content")
    for (i in 0 until mediaNodes.length) {
      val mEl = mediaNodes.item(i) as? Element ?: continue
      val type = mEl.getAttribute("type").lowercase()
      val medium = mEl.getAttribute("medium").lowercase()
      val url = mEl.getAttribute("url")
      if (medium == "image" || type.startsWith("image/") || url.lowercase().matches(Regex(".*\\.(jpg|jpeg|png|webp)(\\?.*)?"))) {
        com.example.core.network.CoverUrlHelper.normalizeCoverUrl(url)?.let { return it }
      }
    }
    val enclosures = itemEl.getElementsByTagName("enclosure")
    for (i in 0 until enclosures.length) {
      val eEl = enclosures.item(i) as? Element ?: continue
      if (eEl.getAttribute("type").lowercase().startsWith("image/")) {
        com.example.core.network.CoverUrlHelper.normalizeCoverUrl(eEl.getAttribute("url"))?.let { return it }
      }
    }
    val imgMatch = Regex("""<img[^>]+src=["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE).find(rawHtmlDesc)
    if (imgMatch != null) {
      com.example.core.network.CoverUrlHelper.normalizeCoverUrl(imgMatch.groupValues[1])?.let { return it }
    }
    return null
  }

  private fun firstChildText(parent: Element, localName: String): String? {
    val nsNodes = parent.getElementsByTagNameNS("*", localName)
    if (nsNodes.length > 0) return nsNodes.item(0).textContent
    val plainNodes = parent.getElementsByTagName(localName)
    return if (plainNodes.length > 0) plainNodes.item(0).textContent else null
  }
}
