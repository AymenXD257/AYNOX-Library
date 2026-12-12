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
  fun extractWords(input: String): List<String> = extractWordsFromNormalized(normalize(input))

  fun extractWordsFromNormalized(norm: String): List<String> {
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

  /**
   * Returns space-joined [splitNormalizedWords] in a single allocation, plus `" $joined "` form when requested.
   */
  fun joinSplitWords(normalizedText: String, padded: Boolean = false): String {
    if (normalizedText.isBlank()) return ""
    val len = normalizedText.length
    val sb = StringBuilder(len + if (padded) 2 else 0)
    if (padded) sb.append(' ')
    var i = 0
    var hasToken = false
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
        if (hasToken) sb.append(' ')
        sb.append(normalizedText, segStart, i)
        hasToken = true
      }
    }
    if (!hasToken) return ""
    if (padded) sb.append(' ')
    return sb.toString()
  }

  fun extractDistinctiveWords(input: String): List<String> =
    extractWords(input).filter { tok ->
      !tok.all { it.isDigit() } &&
        tok !in STOPWORDS &&
        tok !in GENERIC_ACADEMIC_WORDS &&
        tok.length >= 2
    }

  fun extractLevelTokens(input: String): List<String> =
    extractLevelTokensFromNormalized(normalize(input))

  fun extractLevelTokensFromNormalized(norm: String): List<String> {
    if (norm.isEmpty()) return emptyList()
    var hasDigit = false
    for (i in 0 until norm.length) {
      if (norm[i].isDigit()) {
        hasDigit = true
        break
      }
    }
    val cleanedForLevel =
      if (hasDigit) EDITION_MARKER_REGEX.replace(norm, " ") else norm
    val len = cleanedForLevel.length
    val levels = LinkedHashSet<String>(2)
    var i = 0
    while (i < len) {
      while (i < len && cleanedForLevel[i] == ' ') i++
      if (i >= len) break
      val segStart = i
      val segIsDigit = cleanedForLevel[i].isDigit()
      while (i < len && cleanedForLevel[i] != ' ' && cleanedForLevel[i].isDigit() == segIsDigit) {
        i++
      }
      val tokLen = i - segStart
      if (tokLen >= 2 || segIsDigit || (tokLen == 1 && cleanedForLevel[segStart] == 'i')) {
        val tok = cleanedForLevel.substring(segStart, i)
        when (tok) {
          "1", "i", "l1", "s1", "1st", "first", "one" -> levels += "1"
          "2", "ii", "l2", "s2", "2nd", "second", "two" -> levels += "2"
          "3", "iii", "l3", "s3", "3rd", "third", "three" -> levels += "3"
        }
      }
    }
    return if (levels.isEmpty()) emptyList() else levels.toList()
  }

  fun containsNormalized(haystack: String, needle: String): Boolean {
    val normNeedle = normalize(needle)
    if (normNeedle.isEmpty()) return true
    return normalize(haystack).contains(normNeedle)
  }

  private fun hasDigitChar(s: String): Boolean {
    for (i in 0 until s.length) {
      if (s[i].isDigit()) return true
    }
    return false
  }

  private fun containsSingleWordOnAlphaDigitBoundary(haystack: String, word: String): Boolean {
    val hLen = haystack.length
    val wLen = word.length
    if (wLen == 0 || wLen > hLen) return false
    var fromIndex = 0
    while (fromIndex <= hLen - wLen) {
      val idx = haystack.indexOf(word, fromIndex)
      if (idx < 0) return false
      val beforeOk = idx == 0 || haystack[idx - 1] == ' ' || haystack[idx - 1].isDigit()
      val afterIdx = idx + wLen
      val afterOk = afterIdx == hLen || haystack[afterIdx] == ' ' || haystack[afterIdx].isDigit()
      if (beforeOk && afterOk) return true
      fromIndex = idx + 1
    }
    return false
  }

  /**
   * Checks whether [normalizedPhrase] appears on whole-word boundaries within [normalizedHaystack].
   */
  fun containsWordOrPhrase(normalizedHaystack: String, normalizedPhrase: String): Boolean {
    if (normalizedPhrase.isBlank() || normalizedHaystack.isBlank()) return false
    if (normalizedHaystack == normalizedPhrase) return true
    val phraseHasSpace = normalizedPhrase.contains(' ')
    val phraseHasDigit = hasDigitChar(normalizedPhrase)
    val isSingleArabicWord =
      !phraseHasSpace &&
        normalizedPhrase[0].code in 0x0600..0x06FF

    // Zero-allocation exact word-boundary check for single pure-letter words (covers majority of calls)
    if (!phraseHasSpace && !phraseHasDigit) {
      if (normalizedPhrase.length >= 2 || normalizedPhrase == "i") {
        if (containsSingleWordOnAlphaDigitBoundary(normalizedHaystack, normalizedPhrase)) {
          return true
        }
        if (!isSingleArabicWord) return false
      } else {
        return false
      }
    }

    val paddedHaystack = joinSplitWords(normalizedHaystack, padded = true)
    if (paddedHaystack.isEmpty()) return false
    val paddedPhrase = joinSplitWords(normalizedPhrase, padded = true)
    if (paddedPhrase.isEmpty()) return false
    if (paddedHaystack.contains(paddedPhrase)) return true
    if (isSingleArabicWord && matchesArabicProcliticInPhraseWords(paddedHaystack, normalizedPhrase)) {
      return true
    }
    if (normalizedPhrase.length >= 4) {
      if (containsRawBoundedPhrase(normalizedHaystack, normalizedPhrase)) return true
    }
    return false
  }

  /**
   * Zero-allocation variant using precomputed padded word strings and token set from [NormalizedBookIndex].
   */
  fun containsWordOrPhrasePrecomputed(
    normalizedHaystack: String,
    paddedHaystackWords: String,
    haystackWords: Set<String>?,
    normalizedPhrase: String,
    paddedPhraseWords: String,
    isSingleArabicWord: Boolean,
  ): Boolean {
    if (normalizedPhrase.isEmpty() || normalizedHaystack.isEmpty() || paddedHaystackWords.isEmpty()) return false
    if (normalizedHaystack == normalizedPhrase) return true
    if (paddedPhraseWords.isEmpty()) return false
    if (paddedHaystackWords.contains(paddedPhraseWords)) return true
    if (isSingleArabicWord) {
      if (haystackWords != null) {
        if (matchesArabicProcliticInPhrase(haystackWords, normalizedPhrase)) return true
      } else if (matchesArabicProcliticInPhraseWords(paddedHaystackWords, normalizedPhrase)) {
        return true
      }
    }
    if (normalizedPhrase.length >= 4 && containsRawBoundedPhrase(normalizedHaystack, normalizedPhrase)) {
      return true
    }
    return false
  }

  private fun containsRawBoundedPhrase(haystack: String, phrase: String): Boolean {
    val hLen = haystack.length
    val pLen = phrase.length
    if (pLen > hLen) return false
    var fromIndex = 0
    while (fromIndex <= hLen - pLen) {
      val idx = haystack.indexOf(phrase, fromIndex)
      if (idx < 0) return false
      val beforeOk = idx == 0 || haystack[idx - 1] == ' '
      val afterIdx = idx + pLen
      val afterOk = afterIdx == hLen || haystack[afterIdx] == ' '
      if (beforeOk && afterOk) return true
      fromIndex = idx + 1
    }
    return false
  }

  private fun matchesArabicProcliticInPhraseWords(paddedHaystack: String, token: String): Boolean {
    if (token.isEmpty()) return false
    if (token.length >= 5 && token.startsWith("ال")) {
      val stem = token.substring(2)
      return paddedHaystack.contains(" وال$stem ") ||
        paddedHaystack.contains(" بال$stem ") ||
        paddedHaystack.contains(" كال$stem ") ||
        paddedHaystack.contains(" فال$stem ") ||
        paddedHaystack.contains(" لل$stem ")
    }
    if (token.length >= 3 && !token.startsWith("ال") && token !in GENERIC_ACADEMIC_WORDS) {
      if (paddedHaystack.contains(" وال$token ") ||
        paddedHaystack.contains(" بال$token ") ||
        paddedHaystack.contains(" كال$token ") ||
        paddedHaystack.contains(" فال$token ") ||
        paddedHaystack.contains(" لل$token ")
      ) {
        return true
      }
    }
    for (prefix in ARABIC_PROCLITIC_PREFIXES) {
      if (token.startsWith(prefix) && token.length - prefix.length >= 3) {
        val stem = token.substring(prefix.length)
        if (paddedHaystack.contains(" ال$stem ") ||
          (stem !in GENERIC_ACADEMIC_WORDS && paddedHaystack.contains(" $stem "))
        ) {
          return true
        }
      }
    }
    return false
  }

  private fun matchesArabicProcliticInPhrase(haystackWords: Set<String>, token: String): Boolean {
    if (token.isEmpty()) return false
    if (token in haystackWords) return true
    val firstChar = token[0]
    if (firstChar.code !in 0x0600..0x06FF) return false
    if (token.length >= 5 && token.startsWith("ال")) {
      val stem = token.removePrefix("ال")
      return "وال$stem" in haystackWords ||
        "بال$stem" in haystackWords ||
        "كال$stem" in haystackWords ||
        "فال$stem" in haystackWords ||
        "لل$stem" in haystackWords
    }
    if (token.length >= 3 && !token.startsWith("ال") && token !in GENERIC_ACADEMIC_WORDS) {
      if ("وال$token" in haystackWords ||
        "بال$token" in haystackWords ||
        "كال$token" in haystackWords ||
        "فال$token" in haystackWords ||
        "لل$token" in haystackWords
      ) {
        return true
      }
    }
    for (prefix in ARABIC_PROCLITIC_PREFIXES) {
      if (token.startsWith(prefix) && token.length - prefix.length >= 3) {
        val stem = token.substring(prefix.length)
        if ("ال$stem" in haystackWords || (stem !in GENERIC_ACADEMIC_WORDS && stem in haystackWords)) {
          return true
        }
      }
    }
    return false
  }

  private fun matchesArabicProcliticInSet(haystackWords: Set<String>, token: String): Boolean {
    if (token.isEmpty()) return false
    if (token in haystackWords) return true
    val firstChar = token[0]
    if (firstChar.code !in 0x0600..0x06FF) return false
    if (token.length >= 3 && !token.startsWith("ال")) {
      if ("ال$token" in haystackWords ||
        "وال$token" in haystackWords ||
        "بال$token" in haystackWords ||
        "كال$token" in haystackWords ||
        "فال$token" in haystackWords ||
        "لل$token" in haystackWords
      ) {
        return true
      }
    }
    if (token.length >= 5 && token.startsWith("ال")) {
      val stem = token.removePrefix("ال")
      if (stem in haystackWords ||
        "وال$stem" in haystackWords ||
        "بال$stem" in haystackWords ||
        "كال$stem" in haystackWords ||
        "فال$stem" in haystackWords ||
        "لل$stem" in haystackWords
      ) {
        return true
      }
    }
    for (prefix in ARABIC_PROCLITIC_PREFIXES) {
      if (token.startsWith(prefix) && token.length - prefix.length >= 3) {
        val stem = token.substring(prefix.length)
        if (stem in haystackWords || "ال$stem" in haystackWords) {
          return true
        }
      }
    }
    return false
  }

  fun containsWordInSet(haystackWords: Set<String>, normalizedHaystack: String, token: String): Boolean {
    if (token.isBlank()) return false
    if (token in haystackWords) return true
    if (matchesArabicProcliticInSet(haystackWords, token)) return true
    // Safe stem/prefix match only on word boundaries for >= 5 chars (e.g., "algorithm" matches "algorithms")
    if (token.length >= 5 && haystackWords.any { w -> w.startsWith(token) || (w.length >= 5 && token.startsWith(w)) }) {
      return true
    }
    return token.length >= 5 && normalizedHaystack.contains(token) && " $normalizedHaystack ".contains(" $token ")
  }

  private val ARABIC_PROCLITIC_PREFIXES = listOf("وال", "بال", "كال", "فال", "لل")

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
