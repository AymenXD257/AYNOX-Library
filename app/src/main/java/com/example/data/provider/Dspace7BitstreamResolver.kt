package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookFormat
import com.example.core.model.BookIdentityHelper
import com.example.core.model.BookItem
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import com.example.core.network.CoverUrlHelper
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.NetworkModule
import com.example.core.network.executeCancellable
import com.example.data.repository.DownloadRepository
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

internal object Dspace7BitstreamResolver {

  private val RESTRICTED_ACCESS_MARKERS =
    listOf("embargo", "restricted", "metadata.only", "metadata_only", "administrator", "closed", "private", "forbidden")

  private val EXCLUDED_BUNDLE_NAMES =
    setOf("THUMBNAIL", "LICENSE", "CC-LICENSE", "TEXT", "EXTRACTED_TEXT", "METADATA", "BRANDED_PREVIEW", "PRESERVATION", "SWF")

  private val UNSUPPORTED_EXTENSIONS =
    setOf(
      "docx", "doc", "odt", "pptx", "ppt", "xlsx", "xls", "csv", "tsv", "rtf",
      "zip", "rar", "7z", "tar", "gz", "bz2", "xz",
      "mp4", "mp3", "wav", "ogg", "flac", "aac", "webm", "avi", "mov", "mkv",
      "png", "jpg", "jpeg", "gif", "bmp", "webp", "svg", "tif", "tiff", "ico",
      "djvu", "djv", "exe", "apk", "bin", "iso", "dmg", "ps", "eps", "tex", "bib",
      "xml", "json", "rdf", "ris", "enw",
    )

  private val AUXILIARY_FILENAME_MARKERS =
    listOf("page_garde", "page-garde", "couverture", "cover", "sommaire", "toc", "abstract", "resume", "résumé", "annexe")

  private val LOGIN_URL_MARKERS =
    listOf("/login", "/signin", "/sign-in", "/shibboleth", "/cas/login", "/oauth2/authorization", "/idp/", "password-login")

  fun buildSearchUrl(
    baseHostUrl: String,
    cleanQuery: String,
    page0: Int,
    resolveBitstreams: Boolean,
  ): HttpUrl {
    val builder =
      "${baseHostUrl.trimEnd('/')}/server/api/discover/search/objects".toHttpUrl().newBuilder()
        .addQueryParameter("query", cleanQuery)
        .addQueryParameter("size", "15")
        .addQueryParameter("page", page0.toString())
        .addQueryParameter("embed", "thumbnail")
    if (resolveBitstreams) {
      builder
        .addQueryParameter("embed", "accessStatus")
        .addQueryParameter("embed", "bundles")
        .addQueryParameter("embed", "bundles/bitstreams")
        .addQueryParameter("embed", "bundles/bitstreams/format")
    }
    return builder.build()
  }

  suspend fun resolveAndParseSearchResponse(
    raw: String,
    client: OkHttpClient,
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
    val semaphore = Semaphore(permits = 4)
    val formatCache = ConcurrentHashMap<String, JSONObject>()

    val parsed =
      coroutineScope {
        (0 until objects.length()).map { idx ->
          async(Dispatchers.IO) {
            val obj =
              objects.optJSONObject(idx)
                ?.optJSONObject("_embedded")
                ?.optJSONObject("indexableObject")
                ?: return@async null
            parseAndResolveItem(
              obj = obj,
              client = client,
              descriptor = descriptor,
              host = host,
              defaultSubject = defaultSubject,
              defaultLanguage = defaultLanguage,
              semaphore = semaphore,
              formatCache = formatCache,
            )
          }
        }.awaitAll().filterNotNull()
      }
    return BookIdentityHelper.stabilizeBookList(parsed, mergeSameItems = true)
  }

