package com.example.core.search

import java.text.Normalizer

/**
 * Multilingual text normalizer supporting Arabic diacritic/tatweel/letter-variant folding,
 * English/French Unicode accent folding, numeric/level token preservation, alphanumeric boundary
 * splitting (e.g. "algebre1" -> "algebre 1"), and Damerau-Levenshtein fuzzy distance.
 */
object SearchTextNormalizer {
  private val ARABIC_DIACRITICS_AND_TATWEEL =
    Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
  private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")
  private val MULTI_SPACE = Regex("\\s+")
  private val NON_WORD = Regex("[^\\p{L}\\p{Nd}\\s]")
  private val ALPHA_DIGIT_BOUNDARY = Regex("(?<=\\p{L})(?=\\p{Nd})|(?<=\\p{Nd})(?=\\p{L})")

  val STOPWORDS: Set<String> =
    setOf(
      "the", "of", "and", "in", "to", "for", "with", "on", "at", "by", "an", "a", "from", "into",
      "le", "la", "les", "de", "du", "des", "un", "une", "et", "en", "pour", "dans", "par", "avec", "sur", "au", "aux", "d", "l",
      "في", "من", "على", "الي", "عن", "مع", "و", "او", "كتاب", "الكتاب",
    )

  val GENERIC_ACADEMIC_WORDS: Set<String> =
    setOf(
      "introduction", "introductory", "intro", "fundamentals", "fundamental", "principles", "basics",
      "basic", "guide", "course", "courses", "book", "books", "textbook", "textbooks", "manual",
      "notes", "lecture", "lectures", "volume", "vol", "part", "edition", "ed", "series",
      "cours", "exercices", "manuel", "tome", "livre", "livres", "initiation", "precis",
      "مقدمه", "مدخل", "اساسيات", "مبادئ", "كتاب", "كتب", "دليل", "شرح", "محاضرات", "ملخص",
    )

  fun normalize(input: String): String {
    if (input.isBlank()) return ""
    var isAscii = true
    for (i in 0 until input.length) {
      if (input[i].code >= 128) {
        isAscii = false
        break
      }
    }
    if (isAscii) {
      val sb = StringBuilder(input.length)
      var prevSpace = true
      for (i in 0 until input.length) {
        val ch = input[i]
        val lower =
          when {
            ch in 'a'..'z' || ch in '0'..'9' -> ch
            ch in 'A'..'Z' -> (ch.code + 32).toChar()
            else -> ' '
          }
        if (lower == ' ') {
          if (!prevSpace) {
            sb.append(' ')
            prevSpace = true
          }
        } else {
          sb.append(lower)
          prevSpace = false
        }
      }
      if (sb.isNotEmpty() && sb[sb.length - 1] == ' ') {
        sb.setLength(sb.length - 1)
      }
      return sb.toString()
    }

    // 1. Strip Arabic tashkeel/diacritics & tatweel
    var text = ARABIC_DIACRITICS_AND_TATWEEL.replace(input, "")
    // 2. Fold Arabic letter variants
    val sb = StringBuilder(text.length)
    for (ch in text) {
      val mapped =
        when (ch) {
          'أ', 'إ', 'آ', 'ٱ' -> 'ا'
          'ى' -> 'ي'
          'ة' -> 'ه'
          'ؤ' -> 'و'
          'ئ' -> 'ي'
          // Normalize Arabic-Indic digits ٠١٢٣٤٥٦٧٨٩ to ASCII 0-9
          in '٠'..'٩' -> ('0'.code + (ch - '٠')).toChar()
          else -> ch
        }
      sb.append(mapped)
    }
    text = sb.toString()
    // 3. Decompose Latin diacritics (French/Spanish accents) and strip combining marks
    text = Normalizer.normalize(text, Normalizer.Form.NFD)
    text = COMBINING_MARKS.replace(text, "")
    // 4. Lowercase & collapse punctuation/whitespace
    return text
      .lowercase()
      .let { NON_WORD.replace(it, " ") }
      .let { MULTI_SPACE.replace(it, " ") }
      .trim()
  }

  /**
   * Standard >= 2-char token list (preserved for backwards compatibility with existing callers).
   */
  fun tokenize(input: String): List<String> =
    normalize(input)
      .split(' ')
      .filter { it.length >= 2 }

  /**
   * Extracts normalized tokens preserving single-digit level/part numbers ("1", "2", "3")
   * and splitting glued alphanumeric tokens like "algebre1" -> ["algebre1", "algebre", "1"].
   */
  fun extractWords(input: String): List<String> {
    val norm = normalize(input)
    if (norm.isEmpty()) return emptyList()
    val result = LinkedHashSet<String>()
    var i = 0
    val len = norm.length
    while (i < len) {
      while (i < len && norm[i] == ' ') i++
      if (i >= len) break
      val start = i
      var hasLetter = false
      var hasDigit = false
      while (i < len && norm[i] != ' ') {
        if (norm[i].isDigit()) hasDigit = true else hasLetter = true
        i++
      }
      val tok = norm.substring(start, i)
      if (tok.length >= 2 || hasDigit && !hasLetter) {
        result += tok
      }
      if (hasLetter && hasDigit) {
        var j = start
        while (j < i) {
          val segStart = j
          val segIsDigit = norm[j].isDigit()
          while (j < i && norm[j].isDigit() == segIsDigit) j++
          val part = norm.substring(segStart, j)
          if (part.length >= 2 || segIsDigit) {
            result += part
          }
        }
      }
    }
    return result.toList()
  }

