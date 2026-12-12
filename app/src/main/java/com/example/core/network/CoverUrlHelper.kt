package com.example.core.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Normalizes, validates, resolves relative paths, safely encodes Unicode/whitespace,
 * and ranks book cover URLs across all 300 sources so plain-HTTP URLs never fail
 * under `usesCleartextTraffic="false"` and blank/placeholder pixels never suppress
 * the card's title fallback.
 */
object CoverUrlHelper {

  private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()
  private val SCHEME_PREFIX_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")

  private val PLACEHOLDER_SUBSTRINGS =
    listOf(
      "about:blank",
      "data:image/gif",
      "spacer.gif",
      "pixel.gif",
      "blank.gif",
      "1x1.",
      "/no-cover",
      "/nocover",
      "no_cover",
      "default_cover",
      "image_not_available",
    )

  fun normalizeCoverUrl(
    raw: String?,
    baseUrl: String? = null,
  ): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isBlank()) return null
    val initialLower = trimmed.lowercase()
    if (PLACEHOLDER_SUBSTRINGS.any { it in initialLower }) return null

    if (initialLower.startsWith("content://") || initialLower.startsWith("file://")) {
      return trimmed
    }

    val resolvedCandidate: String =
      when {
        initialLower.startsWith("//") -> "https:$trimmed"
        initialLower.startsWith("http://") || initialLower.startsWith("https://") -> trimmed
        SCHEME_PREFIX_REGEX.matches(trimmed) -> return null
        !baseUrl.isNullOrBlank() -> resolveRelativeCoverUrl(trimmed, baseUrl) ?: return null
        else -> return null
      }

    val resolvedLower = resolvedCandidate.lowercase()
    if (PLACEHOLDER_SUBSTRINGS.any { it in resolvedLower }) return null

    val withHttpsUpgrade = upgradeHttpUnlessLoopback(resolvedCandidate)
    val encodedSafe = encodeHttpUrlSafely(withHttpsUpgrade)
    val parsed = encodedSafe.toHttpUrlOrNull() ?: return null
    if (parsed.host.isBlank()) return null
    val finalUrl = parsed.toString()

    // Open Library returns HTTP 200 with a 1x1 transparent GIF unless ?default=false is passed.
    if (finalUrl.startsWith("https://covers.openlibrary.org/b/", ignoreCase = true) &&
      "default=false" !in finalUrl.lowercase()
    ) {
      val sep = if ('?' in finalUrl) '&' else '?'
      return "$finalUrl${sep}default=false"
    }
    return finalUrl
  }

  fun selectBestCoverUrl(
    candidates: Iterable<String?>,
    baseUrl: String? = null,
  ): String? =
    candidates
      .asSequence()
      .mapNotNull { normalizeCoverUrl(it, baseUrl = baseUrl) }
      .distinct()
      .maxByOrNull(::scoreCoverUrl)

  fun scoreCoverUrl(url: String): Int {
    val lower = url.lowercase()
    var score = 10
    when {
      "books.google.com" in lower || "books.googleusercontent.com" in lower -> {
        score += 32
        if ("zoom=1" in lower || "zoom=2" in lower) score += 8
        if ("zoom=5" in lower || "edge=curl" in lower) score -= 4
      }
      "covers.openlibrary.org/b/id/" in lower -> {
        score += 32
        if ("-l.jpg" in lower) score += 10
        else if ("-m.jpg" in lower) score += 6
        else if ("-s.jpg" in lower) score -= 8
      }
      "covers.openlibrary.org" in lower -> {
        score += 12
        if ("-l.jpg" in lower) score += 6
        else if ("-m.jpg" in lower) score += 3
        else if ("-s.jpg" in lower) score -= 8
      }
      "archive.org/services/img" in lower -> score += 28
      "openstax.org" in lower -> score += 34
      "tile.loc.gov" in lower || "loc.gov" in lower -> score += 28
      "upload.wikimedia.org" in lower -> score += 26
      "figshare.com" in lower -> score += 22
      "mzstatic.com" in lower -> score += 34
    }
    if (lower.startsWith("file://")) score += 4
    if ("thumb" in lower || "small" in lower) score -= 2
    if (isSvgUrl(lower)) score -= 20
    return score
  }

  internal fun isSvgUrl(urlLower: String): Boolean {
    val pathOnly = urlLower.substringBefore('#').substringBefore('?')
    return pathOnly.endsWith(".svg") || "image/svg+xml" in urlLower
  }

  internal fun isLoopbackHost(host: String): Boolean {
    val h = host.trim().lowercase().trim('[', ']')
    return h == "localhost" || h == "127.0.0.1" || h == "10.0.2.2" || h == "::1"
  }

  private fun upgradeHttpUnlessLoopback(url: String): String {
    if (!url.startsWith("http://", ignoreCase = true)) return url
    val afterScheme = url.substring(7)
    val hostPort = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    val host =
      if (hostPort.startsWith("[")) {
        hostPort.substringAfter('[').substringBefore(']')
      } else {
        hostPort.substringBefore(':')
      }
    return if (isLoopbackHost(host)) url else "https://$afterScheme"
  }

  private fun resolveRelativeCoverUrl(
    relative: String,
    baseUrl: String,
  ): String? {
    val cleanBase = encodeHttpUrlSafely(baseUrl.trim())
    val baseHttp = cleanBase.toHttpUrlOrNull() ?: return null
    val encodedRel = encodeUnsafeUriCharsPreservingStructure(relative.trim())
    return baseHttp.resolve(encodedRel)?.toString()
  }

  private fun encodeHttpUrlSafely(url: String): String {
    val schemeEnd = url.indexOf("://")
    if (schemeEnd < 0) return encodeUnsafeUriCharsPreservingStructure(url)
    val authorityStart = schemeEnd + 3
    val suffixStart = url.indexOfAny(charArrayOf('/', '?', '#'), startIndex = authorityStart)
    if (suffixStart < 0) return url
    val prefix = url.substring(0, suffixStart)
    val suffix = url.substring(suffixStart)
    return prefix + encodeUnsafeUriCharsPreservingStructure(suffix)
  }

  private fun encodeUnsafeUriCharsPreservingStructure(input: String): String {
    var needsChange = false
    var scanIdx = 0
    while (scanIdx < input.length) {
      val cp = input.codePointAt(scanIdx)
      if (cp == '%'.code) {
        if (scanIdx + 2 >= input.length || !isHexDigit(input[scanIdx + 1]) || !isHexDigit(input[scanIdx + 2])) {
          needsChange = true
          break
        }
        scanIdx += 3
        continue
      }
      if (cp >= 0x80 || !isPreservedUriChar(cp.toChar())) {
        needsChange = true
        break
      }
      scanIdx += Character.charCount(cp)
    }
    if (!needsChange) return input

    val out = StringBuilder(input.length + 16)
    var i = 0
    while (i < input.length) {
      val cp = input.codePointAt(i)
      val charCount = Character.charCount(cp)
      if (cp == '%'.code) {
        if (i + 2 < input.length && isHexDigit(input[i + 1]) && isHexDigit(input[i + 2])) {
          out.append('%').append(input[i + 1]).append(input[i + 2])
          i += 3
          continue
        }
        out.append("%25")
        i += charCount
        continue
      }
      if (cp < 0x80 && isPreservedUriChar(cp.toChar())) {
        out.append(cp.toChar())
      } else {
        val bytes = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8)
        for (b in bytes) {
          val ub = b.toInt() and 0xFF
          out.append('%')
          out.append(HEX_DIGITS[ub ushr 4])
          out.append(HEX_DIGITS[ub and 0x0F])
        }
      }
      i += charCount
    }
    return out.toString()
  }

  private fun isPreservedUriChar(c: Char): Boolean =
    (c in 'A'..'Z') ||
      (c in 'a'..'z') ||
      (c in '0'..'9') ||
      c in "-._~:/?#@!$&'()*+,;=[]"

  private fun isHexDigit(c: Char): Boolean =
    (c in '0'..'9') || (c in 'a'..'f') || (c in 'A'..'F')
}