  private suspend fun parseAndResolveItem(
    obj: JSONObject,
    client: OkHttpClient,
    descriptor: ProviderDescriptor,
    host: String,
    defaultSubject: String,
    defaultLanguage: String,
    semaphore: Semaphore,
    formatCache: ConcurrentHashMap<String, JSONObject>,
  ): BookItem? {
    val uuid = obj.optString("uuid").trim().ifBlank { obj.optString("id").trim() }
    val handle = obj.optString("handle").trim()
    val meta = obj.optJSONObject("metadata")
    val title = metaFirst(meta, "dc.title") ?: obj.optString("name").trim()
    if (title.isBlank()) return null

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
      CoverUrlHelper.selectBestCoverUrl(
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

    val downloadOptions =
      semaphore.withPermit {
        resolveItemDownloadOptions(
          itemObj = obj,
          uuid = uuid,
          client = client,
          host = host,
          formatCache = formatCache,
        )
      }

    return BookItem(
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
      downloadOptions = downloadOptions,
      previewUrl = previewUrl,
      isFree = true,
      accessLabel = "${descriptor.name} • DSpace Repository",
      fileSizeBytes = downloadOptions.firstOrNull()?.fileSizeBytes,
    )
  }

  private suspend fun resolveItemDownloadOptions(
    itemObj: JSONObject,
    uuid: String,
    client: OkHttpClient,
    host: String,
    formatCache: ConcurrentHashMap<String, JSONObject>,
  ): List<BookDownloadOption> {
    val embeddedAccess =
      itemObj.optJSONObject("_embedded")
        ?.optJSONObject("accessStatus")
        ?.optString("status")
    if (!isPublicAccessStatus(embeddedAccess)) return emptyList()

    val embeddedBundles =
      itemObj.optJSONObject("_embedded")
        ?.optJSONObject("bundles")
        ?.optJSONObject("_embedded")
        ?.optJSONArray("bundles")

    val bundlesArray =
      if (embeddedBundles != null) {
        embeddedBundles
      } else {
        // Fallback when search payload did not embed bundles: check accessStatus (if linked) and fetch item bundles.
        if (embeddedAccess == null) {
          val accessHref =
            resolveHref(
              itemObj.optJSONObject("_links")?.optJSONObject("accessStatus")?.optString("href"),
              host,
            )
          if (accessHref != null) {
            val accessJson = fetchJsonSafe(client, accessHref)
            val fetchedStatus = accessJson?.optString("status")
            if (!isPublicAccessStatus(fetchedStatus)) return emptyList()
          }
        }
        val bundlesHref =
          resolveHref(
            itemObj.optJSONObject("_links")?.optJSONObject("bundles")?.optString("href"),
            host,
          ) ?: uuid.takeIf { it.isNotBlank() }?.let { "$host/server/api/core/items/$it/bundles" }
            ?: return emptyList()
        fetchBundlesArray(client, bundlesHref) ?: return emptyList()
      }

    return collectOptionsFromBundles(
      bundlesArray = bundlesArray,
      client = client,
      host = host,
      formatCache = formatCache,
    )
  }

  private suspend fun collectOptionsFromBundles(
    bundlesArray: JSONArray,
    client: OkHttpClient,
    host: String,
    formatCache: ConcurrentHashMap<String, JSONObject>,
  ): List<BookDownloadOption> {
    val options = mutableListOf<BookDownloadOption>()
    for (bIdx in 0 until bundlesArray.length()) {
      val bundle = bundlesArray.optJSONObject(bIdx) ?: continue
      val bundleName = bundle.optString("name").trim()
      if (!bundleName.equals("ORIGINAL", ignoreCase = true)) continue

      val embeddedBitstreams =
        bundle.optJSONObject("_embedded")
          ?.optJSONObject("bitstreams")
          ?.optJSONObject("_embedded")
          ?.optJSONArray("bitstreams")
      val bitstreams =
        if (embeddedBitstreams != null) {
          embeddedBitstreams
        } else {
          val bitstreamsHref =
            resolveHref(
              bundle.optJSONObject("_links")?.optJSONObject("bitstreams")?.optString("href"),
              host,
            ) ?: bundle.optString("uuid").trim().takeIf { it.isNotBlank() }?.let {
              "$host/server/api/core/bundles/$it/bitstreams"
            }
          if (bitstreamsHref != null) fetchBitstreamsArray(client, bitstreamsHref) else null
        } ?: continue

      for (sIdx in 0 until bitstreams.length()) {
        val bitstream = bitstreams.optJSONObject(sIdx) ?: continue
        val option = mapBitstreamToOption(bitstream, client, host, formatCache)
        if (option != null) {
          options += option
        }
      }
    }

    return options
      .distinctBy { it.url }
      .sortedWith(
        compareBy<BookDownloadOption>(
          { formatPriority(it.format) },
          { if (isAuxiliaryFilename(it.label)) 1 else 0 },
          { -(it.fileSizeBytes ?: 0L) },
        ),
      )
  }

  private suspend fun mapBitstreamToOption(
    bitstream: JSONObject,
    client: OkHttpClient,
    host: String,
    formatCache: ConcurrentHashMap<String, JSONObject>,
  ): BookDownloadOption? {
    val bundleName = bitstream.optString("bundleName").trim()
    if (bundleName.isNotBlank() &&
      (!bundleName.equals("ORIGINAL", ignoreCase = true) || bundleName.uppercase() in EXCLUDED_BUNDLE_NAMES)
    ) {
      return null
    }

    val bsAccess =
      bitstream.optJSONObject("_embedded")
        ?.optJSONObject("accessStatus")
        ?.optString("status")
    if (!isPublicAccessStatus(bsAccess)) return null

    if (bitstream.has("sizeBytes")) {
      val size = bitstream.optLong("sizeBytes", -1L)
      if (size <= 0L) return null
    }
    val sizeBytes = bitstream.optLong("sizeBytes", -1L).takeIf { it > 0L }

    val filename = bitstream.optString("name").trim()
    val lowerName = filename.lowercase()
    val ext = filename.substringAfterLast('.', "").lowercase()
    if (lowerName == "license.txt" ||
      lowerName.startsWith("license.") ||
      lowerName == "readme.txt" ||
      ext in UNSUPPORTED_EXTENSIONS
    ) {
      return null
    }

    val contentHref =
      resolveHref(
        bitstream.optJSONObject("_links")?.optJSONObject("content")?.optString("href"),
        host,
      ) ?: return null
    if (!NetworkModule.isSafeHttpUrl(contentHref)) return null
    if (isLandingOrMetadataUrl(contentHref)) return null

    val formatObj =
      bitstream.optJSONObject("_embedded")?.optJSONObject("format")
        ?: resolveHref(bitstream.optJSONObject("_links")?.optJSONObject("format")?.optString("href"), host)
          ?.let { fmtHref ->
            formatCache[fmtHref] ?: fetchJsonSafe(client, fmtHref)?.also { formatCache[fmtHref] = it }
          }

    if (formatObj?.optBoolean("internal", false) == true) return null

    val rawMime = formatObj?.optString("mimetype").orEmpty().trim()
    val formatExtensions = mutableListOf<String>()
    val extArr = formatObj?.optJSONArray("extensions")
    if (extArr != null) {
      for (i in 0 until extArr.length()) {
        extArr.optString(i).trim().lowercase().takeIf { it.isNotBlank() }?.let { formatExtensions += it }
      }
    }

    val mapped = classifySupportedFormat(rawMime, formatExtensions, ext) ?: return null
    val (bookFormat, canonicalMime) = mapped
    val label =
      if (filename.isNotBlank()) "$filename (${bookFormat.label})"
      else bookFormat.label

    return BookDownloadOption(
      format = bookFormat,
      url = contentHref,
      mimeType = canonicalMime,
      label = label,
      fileSizeBytes = sizeBytes,
    )
  }

  internal fun classifySupportedFormat(
    rawMime: String,
    formatExtensions: List<String>,
    filenameExt: String,
  ): Pair<BookFormat, String>? {
    val cleanMime = rawMime.substringBefore(';').trim().lowercase()
    if (cleanMime.isNotBlank() &&
      (cleanMime.startsWith("image/") ||
        cleanMime.startsWith("audio/") ||
        cleanMime.startsWith("video/") ||
        "officedocument" in cleanMime ||
        "msword" in cleanMime ||
        "vnd.ms-" in cleanMime ||
        "opendocument" in cleanMime ||
        cleanMime == "application/zip" && filenameExt != "epub" ||
        cleanMime == "application/xml" ||
        cleanMime == "text/xml" ||
        cleanMime == "application/json" ||
        cleanMime == "application/rdf+xml" ||
        cleanMime == "application/postscript")
    ) {
      return null
    }

    val isGenericBinary = cleanMime.isBlank() || cleanMime == "application/octet-stream" || cleanMime == "binary/octet-stream"
    return when {
      cleanMime == "application/pdf" ||
        (isGenericBinary && ("pdf" in formatExtensions || filenameExt == "pdf")) ->
        BookFormat.PDF to (cleanMime.takeIf { !isGenericBinary } ?: "application/pdf")

      cleanMime == "application/epub+zip" ||
        ((isGenericBinary || cleanMime == "application/zip") && ("epub" in formatExtensions || filenameExt == "epub")) ->
        BookFormat.EPUB to "application/epub+zip"

      cleanMime == "text/plain" ||
        (isGenericBinary && ("txt" in formatExtensions || filenameExt == "txt")) ->
        BookFormat.TXT to "text/plain"

      cleanMime == "text/html" ||
        cleanMime == "application/xhtml+xml" ||
        (isGenericBinary && ("html" in formatExtensions || "htm" in formatExtensions || filenameExt == "html" || filenameExt == "htm")) ->
        BookFormat.HTML to (cleanMime.takeIf { !isGenericBinary } ?: "text/html")

      else -> null
    }
  }

  suspend fun resolveDownloadOption(
    client: OkHttpClient,
    baseHostUrl: String,
    providerName: String,
    book: BookItem,
    option: BookDownloadOption,
  ): BookDownloadOption =
    withContext(Dispatchers.IO) {
      val host = baseHostUrl.trimEnd('/')
      var candidate = option
      if (isLandingOrMetadataUrl(candidate.url)) {
        val resolvedFromItem = resolveFromItemOrFallbackUrl(client, host, candidate)
        if (resolvedFromItem != null) {
          candidate = resolvedFromItem
        } else {
          throw IllegalStateException("$providerName did not expose a direct public bitstream file for this item.")
        }
      }

      if (!NetworkModule.isSafeHttpUrl(candidate.url)) {
        throw IllegalArgumentException("Unsupported or unsafe download URL.")
      }

      probeAndValidateOption(client, providerName, candidate)
    }

  private suspend fun resolveFromItemOrFallbackUrl(
    client: OkHttpClient,
    host: String,
    option: BookDownloadOption,
  ): BookDownloadOption? {
    val uuidMatch = Regex("""/items/([0-9a-fA-F-]{8,})""").find(option.url) ?: return null
    val uuid = uuidMatch.groupValues[1]
    val bundlesHref = "$host/server/api/core/items/$uuid/bundles"
    val bundles = fetchBundlesArray(client, bundlesHref) ?: return null
    val resolved = collectOptionsFromBundles(bundles, client, host, ConcurrentHashMap())
    return resolved.firstOrNull { it.format == option.format } ?: resolved.firstOrNull()
  }

  private suspend fun probeAndValidateOption(
    client: OkHttpClient,
    providerName: String,
    option: BookDownloadOption,
  ): BookDownloadOption {
    val rangedReq =
      Request.Builder()
        .url(option.url)
        .header("Range", "bytes=0-2047")
        .header("Accept", "application/pdf, application/epub+zip, text/plain, text/html, application/octet-stream, */*;q=0.8")
        .get()
        .build()

    val result =
      executeProbeCall(client, providerName, rangedReq, option, sentRange = true)
    return if (result == null) {
      val plainReq =
        Request.Builder()
          .url(option.url)
          .header("Accept", "application/pdf, application/epub+zip, text/plain, text/html, application/octet-stream, */*;q=0.8")
          .get()
          .build()
      executeProbeCall(client, providerName, plainReq, option, sentRange = false)
        ?: throw IllegalStateException("$providerName could not serve the requested file.")
    } else {
      result
    }
  }

  private suspend fun executeProbeCall(
    client: OkHttpClient,
    providerName: String,
    request: Request,
    option: BookDownloadOption,
    sentRange: Boolean,
  ): BookDownloadOption? =
    client.newCall(request).executeCancellable { res ->
      if (sentRange && res.code in setOf(400, 416, 501)) {
        return@executeCancellable null
      }
      if (!res.isSuccessful) {
        throw NetworkErrorMapper.fromHttpCode(res.code, providerName)
      }
      val finalUrl = res.request.url.toString()
      if (!NetworkModule.isSafeHttpUrl(finalUrl) || isLoginRedirectUrl(finalUrl)) {
        throw IllegalStateException("$providerName redirected to an unavailable or sign-in page instead of a public file.")
      }
      val contentType = res.header("Content-Type")?.lowercase().orEmpty()
      val dispositionRaw = res.header("Content-Disposition")
      val dispFilename = DownloadRepository.extractDispositionFilename(dispositionRaw)
      val cleanMime = contentType.substringBefore(';').trim()
      val contentRange = res.header("Content-Range")
      val totalBytes =
        DownloadRepository.parseContentRangeTotal(contentRange)
          ?: if (res.code == 200) res.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } else null

      val headBytes = readHeadBytes(res, 2048)
      validateResolvedBitstreamHead(
        providerName = providerName,
        option = option,
        contentTypeLower = cleanMime,
        dispositionName = dispFilename,
        headBytes = headBytes,
      )

      val resolvedMime =
        cleanMime.takeIf { it.isNotBlank() && it != "application/octet-stream" && it != "binary/octet-stream" }
          ?: option.mimeType
      val resolvedFilename =
        dispFilename?.takeIf { it.isNotBlank() }
          ?: extractFilenameFromUrl(finalUrl)
      val resolvedLabel =
        when {
          !resolvedFilename.isNullOrBlank() &&
            (option.label.equals(option.format.label, ignoreCase = true) || !dispFilename.isNullOrBlank()) ->
            "$resolvedFilename (${option.format.label})"
          else -> option.label
        }
      option.copy(
        url = finalUrl,
        mimeType = resolvedMime,
        label = resolvedLabel,
        fileSizeBytes = totalBytes ?: option.fileSizeBytes,
      )
    }

