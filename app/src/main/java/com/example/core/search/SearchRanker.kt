package com.example.core.search

import com.example.core.model.BookItem
import com.example.core.model.SearchField
import com.example.core.model.SearchQuery
import kotlin.math.min

data class UserSearchSignals(
  val preferredLanguages: Set<String> = emptySet(),
  val preferredSubjects: Set<String> = emptySet(),
  val favoriteAuthors: Set<String> = emptySet(),
  val downloadedBookIds: Set<String> = emptySet(),
)

enum class RelevanceMatchTier {
  EXACT_TITLE_OR_ISBN,
  STRONG_COURSE_OR_TITLE,
  EXACT_SUBJECT_OR_AUTHOR,
  BROADER_RELATED,
  IRRELEVANT,
}

data class RankedBookEvaluation(
  val book: BookItem,
  val score: Double,
  val tier: RelevanceMatchTier,
  val lexicalScore: Double,
  val matchedReasons: List<String> = emptyList(),
)

data class PartitionedRankedResults(
  val exactMatches: List<BookItem>,
  val broaderResults: List<BookItem>,
  val allRelevantSorted: List<BookItem>,
  val evaluations: Map<String, RankedBookEvaluation>,
)

object SearchRanker {

  private const val MIN_BROADER_LEXICAL_SCORE = 24.0

  fun scoreBook(
    book: BookItem,
    query: SearchQuery,
    signals: UserSearchSignals = UserSearchSignals(),
  ): Double {
    val understanding = QueryUnderstandingEngine.analyze(query)
    return evaluateBook(book, query, understanding, signals).score
  }

  fun rankBooks(
    books: List<BookItem>,
    query: SearchQuery,
    signals: UserSearchSignals = UserSearchSignals(),
  ): List<BookItem> {
    if (query.query.isBlank() && query.authorFilter.isBlank() && query.categoryFilter.isBlank()) {
      return books.sortedByDescending { scoreBook(it, query, signals) }
    }
    return rankAndPartition(books, query, signals).allRelevantSorted
  }

  fun rankAndPartition(
    books: List<BookItem>,
    query: SearchQuery,
    signals: UserSearchSignals = UserSearchSignals(),
    precomputedUnderstanding: QueryUnderstanding? = null,
    evaluationCache: MutableMap<String, RankedBookEvaluation>? = null,
  ): PartitionedRankedResults {
    val understanding = precomputedUnderstanding ?: QueryUnderstandingEngine.analyze(query)
    val evals =
      books.map { book ->
        if (evaluationCache != null) {
          val key = "${book.id}|${book.additionalSources.size}|${book.providerId}"
          evaluationCache.getOrPut(key) { evaluateBook(book, query, understanding, signals) }
        } else {
          evaluateBook(book, query, understanding, signals)
        }
      }
    val relevant =
      evals
        .filter { it.tier != RelevanceMatchTier.IRRELEVANT }
        .sortedWith(
          compareBy<RankedBookEvaluation> { tierPriority(it.tier) }
            .thenByDescending { it.score },
        )

    val exact =
      relevant
        .filter {
          it.tier == RelevanceMatchTier.EXACT_TITLE_OR_ISBN ||
            it.tier == RelevanceMatchTier.STRONG_COURSE_OR_TITLE ||
            it.tier == RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR
        }
        .map { it.book }

    val broader =
      relevant
        .filter { it.tier == RelevanceMatchTier.BROADER_RELATED }
        .map { it.book }

    return PartitionedRankedResults(
      exactMatches = exact,
      broaderResults = broader,
      allRelevantSorted = relevant.map { it.book },
      evaluations = evals.associateBy { it.book.id },
    )
  }

