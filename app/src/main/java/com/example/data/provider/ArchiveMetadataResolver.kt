package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.NetworkFailure
import com.example.core.network.NetworkModule
import com.example.core.network.executeCancellable
import com.squareup.moshi.Types
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

object ArchiveMetadataResolver {
  private val moshi by lazy { NetworkModule.createMoshi() }
  private val responseAdapter by lazy {
    moshi.adapter<Map<String, Any?>>(
      Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )
  }

  private data class ArchiveFileCandidate(
    val name: String,
    val formatLabel: String,
    val source: String,
    val sizeBytes: Long?,
    val score: Int,
  )

  private data class FullItemMetadata(
    val isDark: Boolean = false,
    val isRestricted: Boolean = false,
    val files: List<Map<*, *>> = emptyList(),
    val mirrorUrlsForFile: (String) -> List<String> = { emptyList() },
  )

  fun encodePathSegments(path: String): String =
    path.trimStart('/').split('/').filter { it.isNotEmpty() }.joinToString("/") { segment ->
      URLEncoder.encode(segment, "UTF-8")
        .replace("+", "%20")
        .replace("%28", "(")
        .replace("%29", ")")
        .replace("%7E", "~")
    }

  fun isArchiveOrgUrl(url: String): Boolean {
    val host = url.trim().toHttpUrlOrNull()?.host?.lowercase() ?: return false
    return host == "archive.org" || host.endsWith(".archive.org")
  }

  fun extractBaseHost(url: String): String? {
    val httpUrl = url.trim().toHttpUrlOrNull() ?: return null
    val scheme = httpUrl.scheme
    val host = httpUrl.host
    val defaultPort = (scheme == "https" && httpUrl.port == 443) || (scheme == "http" && httpUrl.port == 80)
    val base = if (defaultPort) "$scheme://$host" else "$scheme://$host:${httpUrl.port}"
    // Prefer canonical archive.org metadata host if a redirect CDN node (e.g., ia800123.us.archive.org) is passed.
    return if (host.endsWith(".archive.org") && host != "archive.org") "$scheme://archive.org" else base
  }

  fun extractArchiveIdentifier(url: String): String? {
    val clean = url.trim().substringBefore('?').substringBefore('#')
    if (clean.isBlank()) return null
    for (marker in listOf("/download/", "/details/", "/metadata/", "/items/")) {
      val idx = clean.indexOf(marker)
      if (idx >= 0) {
        val after = clean.substring(idx + marker.length)
        val segment = after.substringBefore('/').trim()
        if (segment.isNotBlank()) return segment
      }
    }
    return null
  }

  suspend fun resolveArchiveOption(
    client: OkHttpClient,
    baseHostUrl: String,
    identifier: String,
    option: BookDownloadOption,
  ): BookDownloadOption =
    resolveArchiveCandidates(
      client = client,
      baseHostUrl = baseHostUrl,
      identifier = identifier,
      option = option,
    ).first()

  /**
   * Resolves a ranked list of direct downloadable URLs for an Internet Archive item.
   * Primary entries target `{host}/download/{id}/{encodedName}`, followed by alternative valid
   * derivatives and direct `d1`/`d2` mirror nodes if `/download/` returns 404.
   */
  suspend fun resolveArchiveCandidates(
    client: OkHttpClient,
    baseHostUrl: String,
    identifier: String,
    option: BookDownloadOption,
  ): List<BookDownloadOption> =
    withContext(Dispatchers.IO) {
      val cleanId = identifier.trim()
      if (cleanId.isBlank()) return@withContext listOf(option)
      val host = baseHostUrl.trimEnd('/')
      val encodedId = encodePathSegments(cleanId)

      val filesEndpointUrl = "$host/metadata/$encodedId/files"
      val filesRes = executeMetadataGet(client, filesEndpointUrl)
      val rawFileMaps =
        filesRes?.get("result")
          ?.let { it as? List<*> }
          ?.mapNotNull { it as? Map<*, *> }

      val targetExt = ".${option.format.extension.lowercase()}"
      var candidates =
        if (rawFileMaps != null) {
          rankMatchingCandidates(rawFileMaps, cleanId, targetExt)
        } else {
          emptyList()
        }

      var fullMeta: FullItemMetadata? = null
      if (candidates.isEmpty()) {
        fullMeta = fetchFullItemMetadata(client, host, encodedId)
        if (fullMeta != null) {
          if (fullMeta.isDark) {
            throw NetworkFailure.HttpStatus(
              404,
              "Internet Archive item '$cleanId' was removed or made unavailable (HTTP 404).",
            )
          }
          if (fullMeta.files.isNotEmpty()) {
            candidates = rankMatchingCandidates(fullMeta.files, cleanId, targetExt)
          }
          if (candidates.isEmpty() && fullMeta.isRestricted) {
            throw NetworkFailure.Unauthorized(
              "Internet Archive item '$cleanId' is borrow-only or access-restricted.",
            )
          }
        }
      }

      if (candidates.isEmpty()) {
        val allEntries = rawFileMaps ?: fullMeta?.files.orEmpty()
        if (allEntries.isEmpty()) {
          throw NetworkFailure.HttpStatus(
            404,
            "Internet Archive item '$cleanId' was not found or has no public files (HTTP 404).",
          )
        }
        val matchingExtEntries =
          allEntries.filter { entry ->
            (entry["name"] as? String).orEmpty().trim().lowercase().endsWith(targetExt)
          }
        val onlyPrivateOrEncrypted =
          matchingExtEntries.isNotEmpty() &&
            matchingExtEntries.all { entry -> isPrivateOrDrmEntry(entry) }
        if (onlyPrivateOrEncrypted) {
          throw NetworkFailure.Unauthorized(
            "Internet Archive ${option.format.label} for '$cleanId' is private or DRM-protected (borrow-only).",
          )
        }
        throw NetworkFailure.HttpStatus(
          404,
          "No direct public ${option.format.label} file found in Internet Archive item '$cleanId' (HTTP 404).",
        )
      }

      val resolvedOptions = mutableListOf<BookDownloadOption>()
      candidates.forEach { candidate ->
        val encodedFile = encodePathSegments(candidate.name)
        val primaryUrl = "$host/download/$encodedId/$encodedFile"
        resolvedOptions +=
          option.copy(
            url = primaryUrl,
            fileSizeBytes = candidate.sizeBytes ?: option.fileSizeBytes,
          )
      }

      // Append direct storage mirror URLs (d1/d2) for the top candidate when full metadata was fetched
      val topCandidate = candidates.first()
      fullMeta?.mirrorUrlsForFile?.invoke(topCandidate.name)?.forEach { mirrorUrl ->
        if (resolvedOptions.none { it.url == mirrorUrl }) {
          resolvedOptions +=
            option.copy(
              url = mirrorUrl,
              fileSizeBytes = topCandidate.sizeBytes ?: option.fileSizeBytes,
            )
        }
      }

      resolvedOptions
    }