  internal fun validateResolvedBitstreamHead(
    providerName: String,
    option: BookDownloadOption,
    contentTypeLower: String,
    dispositionName: String?,
    headBytes: ByteArray,
  ) {
    if (headBytes.size < 4) {
      throw IllegalStateException("$providerName returned an empty or truncated file.")
    }
    val headerRejection =
      DownloadRepository.isUnsupportedContentTypeForFormat(option.format, contentTypeLower, dispositionName)
    if (headerRejection) {
      throw IllegalStateException(
        "$providerName returned ${contentTypeLower.ifBlank { dispositionName ?: "unsupported payload" }} instead of a ${option.format.label} file.",
      )
    }

    val latin = String(headBytes, Charsets.ISO_8859_1)
    val lower = latin.lowercase()
    val trimmedLower = latin.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()

    val isPdfMagic = latin.take(1024).contains("%PDF-")
    val isPkZip = headBytes.size >= 2 && headBytes[0] == 'P'.code.toByte() && headBytes[1] == 'K'.code.toByte()
    val hasNulByte = headBytes.any { it == 0.toByte() }
    val isMediaOrImage =
      (headBytes.size >= 12 && headBytes[4] == 'f'.code.toByte() && headBytes[5] == 't'.code.toByte() && headBytes[6] == 'y'.code.toByte() && headBytes[7] == 'p'.code.toByte()) ||
        latin.startsWith("RIFF") ||
        latin.startsWith("OggS") ||
        latin.startsWith("fLaC") ||
        latin.startsWith("ID3") ||
        latin.startsWith("AT&TFORM") ||
        (headBytes[0] == 0x89.toByte() && latin.drop(1).startsWith("PNG")) ||
        (headBytes[0] == 0xFF.toByte() && headBytes[1] == 0xD8.toByte() && headBytes[2] == 0xFF.toByte()) ||
        latin.startsWith("GIF87a") ||
        latin.startsWith("GIF89a")

    val looksLikeHtml =
      trimmedLower.startsWith("<!doctype") ||
        trimmedLower.startsWith("<html") ||
        trimmedLower.startsWith("<head") ||
        trimmedLower.startsWith("<body")
    val looksLikeJson =
      trimmedLower.startsWith("{") ||
        (trimmedLower.startsWith("[") && ("\"error\"" in lower || "\":" in lower))
    val looksLikeXml =
      trimmedLower.startsWith("<?xml") ||
        trimmedLower.startsWith("<oai-pmh") ||
        trimmedLower.startsWith("<error")
    val looksLikeLoginWafOrSpa =
      "cf-browser-verification" in lower ||
        "just a moment..." in lower ||
        "<title>404" in lower ||
        "<title>403" in lower ||
        "<title>401" in lower ||
        "<title>sign in" in lower ||
        "<title>log in" in lower ||
        "sign in to continue" in lower ||
        "log in to continue" in lower ||
        ("<input" in lower && "type=\"password\"" in lower) ||
        "<ds-app" in lower ||
        "<app-root" in lower

    when (option.format) {
      BookFormat.PDF -> {
        if (looksLikeHtml || looksLikeJson || looksLikeXml || looksLikeLoginWafOrSpa || isMediaOrImage || !isPdfMagic) {
          throw IllegalStateException(
            "$providerName did not return a valid PDF document. Open the official source page instead.",
          )
        }
      }
      BookFormat.EPUB -> {
        val hasOfficeMarker =
          "[content_types].xml" in lower || "word/" in lower || "xl/" in lower || "ppt/" in lower
        if (looksLikeHtml || looksLikeJson || looksLikeXml || looksLikeLoginWafOrSpa || isMediaOrImage || !isPkZip || hasOfficeMarker) {
          throw IllegalStateException(
            "$providerName did not return a valid EPUB archive. Open the official source page instead.",
          )
        }
      }
      BookFormat.TXT -> {
        if (looksLikeHtml || looksLikeJson || looksLikeXml || looksLikeLoginWafOrSpa || isPdfMagic || isPkZip || isMediaOrImage || hasNulByte) {
          throw IllegalStateException(
            "$providerName returned markup or binary data instead of a readable plain-text file.",
          )
        }
      }
      BookFormat.HTML -> {
        val isXhtml = looksLikeXml && ("<html" in lower || "xhtml" in lower)
        val hasHtmlMarkup =
          looksLikeHtml ||
            "<html" in lower ||
            "<body" in lower ||
            "<article" in lower ||
            "<main" in lower ||
            "<p>" in lower ||
            "<div" in lower ||
            "<h1" in lower ||
            "<section" in lower
        if (isPdfMagic || isPkZip || isMediaOrImage || hasNulByte || looksLikeJson || (looksLikeXml && !isXhtml) || looksLikeLoginWafOrSpa || !hasHtmlMarkup) {
          throw IllegalStateException(
            "$providerName returned an unavailable, login, or non-readable web page instead of readable HTML.",
          )
        }
      }
      else -> Unit
    }
  }