  private val EDITION_MARKER_REGEX =
    Regex("\\b\\d+e\\b|\\b\\d+(?:st|nd|rd|th)?\\s+ed(?:ition|s)?\\b")

  /**
   * Extracts space-separated surface words (keeping 1-digit numbers and Roman numeral "i",
   * without gluing artifacts), useful for phrase and sequence checks.
   */
  fun splitNormalizedWords(normalizedText: String): List<String> {
    if (normalizedText.isBlank()) return emptyList()
    val out = ArrayList<String>()
    val len = normalizedText.length
    var i = 0
    while (i < len) {
      while (i < len && normalizedText[i] == ' ') i++
      if (i >= len) break
      val segStart = i
      val segIsDigit = normalizedText[i].isDigit()
      while (i < len && normalizedText[i] != ' ' && normalizedText[i].isDigit() == segIsDigit) {
        i++
      }
      val tokLen = i - segStart
      if (tokLen >= 2 || segIsDigit || (tokLen == 1 && normalizedText[segStart] == 'i')) {
        out += normalizedText.substring(segStart, i)
      }
    }
    return out
  }

  fun extractDistinctiveWords(input: String): List<String> =
    extractWords(input).filter { tok ->
      !tok.all { it.isDigit() } &&
        tok !in STOPWORDS &&
        tok !in GENERIC_ACADEMIC_WORDS &&
        tok.length >= 2
    }

  fun extractLevelTokens(input: String): List<String> {
    val norm = normalize(input)
    val cleanedForLevel =
      if (norm.any { it.isDigit() }) EDITION_MARKER_REGEX.replace(norm, " ") else norm
    val words = splitNormalizedWords(cleanedForLevel)
    val levels = LinkedHashSet<String>()
    words.forEach { w ->
      when (w) {
        "1", "i", "l1", "s1", "1st", "first", "one" -> levels += "1"
        "2", "ii", "l2", "s2", "2nd", "second", "two" -> levels += "2"
        "3", "iii", "l3", "s3", "3rd", "third", "three" -> levels += "3"
      }
    }
    return levels.toList()
  }

  fun containsNormalized(haystack: String, needle: String): Boolean {
    val normNeedle = normalize(needle)
    if (normNeedle.isEmpty()) return true
    return normalize(haystack).contains(normNeedle)
  }

  /**
   * Checks whether [normalizedPhrase] appears on whole-word boundaries within [normalizedHaystack].
   */
  fun containsWordOrPhrase(normalizedHaystack: String, normalizedPhrase: String): Boolean {
    if (normalizedPhrase.isBlank() || normalizedHaystack.isBlank()) return false
    if (normalizedHaystack == normalizedPhrase) return true
    // Quick rejection: if no alphanumeric char overlap or single multi-char token isn't even a substring, return false immediately
    if (!normalizedPhrase.contains(' ') && !normalizedPhrase.any { it.isDigit() }) {
      if (!normalizedHaystack.contains(normalizedPhrase)) return false
    }
    val paddedHaystack = " ${splitNormalizedWords(normalizedHaystack).joinToString(" ")} "
    val phraseWords = splitNormalizedWords(normalizedPhrase).joinToString(" ")
    if (phraseWords.isBlank()) return false
    if (paddedHaystack.contains(" $phraseWords ")) return true
    // Also check raw normalized padded boundaries for Arabic prefixes/glued forms of >= 4 chars
    if (normalizedPhrase.length >= 4 && " $normalizedHaystack ".contains(" $normalizedPhrase ")) {
      return true
    }
    return false
  }

  fun containsWordInSet(haystackWords: Set<String>, normalizedHaystack: String, token: String): Boolean {
    if (token.isBlank()) return false
    if (token in haystackWords) return true
    // Handle Arabic definite article "ال" prefix smoothly (e.g., "برمجه" vs "البرمجه")
    if (token.length >= 3 && !token.startsWith("ال") && "ال$token" in haystackWords) return true
    if (token.length >= 5 && token.startsWith("ال") && token.removePrefix("ال") in haystackWords) return true
    // Safe stem/prefix match only on word boundaries for >= 5 chars (e.g., "algorithm" matches "algorithms")
    if (token.length >= 5 && haystackWords.any { w -> w.startsWith(token) || (w.length >= 5 && token.startsWith(w)) }) {
      return true
    }
    return token.length >= 5 && containsWordOrPhrase(normalizedHaystack, token)
  }

  /**
   * Optimal string alignment (restricted Damerau-Levenshtein) edit distance supporting single-character
   * adjacent transpositions (e.g. "algeber" -> "algebra" = 2, "anlyse" -> "analyse" = 1).
   */
  fun damerauLevenshtein(a: String, b: String): Int {
    val n = a.length
    val m = b.length
    if (n == 0) return m
    if (m == 0) return n
    val dp = Array(n + 1) { IntArray(m + 1) }
    for (i in 0..n) dp[i][0] = i
    for (j in 0..m) dp[0][j] = j
    for (i in 1..n) {
      for (j in 1..m) {
        val cost = if (a[i - 1] == b[j - 1]) 0 else 1
        var best = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
        if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
          best = minOf(best, dp[i - 2][j - 2] + cost)
        }
        dp[i][j] = best
      }
    }
    return dp[n][m]
  }
}