  suspend fun fetchFallbackCandidatesAfterHttpFailure(
    client: OkHttpClient,
    baseHostUrl: String,
    identifier: String,
    option: BookDownloadOption,
    failedHttpCode: Int,
  ): List<BookDownloadOption> =
    withContext(Dispatchers.IO) {
      val cleanId = identifier.trim()
      if (cleanId.isBlank()) return@withContext emptyList()
      val host = baseHostUrl.trimEnd('/')
      val encodedId = encodePathSegments(cleanId)
      val fullMeta = fetchFullItemMetadata(client, host, encodedId) ?: return@withContext emptyList()
      if (fullMeta.isDark) {
        throw NetworkFailure.HttpStatus(
          404,
          "Internet Archive item '$cleanId' was removed or made unavailable (HTTP 404).",
        )
      }
      if (fullMeta.isRestricted && (failedHttpCode == 401 || failedHttpCode == 403)) {
        throw NetworkFailure.Unauthorized(
          "Internet Archive item '$cleanId' is borrow-only or access-restricted (HTTP $failedHttpCode).",
        )
      }
      val targetExt = ".${option.format.extension.lowercase()}"
      val ranked = rankMatchingCandidates(fullMeta.files, cleanId, targetExt)
      if (ranked.isEmpty()) {
        if (fullMeta.isRestricted) {
          throw NetworkFailure.Unauthorized(
            "Internet Archive item '$cleanId' is borrow-only or access-restricted.",
          )
        }
        return@withContext emptyList()
      }
      val out = mutableListOf<BookDownloadOption>()
      ranked.forEach { candidate ->
        val encodedFile = encodePathSegments(candidate.name)
        out +=
          option.copy(
            url = "$host/download/$encodedId/$encodedFile",
            fileSizeBytes = candidate.sizeBytes ?: option.fileSizeBytes,
          )
        fullMeta.mirrorUrlsForFile(candidate.name).forEach { mirrorUrl ->
          out +=
            option.copy(
              url = mirrorUrl,
              fileSizeBytes = candidate.sizeBytes ?: option.fileSizeBytes,
            )
        }
      }
      out.distinctBy { it.url }
    }

  private suspend fun executeMetadataGet(
    client: OkHttpClient,
    url: String,
  ): Map<String, Any?>? {
    val req = Request.Builder().url(url).get().build()
    return client.newCall(req).executeCancellable { res ->
      if (res.code == 404) return@executeCancellable null
      if (!res.isSuccessful) {
        throw NetworkErrorMapper.fromHttpCode(res.code, "Internet Archive")
      }
      val bodyStr = res.body?.string().orEmpty()
      runCatching { responseAdapter.fromJson(bodyStr) }.getOrNull()
    }
  }

