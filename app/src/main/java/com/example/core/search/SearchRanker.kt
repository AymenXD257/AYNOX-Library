package com.example.core.search

import com.example.core.model.BookItem
import com.example.core.model.SearchField
import com.example.core.model.SearchQuery
import com.example.core.model.SortOption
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

  private data class NormalizedIndexKey(
    val id: String,
    val title: String,
    val subtitle: String?,
    val authors: List<String>,
    val subjects: List<String>,
    val publisher: String?,
    val descHash: Int,
    val descLen: Int,
  )

  private data class NormalizedBookIndex(
    val normTitle: String,
    val normSubtitle: String,
    val normFullTitle: String,
    val normTitleSpaced: String,
    val paddedFullTitleWords: String,
    val normAuthor: String,
    val paddedAuthorWords: String,
    val normSubjects: String,
    val paddedSubjectsWords: String,
    val normPublisher: String,
    val paddedPublisherWords: String,
    val normDesc: String,
    val titleWords: Set<String>,
    val authorWords: Set<String>,
    val subjectWords: Set<String>,
    val publisherWords: Set<String>,
    val descWords: Set<String>,
    val bookLevels: Set<String>,
  )

  private class PhraseSpec(
    val raw: String,
    val padded: String,
    val isSingleArabicWord: Boolean,
  ) {
    companion object {
      fun of(raw: String): PhraseSpec {
        val padded = SearchTextNormalizer.joinSplitWords(raw, padded = true)
        val isSingleArabic =
          raw.isNotEmpty() && !raw.contains(' ') && raw[0].code in 0x0600..0x06FF
        return PhraseSpec(raw, padded, isSingleArabic)
      }
    }
  }

  private class PreparedQuery(
    val query: SearchQuery,
    val understanding: QueryUnderstanding,
  ) {
    val hasExplicitQueryText: Boolean = understanding.normalizedOriginal.isNotBlank()
    val rawDigits: String = query.query.filter { it.isDigit() || it == 'X' || it == 'x' }
    val normOrig: String = understanding.normalizedOriginal
    val normCorr: String = understanding.normalizedCorrected
    val normEff: String = understanding.normalizedEffective
    val origAlnumSpaced: String = SearchTextNormalizer.joinSplitWords(normOrig)
    val effAlnumSpaced: String = SearchTextNormalizer.joinSplitWords(normEff)
    val origPhrase: PhraseSpec = PhraseSpec.of(normOrig)
    val effAlnumPhrase: PhraseSpec = PhraseSpec.of(effAlnumSpaced)
    val effPhrase: PhraseSpec = PhraseSpec.of(normEff)
    val effectiveAllWords: List<String> = SearchTextNormalizer.extractWordsFromNormalized(normEff)
    val distinctive: List<String> = understanding.distinctiveTerms
    val canonicalSpecs: List<PhraseSpec> = understanding.canonicalTitles.map { PhraseSpec.of(it) }
    val synonymSpecs: List<PhraseSpec> = understanding.subjectSynonyms.map { PhraseSpec.of(it) }
    val expectedAuthorSpecs: List<PhraseSpec> = understanding.expectedAuthorTokens.map { PhraseSpec.of(it) }
    val conflictSpecs: List<PhraseSpec> = understanding.conflictingDomainKeywords.map { PhraseSpec.of(it) }
    val isSubjectSearch: Boolean = query.field == SearchField.SUBJECT || query.categoryFilter.isNotBlank()
    val subjectWeight: Double = if (isSubjectSearch) 1.5 else 1.0
    val isAuthorSearch: Boolean =
      query.field == SearchField.AUTHOR ||
        understanding.intent == QueryIntent.AUTHOR ||
        query.authorFilter.isNotBlank()
    val authorWeight: Double = if (isAuthorSearch) 2.0 else 1.0
    val isPublisherSearch: Boolean = query.field == SearchField.PUBLISHER
    val pubWeight: Double = if (isPublisherSearch) 2.6 else 1.0
    val wantedLevel: String? = understanding.levelTokens.firstOrNull()
    val queryWantsBasicAlgebra: Boolean =
      wantedLevel == "1" &&
        ("algebra" in effectiveAllWords || "algebre" in effectiveAllWords) &&
        "linear" !in effectiveAllWords &&
        "lineaire" !in effectiveAllWords &&
        "abstract" !in effectiveAllWords
    val wantedLang: String? =
      query.language.code.takeIf { it.isNotBlank() } ?: understanding.detectedLanguageCode
    val normAuthorFilter: String =
      if (query.authorFilter.isBlank()) "" else SearchTextNormalizer.normalize(query.authorFilter)
    val normCategoryFilter: String =
      if (query.categoryFilter.isBlank()) "" else SearchTextNormalizer.normalize(query.categoryFilter)
  }

  private val normalizedBookCache: MutableMap<NormalizedIndexKey, NormalizedBookIndex> =
    java.util.Collections.synchronizedMap(
      object : java.util.LinkedHashMap<NormalizedIndexKey, NormalizedBookIndex>(1024, 0.75f, true) {
        override fun removeEldestEntry(
          eldest: MutableMap.MutableEntry<NormalizedIndexKey, NormalizedBookIndex>,
        ): Boolean = size > 1024
      },
    )

  fun clearCaches() {
    normalizedBookCache.clear()
  }

  private fun getOrBuildNormalizedIndex(book: BookItem): NormalizedBookIndex {
    val subtitleRaw = book.subtitle.orEmpty()
    val publisherRaw = book.publisher.orEmpty()
    val descRaw = book.description.orEmpty()
    val cacheKey =
      NormalizedIndexKey(
        id = book.id,
        title = book.title,
        subtitle = book.subtitle,
        authors = book.authors,
        subjects = book.subjects,
        publisher = book.publisher,
        descHash = descRaw.hashCode(),
        descLen = descRaw.length,
      )
    normalizedBookCache[cacheKey]?.let { return it }

    val authorsJoined =
      when (book.authors.size) {
        0 -> ""
        1 -> book.authors[0]
        else -> book.authors.joinToString(" ")
      }
    val subjectsJoined =
      when (book.subjects.size) {
        0 -> ""
        1 -> book.subjects[0]
        else -> book.subjects.joinToString(" ")
      }
    val normTitle = SearchTextNormalizer.normalize(book.title)
    val normSubtitle = if (subtitleRaw.isBlank()) "" else SearchTextNormalizer.normalize(subtitleRaw)
    val normFullTitle =
      when {
        normTitle.isEmpty() -> normSubtitle
        normSubtitle.isEmpty() -> normTitle
        else -> "$normTitle $normSubtitle"
      }
    val normTitleSpaced = SearchTextNormalizer.joinSplitWords(normTitle)
    val paddedFullTitleWords =
      if (normFullTitle == normTitle && normTitleSpaced.isNotEmpty()) {
        " $normTitleSpaced "
      } else {
        SearchTextNormalizer.joinSplitWords(normFullTitle, padded = true)
      }
    val normAuthor = if (authorsJoined.isBlank()) "" else SearchTextNormalizer.normalize(authorsJoined)
    val normSubjects = if (subjectsJoined.isBlank()) "" else SearchTextNormalizer.normalize(subjectsJoined)
    val normPublisher = if (publisherRaw.isBlank()) "" else SearchTextNormalizer.normalize(publisherRaw)
    val normDesc = if (descRaw.isBlank()) "" else SearchTextNormalizer.normalize(descRaw)

    val built =
      NormalizedBookIndex(
        normTitle = normTitle,
        normSubtitle = normSubtitle,
        normFullTitle = normFullTitle,
        normTitleSpaced = normTitleSpaced,
        paddedFullTitleWords = paddedFullTitleWords,
        normAuthor = normAuthor,
        paddedAuthorWords = if (normAuthor.isEmpty()) "" else SearchTextNormalizer.joinSplitWords(normAuthor, padded = true),
        normSubjects = normSubjects,
        paddedSubjectsWords = if (normSubjects.isEmpty()) "" else SearchTextNormalizer.joinSplitWords(normSubjects, padded = true),
        normPublisher = normPublisher,
        paddedPublisherWords = if (normPublisher.isEmpty()) "" else SearchTextNormalizer.joinSplitWords(normPublisher, padded = true),
        normDesc = normDesc,
        titleWords = SearchTextNormalizer.extractWordsFromNormalized(normFullTitle).toSet(),
        authorWords = if (normAuthor.isEmpty()) emptySet() else SearchTextNormalizer.extractWordsFromNormalized(normAuthor).toSet(),
        subjectWords = if (normSubjects.isEmpty()) emptySet() else SearchTextNormalizer.extractWordsFromNormalized(normSubjects).toSet(),
        publisherWords = if (normPublisher.isEmpty()) emptySet() else SearchTextNormalizer.extractWordsFromNormalized(normPublisher).toSet(),
        descWords = if (normDesc.isEmpty()) emptySet() else SearchTextNormalizer.extractWordsFromNormalized(normDesc).toSet(),
        bookLevels = SearchTextNormalizer.extractLevelTokensFromNormalized(normFullTitle).toSet(),
      )
    normalizedBookCache[cacheKey] = built
    return built
  }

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
    val prepared = PreparedQuery(query, understanding)
    val evals = ArrayList<RankedBookEvaluation>(books.size)
    for (i in 0 until books.size) {
      val book = books[i]
      val ev =
        if (evaluationCache != null) {
          val key =
            "${book.id}|${book.additionalSources.size}|${book.downloadOptions.size}|${book.coverUrl.hashCode()}|${book.likesCount ?: 0}|${book.viewsCount ?: 0}|${book.downloadCount ?: 0}|${book.providerId}"
          evaluationCache.getOrPut(key) { evaluateBookPrepared(book, prepared, signals) }
        } else {
          evaluateBookPrepared(book, prepared, signals)
        }
      evals.add(ev)
    }

    val relevant = ArrayList<RankedBookEvaluation>(evals.size)
    val evalMap = HashMap<String, RankedBookEvaluation>(evals.size * 2)
    for (i in 0 until evals.size) {
      val ev = evals[i]
      evalMap[ev.book.id] = ev
      if (ev.tier != RelevanceMatchTier.IRRELEVANT) {
        relevant.add(ev)
      }
    }
    relevant.sortWith(
      compareBy<RankedBookEvaluation> { tierPriority(it.tier) }
        .thenByDescending { it.score },
    )

    val exact = ArrayList<BookItem>(relevant.size)
    val broader = ArrayList<BookItem>(relevant.size)
    val allSorted = ArrayList<BookItem>(relevant.size)
    for (i in 0 until relevant.size) {
      val ev = relevant[i]
      allSorted.add(ev.book)
      if (ev.tier == RelevanceMatchTier.BROADER_RELATED) {
        broader.add(ev.book)
      } else {
        exact.add(ev.book)
      }
    }

    return PartitionedRankedResults(
      exactMatches = exact,
      broaderResults = broader,
      allRelevantSorted = allSorted,
      evaluations = evalMap,
    )
  }

  fun evaluateBook(
    book: BookItem,
    query: SearchQuery,
    understanding: QueryUnderstanding,
    signals: UserSearchSignals = UserSearchSignals(),
  ): RankedBookEvaluation =
    evaluateBookPrepared(book, PreparedQuery(query, understanding), signals)

  private fun evaluateBookPrepared(
    book: BookItem,
    prep: PreparedQuery,
    signals: UserSearchSignals,
  ): RankedBookEvaluation {
    val query = prep.query
    val understanding = prep.understanding
    // Fast-path browse mode with blank query & no text filter
    val hasExplicitQueryText = prep.hasExplicitQueryText
    if (!hasExplicitQueryText && query.authorFilter.isBlank() && query.categoryFilter.isBlank()) {
      val meta = computeBoundedMetadataScore(book, query, understanding, signals)
      return RankedBookEvaluation(book, 20.0 + meta, RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR, 20.0)
    }

    val idx = getOrBuildNormalizedIndex(book)
    val normTitle = idx.normTitle
    val normFullTitle = idx.normFullTitle
    val normTitleSpaced = idx.normTitleSpaced
    val paddedFullTitleWords = idx.paddedFullTitleWords
    val normAuthor = idx.normAuthor
    val paddedAuthorWords = idx.paddedAuthorWords
    val normSubjects = idx.normSubjects
    val paddedSubjectsWords = idx.paddedSubjectsWords
    val normPublisher = idx.normPublisher
    val paddedPublisherWords = idx.paddedPublisherWords
    val normDesc = idx.normDesc
    val titleWords = idx.titleWords
    val authorWords = idx.authorWords
    val subjectWords = idx.subjectWords
    val publisherWords = idx.publisherWords
    val descWords = idx.descWords

    var lexicalScore = 0.0
    var bestTier = RelevanceMatchTier.IRRELEVANT
    var reasons: MutableList<String>? = null

    fun addReason(reason: String) {
      val list = reasons ?: ArrayList<String>(3).also { reasons = it }
      list.add(reason)
    }

    fun promoteTier(candidate: RelevanceMatchTier) {
      if (tierPriority(candidate) < tierPriority(bestTier)) {
        bestTier = candidate
      }
    }

    // 0. Exact ISBN match
    val rawDigits = prep.rawDigits
    if (rawDigits.length >= 10 &&
      (book.isbn13?.contains(rawDigits, ignoreCase = true) == true ||
        book.isbn10?.contains(rawDigits, ignoreCase = true) == true)
    ) {
      lexicalScore += 520.0
      promoteTier(RelevanceMatchTier.EXACT_TITLE_OR_ISBN)
      addReason("Exact ISBN")
    }

    val normOrig = prep.normOrig
    val normCorr = prep.normCorr
    val normEff = prep.normEff
    val origAlnumSpaced = prep.origAlnumSpaced
    val effAlnumSpaced = prep.effAlnumSpaced

    // 1. Exact title match (Original -> +500, Corrected -> +450), Title Prefix (+340), Title Phrase (+325)
    var titleMatchedDistinctiveCount = 0
    val distinctive = prep.distinctive
    val effectiveAllWords = prep.effectiveAllWords
    var matchedCanonicalTitle = false

    if (hasExplicitQueryText) {
      when {
        normTitle == normOrig || normTitle == origAlnumSpaced -> {
          lexicalScore += 500.0
          promoteTier(RelevanceMatchTier.EXACT_TITLE_OR_ISBN)
          addReason("Exact title match")
        }
        understanding.shouldAutoApplyCorrection && (normTitle == normCorr || normTitle == effAlnumSpaced) -> {
          lexicalScore += 450.0
          promoteTier(RelevanceMatchTier.EXACT_TITLE_OR_ISBN)
          addReason("Corrected title match")
        }
        normFullTitle.startsWith(normEff) || normFullTitle.startsWith(effAlnumSpaced) -> {
          lexicalScore += 333.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          addReason("Title prefix match")
        }
        SearchTextNormalizer.containsWordOrPhrasePrecomputed(
          normFullTitle,
          paddedFullTitleWords,
          titleWords,
          prep.origPhrase.raw,
          prep.origPhrase.padded,
          prep.origPhrase.isSingleArabicWord,
        ) ||
          SearchTextNormalizer.containsWordOrPhrasePrecomputed(
            normFullTitle,
            paddedFullTitleWords,
            titleWords,
            prep.effAlnumPhrase.raw,
            prep.effAlnumPhrase.padded,
            prep.effAlnumPhrase.isSingleArabicWord,
          ) -> {
          lexicalScore += 325.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          addReason("Exact phrase in title")
        }
      }

      // 2. Canonical course / book title matches
      if (prep.canonicalSpecs.isNotEmpty()) {
        val exactCanonical =
          prep.canonicalSpecs.any { spec ->
            normTitle == spec.raw || normTitleSpaced == spec.raw
          }
        val phraseCanonical =
          !exactCanonical &&
            prep.canonicalSpecs.any { spec ->
              SearchTextNormalizer.containsWordOrPhrasePrecomputed(
                normFullTitle,
                paddedFullTitleWords,
                titleWords,
                spec.raw,
                spec.padded,
                spec.isSingleArabicWord,
              )
            }
        if (exactCanonical) {
          lexicalScore += 360.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          matchedCanonicalTitle = true
          addReason("Canonical course/book title")
        } else if (phraseCanonical) {
          lexicalScore += 290.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          matchedCanonicalTitle = true
          addReason("Course/book match in title")
        }
      }

      // 3. Strong distinctive token matching on title
      if (distinctive.isNotEmpty()) {
        var count = 0
        for (i in 0 until distinctive.size) {
          if (SearchTextNormalizer.containsWordInSet(titleWords, normFullTitle, distinctive[i])) {
            count++
          }
        }
        titleMatchedDistinctiveCount = count

        if (titleMatchedDistinctiveCount == distinctive.size) {
          lexicalScore += 260.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          addReason("All query terms in title")
        } else if (titleMatchedDistinctiveCount > 0) {
          val ratio = titleMatchedDistinctiveCount.toDouble() / distinctive.size.toDouble()
          when {
            ratio >= 0.65 && understanding.expectedAuthorTokens.isEmpty() -> {
              lexicalScore += titleMatchedDistinctiveCount * 95.0
              promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
              addReason("Strong title token match")
            }
            ratio >= 0.5 && understanding.expectedAuthorTokens.isEmpty() -> {
              lexicalScore += titleMatchedDistinctiveCount * 68.0
              promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
            }
            else -> {
              lexicalScore += titleMatchedDistinctiveCount * 68.0
              promoteTier(RelevanceMatchTier.BROADER_RELATED)
            }
          }
        }
      } else {
        var wordHits = 0
        for (i in 0 until effectiveAllWords.size) {
          if (SearchTextNormalizer.containsWordInSet(titleWords, normFullTitle, effectiveAllWords[i])) {
            wordHits++
          }
        }
        if (wordHits == effectiveAllWords.size && effectiveAllWords.isNotEmpty()) {
          lexicalScore += 220.0
          promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
        } else if (wordHits > 0) {
          lexicalScore += wordHits * 45.0
          promoteTier(RelevanceMatchTier.BROADER_RELATED)
        }
      }

      // 4. Subject, category, and academic terminology match
      val subjectWeight = prep.subjectWeight
      val exactSubjectMatch =
        normSubjects == normOrig ||
          normSubjects == normEff ||
          (
            (normSubjects.contains(normOrig) || normSubjects.contains(normEff)) &&
              book.subjects.any { rawSubj ->
                val ns = SearchTextNormalizer.normalize(rawSubj)
                ns == normOrig || ns == normEff
              }
            )
      var subjDistinctiveHits = 0
      if (normSubjects.isNotEmpty() && distinctive.isNotEmpty()) {
        for (i in 0 until distinctive.size) {
          if (SearchTextNormalizer.containsWordInSet(subjectWords, normSubjects, distinctive[i])) {
            subjDistinctiveHits++
          }
        }
      }
      var subjSynonymHits = 0
      if (prep.synonymSpecs.isNotEmpty()) {
        for (i in 0 until prep.synonymSpecs.size) {
          val spec = prep.synonymSpecs[i]
          if (SearchTextNormalizer.containsWordOrPhrasePrecomputed(
              normSubjects,
              paddedSubjectsWords,
              subjectWords,
              spec.raw,
              spec.padded,
              spec.isSingleArabicWord,
            ) ||
            SearchTextNormalizer.containsWordOrPhrasePrecomputed(
              normFullTitle,
              paddedFullTitleWords,
              titleWords,
              spec.raw,
              spec.padded,
              spec.isSingleArabicWord,
            )
          ) {
            subjSynonymHits++
          }
        }
      }

      when {
        exactSubjectMatch -> {
          lexicalScore += 215.0 * subjectWeight
          promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
          addReason("Exact subject match")
        }
        subjDistinctiveHits == distinctive.size && distinctive.isNotEmpty() -> {
          lexicalScore += 195.0 * subjectWeight
          promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
          addReason("Subject match")
        }
        subjDistinctiveHits > 0 -> {
          lexicalScore += subjDistinctiveHits * 42.0 * subjectWeight
          promoteTier(RelevanceMatchTier.BROADER_RELATED)
        }
      }

      if (subjSynonymHits > 0) {
        val synBonus = min(subjSynonymHits * 34.0, if (exactSubjectMatch) 80.0 else 135.0) * subjectWeight
        lexicalScore += synBonus
        if (matchedCanonicalTitle || (subjSynonymHits >= 2 && titleMatchedDistinctiveCount > 0)) {
          promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
        } else {
          promoteTier(RelevanceMatchTier.BROADER_RELATED)
        }
      }

      // 5. Author & Publisher match
      val isAuthorSearch = prep.isAuthorSearch
      val authorWeight = prep.authorWeight

      if (prep.expectedAuthorSpecs.isNotEmpty() && normAuthor.isNotEmpty()) {
        val expectedAuthorHit =
          prep.expectedAuthorSpecs.any { spec ->
            SearchTextNormalizer.containsWordOrPhrasePrecomputed(
              normAuthor,
              paddedAuthorWords,
              authorWords,
              spec.raw,
              spec.padded,
              spec.isSingleArabicWord,
            )
          }
        if (expectedAuthorHit) {
          lexicalScore += 240.0
          if (matchedCanonicalTitle ||
            SearchTextNormalizer.containsWordOrPhrasePrecomputed(
              normFullTitle, paddedFullTitleWords, titleWords, "مقدمه", " مقدمه ", true,
            ) ||
            SearchTextNormalizer.containsWordOrPhrasePrecomputed(
              normFullTitle, paddedFullTitleWords, titleWords, "muqaddimah", " muqaddimah ", false,
            )
          ) {
            lexicalScore += 180.0
            promoteTier(RelevanceMatchTier.EXACT_TITLE_OR_ISBN)
            addReason("Primary work & author verified")
          } else {
            promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
            addReason("Expected author match")
          }
        }
      }

      val authorHitScore =
        if (normAuthor.isEmpty()) {
          0.0
        } else {
          when {
            normAuthor == normOrig || normAuthor == normEff -> 175.0 * authorWeight
            SearchTextNormalizer.containsWordOrPhrasePrecomputed(
              normAuthor,
              paddedAuthorWords,
              authorWords,
              prep.effPhrase.raw,
              prep.effPhrase.padded,
              prep.effPhrase.isSingleArabicWord,
            ) -> 145.0 * authorWeight
            else -> {
              var authHits = 0
              for (i in 0 until distinctive.size) {
                if (SearchTextNormalizer.containsWordInSet(authorWords, normAuthor, distinctive[i])) {
                  authHits++
                }
              }
              when {
                distinctive.isNotEmpty() && authHits == distinctive.size -> 125.0 * authorWeight
                authHits > 0 -> authHits * 38.0 * authorWeight
                else -> 0.0
              }
            }
          }
        }
      if (authorHitScore > 0.0) {
        lexicalScore += authorHitScore
        when {
          isAuthorSearch && authorHitScore >= 125.0 -> promoteTier(RelevanceMatchTier.STRONG_COURSE_OR_TITLE)
          authorHitScore >= 125.0 -> promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
          else -> promoteTier(RelevanceMatchTier.BROADER_RELATED)
        }
        addReason("Author match")
      }

      // Publisher match
      if (normPublisher.isNotEmpty()) {
        val isPublisherSearch = prep.isPublisherSearch
        val pubWeight = prep.pubWeight
        val pubMatched =
          normPublisher == normOrig ||
            normPublisher == normEff ||
            SearchTextNormalizer.containsWordOrPhrasePrecomputed(
              normPublisher,
              paddedPublisherWords,
              publisherWords,
              prep.effPhrase.raw,
              prep.effPhrase.padded,
              prep.effPhrase.isSingleArabicWord,
            ) ||
            (distinctive.isNotEmpty() && distinctive.all { SearchTextNormalizer.containsWordInSet(publisherWords, normPublisher, it) })
        if (pubMatched) {
          lexicalScore += 90.0 * pubWeight
          if (isPublisherSearch) promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
          else promoteTier(RelevanceMatchTier.BROADER_RELATED)
          addReason("Publisher match")
        }
      }

      // 6. Description / keyword match
      if (normDesc.isNotEmpty() && distinctive.isNotEmpty()) {
        var descDistinctiveHits = 0
        for (i in 0 until distinctive.size) {
          if (SearchTextNormalizer.containsWordInSet(descWords, normDesc, distinctive[i])) {
            descDistinctiveHits++
          }
        }
        if (descDistinctiveHits > 0) {
          lexicalScore += min(descDistinctiveHits * 24.0, 80.0)
          promoteTier(RelevanceMatchTier.BROADER_RELATED)
        }
      }

      // 8. Combined cross-field coverage check for multi-word queries (zero HashSet union or string concat)
      if (distinctive.size >= 2 && lexicalScore >= 120.0) {
        var coveredAcrossFields = 0
        for (i in 0 until distinctive.size) {
          val term = distinctive[i]
          val inAny =
            SearchTextNormalizer.containsWordInSet(titleWords, normFullTitle, term) ||
              (authorWords.isNotEmpty() && SearchTextNormalizer.containsWordInSet(authorWords, normAuthor, term)) ||
              (subjectWords.isNotEmpty() && SearchTextNormalizer.containsWordInSet(subjectWords, normSubjects, term)) ||
              (publisherWords.isNotEmpty() && SearchTextNormalizer.containsWordInSet(publisherWords, normPublisher, term))
          if (inAny) coveredAcrossFields++ else break
        }
        if (coveredAcrossFields == distinctive.size) {
          lexicalScore += 45.0
          promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
        }
      }

      // 9. Course level alignment (e.g., "Algebra 1" vs "Algebra 2" or "Volume 2")
      val bookLevels = idx.bookLevels
      val wantedLevel = prep.wantedLevel
      if (wantedLevel != null && lexicalScore > 0.0) {
        val hasWantedLevel =
          wantedLevel in bookLevels ||
            (
              wantedLevel == "1" && (
                "introductory" in titleWords ||
                  "elementary" in titleWords ||
                  "beginning" in titleWords ||
                  "prealgebra" in titleWords ||
                  "fundamentals" in titleWords ||
                  "للمبتدئين" in titleWords ||
                  "مبادئ" in titleWords
                )
              )
        val hasConflictingLevel =
          bookLevels.isNotEmpty() && wantedLevel !in bookLevels
        when {
          hasWantedLevel -> {
            lexicalScore += if (bestTier == RelevanceMatchTier.BROADER_RELATED) 15.0 else 45.0
          }
          hasConflictingLevel -> {
            lexicalScore -= 55.0
            if (bestTier != RelevanceMatchTier.IRRELEVANT) {
              bestTier = RelevanceMatchTier.BROADER_RELATED
            }
          }
        }
      }

      // 9b. Distinguish Algebra 1 from specialized Linear/Abstract Algebra unless explicitly queried or L1-tagged
      if (prep.queryWantsBasicAlgebra) {
        val isSpecializedAlgebra =
          SearchTextNormalizer.containsWordOrPhrasePrecomputed(
            normFullTitle, paddedFullTitleWords, titleWords, "linear algebra", " linear algebra ", false,
          ) ||
            SearchTextNormalizer.containsWordOrPhrasePrecomputed(
              normFullTitle, paddedFullTitleWords, titleWords, "algebre lineaire", " algebre lineaire ", false,
            ) ||
            SearchTextNormalizer.containsWordOrPhrasePrecomputed(
              normFullTitle, paddedFullTitleWords, titleWords, "abstract algebra", " abstract algebra ", false,
            )
        if (isSpecializedAlgebra && "1" !in bookLevels) {
          lexicalScore -= 85.0
          if (bestTier == RelevanceMatchTier.EXACT_TITLE_OR_ISBN || bestTier == RelevanceMatchTier.STRONG_COURSE_OR_TITLE) {
            bestTier = RelevanceMatchTier.BROADER_RELATED
          }
        }
      }

      // 9c. Language alignment for exact/strong matches
      val wantedLang = prep.wantedLang
      if (wantedLang != null &&
        book.language.lowercase().take(2) == wantedLang &&
        bestTier != RelevanceMatchTier.IRRELEVANT &&
        bestTier != RelevanceMatchTier.BROADER_RELATED &&
        lexicalScore >= 120.0
      ) {
        lexicalScore += 40.0
      }

      // 10. Conflicting domain guardrail
      if (prep.conflictSpecs.isNotEmpty() &&
        bestTier != RelevanceMatchTier.EXACT_TITLE_OR_ISBN &&
        !matchedCanonicalTitle
      ) {
        val hasConflict =
          prep.conflictSpecs.any { spec ->
            spec.raw in titleWords ||
              spec.raw in subjectWords ||
              SearchTextNormalizer.containsWordOrPhrasePrecomputed(
                normFullTitle, paddedFullTitleWords, titleWords, spec.raw, spec.padded, spec.isSingleArabicWord,
              ) ||
              SearchTextNormalizer.containsWordOrPhrasePrecomputed(
                normSubjects, paddedSubjectsWords, subjectWords, spec.raw, spec.padded, spec.isSingleArabicWord,
              )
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
    if (prep.normAuthorFilter.isNotEmpty() && idx.normAuthor.contains(prep.normAuthorFilter)) {
      lexicalScore += 80.0
      promoteTier(RelevanceMatchTier.EXACT_SUBJECT_OR_AUTHOR)
    }
    if (prep.normCategoryFilter.isNotEmpty() &&
      (
        idx.normSubjects.contains(prep.normCategoryFilter) ||
          idx.normTitle.contains(prep.normCategoryFilter) ||
          (prep.normCategoryFilter.contains(' ') && "${idx.normSubjects} ${idx.normTitle}".contains(prep.normCategoryFilter))
        )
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

    val metadataTieBreaker = computeBoundedMetadataScore(book, query, understanding, signals)
    val totalScore = lexicalScore + metadataTieBreaker

    return RankedBookEvaluation(
      book = book,
      score = totalScore,
      tier = bestTier,
      lexicalScore = lexicalScore,
      matchedReasons = reasons ?: emptyList(),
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

  fun sortSubsetByOption(
    subset: List<BookItem>,
    sortOption: SortOption,
    evaluations: Map<String, RankedBookEvaluation> = emptyMap(),
  ): List<BookItem> {
    if (subset.size <= 1 || sortOption == SortOption.RELEVANCE) return subset
    fun relScore(book: BookItem): Double = evaluations[book.id]?.score ?: 0.0

    return when (sortOption) {
      SortOption.RELEVANCE -> subset
      SortOption.MOST_LIKED ->
        subset.sortedWith(
          compareByDescending<BookItem> { (it.likesCount ?: 0) > 0 }
            .thenByDescending { it.likesCount ?: -1 }
            .thenByDescending { relScore(it) }
            .thenByDescending { it.comparablePopularityScore() },
        )
      SortOption.MOST_VIEWED ->
        subset.sortedWith(
          compareByDescending<BookItem> { (it.viewsCount ?: 0) > 0 }
            .thenByDescending { it.viewsCount ?: -1 }
            .thenByDescending { relScore(it) }
            .thenByDescending { it.comparablePopularityScore() },
        )
      SortOption.MOST_DOWNLOADED ->
        subset.sortedWith(
          compareByDescending<BookItem> { (it.downloadCount ?: 0) > 0 }
            .thenByDescending { it.downloadCount ?: -1 }
            .thenByDescending { relScore(it) }
            .thenByDescending { it.comparablePopularityScore() },
        )
      SortOption.HIGHEST_RATED ->
        subset.sortedWith(
          compareByDescending<BookItem> { (it.averageRating ?: 0.0) > 0.0 }
            .thenByDescending { it.weightedRatingScore() }
            .thenByDescending { it.ratingsCount ?: 0 }
            .thenByDescending { relScore(it) }
            .thenByDescending { it.comparablePopularityScore() },
        )
      SortOption.MOST_CITED ->
        subset.sortedWith(
          compareByDescending<BookItem> { (it.citationsOrReadsCount ?: 0) > 0 }
            .thenByDescending { it.citationsOrReadsCount ?: -1 }
            .thenByDescending { relScore(it) }
            .thenByDescending { it.comparablePopularityScore() },
        )
      SortOption.POPULARITY ->
        subset.sortedWith(
          compareByDescending<BookItem> { it.hasAnyPopularityMetric }
            .thenByDescending { it.comparablePopularityScore() }
            .thenByDescending { relScore(it) },
        )
      SortOption.TITLE_ASC -> {
        val normTitleById = HashMap<String, String>(subset.size)
        for (book in subset) {
          normTitleById[book.id] = getOrBuildNormalizedIndex(book).normTitle
        }
        subset.sortedWith(
          compareBy<BookItem> { normTitleById[it.id].orEmpty() }
            .thenByDescending { relScore(it) },
        )
      }
      SortOption.AUTHOR_ASC -> {
        val normAuthorById = HashMap<String, String>(subset.size)
        for (book in subset) {
          normAuthorById[book.id] = SearchTextNormalizer.normalize(book.primaryAuthor)
        }
        subset.sortedWith(
          compareBy<BookItem> { normAuthorById[it.id].orEmpty() }
            .thenByDescending { relScore(it) },
        )
      }
      SortOption.DATE_DESC ->
        subset.sortedWith(
          compareByDescending<BookItem> { it.publishedYearInt != null }
            .thenByDescending { it.publishedYearInt ?: Int.MIN_VALUE }
            .thenByDescending { it.publishedDate.orEmpty() }
            .thenByDescending { relScore(it) },
        )
      SortOption.DATE_ASC ->
        subset.sortedWith(
          compareByDescending<BookItem> { it.publishedYearInt != null }
            .thenBy<BookItem> { it.publishedYearInt ?: Int.MAX_VALUE }
            .thenByDescending { relScore(it) },
        )
    }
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
    val popScore = book.comparablePopularityScore()
    if (popScore > 0.0) {
      meta += popScore * 14.0
    }
    return min(meta, 36.0)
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