  fun evaluateBook(
    book: BookItem,
    query: SearchQuery,
    understanding: QueryUnderstanding,
    signals: UserSearchSignals = UserSearchSignals(),
  ): RankedBookEvaluation {
    val normTitle = SearchTextNormalizer.normalize(book.title)
    val normSubtitle = SearchTextNormalizer.normalize(book.subtitle.orEmpty())
    val normFullTitle = listOf(normTitle, normSubtitle).filter { it.isNotBlank() }.joinToString(" ")
    val normAuthor = SearchTextNormalizer.normalize(book.authors.joinToString(" "))
    val normSubjects = SearchTextNormalizer.normalize(book.subjects.joinToString(" "))
    val normPublisher = SearchTextNormalizer.normalize(book.publisher.orEmpty())
    val normDesc = SearchTextNormalizer.normalize(book.description.orEmpty())

    val titleWords = SearchTextNormalizer.extractWords(book.title + " " + book.subtitle.orEmpty()).toSet()
    val authorWords = SearchTextNormalizer.extractWords(book.authors.joinToString(" ")).toSet()
    val subjectWords = SearchTextNormalizer.extractWords(book.subjects.joinToString(" ")).toSet()
    val publisherWords = SearchTextNormalizer.extractWords(book.publisher.orEmpty()).toSet()
    val descWords = SearchTextNormalizer.extractWords(book.description.orEmpty()).toSet()

    // Browse mode with blank query & no text filter: rank by language + metadata quality
    val hasExplicitQueryText = understanding.normalizedOriginal.isNotBlank()
    if (!hasExplicitQueryText && query.authorFilter.isBlank() && query.categoryFilter.isBlank()) {
      val meta = computeBoundedMetadataScore(book, query, understanding, signals)
      return RankedBookEvaluation(book, 20.0 + meta, RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR, 20.0)
    }

    var lexicalScore = 0.0
    var bestTier = RelevanceMatchTier.IRRELEVANT
    val reasons = mutableListOf<String>()

    fun promoteTier(candidate: RelevanceMatchTier) {
      if (tierPriority(candidate) < tierPriority(bestTier)) {
        bestTier = candidate
      }
    }

    // 0. Exact ISBN match
    val rawDigits = query.query.filter { it.isDigit() || it == 'X' || it == 'x' }
    if (rawDigits.length >= 10 &&
      (book.isbn13?.contains(rawDigits, ignoreCase = true) == true ||
        book.isbn10?.contains(rawDigits, ignoreCase = true) == true)
    ) {
      lexicalScore += 520.0
      promoteTier(RelevanceMatchTier.EXACT_TITLE_OR_ISBN)
      reasons += "Exact ISBN"
    }

    val normOrig = understanding.normalizedOriginal
    val normCorr = understanding.normalizedCorrected
    val normEff = understanding.normalizedEffective
    val origAlnumSpaced = SearchTextNormalizer.splitNormalizedWords(normOrig).joinToString(" ")
    val effAlnumSpaced = SearchTextNormalizer.splitNormalizedWords(normEff).joinToString(" ")

    // 1. Exact title match (Original -> +500, Corrected -> +450)
    var titleMatchedDistinctiveCount = 0
    val distinctive = understanding.distinctiveTerms
    val effectiveAllWords = SearchTextNormalizer.extractWords(understanding.effectiveQuery)

    if (hasExplicitQueryText) {
      when {
        normTitle == normOrig || normTitle == origAlnumSpaced -> {
          lexicalScore += 500.0
          promoteTier(RelevanceMatchTier.EXACT_TITLE_OR_ISBN)
          reasons += "Exact title match"
        }
        understanding.shouldAutoApplyCorrection && (normTitle == normCorr || normTitle == effAlnumSpaced) -> {
          lexicalScore += 450.0
          promoteTier(RelevanceMatchTier.EXACT_TITLE_OR_ISBN)
          reasons += "Corrected title match"
        }
        normFullTitle.startsWith(normEff) || normFullTitle.startsWith(effAlnumSpaced) -> {
          lexicalScore += 370.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          reasons += "Title prefix match"
        }
        SearchTextNormalizer.containsWordOrPhrase(normFullTitle, normOrig) ||
          SearchTextNormalizer.containsWordOrPhrase(normFullTitle, effAlnumSpaced) -> {
          lexicalScore += 320.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          reasons += "Exact phrase in title"
        }
      }

      // 2. Canonical course / book title matches (e.g. "Algebra 1" <-> "Introductory Algebra", "ASD1" <-> "Algorithmique et Structures de Données")
      var matchedCanonicalTitle = false
      if (understanding.canonicalTitles.isNotEmpty()) {
        val exactCanonical =
          understanding.canonicalTitles.any { canon ->
            normTitle == canon || SearchTextNormalizer.splitNormalizedWords(normTitle).joinToString(" ") == canon
          }
        val phraseCanonical =
          !exactCanonical &&
            understanding.canonicalTitles.any { canon ->
              SearchTextNormalizer.containsWordOrPhrase(normFullTitle, canon)
            }
        if (exactCanonical) {
          lexicalScore += 340.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          matchedCanonicalTitle = true
          reasons += "Canonical course/book title"
        } else if (phraseCanonical) {
          lexicalScore += 275.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          matchedCanonicalTitle = true
          reasons += "Course/book match in title"
        }
      }

      // 3. Author verification & Author matching
      val isAuthorSearch =
        query.field == SearchField.AUTHOR ||
          understanding.intent == QueryIntent.AUTHOR ||
          query.authorFilter.isNotBlank()
      val authorWeight = if (isAuthorSearch) 1.55 else 1.0

      if (understanding.expectedAuthorTokens.isNotEmpty()) {
        val expectedAuthorHit =
          understanding.expectedAuthorTokens.any { authTok ->
            SearchTextNormalizer.containsWordOrPhrase(normAuthor, authTok)
          }
        if (expectedAuthorHit) {
          lexicalScore += 240.0
          if (matchedCanonicalTitle || SearchTextNormalizer.containsWordOrPhrase(normFullTitle, "مقدمه") ||
            SearchTextNormalizer.containsWordOrPhrase(normFullTitle, "muqaddimah")
          ) {
            // Actual primary book by the expected author (e.g. المقدمة by ابن خلدون)
            lexicalScore += 180.0
            promoteTier(RelevanceMatchTier.EXACT_TITLE_OR_ISBN)
            reasons += "Primary work & author verified"
          } else {
            promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
            reasons += "Expected author match"
          }
        }
      }

      val authorHitScore =
        when {
          normAuthor == normOrig || normAuthor == normEff -> 260.0 * authorWeight
          SearchTextNormalizer.containsWordOrPhrase(normAuthor, normEff) -> 175.0 * authorWeight
          distinctive.isNotEmpty() && distinctive.all { SearchTextNormalizer.containsWordInSet(authorWords, normAuthor, it) } ->
            145.0 * authorWeight
          else -> {
            val authHits = distinctive.count { SearchTextNormalizer.containsWordInSet(authorWords, normAuthor, it) }
            if (authHits > 0) authHits * 42.0 * authorWeight else 0.0
          }
        }
      if (authorHitScore > 0.0) {
        lexicalScore += authorHitScore
        if (authorHitScore >= 140.0) promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
        reasons += "Author match"
      }

      // 4. Distinctive token matching on title (word-boundary, NO generic single-word inflation)
      if (distinctive.isNotEmpty()) {
        titleMatchedDistinctiveCount =
          distinctive.count { SearchTextNormalizer.containsWordInSet(titleWords, normFullTitle, it) }

        if (titleMatchedDistinctiveCount == distinctive.size) {
          lexicalScore += 200.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          reasons += "All query terms in title"
        } else if (titleMatchedDistinctiveCount > 0) {
          val ratio = titleMatchedDistinctiveCount.toDouble() / distinctive.size.toDouble()
          lexicalScore += titleMatchedDistinctiveCount * 68.0
          if (ratio >= 0.5 && understanding.expectedAuthorTokens.isEmpty()) {
            promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
          } else if (ratio < 0.5) {
            promoteTier(RelevanceMatchTier.BROADER_RELATED)
          }
        }
      } else {
        // Fallback when query consists only of short/numeric or generic words
        val wordHits = effectiveAllWords.count { SearchTextNormalizer.containsWordInSet(titleWords, normFullTitle, it) }
        if (wordHits == effectiveAllWords.size && effectiveAllWords.isNotEmpty()) {
          lexicalScore += 180.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
        } else if (wordHits > 0) {
          lexicalScore += wordHits * 45.0
          promoteTier(RelevanceMatchTier.BROADER_RELATED)
        }
      }

      // 5. Subject & course synonym matching
      val subjectWeight = if (query.field == SearchField.SUBJECT) 1.5 else 1.0
      val subjDistinctiveHits =
        distinctive.count { SearchTextNormalizer.containsWordInSet(subjectWords, normSubjects, it) }
      val subjSynonymHits =
        understanding.subjectSynonyms.count { syn ->
          SearchTextNormalizer.containsWordOrPhrase(normSubjects, syn) ||
            SearchTextNormalizer.containsWordOrPhrase(normFullTitle, syn)
        }

      if (subjDistinctiveHits == distinctive.size && distinctive.isNotEmpty()) {
        lexicalScore += 140.0 * subjectWeight
        if (titleMatchedDistinctiveCount > 0 || matchedCanonicalTitle || subjSynonymHits >= 2) {
          promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
        } else {
          promoteTier(RelevanceMatchTier.BROADER_RELATED)
        }
        reasons += "Subject match"
      } else if (subjDistinctiveHits > 0) {
        lexicalScore += subjDistinctiveHits * 38.0 * subjectWeight
        promoteTier(RelevanceMatchTier.BROADER_RELATED)
      }

      if (subjSynonymHits > 0) {
        val synBonus = min(subjSynonymHits * 34.0, 120.0)
        lexicalScore += synBonus
        if (matchedCanonicalTitle || (subjSynonymHits >= 2 && titleMatchedDistinctiveCount > 0)) {
          promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
        } else {
          promoteTier(RelevanceMatchTier.BROADER_RELATED)
        }
      }

      // 6. Publisher match
      val pubWeight = if (query.field == SearchField.PUBLISHER) 1.7 else 1.0
      if (SearchTextNormalizer.containsWordOrPhrase(normPublisher, normEff) ||
        (distinctive.isNotEmpty() && distinctive.all { SearchTextNormalizer.containsWordInSet(publisherWords, normPublisher, it) })
      ) {
        lexicalScore += 95.0 * pubWeight
        if (query.field == SearchField.PUBLISHER) promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
        else promoteTier(RelevanceMatchTier.BROADER_RELATED)
        reasons += "Publisher match"
      }

      // 7. Description / keyword match (strictly distinctive terms only; never promote generic-only hits)
      val descDistinctiveHits =
        distinctive.count { SearchTextNormalizer.containsWordInSet(descWords, normDesc, it) }
      if (descDistinctiveHits > 0) {
        val descRatio =
          if (distinctive.isEmpty()) 0.0
          else descDistinctiveHits.toDouble() / distinctive.size.toDouble()
        lexicalScore += min(descDistinctiveHits * 26.0, 85.0)
        if (descRatio >= 1.0 && titleMatchedDistinctiveCount == 0 && subjDistinctiveHits == 0) {
          promoteTier(RelevanceMatchTier.BROADER_RELATED)
        } else if (descDistinctiveHits > 0 && bestTier == RelevanceMatchTier.IRRELEVANT) {
          promoteTier(RelevanceMatchTier.BROADER_RELATED)
        }
      }

      // 8. Combined cross-field coverage check for multi-word queries (e.g. "Linear Algebra", "مقدمة ابن خلدون")
      if (distinctive.size >= 2) {
        val allBookWords = titleWords + authorWords + subjectWords + publisherWords
        val combinedText = "$normFullTitle $normAuthor $normSubjects"
        val coveredAcrossFields =
          distinctive.count { term ->
            SearchTextNormalizer.containsWordInSet(allBookWords, combinedText, term)
          }
        if (coveredAcrossFields == distinctive.size && lexicalScore >= 120.0) {
          lexicalScore += 55.0
          promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
        }
      }

      // 9. Course level alignment (e.g., "Algebra 1" vs "Algebra 2" or "Volume 2")
      if (understanding.levelTokens.isNotEmpty() && lexicalScore > 0.0) {
        val bookLevels = SearchTextNormalizer.extractLevelTokens("${book.title} ${book.subtitle.orEmpty()}")
        val wantedLevel = understanding.levelTokens.first()
        val hasWantedLevel =
          wantedLevel in bookLevels ||
            (wantedLevel == "1" && listOf("introductory", "elementary", "beginning", "prealgebra", "fundamentals", "للمبتدئين", "مبادئ").any {
              it in titleWords
            })
        val hasConflictingLevel =
          bookLevels.isNotEmpty() && wantedLevel !in bookLevels
        when {
          hasWantedLevel -> {
            lexicalScore += if (bestTier == RelevanceMatchTier.BROADER_RELATED) 15.0 else 45.0
          }
          hasConflictingLevel -> {
            lexicalScore -= 55.0
            // A level-2/3 textbook should not sit inside Exact/Strong Course-1 results
            if (bestTier != RelevanceMatchTier.IRRELEVANT) {
              bestTier = RelevanceMatchTier.BROADER_RELATED
            }
          }
        }
      }

      // 9b. Distinguish Algebra 1 from specialized Linear/Abstract Algebra unless explicitly queried or L1-tagged
      val queryWantsBasicAlgebra =
        understanding.levelTokens.contains("1") &&
          ("algebra" in effectiveAllWords || "algebre" in effectiveAllWords) &&
          "linear" !in effectiveAllWords &&
          "lineaire" !in effectiveAllWords &&
          "abstract" !in effectiveAllWords
      if (queryWantsBasicAlgebra) {
        val bookLevels = SearchTextNormalizer.extractLevelTokens("${book.title} ${book.subtitle.orEmpty()}")
        val isSpecializedAlgebra =
          SearchTextNormalizer.containsWordOrPhrase(normFullTitle, "linear algebra") ||
            SearchTextNormalizer.containsWordOrPhrase(normFullTitle, "algebre lineaire") ||
            SearchTextNormalizer.containsWordOrPhrase(normFullTitle, "abstract algebra")
        if (isSpecializedAlgebra && "1" !in bookLevels) {
          lexicalScore -= 85.0
          if (bestTier == RelevanceMatchTier.EXACT_TITLE_OR_ISBN || bestTier == RelevanceMatchTier.STRONG_COURSE_OR_TITLE) {
            bestTier = RelevanceMatchTier.BROADER_RELATED
          }
        }
      }

      // 9c. Language alignment for exact/strong matches (e.g., French "algèbre 1" prefers French L1 courses before English equivalents)
      val wantedLang =
        query.language.code.takeIf { it.isNotBlank() } ?: understanding.detectedLanguageCode
      if (wantedLang != null &&
        book.language.lowercase().take(2) == wantedLang &&
        bestTier != RelevanceMatchTier.IRRELEVANT &&
        bestTier != RelevanceMatchTier.BROADER_RELATED &&
        lexicalScore >= 120.0
      ) {
        lexicalScore += 40.0
      }

      // 10. Conflicting domain guardrail: prevent off-topic physics/biology/fiction/self-help noise unless exact title match
      if (understanding.conflictingDomainKeywords.isNotEmpty() &&
        bestTier != RelevanceMatchTier.EXACT_TITLE_OR_ISBN &&
        !matchedCanonicalTitle
      ) {
        val hasConflict =
          understanding.conflictingDomainKeywords.any { kw ->
            kw in titleWords ||
              kw in subjectWords ||
              SearchTextNormalizer.containsWordOrPhrase(normFullTitle, kw) ||
              SearchTextNormalizer.containsWordOrPhrase(normSubjects, kw)
          }
        if (hasConflict) {
          lexicalScore -= 140.0
          if (bestTier != RelevanceMatchTier.IRRELEVANT) {
            bestTier = RelevanceMatchTier.BROADER_RELATED
          }
        }
      }
    }

    // Explicit author / category filter bonuses
    if (query.authorFilter.isNotBlank() &&
      SearchTextNormalizer.containsNormalized(book.authors.joinToString(" "), query.authorFilter)
    ) {
      lexicalScore += 80.0
      promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
    }
    if (query.categoryFilter.isNotBlank() &&
      SearchTextNormalizer.containsNormalized(book.subjects.joinToString(" ") + " " + book.title, query.categoryFilter)
    ) {
      lexicalScore += 65.0
      promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
    }

    // CRITICAL GATE: Never rank or return books with zero/sub-threshold lexical relevance!
    if (lexicalScore < MIN_BROADER_LEXICAL_SCORE || bestTier == RelevanceMatchTier.IRRELEVANT) {
      return RankedBookEvaluation(
        book = book,
        score = 0.0,
        tier = RelevanceMatchTier.IRRELEVANT,
        lexicalScore = lexicalScore,
        matchedReasons = emptyList(),
      )
    }

    // Bounded tie-breaker bonuses (strictly smaller than any lexical tier gap)
    val metadataTieBreaker = computeBoundedMetadataScore(book, query, understanding, signals)
    val totalScore = lexicalScore + metadataTieBreaker

    return RankedBookEvaluation(
      book = book,
      score = totalScore,
      tier = bestTier,
      lexicalScore = lexicalScore,
      matchedReasons = reasons,
    )
  }