  private suspend fun fetchBundlesArray(client: OkHttpClient, bundlesHref: String): JSONArray? {
    val json = fetchJsonSafe(client, bundlesHref) ?: return null
    return json.optJSONObject("_embedded")?.optJSONArray("bundles")
  }

  private suspend fun fetchBitstreamsArray(client: OkHttpClient, bitstreamsHref: String): JSONArray? {
    val json = fetchJsonSafe(client, bitstreamsHref) ?: return null
    return json.optJSONObject("_embedded")?.optJSONArray("bitstreams")
  }

  private suspend fun fetchJsonSafe(client: OkHttpClient, url: String): JSONObject? {
    if (!NetworkModule.isSafeHttpUrl(url)) return null
    return try {
      val req =
        Request.Builder()
          .url(url)
          .header("Accept", "application/json, application/hal+json, */*")
          .get()
          .build()
      client.newCall(req).executeCancellable { res ->
        if (!res.isSuccessful) return@executeCancellable null
        val text = res.body?.string().orEmpty().trimStart('\uFEFF')
        if (!text.trimStart().startsWith("{")) return@executeCancellable null
        JSONObject(text)
      }
    } catch (c: CancellationException) {
      throw c
    } catch (_: Throwable) {
      null
    }
  }

  private fun readHeadBytes(res: Response, maxBytes: Int): ByteArray {
    val stream = res.body?.byteStream() ?: return ByteArray(0)
    return stream.use { inp ->
      val buf = ByteArray(maxBytes)
      var total = 0
      while (total < buf.size) {
        val n = inp.read(buf, total, buf.size - total)
        if (n <= 0) break
        total += n
      }
      buf.copyOf(total)
    }
  }

