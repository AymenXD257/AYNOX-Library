package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookIdentityHelper
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import org.json.JSONArray
import org.json.JSONObject

internal object ExpansionJsonParsers {

  fun parseDspace7Search(
    raw: String,
    descriptor: ProviderDescriptor,
    baseHostUrl: String,
    defaultSubject: String,
    defaultLanguage: String,
  ): List<BookItem> {
    val root = JSONObject(raw)
    val objects =
      root.optJSONObject("_embedded")
        ?.optJSONObject("searchResult")
        ?.optJSONObject("_embedded")
        ?.optJSONArray("objects")
        ?: return emptyList()
    val host = baseHostUrl.trimEnd('/')
    val out = mutableListOf<BookItem>()
    for (i in 0 until objects.length()) {
      val obj = objects.optJSONObject(i)?.optJSONObject("_embedded")?.optJSONObject("indexableObject") ?: continue
      val uuid = obj.optString("uuid").trim().ifBlank { obj.optString("id").trim() }
      val handle = obj.optString("handle").trim()
      val meta = obj.optJSONObject("metadata")
      val title = metaFirst(meta, "dc.title") ?: obj.optString("name").trim()
      if (title.isBlank()) continue
      val authors = metaAll(meta, "dc.contributor.author").ifEmpty { listOf(descriptor.name) }
      val subjects = (metaAll(meta, "dc.subject") + defaultSubject).distinct().take(5)
      val desc = metaFirst(meta, "dc.description.abstract") ?: metaFirst(meta, "dc.description")
      val date = metaFirst(meta, "dc.date.issued")?.take(10)
      val lang = metaFirst(meta, "dc.language.iso")?.lowercase()?.take(2)?.ifBlank { defaultLanguage } ?: defaultLanguage
      val previewUrl =
        when {
          handle.isNotBlank() -> "$host/handle/$handle"
          uuid.isNotBlank() -> "$host/items/$uuid"
          else -> descriptor.officialUrl
        }
      val coverUrl =
        com.example.core.network.CoverUrlHelper.selectBestCoverUrl(
          candidates =
            listOf(
              obj.optJSONObject("_embedded")?.optJSONObject("thumbnail")?.optJSONObject("_links")?.optJSONObject("content")?.optString("href"),
              obj.optJSONObject("_links")?.optJSONObject("thumbnail")?.optString("href"),
              metaFirst(meta, "dc.relation.uri")?.takeIf { uri ->
                val lower = uri.lowercase()
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
              },
            ),
          baseUrl = host,
        )
      out +=
        BookItem(
          id =
            BookIdentityHelper.buildDspaceItemId(
              providerId = descriptor.id,
              uuid = uuid,
              handle = handle,
              title = title,
              authors = authors,
              publishedDate = date,
            ),
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors,
          publisher = descriptor.name,
          description = desc,
          subjects = subjects,
          language = lang,
          publishedDate = date,
          coverUrl = coverUrl,
          previewUrl = previewUrl,
          isFree = true,
          accessLabel = "${descriptor.name} • DSpace Repository",
        )
    }
    return BookIdentityHelper.stabilizeBookList(out, mergeSameItems = true)
  }