  /**
   * High-precision client-side filter for static-catalog providers (OpenStax, OTL, GitHub Markdown,
   * Exo7, OAI-PMH, Tanzil, PoetryDB, etc.) — never returns unrelated fallback items when nothing matches.
   */
  fun filterCatalogItems(
    items: List<BookItem>,
    query: SearchQuery,
    maxItems: Int = 25,
  ): List<BookItem> {
    if (items.isEmpty()) return emptyList()
    if (query.query.isBlank()) return items.take(maxItems)
    return rankAndPartition(items, query).allRelevantSorted.take(maxItems)
  }

  private fun computeBoundedMetadataScore(
    book: BookItem,
    query: SearchQuery,
    understanding: QueryUnderstanding,
    signals: UserSearchSignals,
  ): Double {
    var meta = 0.0
    val bookLang = book.language.lowercase().take(2)
    val wantedLang =
      query.language.code.takeIf { it.isNotBlank() } ?: understanding.detectedLanguageCode
    if (wantedLang != null && bookLang == wantedLang) {
      meta += 10.0
    } else if (bookLang in signals.preferredLanguages) {
      meta += 2.0
    }
    if (book.hasDownloadableFile) meta += 6.0
    if (!book.coverUrl.isNullOrBlank()) meta += 2.5
    if (!book.description.isNullOrBlank()) meta += 2.0
    if (!book.isbn13.isNullOrBlank() || !book.isbn10.isNullOrBlank()) meta += 1.5
    if (book.id in signals.downloadedBookIds) meta += 3.0
    meta += min(book.additionalSources.size * 1.0, 3.0)
    book.downloadCount?.let { count ->
      if (count > 0) meta += min(count / 2000.0, 3.0)
    }
    return min(meta, 28.0)
  }

  private fun tierPriority(tier: RelevanceMatchTier): Int =
    when (tier) {
      RelevanceMatchTier.EXACT_TITLE_OR_ISBN -> 0
      RelevanceMatchTier.STRONG_COURSE_OR_TITLE -> 1
      RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR -> 2
      RelevanceMatchTier.BROADER_RELATED -> 3
      RelevanceMatchTier.IRRELEVANT -> 4
    }
}