  private suspend fun fetchFullItemMetadata(
    client: OkHttpClient,
    host: String,
    encodedId: String,
  ): FullItemMetadata? {
    val parsed = executeMetadataGet(client, "$host/metadata/$encodedId") ?: return null
    val isDark =
      parsed["is_dark"] == true ||
        (parsed["is_dark"] as? String)?.equals("true", ignoreCase = true) == true
    val itemMeta = parsed["metadata"] as? Map<*, *>
    val accessRestrictedRaw = itemMeta?.get("access-restricted-item")
    val restrictedFlag =
      accessRestrictedRaw == true ||
        accessRestrictedRaw?.toString()?.equals("true", ignoreCase = true) == true
    val collections =
      when (val col = itemMeta?.get("collection")) {
        is String -> listOf(col.lowercase())
        is List<*> -> col.mapNotNull { it?.toString()?.lowercase() }
        else -> emptyList()
      }
    val isRestricted =
      restrictedFlag || collections.any { it == "inlibrary" || it == "printdisabled" }

    val files =
      (parsed["files"] as? List<*>)
        ?.mapNotNull { it as? Map<*, *> }
        .orEmpty()
    val d1 = (parsed["d1"] as? String)?.trim()?.takeIf { it.isNotBlank() }
    val d2 = (parsed["d2"] as? String)?.trim()?.takeIf { it.isNotBlank() }
    val dir = (parsed["dir"] as? String)?.trim()?.takeIf { it.isNotBlank() }

    val mirrorBuilder: (String) -> List<String> = { rawFileName ->
      if (dir == null) {
        emptyList()
      } else {
        val cleanDir = dir.trimEnd('/')
        val encodedFile = encodePathSegments(rawFileName)
        listOfNotNull(d1, d2)
          .distinct()
          .map { node -> "https://$node$cleanDir/$encodedFile" }
      }
    }

    return FullItemMetadata(
      isDark = isDark,
      isRestricted = isRestricted,
      files = files,
      mirrorUrlsForFile = mirrorBuilder,
    )
  }

  private fun isPrivateOrDrmEntry(entry: Map<*, *>): Boolean {
    val isPrivate =
      entry["private"] == true ||
        (entry["private"] as? String)?.equals("true", ignoreCase = true) == true
    if (isPrivate) return true
    val nameLower = (entry["name"] as? String).orEmpty().trim().lowercase()
    val formatLower = (entry["format"] as? String).orEmpty().trim().lowercase()
    return nameLower.endsWith("_encrypted.pdf") ||
      nameLower.endsWith("_lcp.epub") ||
      formatLower.contains("encrypted") ||
      formatLower.contains("lcp") ||
      formatLower.contains("drm")
  }

  private fun rankMatchingCandidates(
    files: List<Map<*, *>>,
    identifier: String,
    targetExt: String,
  ): List<ArchiveFileCandidate> {
    val out = mutableListOf<ArchiveFileCandidate>()
    for (entry in files) {
      val name = (entry["name"] as? String).orEmpty().trim()
      if (name.isBlank()) continue
      val lower = name.lowercase()
      if (!lower.endsWith(targetExt)) continue
      if (isPrivateOrDrmEntry(entry)) continue

      val isServiceArtifact =
        lower.endsWith("_meta.xml") ||
          lower.endsWith("_files.xml") ||
          lower.endsWith("_scandata.xml") ||
          lower.endsWith("_daisy.zip") ||
          lower.endsWith("_slip.png") ||
          lower.contains("_thumb.") ||
          lower.endsWith("_itemimage.jpg")
      if (isServiceArtifact) continue

      val rawSize = entry["size"]
      val parsedSize =
        when (rawSize) {
          is Number -> rawSize.toLong()
          is String -> rawSize.trim().toLongOrNull()
          else -> null
        }
      // Reject explicitly zero-byte broken entries
      if (parsedSize != null && parsedSize <= 0L) continue

      val formatStr = (entry["format"] as? String).orEmpty().trim()
      val formatLower = formatStr.lowercase()
      val sourceStr = (entry["source"] as? String).orEmpty().trim().lowercase()

      var score = 0
      val fileNameOnly = lower.substringAfterLast('/')
      if (fileNameOnly == "${identifier.lowercase()}$targetExt") score += 80
      if (sourceStr == "original") score += 45
      if (formatLower == "text pdf" || formatLower == "additional text pdf" || formatLower == "epub") {
        score += 35
      } else if (formatLower.contains("standard luratech pdf") || formatLower.contains("image container pdf")) {
        score += 20
      }
      if (!lower.contains("_bw")) score += 25 else score -= 25
      if (lower.endsWith("_text.pdf")) score -= 15
      if (fileNameOnly.contains("sample") || fileNameOnly.contains("cover") || fileNameOnly.contains("thumb")) {
        score -= 45
      }
      if (parsedSize != null && parsedSize >= 10_000L) score += 10

      out +=
        ArchiveFileCandidate(
          name = name,
          formatLabel = formatStr,
          source = sourceStr,
          sizeBytes = parsedSize?.takeIf { it > 0L },
          score = score,
        )
    }

    return out.sortedWith(
      compareByDescending<ArchiveFileCandidate> { it.score }
        .thenByDescending { it.sizeBytes ?: 0L },
    )
  }
}