  private fun isPublicAccessStatus(rawStatus: String?): Boolean {
    if (rawStatus.isNullOrBlank()) return true
    val lower = rawStatus.trim().lowercase()
    return RESTRICTED_ACCESS_MARKERS.none { it in lower }
  }

  private fun resolveHref(rawHref: String?, host: String): String? {
    val cleaned = rawHref?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val resolved =
      when {
        cleaned.startsWith("https://", ignoreCase = true) || cleaned.startsWith("http://", ignoreCase = true) -> cleaned
        cleaned.startsWith("//") -> {
          val scheme = if (host.startsWith("http://", ignoreCase = true)) "http:" else "https:"
          "$scheme$cleaned"
        }
        cleaned.startsWith("/") -> "${host.trimEnd('/')}$cleaned"
        else -> "${host.trimEnd('/')}/$cleaned"
      }
    val parsed = resolved.toHttpUrlOrNull() ?: return null
    val hostUrl = host.toHttpUrlOrNull()
    return if (parsed.scheme == "http" && hostUrl?.isHttps == true) {
      parsed.newBuilder().scheme("https").build().toString()
    } else {
      parsed.toString()
    }
  }

  private fun isLandingOrMetadataUrl(url: String): Boolean {
    val lower = url.lowercase()
    if ("/bitstreams/" in lower && "/content" in lower) return false
    return "/handle/" in lower ||
      Regex("""/items/[0-9a-f-]+/?(\?.*)?$""").containsMatchIn(lower) ||
      lower.endsWith("/bundles") ||
      lower.endsWith("/format")
  }

  private fun isLoginRedirectUrl(url: String): Boolean {
    val lower = url.lowercase()
    return LOGIN_URL_MARKERS.any { it in lower }
  }

  private fun extractFilenameFromUrl(url: String): String? {
    val parsed = url.toHttpUrlOrNull() ?: return null
    val last = parsed.pathSegments.lastOrNull()?.trim().orEmpty()
    if (last.isBlank() || last.equals("content", ignoreCase = true)) return null
    return if ('.' in last) last else null
  }

  private fun formatPriority(format: BookFormat): Int =
    when (format) {
      BookFormat.EPUB -> 0
      BookFormat.PDF -> 1
      BookFormat.HTML -> 2
      BookFormat.TXT -> 3
      else -> 4
    }

  private fun isAuxiliaryFilename(label: String): Boolean {
    val lower = label.lowercase()
    return AUXILIARY_FILENAME_MARKERS.any { it in lower }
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
    val out = mutableListOf<String>()
    for (i in 0 until arr.length()) {
      val v = arr.optJSONObject(i)?.optString("value")?.trim()
      if (!v.isNullOrBlank()) out += v
    }
    return out
  }
}