  fun parseCoreAcUk(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val results = JSONObject(raw).optJSONArray("results") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until results.length()) {
      val r = results.optJSONObject(i) ?: continue
      val title = r.optString("title").trim()
      if (title.isBlank()) continue
      val id = r.optString("id").ifBlank { i.toString() }
      val authors = mutableListOf<String>()
      val authorsArr = r.optJSONArray("authors")
      if (authorsArr != null) {
        for (j in 0 until authorsArr.length()) {
          authorsArr.optJSONObject(j)?.optString("name")?.trim()?.takeIf(String::isNotBlank)?.let { authors += it }
        }
      }
      val dl = r.optString("downloadUrl").trim().takeIf { it.startsWith("http") }
      val fulltexts = r.optJSONArray("sourceFulltextUrls")
      val altPdf =
        (0 until (fulltexts?.length() ?: 0))
          .mapNotNull { fulltexts?.optString(it)?.trim() }
          .firstOrNull { it.startsWith("http") && it.lowercase().contains("pdf") }
      val downloads =
        listOfNotNull(dl, altPdf).distinct().map { BookDownloadOption(BookFormat.PDF, it, "application/pdf", "PDF") }
      val preview =
        (0 until (fulltexts?.length() ?: 0)).firstOrNull()?.let { fulltexts?.optString(it)?.takeIf { u -> u.startsWith("http") } }
          ?: dl
          ?: "https://core.ac.uk/works/$id"
      val citations = r.optInt("citationCount", 0).takeIf { it > 0 }
      out +=
        BookItem(
          id = "core_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("CORE Open Access") },
          publisher = r.optString("publisher").takeIf { it.isNotBlank() } ?: "CORE.ac.uk",
          description = r.optString("abstract").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Open Access Research"),
          language = r.optJSONObject("language")?.optString("code")?.take(2)?.lowercase()?.ifBlank { "en" } ?: "en",
          publishedDate = r.optString("yearPublished").takeIf { it.isNotBlank() && it != "0" },
          downloadOptions = downloads,
          previewUrl = preview,
          isFree = true,
          accessLabel = "CORE • Open Access",
          citationsOrReadsCount = citations,
          citationsSource = if (citations != null) "CORE Citations" else null,
        )
    }
    return out
  }

  fun parseZbmath(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val arr = JSONObject(raw).optJSONArray("result") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val item = arr.optJSONObject(i) ?: continue
      val titleObj = item.optJSONObject("title")
      val title = titleObj?.optString("title")?.trim().orEmpty().ifBlank { item.optString("title").trim() }
      if (title.isBlank()) continue
      val id = item.optString("id").ifBlank { i.toString() }
      val authors = mutableListOf<String>()
      val contribAuthors = item.optJSONObject("contributors")?.optJSONArray("authors")
      if (contribAuthors != null) {
        for (j in 0 until contribAuthors.length()) {
          contribAuthors.optJSONObject(j)?.optString("name")?.trim()?.takeIf(String::isNotBlank)?.let { authors += it }
        }
      }
      val msc = mutableListOf<String>()
      val mscArr = item.optJSONArray("msc")
      if (mscArr != null) {
        for (j in 0 until mscArr.length()) {
          mscArr.optJSONObject(j)?.optString("text")?.trim()?.takeIf(String::isNotBlank)?.let { msc += it }
        }
      }
      val preview =
        item.optString("zbmath_url").trim().takeIf { it.startsWith("http") }
          ?: "https://zbmath.org/$id"
      out +=
        BookItem(
          id = "zbmath_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("zbMATH Open") },
          publisher = "zbMATH Open / EMS",
          subjects = (msc + "Mathematics").distinct().take(5),
          language = "en",
          publishedDate = item.optString("year").takeIf { it.isNotBlank() && it != "0" },
          previewUrl = preview,
          isFree = true,
          accessLabel = "zbMATH Open • Mathematics Index",
        )
    }
    return out
  }

  fun parseNakala(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val datas = JSONObject(raw).optJSONArray("datas") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until datas.length()) {
      val d = datas.optJSONObject(i) ?: continue
      val uri = d.optString("uri").trim().takeIf { it.startsWith("http") }
      val identifier = d.optString("identifier").trim()
      val metas = d.optJSONArray("metas") ?: continue
      var title = ""
      var lang = "fr"
      var date: String? = null
      val authors = mutableListOf<String>()
      val subjects = mutableListOf<String>()
      for (m in 0 until metas.length()) {
        val meta = metas.optJSONObject(m) ?: continue
        val prop = meta.optString("propertyUri").lowercase()
        val value = meta.optString("value").trim()
        if (value.isBlank()) continue
        when {
          prop.endsWith("#title") || prop.endsWith("/title") -> {
            if (title.isBlank()) {
              title = value
              lang = meta.optString("lang").take(2).lowercase().ifBlank { "fr" }
            }
          }
          prop.endsWith("#creator") || prop.endsWith("/creator") -> authors += value
          prop.endsWith("#subject") || prop.endsWith("/subject") -> subjects += value
          prop.endsWith("#created") || prop.endsWith("/date") -> if (date == null) date = value.take(10)
        }
      }
      if (title.isBlank()) continue
      val files = d.optJSONArray("files")
      val downloads = mutableListOf<BookDownloadOption>()
      if (files != null && identifier.isNotBlank()) {
        for (f in 0 until files.length()) {
          val fObj = files.optJSONObject(f) ?: continue
          val sha1 = fObj.optString("sha1").trim()
          val name = fObj.optString("name").lowercase()
          val mime = fObj.optString("mime_type").lowercase()
          if (sha1.isNotBlank() && (mime.contains("pdf") || name.endsWith(".pdf"))) {
            downloads += BookDownloadOption(BookFormat.PDF, "https://api.nakala.fr/data/$identifier/$sha1", "application/pdf", "PDF")
          } else if (sha1.isNotBlank() && (mime.contains("epub") || name.endsWith(".epub"))) {
            downloads += BookDownloadOption(BookFormat.EPUB, "https://api.nakala.fr/data/$identifier/$sha1", "application/epub+zip", "EPUB")
          }
        }
      }
      out +=
        BookItem(
          id = "nakala_${(identifier.ifBlank { title }).hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.distinct().ifEmpty { listOf("NAKALA Huma-Num") },
          publisher = "Huma-Num NAKALA",
          subjects = (subjects + "Humanities").distinct().take(5),
          language = lang,
          publishedDate = date,
          downloadOptions = downloads.distinctBy { it.url },
          previewUrl = uri ?: descriptor.officialUrl,
          isFree = true,
          accessLabel = "NAKALA • Open Humanities",
        )
    }
    return out
  }

  fun parseOsfCommunity(raw: String, descriptor: ProviderDescriptor, defaultLang: String): List<BookItem> {
    val data = JSONObject(raw).optJSONArray("data") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until data.length()) {
      val item = data.optJSONObject(i) ?: continue
      val attr = item.optJSONObject("attributes") ?: continue
      val title = attr.optString("title").trim()
      if (title.isBlank()) continue
      val id = item.optString("id").ifBlank { i.toString() }
      val links = item.optJSONObject("links")
      val html = links?.optString("html")?.takeIf { it.startsWith("http") }
      val doiUrl = links?.optString("preprint_doi")?.takeIf { it.startsWith("http") }
      val pdfLink = html?.let { "${it.trimEnd('/')}/download" }
      val downloads =
        if (pdfLink != null) listOf(BookDownloadOption(BookFormat.PDF, pdfLink, "application/pdf", "PDF"))
        else emptyList()
      out +=
        BookItem(
          id = "${descriptor.id}_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf(descriptor.name),
          publisher = "Center for Open Science",
          description = attr.optString("description").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Preprints", descriptor.primaryCategory.titleEn),
          language = defaultLang,
          publishedDate = attr.optString("date_published").take(10).takeIf { it.isNotBlank() },
          downloadOptions = downloads,
          previewUrl = html ?: doiUrl ?: descriptor.officialUrl,
          isFree = true,
          accessLabel = "${descriptor.name} • Open Preprints",
        )
    }
    return out
  }

  fun parseHuggingFacePapers(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val arr = JSONArray(raw)
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val entry = arr.optJSONObject(i) ?: continue
      val paper = entry.optJSONObject("paper") ?: entry
      val id = paper.optString("id").trim()
      val title = paper.optString("title").replace(Regex("\\s+"), " ").trim()
      if (title.isBlank() || id.isBlank()) continue
      val authors = mutableListOf<String>()
      val authorsArr = paper.optJSONArray("authors")
      if (authorsArr != null) {
        for (j in 0 until authorsArr.length()) {
          authorsArr.optJSONObject(j)?.optString("name")?.trim()?.takeIf(String::isNotBlank)?.let { authors += it }
        }
      }
      val upvotes =
        paper.optInt("upvotes", entry.optInt("upvotes", 0)).takeIf { it > 0 }
      val coverUrl =
        com.example.core.network.CoverUrlHelper.normalizeCoverUrl(
          entry.optString("thumbnail")
            .ifBlank { paper.optString("thumbnail") }
            .ifBlank { entry.optJSONArray("mediaUrls")?.optString(0).orEmpty() }
            .ifBlank { paper.optJSONArray("mediaUrls")?.optString(0).orEmpty() },
        )
      out +=
        BookItem(
          id = "hf_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("AI Research Community") },
          publisher = "Hugging Face Papers / arXiv",
          description = paper.optString("summary").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Artificial Intelligence", "Machine Learning", "Computer Science"),
          language = "en",
          publishedDate = entry.optString("publishedAt").take(10).takeIf { it.isNotBlank() },
          coverUrl = coverUrl,
          downloadOptions = listOf(BookDownloadOption(BookFormat.PDF, "https://arxiv.org/pdf/$id.pdf", "application/pdf", "PDF")),
          previewUrl = "https://huggingface.co/papers/$id",
          isFree = true,
          accessLabel = "Hugging Face Papers • Direct PDF",
          likesCount = upvotes,
          likesSource = if (upvotes != null) "Hugging Face Upvotes" else null,
        )
    }
    return out
  }

  fun parseIetfDatatracker(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val objects = JSONObject(raw).optJSONArray("objects") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until objects.length()) {
      val o = objects.optJSONObject(i) ?: continue
      val title = o.optString("title").trim()
      if (title.isBlank()) continue
      val rfcNum = o.optInt("rfc_number", -1)
      val name = o.optString("name").trim()
      val docCode = if (rfcNum > 0) "RFC $rfcNum" else name.uppercase()
      val pdfUrl =
        when {
          rfcNum > 0 -> "https://www.rfc-editor.org/rfc/rfc$rfcNum.pdf"
          name.lowercase().startsWith("rfc") -> "https://www.rfc-editor.org/rfc/${name.lowercase()}.pdf"
          else -> null
        }
      out +=
        BookItem(
          id = "ietf_${name.ifBlank { i.toString() }}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = if (docCode.isNotBlank()) "$docCode: $title" else title,
          authors = listOf("IETF Standards"),
          publisher = "Internet Engineering Task Force",
          description = o.optString("abstract").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Computer Networks", "Internet Standards", "Computer Science"),
          language = "en",
          pageCount = o.optInt("pages", 0).takeIf { it > 0 },
          publishedDate = o.optString("time").take(10).takeIf { it.isNotBlank() },
          downloadOptions = pdfUrl?.let { listOf(BookDownloadOption(BookFormat.PDF, it, "application/pdf", "PDF")) }.orEmpty(),
          previewUrl = if (name.isNotBlank()) "https://datatracker.ietf.org/doc/$name/" else descriptor.officialUrl,
          isFree = true,
          accessLabel = "IETF RFC • Public Standard PDF",
        )
    }
    return out
  }

  fun parseGbif(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val arr = JSONObject(raw).optJSONArray("results") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val r = arr.optJSONObject(i) ?: continue
      val title = r.optString("title").trim()
      if (title.isBlank()) continue
      val authors = mutableListOf<String>()
      val authArr = r.optJSONArray("authors")
      if (authArr != null) {
        for (j in 0 until authArr.length()) {
          val a = authArr.optJSONObject(j) ?: continue
          val full = listOf(a.optString("firstName").trim(), a.optString("lastName").trim()).filter { it.isNotBlank() }.joinToString(" ")
          if (full.isNotBlank()) authors += full
        }
      }
      val websites = r.optJSONArray("websites")
      val url = (0 until (websites?.length() ?: 0)).firstOrNull()?.let { websites?.optString(it)?.takeIf { u -> u.startsWith("http") } }
        ?: r.optJSONObject("identifiers")?.optString("doi")?.takeIf { it.isNotBlank() }?.let { "https://doi.org/$it" }
      out +=
        BookItem(
          id = "gbif_${(r.optString("id").ifBlank { title }).hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("GBIF Literature") },
          publisher = r.optString("source").takeIf { it.isNotBlank() } ?: "GBIF.org",
          description = r.optString("abstract").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Biology", "Biodiversity", "Ecology"),
          language = "en",
          publishedDate = r.optString("year").takeIf { it.isNotBlank() && it != "0" },
          previewUrl = url ?: descriptor.officialUrl,
          isFree = true,
          accessLabel = "GBIF • Biodiversity Literature",
        )
    }
    return out
  }

  fun parseDryad(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val arr = JSONObject(raw).optJSONObject("_embedded")?.optJSONArray("stash:datasets") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val d = arr.optJSONObject(i) ?: continue
      val title = d.optString("title").trim()
      if (title.isBlank()) continue
      val doi = d.optString("identifier").trim()
      val authors = mutableListOf<String>()
      val authArr = d.optJSONArray("authors")
      if (authArr != null) {
        for (j in 0 until authArr.length()) {
          val a = authArr.optJSONObject(j) ?: continue
          val full = listOf(a.optString("firstName").trim(), a.optString("lastName").trim()).filter { it.isNotBlank() }.joinToString(" ")
          if (full.isNotBlank()) authors += full
        }
      }
      out +=
        BookItem(
          id = "dryad_${(doi.ifBlank { title }).hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.ifEmpty { listOf("Dryad Open Science") },
          publisher = "Dryad Digital Repository",
          description = d.optString("abstract").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Science", "Open Research Data"),
          language = "en",
          publishedDate = d.optString("publicationDate").take(10).takeIf { it.isNotBlank() },
          previewUrl = if (doi.isNotBlank()) "https://datadryad.org/stash/dataset/$doi" else descriptor.officialUrl,
          isFree = true,
          accessLabel = "Dryad • Open Science",
        )
    }
    return out
  }

  fun parseUsgsPubs(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val arr = JSONObject(raw).optJSONArray("records") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val r = arr.optJSONObject(i) ?: continue
      val title = r.optString("title").trim()
      if (title.isBlank()) continue
      val id = r.optString("indexId").ifBlank { r.optString("id").ifBlank { i.toString() } }
      val links = r.optJSONArray("links")
      val downloads = mutableListOf<BookDownloadOption>()
      var preview: String? = null
      var thumbCover: String? = null
      if (links != null) {
        for (j in 0 until links.length()) {
          val l = links.optJSONObject(j) ?: continue
          val u = l.optString("url").trim()
          if (!u.startsWith("http")) continue
          val lowerU = u.lowercase()
          val rel = l.optString("rel").lowercase()
          val type = l.optString("type").lowercase()
          when {
            "thumbnail" in lowerU || "thumbnail" in rel || type.startsWith("image/") ->
              if (thumbCover == null) thumbCover = com.example.core.network.CoverUrlHelper.normalizeCoverUrl(u)
            lowerU.contains(".pdf") ->
              downloads += BookDownloadOption(BookFormat.PDF, u, "application/pdf", "PDF")
            preview == null ->
              preview = u
          }
        }
      }
      out +=
        BookItem(
          id = "usgs_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf("U.S. Geological Survey"),
          publisher = "USGS Publications Warehouse",
          description = r.optString("docAbstract").replace(Regex("<[^>]+>"), " ").trim().takeIf { it.isNotBlank() },
          subjects = listOf("Earth Science", "Geology", "Engineering"),
          language = "en",
          publishedDate = r.optString("publicationYear").takeIf { it.isNotBlank() },
          coverUrl = thumbCover,
          downloadOptions = downloads.distinctBy { it.url },
          previewUrl = preview ?: "https://pubs.usgs.gov/publication/$id",
          isFree = true,
          accessLabel = "USGS • Public Domain",
        )
    }
    return out
  }

  fun parseClinicalTrials(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val studies = JSONObject(raw).optJSONArray("studies") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until studies.length()) {
      val proto = studies.optJSONObject(i)?.optJSONObject("protocolSection") ?: continue
      val ident = proto.optJSONObject("identificationModule") ?: continue
      val nctId = ident.optString("nctId").trim()
      val title = ident.optString("briefTitle").trim().ifBlank { ident.optString("officialTitle").trim() }
      if (title.isBlank()) continue
      val org = ident.optJSONObject("organization")?.optString("fullName")?.trim().orEmpty()
      val summary = proto.optJSONObject("descriptionModule")?.optString("briefSummary")?.trim().takeIf { !it.isNullOrBlank() }
      out +=
        BookItem(
          id = "ct_${nctId.ifBlank { i.toString() }}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf(org.ifBlank { "NIH ClinicalTrials.gov" }),
          publisher = "National Library of Medicine (NIH)",
          description = summary,
          subjects = listOf("Psychology", "Clinical Research", "Health Sciences"),
          language = "en",
          previewUrl = if (nctId.isNotBlank()) "https://clinicaltrials.gov/study/$nctId" else descriptor.officialUrl,
          isFree = true,
          accessLabel = "ClinicalTrials.gov • Public Domain",
        )
    }
    return out
  }

  fun parsePubchem(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val props = JSONObject(raw).optJSONObject("PropertyTable")?.optJSONArray("Properties") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until props.length()) {
      val p = props.optJSONObject(i) ?: continue
      val cid = p.optLong("CID", -1L)
      val title = p.optString("Title").trim()
      if (title.isBlank() || cid <= 0L) continue
      val formula = p.optString("MolecularFormula").trim()
      val weight = p.optString("MolecularWeight").trim()
      out +=
        BookItem(
          id = "pubchem_$cid",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = "$title ($formula)",
          authors = listOf("NIH PubChem"),
          publisher = "National Center for Biotechnology Information",
          description = "CID $cid • Molecular Formula: $formula • Molecular Weight: $weight g/mol",
          subjects = listOf("Chemistry", "Biochemistry", "Science"),
          language = "en",
          previewUrl = "https://pubchem.ncbi.nlm.nih.gov/compound/$cid",
          isFree = true,
          accessLabel = "PubChem • Open Chemistry",
        )
    }
    return out
  }

  fun parseQuranGading(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val arr = JSONObject(raw).optJSONArray("data") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val s = arr.optJSONObject(i) ?: continue
      val num = s.optInt("number", i + 1)
      val verses = s.optInt("numberOfVerses", 0).takeIf { it > 0 }
      val nameObj = s.optJSONObject("name") ?: continue
      val ar = nameObj.optString("short").trim()
      val translit = nameObj.optJSONObject("transliteration")?.optString("en")?.trim().orEmpty()
      val meaning = nameObj.optJSONObject("translation")?.optString("en")?.trim().orEmpty()
      val tafsir = s.optJSONObject("tafsir")?.optString("id")?.trim().takeIf { !it.isNullOrBlank() }
      val rev = s.optJSONObject("revelation")?.optString("arab")?.trim().orEmpty()
      out +=
        BookItem(
          id = "qurangading_$num",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = "سورة $ar — $translit ($meaning)",
          authors = listOf("Quran Gading Library"),
          publisher = "Quran Gading API",
          description = listOfNotNull(rev.takeIf { it.isNotBlank() }, verses?.let { "$it verses" }, tafsir).joinToString(" • "),
          subjects = listOf("Quran", "Tafsir", "Islamic Studies"),
          language = "ar",
          pageCount = verses,
          previewUrl = "https://api.quran.gading.dev/surah/$num",
          isFree = true,
          accessLabel = "Quran Gading • Open Scripture",
        )
    }
    return out
  }

  fun parseQuranTafseerEditions(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val arr = JSONArray(raw)
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      val name = o.optString("name").trim()
      if (name.isBlank()) continue
      val author = o.optString("author_name").trim().ifBlank { "Classical Tafsir Scholars" }
      val slug = o.optString("slug").trim()
      val langName = o.optString("language_name").trim().lowercase()
      val langCode =
        when {
          langName.startsWith("arab") -> "ar"
          langName.startsWith("fren") -> "fr"
          langName.startsWith("span") -> "es"
          else -> "en"
        }
      out +=
        BookItem(
          id = "tafsirapi_${slug.ifBlank { i.toString() }}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = name,
          authors = listOf(author),
          publisher = "Open Tafsir Editions",
          description = "Verified Quran Tafsir edition ($langName)",
          subjects = listOf("Tafsir", "Quran", "Islamic Studies"),
          language = langCode,
          previewUrl = "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main/tafsir/$slug/1.json",
          isFree = true,
          accessLabel = "Open Tafsir • Islamic Heritage",
        )
    }
    return out
  }

  fun parseHadithJsonBook(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val root = JSONObject(raw)
    val meta = root.optJSONObject("metadata")
    val arMeta = meta?.optJSONObject("arabic")
    val enMeta = meta?.optJSONObject("english")
    val bookArTitle = arMeta?.optString("title")?.trim().orEmpty()
    val bookEnTitle = enMeta?.optString("title")?.trim().orEmpty()
    val author = arMeta?.optString("author")?.trim().orEmpty().ifBlank { enMeta?.optString("author")?.trim().orEmpty() }
      .ifBlank { descriptor.name }
    val chapters = root.optJSONArray("chapters") ?: return emptyList()
    val hadiths = root.optJSONArray("hadiths")
    val firstByChapter = HashMap<Int, String>()
    if (hadiths != null) {
      for (h in 0 until hadiths.length()) {
        val hObj = hadiths.optJSONObject(h) ?: continue
        val chapId = hObj.optInt("chapterId", -1)
        if (chapId >= 0 && !firstByChapter.containsKey(chapId)) {
          val txt = hObj.optString("arabic").trim().ifBlank { hObj.optJSONObject("english")?.optString("text")?.trim().orEmpty() }
          if (txt.isNotBlank()) firstByChapter[chapId] = txt.take(260)
        }
      }
    }
    val out = mutableListOf<BookItem>()
    for (i in 0 until chapters.length()) {
      val c = chapters.optJSONObject(i) ?: continue
      val cid = c.optInt("id", i + 1)
      val ar = c.optString("arabic").trim()
      val en = c.optString("english").trim()
      val chapterTitle = listOf(ar, en).filter { it.isNotBlank() }.joinToString(" — ")
      if (chapterTitle.isBlank()) continue
      val fullTitle =
        if (bookArTitle.isNotBlank()) "$bookArTitle: $chapterTitle"
        else if (bookEnTitle.isNotBlank()) "$bookEnTitle: $chapterTitle"
        else chapterTitle
      val desc = listOfNotNull(
        listOf(bookArTitle, bookEnTitle).filter { it.isNotBlank() }.joinToString(" • ").takeIf { it.isNotBlank() },
        firstByChapter[cid],
      ).joinToString("\n").takeIf { it.isNotBlank() }
      out +=
        BookItem(
          id = "${descriptor.id}_ch_$cid",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = fullTitle,
          authors = listOf(author),
          publisher = descriptor.name,
          description = desc,
          subjects = listOf("Hadith", "Sunnah", "Islamic Studies", "Arabic Heritage"),
          language = "ar",
          previewUrl = descriptor.officialUrl,
          isFree = true,
          accessLabel = "${descriptor.name} • Hadith Corpus",
        )
    }
    return out
  }

  fun parseMp3QuranTafsir(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val root = JSONObject(raw)
    val tafasirObj = root.optJSONObject("tafasir") ?: return emptyList()
    val seriesName = tafasirObj.optString("name").trim().ifBlank { "التفسير الميسر والطبري" }
    val soar = tafasirObj.optJSONArray("soar") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until soar.length()) {
      val s = soar.optJSONObject(i) ?: continue
      val name = s.optString("name").trim()
      if (name.isBlank()) continue
      val id = s.optInt("id", i + 1)
      val suraId = s.optInt("sura_id", 0)
      val url = s.optString("url").trim().takeIf { it.startsWith("http") }
      out +=
        BookItem(
          id = "mp3quran_tafsir_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = "$seriesName — $name",
          authors = listOf("الإمام الطبري / MP3Quran Tafsir"),
          publisher = "MP3Quran.net",
          description = "تفسير قرآني موثق (سورة رقم $suraId) • $seriesName",
          subjects = listOf("Tafsir", "Quran", "Islamic Studies", "Arabic"),
          language = "ar",
          previewUrl = url ?: descriptor.officialUrl,
          isFree = true,
          accessLabel = "MP3Quran • Tafsir Index",
        )
    }
    return out
  }

  fun parseQuranSimpleJson(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val arr = JSONArray(raw)
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val s = arr.optJSONObject(i) ?: continue
      val num = s.optInt("id", i + 1)
      val ar = s.optString("name").trim()
      val translit = s.optString("transliteration").trim()
      val type = s.optString("type").trim()
      val versesCount = s.optInt("total_verses", 0).takeIf { it > 0 }
      val firstVerse = s.optJSONArray("verses")?.optJSONObject(0)?.optString("text")?.trim().orEmpty()
      val title = listOfNotNull(ar.takeIf { it.isNotBlank() }?.let { "سورة $it" }, translit.takeIf { it.isNotBlank() }).joinToString(" — ")
      if (title.isBlank()) continue
      out +=
        BookItem(
          id = "quransimple_$num",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf("القرآن الكريم"),
          publisher = "Quran JSON CDN",
          description = listOfNotNull(type.takeIf { it.isNotBlank() }, versesCount?.let { "$it verses" }, firstVerse.takeIf { it.isNotBlank() }).joinToString(" • "),
          subjects = listOf("Quran", "Islamic Studies", "Arabic"),
          language = "ar",
          pageCount = versesCount,
          previewUrl = descriptor.officialUrl,
          isFree = true,
          accessLabel = "Quran JSON • Open Scripture",
        )
    }
    return out
  }

  fun parseWpJsonPosts(
    raw: String,
    descriptor: ProviderDescriptor,
    defaultSubject: String,
    defaultLanguage: String,
  ): List<BookItem> {
    val arr = JSONArray(raw)
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val title = obj.optJSONObject("title")?.optString("rendered")?.replace(Regex("<[^>]+>"), "")?.trim().orEmpty()
      if (title.isBlank()) continue
      val id = obj.optString("id").ifBlank { i.toString() }
      val excerpt =
        obj.optJSONObject("excerpt")?.optString("rendered").orEmpty()
          .ifBlank { obj.optJSONObject("content")?.optString("rendered").orEmpty() }
          .replace(Regex("<[^>]+>"), " ")
          .replace(Regex("\\s+"), " ")
          .trim()
          .take(360)
      val link = obj.optString("link").takeIf { it.startsWith("http") }
      val embeddedAuthor =
        obj.optJSONObject("_embedded")
          ?.optJSONArray("author")
          ?.optJSONObject(0)
          ?.optString("name")
          ?.trim()
          ?.takeIf { it.isNotBlank() }
      val coverUrl =
        com.example.core.network.CoverUrlHelper.normalizeCoverUrl(
          obj.optJSONObject("_embedded")
            ?.optJSONArray("wp:featuredmedia")
            ?.optJSONObject(0)
            ?.optString("source_url")
            ?: obj.optString("jetpack_featured_media_url"),
        )
      val dynamicSubjects =
        if (defaultSubject.contains("Philosophy", ignoreCase = true) || descriptor.id.contains("philosophy")) {
          listOf(defaultSubject, "Philosophy", "Encyclopedia")
        } else {
          listOf(defaultSubject, "Open Textbook", "Publishing")
        }
      out +=
        BookItem(
          id = "${descriptor.id}_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf(embeddedAuthor ?: descriptor.name),
          publisher = descriptor.name,
          description = excerpt.takeIf { it.isNotBlank() },
          subjects = dynamicSubjects,
          language = defaultLanguage,
          publishedDate = obj.optString("date").take(10).takeIf { it.isNotBlank() },
          coverUrl = coverUrl,
          previewUrl = link ?: descriptor.officialUrl,
          isFree = true,
          accessLabel = "${descriptor.name} • ${descriptor.primaryCategory.titleEn}",
        )
    }
    return out
  }

  fun parseWellcomeWorks(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val root = JSONObject(raw)
    val results = root.optJSONArray("results") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until results.length()) {
      val obj = results.optJSONObject(i) ?: continue
      val id = obj.optString("id").trim()
      val title = obj.optString("title").trim()
      if (id.isBlank() || title.isBlank()) continue
      val description = obj.optString("description").trim().takeIf { it.isNotBlank() }
      val contributors = obj.optJSONArray("contributors")
      val authors =
        buildList {
          if (contributors != null) {
            for (c in 0 until contributors.length()) {
              val label = contributors.optJSONObject(c)?.optJSONObject("agent")?.optString("label")?.trim()
              if (!label.isNullOrBlank()) add(label)
            }
          }
        }.ifEmpty { listOf("Wellcome Collection") }
      val subjectsArr = obj.optJSONArray("subjects")
      val subjects =
        buildList {
          if (subjectsArr != null) {
            for (s in 0 until subjectsArr.length()) {
              val label = subjectsArr.optJSONObject(s)?.optString("label")?.trim()
              if (!label.isNullOrBlank()) add(label)
            }
          }
        }.ifEmpty { listOf("Medical History", "Humanities") }
      val thumb =
        com.example.core.network.CoverUrlHelper.normalizeCoverUrl(
          obj.optJSONObject("thumbnail")?.optString("url"),
          baseUrl = "https://wellcomecollection.org",
        )
      val lang = obj.optJSONArray("languages")?.optJSONObject(0)?.optString("id")?.trim()?.takeIf { it.isNotBlank() } ?: "en"
      out +=
        BookItem(
          id = "wellcome_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors,
          publisher = "Wellcome Collection",
          description = description,
          subjects = subjects,
          language = lang,
          coverUrl = thumb,
          previewUrl = "https://wellcomecollection.org/works/$id",
          isFree = true,
          accessLabel = "Wellcome Collection • Open Heritage",
        )
    }
    return out
  }

  fun parseOersiSearch(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val root = JSONObject(raw)
    val hits = root.optJSONObject("hits")?.optJSONArray("hits") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until hits.length()) {
      val src = hits.optJSONObject(i)?.optJSONObject("_source") ?: continue
      val title = src.optString("name").trim()
      if (title.isBlank()) continue
      val id = src.optString("id").trim().ifBlank { "oersi_$i" }
      val desc = src.optString("description").trim().takeIf { it.isNotBlank() }
      val creators = src.optJSONArray("creator")
      val authors =
        buildList {
          if (creators != null) {
            for (c in 0 until creators.length()) {
              val name = creators.optJSONObject(c)?.optString("name")?.trim()
              if (!name.isNullOrBlank()) add(name)
            }
          }
        }.ifEmpty { listOf("OERSI Contributor") }
      val langsArr = src.optJSONArray("inLanguage")
      val lang =
        (0 until (langsArr?.length() ?: 0))
          .firstNotNullOfOrNull { idx -> langsArr?.optString(idx)?.trim()?.takeIf { it.isNotBlank() } }
          ?: "en"
      val keywordsArr = src.optJSONArray("keywords")
      val subjects =
        buildList {
          if (keywordsArr != null) {
            for (k in 0 until keywordsArr.length()) {
              val kw = keywordsArr.optString(k).trim()
              if (kw.isNotBlank()) add(kw)
            }
          }
        }.ifEmpty { listOf("Open Educational Resources") }
      val cover =
        com.example.core.network.CoverUrlHelper.normalizeCoverUrl(
          src.optString("image"),
          baseUrl = "https://oersi.org",
        )
      val encodingArr = src.optJSONArray("encoding")
      val downloads =
        buildList {
          if (encodingArr != null) {
            for (e in 0 until encodingArr.length()) {
              val enc = encodingArr.optJSONObject(e) ?: continue
              val contentUrl = enc.optString("contentUrl").trim().takeIf { it.startsWith("http") } ?: continue
              val mime = enc.optString("encodingFormat").substringBefore(';').trim().lowercase()
              val cleanPath = contentUrl.lowercase().substringBefore('?').substringBefore('#')
              val nonBookMime =
                mime.startsWith("video/") ||
                  mime.startsWith("audio/") ||
                  mime.startsWith("image/") ||
                  "zip" in mime && "epub" !in mime ||
                  "tar" in mime ||
                  "rar" in mime ||
                  "7z" in mime ||
                  "gzip" in mime ||
                  "officedocument" in mime ||
                  "msword" in mime ||
                  "vnd.ms-" in mime ||
                  "opendocument" in mime ||
                  mime == "application/xml" ||
                  mime == "text/xml" ||
                  mime == "application/json" ||
                  mime == "application/ld+json" ||
                  mime == "application/rdf+xml" ||
                  mime == "application/rtf"
              val nonBookExt =
                listOf(
                  ".mp4", ".webm", ".mov", ".avi", ".mkv", ".m4v",
                  ".mp3", ".wav", ".ogg", ".flac", ".aac", ".m4a",
                  ".zip", ".tar", ".gz", ".7z", ".rar",
                  ".docx", ".doc", ".odt", ".pptx", ".ppt", ".xlsx", ".xls", ".ods", ".odp", ".rtf",
                  ".xml", ".json", ".rdf", ".png", ".jpg", ".jpeg", ".gif", ".svg", ".webp",
                  ".exe", ".iso",
                ).any { cleanPath.endsWith(it) }
              if (nonBookMime || nonBookExt) continue

              val fmt =
                when {
                  mime == "application/pdf" || (mime.isBlank() && cleanPath.endsWith(".pdf")) -> BookFormat.PDF
                  mime == "application/epub+zip" || mime == "application/epub" || (mime.isBlank() && cleanPath.endsWith(".epub")) -> BookFormat.EPUB
                  mime == "text/plain" || (mime.isBlank() && cleanPath.endsWith(".txt")) -> BookFormat.TXT
                  mime == "text/html" || mime == "application/xhtml+xml" ||
                    (mime.isBlank() && (cleanPath.endsWith(".html") || cleanPath.endsWith(".htm") || cleanPath.endsWith(".xhtml"))) -> BookFormat.HTML
                  else -> null
                } ?: continue

              val resolvedMime =
                mime.takeIf { it.isNotBlank() }
                  ?: when (fmt) {
                    BookFormat.PDF -> "application/pdf"
                    BookFormat.EPUB -> "application/epub+zip"
                    BookFormat.TXT -> "text/plain"
                    else -> "text/html"
                  }
              add(BookDownloadOption(format = fmt, url = contentUrl, mimeType = resolvedMime, label = "OERSI ${fmt.name}"))
            }
          }
        }
      out +=
        BookItem(
          id = "oersi_${id.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors,
          publisher = "OERSI (Open Educational Resources)",
          description = desc,
          subjects = subjects,
          language = lang,
          coverUrl = cover,
          previewUrl = id.takeIf { it.startsWith("http") } ?: descriptor.officialUrl,
          downloadOptions = downloads,
          isFree = true,
          accessLabel = "OERSI • Open Textbooks & OER",
        )
    }
    return out
  }

  fun parseThothGraphql(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val root = JSONObject(raw)
    val books = root.optJSONObject("data")?.optJSONArray("books") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until books.length()) {
      val b = books.optJSONObject(i) ?: continue
      val titlesArr = b.optJSONArray("titles")
      val title = titlesArr?.optJSONObject(0)?.optString("fullTitle")?.trim().orEmpty()
      if (title.isBlank()) continue
      val workId = b.optString("workId").trim().ifBlank { "thoth_$i" }
      val doi = b.optString("doi").trim().takeIf { it.startsWith("http") }
      val landing = b.optString("landingPage").trim().takeIf { it.startsWith("http") }
      val cover =
        com.example.core.network.CoverUrlHelper.normalizeCoverUrl(
          b.optString("coverUrl"),
          baseUrl = "https://thoth.pub",
        )
      val contribs = b.optJSONArray("contributions")
      val authors =
        buildList {
          if (contribs != null) {
            for (c in 0 until contribs.length()) {
              val fullName = contribs.optJSONObject(c)?.optString("fullName")?.trim()
              if (!fullName.isNullOrBlank()) add(fullName)
            }
          }
        }.ifEmpty { listOf("Thoth Open Publisher") }
      val pubs = b.optJSONArray("publications")
      var isbn: String? = null
      val pubTypes = mutableListOf<String>()
      if (pubs != null) {
        for (p in 0 until pubs.length()) {
          val pub = pubs.optJSONObject(p) ?: continue
          val pType = pub.optString("publicationType").trim()
          if (pType.isNotBlank()) pubTypes += pType
          if (isbn == null) {
            isbn = pub.optString("isbn").trim().takeIf { it.isNotBlank() }
          }
        }
      }
      out +=
        BookItem(
          id = "thoth_$workId",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors,
          publisher = "Thoth Open Metadata",
          description = listOfNotNull(doi, pubTypes.distinct().takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { "Editions: $it" }).joinToString(" • ").takeIf { it.isNotBlank() },
          subjects = listOf("Open Access Monographs", "Scholarly Books") + pubTypes.distinct().take(2),
          language = "en",
          isbn13 = isbn,
          coverUrl = cover,
          previewUrl = landing ?: doi ?: descriptor.officialUrl,
          isFree = true,
          accessLabel = "Thoth • Open Access Books",
        )
    }
    return out
  }

  fun parseLibrisXsearch(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val root = JSONObject(raw)
    val list = root.optJSONObject("xsearch")?.optJSONArray("list") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until list.length()) {
      val item = list.optJSONObject(i) ?: continue
      val title = item.optString("title").trim()
      if (title.isBlank()) continue
      val identifier = item.optString("identifier").trim()
      val creator = item.optString("creator").trim()
      val authors =
        creator.split(';').map { it.trim() }.filter { it.isNotBlank() }
          .ifEmpty { listOf("National Library of Sweden") }
      val publisher = item.optString("publisher").trim().takeIf { it.isNotBlank() }
      val date = item.optString("date").trim().takeIf { it.isNotBlank() }
      val rawLang = item.optString("language").trim().lowercase()
      val lang =
        when {
          rawLang.startsWith("swe") || rawLang == "sv" -> "sv"
          rawLang.startsWith("eng") || rawLang == "en" -> "en"
          rawLang.startsWith("fre") || rawLang.startsWith("fra") || rawLang == "fr" -> "fr"
          rawLang.startsWith("ara") || rawLang == "ar" -> "ar"
          rawLang.startsWith("ger") || rawLang.startsWith("deu") || rawLang == "de" -> "de"
          rawLang.length >= 2 -> rawLang.take(2)
          else -> "sv"
        }
      val type = item.optString("type").trim().ifBlank { "Library Catalog Record" }
      out +=
        BookItem(
          id = "libris_${identifier.ifBlank { i.toString() }.hashCode().toUInt()}",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors,
          publisher = publisher ?: "LIBRIS • Kungliga biblioteket",
          description = listOfNotNull(type, publisher, date).joinToString(" • ").takeIf { it.isNotBlank() },
          subjects = listOf(type, "Swedish & European Catalog", "Academic Literature"),
          language = lang,
          publishedDate = date,
          previewUrl = identifier.takeIf { it.startsWith("http") } ?: descriptor.officialUrl,
          isFree = true,
          accessLabel = "LIBRIS Sweden • National Catalog",
        )
    }
    return out
  }

  fun parseQuranFawazEditions(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val root = JSONObject(raw)
    val keys = root.keys()
    val out = mutableListOf<BookItem>()
    while (keys.hasNext()) {
      val slug = keys.next()
      val o = root.optJSONObject(slug) ?: continue
      val editionName = o.optString("name").trim()
      if (editionName.isBlank()) continue
      val author = o.optString("author").trim().ifBlank { "Quran Scholarship" }
      val langName = o.optString("language").trim()
      val langCode =
        when (langName.lowercase()) {
          "arabic" -> "ar"
          "french" -> "fr"
          "english" -> "en"
          "spanish" -> "es"
          "german" -> "de"
          "turkish" -> "tr"
          "persian" -> "fa"
          else -> langName.take(2).lowercase().ifBlank { "en" }
        }
      val link =
        o.optString("link").trim().takeIf { it.startsWith("http") }
          ?: "https://cdn.jsdelivr.net/gh/fawazahmed0/quran-api@1/editions/$slug.json"
      val sourceNote = o.optString("source").trim().takeIf { it.isNotBlank() }
      out +=
        BookItem(
          id = "qfawaz_$slug",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = if (langName.isNotBlank()) "$editionName ($langName)" else editionName,
          authors = listOf(author),
          publisher = "Fawaz Ahmed Open Quran API",
          description = listOfNotNull("Language: $langName", sourceNote).joinToString(" • ").takeIf { it.isNotBlank() },
          subjects = listOf("Quran", "Translations", "Islamic Studies", langName.ifBlank { "Multilingual" }),
          language = langCode,
          previewUrl = link,
          isFree = true,
          accessLabel = "Quran API • Multilingual Editions",
        )
    }
    return out
  }

  fun parseEquranV2(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val root = JSONObject(raw)
    val arr = root.optJSONArray("data") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until arr.length()) {
      val s = arr.optJSONObject(i) ?: continue
      val num = s.optInt("nomor", i + 1)
      val ar = s.optString("nama").trim()
      val latin = s.optString("namaLatin").trim()
      if (ar.isBlank() && latin.isBlank()) continue
      val ayat = s.optInt("jumlahAyat", 0).takeIf { it > 0 }
      val turun = s.optString("tempatTurun").trim()
      val arti = s.optString("arti").trim()
      val deskripsi = s.optString("deskripsi").replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim().take(260)
      val title = listOfNotNull(ar.takeIf { it.isNotBlank() }?.let { "سورة $it" }, latin.takeIf { it.isNotBlank() }).joinToString(" — ")
      out +=
        BookItem(
          id = "equran_surah_$num",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = listOf("القرآن الكريم • EQuran.id"),
          publisher = "EQuran.id Open API v2",
          description = listOfNotNull(arti.takeIf { it.isNotBlank() }, turun.takeIf { it.isNotBlank() }, ayat?.let { "$it Ayat" }, deskripsi.takeIf { it.isNotBlank() }).joinToString(" • "),
          subjects = listOf("Quran", "Arabic", "Islamic Studies", "Tafsir"),
          language = "ar",
          pageCount = ayat,
          previewUrl = "https://equran.id/surat/$num",
          isFree = true,
          accessLabel = "EQuran.id v2 • Open Quran API",
        )
    }
    return out
  }

  fun parseHisnMuslimChapters(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val cleanRaw = raw.trimStart('\uFEFF').trim()
    if (cleanRaw.isBlank()) return emptyList()
    val root = JSONObject(cleanRaw)
    var chapters = root.optJSONArray("chapters") ?: root.optJSONArray("العربية")
    if (chapters == null) {
      val keys = root.keys()
      while (keys.hasNext()) {
        val candidate = root.optJSONArray(keys.next())
        if (candidate != null) {
          chapters = candidate
          break
        }
      }
    }
    if (chapters == null) return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until chapters.length()) {
      val c = chapters.optJSONObject(i) ?: continue
      val cid =
        c.opt("ID")?.toString()?.trim()?.ifBlank { null }
          ?: c.opt("id")?.toString()?.trim()?.ifBlank { null }
          ?: (i + 1).toString()
      val title =
        c.optString("TITLE").trim()
          .ifBlank { c.optString("title").trim() }
      if (title.isBlank()) continue
      val rawTextUrl =
        c.optString("TEXT").trim()
          .ifBlank { c.optString("text").trim() }
          .replace("http://", "https://")
      val previewUrl =
        rawTextUrl.takeIf { it.startsWith("https://") }
          ?: "https://www.hisnmuslim.com/api/ar/$cid.json"
      val audioUrl =
        c.optString("AUDIO_URL").trim()
          .ifBlank { c.optString("audio_url").trim() }
          .replace("http://", "https://")
          .takeIf { it.startsWith("https://") }
      val desc =
        listOfNotNull(
          "باب من كتاب حصن المسلم من أذكار الكتاب والسنة (الباب رقم $cid)",
          audioUrl?.let { "Audio: $it" },
        ).joinToString(" • ")
      out +=
        BookItem(
          id = "hisnmuslim_$cid",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = "حصن المسلم — $title",
          authors = listOf("سعيد بن علي بن وهف القحطاني"),
          publisher = "HisnMuslim.com Open API",
          description = desc,
          subjects = listOf("الأذكار", "حصن المسلم", "Adhkar", "Hadith", "Islamic Studies", "Arabic"),
          language = "ar",
          previewUrl = previewUrl,
          isFree = true,
          accessLabel = "Hisn al-Muslim • Adhkar Corpus",
        )
    }
    return out
  }

  fun parseUgentBiblioJson(raw: String, descriptor: ProviderDescriptor): List<BookItem> {
    val cleanRaw = raw.trimStart('\uFEFF').trim()
    if (cleanRaw.isBlank()) return emptyList()
    val root = JSONObject(cleanRaw)
    val hits = root.optJSONArray("hits") ?: return emptyList()
    val out = mutableListOf<BookItem>()
    for (i in 0 until hits.length()) {
      val item = hits.optJSONObject(i) ?: continue
      val title = item.optString("title").trim()
      if (title.isBlank()) continue
      val id = item.optString("_id").trim().ifBlank { i.toString() }
      val handle =
        item.optString("handle").trim()
          .replace("http://hdl.handle.net/", "https://hdl.handle.net/")
          .takeIf { it.startsWith("http") }
          ?: "https://biblio.ugent.be/publication/$id"

      val authors = mutableListOf<String>()
      val authorArr = item.optJSONArray("author")
      if (authorArr != null) {
        for (a in 0 until authorArr.length()) {
          authorArr.optJSONObject(a)?.optString("name")?.trim()?.takeIf { it.isNotBlank() }?.let { authors += it }
        }
      }

      val subjects = mutableListOf<String>()
      val subjArr = item.optJSONArray("subject")
      if (subjArr != null) {
        for (s in 0 until subjArr.length()) {
          subjArr.optString(s).trim().takeIf { it.isNotBlank() }?.let { subjects += it }
        }
      }
      val kwArr = item.optJSONArray("keyword")
      if (kwArr != null) {
        for (k in 0 until kwArr.length()) {
          kwArr.optString(k).trim().takeIf { it.isNotBlank() }?.let { subjects += it }
        }
      }

      val abstractArr = item.optJSONArray("abstract")
      val desc =
        (0 until (abstractArr?.length() ?: 0))
          .firstNotNullOfOrNull { idx -> abstractArr?.optString(idx)?.trim()?.takeIf { it.isNotBlank() } }

      val rawLang = item.optJSONArray("language")?.optString(0)?.trim()?.lowercase().orEmpty()
      val lang =
        when {
          rawLang.startsWith("eng") || rawLang == "en" -> "en"
          rawLang.startsWith("fre") || rawLang.startsWith("fra") || rawLang == "fr" -> "fr"
          rawLang.startsWith("dut") || rawLang.startsWith("nld") || rawLang == "nl" -> "nl"
          rawLang.startsWith("ger") || rawLang.startsWith("deu") || rawLang == "de" -> "de"
          rawLang.startsWith("spa") || rawLang == "es" -> "es"
          rawLang.startsWith("ara") || rawLang == "ar" -> "ar"
          rawLang.length >= 2 -> rawLang.take(2)
          else -> "en"
        }

      val downloads = mutableListOf<BookDownloadOption>()
      val coverCandidates = mutableListOf<String>()
      val filesArr = item.optJSONArray("file")
      if (filesArr != null) {
        for (f in 0 until filesArr.length()) {
          val fileObj = filesArr.optJSONObject(f) ?: continue
          val thumb = fileObj.optString("thumbnail_url").trim()
          if (thumb.startsWith("http")) coverCandidates += thumb
          val access = fileObj.optString("access").trim().lowercase()
          val isOpen = access == "open" || access == "public" || access == "open_access"
          if (!isOpen) continue
          val contentType = fileObj.optString("content_type").trim().lowercase()
          val fileId = fileObj.optString("_id").trim()
          val explicitUrl = fileObj.optString("url").trim().takeIf { it.startsWith("http") }
          val downloadUrl =
            explicitUrl
              ?: fileId.takeIf { it.isNotBlank() }?.let { "https://biblio.ugent.be/publication/$id/file/$it" }
              ?: continue
          if (contentType.contains("pdf") || fileObj.optString("name").lowercase().endsWith(".pdf")) {
            downloads +=
              BookDownloadOption(
                format = BookFormat.PDF,
                url = downloadUrl,
                mimeType = "application/pdf",
                label = "PDF",
                fileSizeBytes = fileObj.optLong("size", 0L).takeIf { it > 0L },
              )
          }
        }
      }

      val pubType = item.optString("type").trim().replaceFirstChar { it.uppercase() }
      out +=
        BookItem(
          id = "ugent_$id",
          providerId = descriptor.id,
          providerName = descriptor.name,
          tier = ProviderTier.FREE,
          title = title,
          authors = authors.distinct().ifEmpty { listOf("Ghent University Biblio") },
          publisher = "Ghent University Academic Bibliography",
          description = desc,
          subjects = (subjects + listOfNotNull(pubType.takeIf { it.isNotBlank() }, "Academic Research")).distinct().take(5),
          language = lang,
          publishedDate = item.optString("year").trim().takeIf { it.isNotBlank() },
          coverUrl = com.example.core.network.CoverUrlHelper.selectBestCoverUrl(coverCandidates, baseUrl = "https://biblio.ugent.be"),
          downloadOptions = downloads.distinctBy { it.url },
          previewUrl = handle,
          isFree = true,
          accessLabel = if (downloads.isNotEmpty()) "Ghent Biblio • Open Access" else "Ghent Biblio • Metadata Record",
        )
    }
    return out
  }

  private fun metaFirst(meta: JSONObject?, key: String): String? {
    val arr = meta?.optJSONArray(key) ?: return null
    for (i in 0 until arr.length()) {
      val v = arr.optJSONObject(i)?.optString("value")?.trim()
      if (!v.isNullOrBlank()) return v
    }
    return null
  }

  private fun metaAll(meta: JSONObject?, key: String): List<String> {
    val arr = meta?.optJSONArray(key) ?: return emptyList()
    return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("value")?.trim()?.takeIf(String::isNotBlank) }
  }
}
