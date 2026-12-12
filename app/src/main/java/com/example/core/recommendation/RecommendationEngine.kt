package com.example.core.recommendation

import com.example.core.model.BookItem
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.BookViewSignal
import com.example.data.local.CategoryExploreSignal
import com.example.data.local.DismissedRecommendationEntity
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FavoriteBookEntity
import com.example.data.local.ReadingQueueEntity
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.ReadingStatus
import com.example.data.local.RecentSearchEntity
import com.example.data.repository.toBookItem
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow

enum class RecommendationReasonType {
  BECAUSE_YOU_READ,
  INTEREST_MATCH,
  AUTHOR_AFFINITY,
  SEARCH_INTENT,
  POPULAR_IN_INTEREST,
  DISCOVERY_GEM,
  LANGUAGE_PICK,
  POPULAR_PICK,
}

data class RecommendedBookEntry(
  val book: BookItem,
  val matchScore: Int,
  val reason: String,
  val reasonType: RecommendationReasonType = RecommendationReasonType.INTEREST_MATCH,
  val anchorBookTitle: String? = null,
  val matchedTopic: String? = null,
  val rawRelevanceScore: Double = matchScore.toDouble(),
  val noveltyBonus: Double = 0.0,
)

enum class DynamicHomeShelfType(val id: String) {
  FOR_YOU("for_you"),
  BECAUSE_YOU_READ("because_you_read"),
  POPULAR_IN_INTERESTS("popular_in_interests"),
  DISCOVER_SOMETHING_NEW("discover_something_new"),
}

data class DynamicHomeShelf(
  val type: DynamicHomeShelfType,
  val entries: List<RecommendedBookEntry>,
  val anchorTitle: String? = null,
  val focusTopic: String? = null,
)

data class HomeDiscoveryBundle(
  val recommendedEntries: List<RecommendedBookEntry> = emptyList(),
  val shelves: List<DynamicHomeShelf> = emptyList(),
  val topInterestLabel: String? = null,
  val anchorTitle: String? = null,
)

data class UserTasteProfile(
  val favoriteSubjects: Set<String> = emptySet(),
  val favoriteAuthors: Set<String> = emptySet(),
  val preferredLanguage: String = "en",
  val completedTitles: Set<String> = emptySet(),
  val ownedBookIds: Set<String> = emptySet(),
  val recentKeywords: List<String> = emptyList(),
  val dismissedIds: Set<String> = emptySet(),
  val subjectWeights: Map<String, Double> = emptyMap(),
  val authorWeights: Map<String, Double> = emptyMap(),
  val categoryWeights: Map<HomeCategoryId, Double> = emptyMap(),
  val keywordWeights: Map<String, Double> = emptyMap(),
  val languageWeights: Map<String, Double> = emptyMap(),
  val dismissedSubjectPenalties: Map<String, Double> = emptyMap(),
  val dismissedAuthorPenalties: Map<String, Double> = emptyMap(),
  val dismissedWorkKeys: Set<String> = emptySet(),
  val anchorBooks: List<BookItem> = emptyList(),
  val recentlyShownKeys: Set<String> = emptySet(),
  val sessionSeed: Long = 0L,
  val hasBehavioralHistory: Boolean = false,
) {
  companion object {
    private const val MILLIS_PER_DAY = 86_400_000.0
    private val NON_CONTENT_TOKENS =
      setOf(
        "the", "and", "for", "with", "from", "into", "about", "book", "books", "edition",
        "volume", "vol", "part", "guide", "introduction", "intro", "les", "des", "une",
        "pour", "avec", "dans", "livre", "كتاب", "في", "من", "على", "عن", "إلى",
      )

    fun decayFactor(
      timestampMs: Long,
      nowMs: Long,
      halfLifeDays: Double,
      floor: Double = 0.08,
    ): Double {
      if (timestampMs <= 0L) return 0.65
      val ageDays = ((nowMs - timestampMs).coerceAtLeast(0L)).toDouble() / MILLIS_PER_DAY
      return maxOf(floor, 0.5.pow(ageDays / halfLifeDays))
    }

    fun fromLocalData(
      downloaded: List<DownloadedBookEntity>,
      favorites: List<FavoriteBookEntity>,
      queue: List<ReadingQueueEntity>,
      recentSearches: List<RecentSearchEntity>,
      preferredCategories: Set<String>,
      appLanguageCode: String,
      dismissedIds: Set<String>,
      readingSessions: List<ReadingSessionEntity> = emptyList(),
      bookViews: List<BookViewSignal> = emptyList(),
      exploredCategories: List<CategoryExploreSignal> = emptyList(),
      dismissedEntries: List<DismissedRecommendationEntity> = emptyList(),
      knownBooksById: Map<String, BookItem> = emptyMap(),
      sessionSeed: Long = 0L,
      recentlyShownKeys: Set<String> = emptySet(),
      nowMs: Long = System.currentTimeMillis(),
    ): UserTasteProfile {
      val subjectWeights = LinkedHashMap<String, Double>()
      val authorWeights = LinkedHashMap<String, Double>()
      val categoryWeights = LinkedHashMap<HomeCategoryId, Double>()
      val keywordWeights = LinkedHashMap<String, Double>()
      val languageWeights = LinkedHashMap<String, Double>()
      val dismissedSubjectPenalties = LinkedHashMap<String, Double>()
      val dismissedAuthorPenalties = LinkedHashMap<String, Double>()
      val dismissedWorkKeys = LinkedHashSet<String>()

      val langBase = appLanguageCode.lowercase().take(2).ifBlank { "en" }
      languageWeights[langBase] = 1.6

      fun addSubject(raw: String, weight: Double) {
        val norm = SearchTextNormalizer.normalize(raw)
        if (norm.length < 3) return
        subjectWeights[norm] = (subjectWeights[norm] ?: 0.0) + weight
        HomeCategoryId.topicFilterable.forEach { cat ->
          val catNorm = SearchTextNormalizer.normalize(cat.queryTerm)
          if (catNorm.contains(norm) || norm.contains(catNorm)) {
            categoryWeights[cat] = (categoryWeights[cat] ?: 0.0) + weight * 0.75
          }
        }
      }

      fun addAuthor(raw: String, weight: Double) {
        val norm = SearchTextNormalizer.normalize(raw)
        if (norm.length < 3 || norm == "unknown author" || norm == "author") return
        authorWeights[norm] = (authorWeights[norm] ?: 0.0) + weight
      }

      fun addKeywords(text: String, weight: Double) {
        SearchTextNormalizer.tokenize(text)
          .asSequence()
          .filter { it.length >= 4 && it !in NON_CONTENT_TOKENS }
          .take(6)
          .forEach { tok ->
            keywordWeights[tok] = (keywordWeights[tok] ?: 0.0) + weight
          }
      }

      fun addLanguage(rawLang: String, weight: Double) {
        val code = rawLang.lowercase().take(2)
        if (code.length == 2) {
          languageWeights[code] = (languageWeights[code] ?: 0.0) + weight
        }
      }

      fun addClassifiedCategories(book: BookItem, weight: Double) {
        HomeCategoryClassifier.classifyTopics(book).forEach { cat ->
          categoryWeights[cat] = (categoryWeights[cat] ?: 0.0) + weight
        }
      }

      // 1. User's explicit preferred categories
      preferredCategories.forEach { catRaw ->
        addSubject(catRaw, 3.0)
        addKeywords(catRaw, 1.4)
      }

      val anchorScored = LinkedHashMap<String, Pair<BookItem, Double>>()
      fun considerAnchor(book: BookItem, anchorScore: Double) {
        if (book.id in dismissedIds) return
        val wKey = RecommendationEngine.canonicalWorkKey(book)
        val existing = anchorScored[wKey]
        if (existing == null || anchorScore > existing.second) {
          anchorScored[wKey] = book to maxOf(existing?.second ?: 0.0, anchorScore)
        }
      }

      // 2. Explicit Favorites (high signal weight: 5.0 with gentle 45-day half-life)
      val favoriteBookIds = HashSet<String>(favorites.size)
      favorites.forEach { fav ->
        favoriteBookIds += fav.bookId
        val decay = decayFactor(fav.addedAt, nowMs, halfLifeDays = 45.0, floor = 0.25)
        val w = 5.0 * decay
        fav.authors.split(",").forEach { addAuthor(it, w) }
        addKeywords(fav.title, w * 0.65)
        addLanguage(fav.language, w * 0.45)
        val known = knownBooksById[fav.bookId]
        val bookForCls =
          known
            ?: BookItem(
              id = fav.bookId,
              providerId = fav.providerId,
              providerName = fav.providerName,
              tier = com.example.core.model.ProviderTier.FREE,
              title = fav.title,
              authors = fav.authors.split(",").map { it.trim() }.filter { it.isNotBlank() },
              language = fav.language,
            )
        bookForCls.subjects.forEach { addSubject(it, w) }
        addClassifiedCategories(bookForCls, w)
        considerAnchor(bookForCls, 5.5 * decay)
      }

      // 3. Reading sessions aggregated by bookId (duration + pages read)
      val sessionsByBookId = readingSessions.groupBy { it.bookId }
      val sessionDurationBonusByBookId = HashMap<String, Double>(sessionsByBookId.size)
      sessionsByBookId.forEach { (bookId, list) ->
        val latestAt = list.maxOfOrNull { it.startedAt } ?: 0L
        val totalSec = list.sumOf { it.durationSeconds.coerceAtLeast(0) }
        val totalPages = list.sumOf { it.pagesOrChaptersRead.coerceAtLeast(0) }
        val decay = decayFactor(latestAt, nowMs, halfLifeDays = 21.0, floor = 0.10)
        val rawSessionWeight =
          minOf(3.8, (totalSec / 300.0) * 1.4 + totalPages * 0.18) * decay
        if (rawSessionWeight > 0.05) {
          sessionDurationBonusByBookId[bookId] = rawSessionWeight
          val known = knownBooksById[bookId]
          if (known != null) {
            known.subjects.forEach { addSubject(it, rawSessionWeight) }
            known.authors.forEach { addAuthor(it, rawSessionWeight) }
            addKeywords(known.title, rawSessionWeight * 0.5)
            addClassifiedCategories(known, rawSessionWeight)
            addLanguage(known.language, rawSessionWeight * 0.4)
            considerAnchor(known, 4.2 * decay + rawSessionWeight * 0.6)
          } else {
            val sample = list.first()
            addAuthor(sample.author, rawSessionWeight)
            addKeywords(sample.bookTitle, rawSessionWeight * 0.6)
          }
        }
      }

      // 4. Downloaded & Read / Completed books
      downloaded.forEach { dl ->
        val isCompleted = dl.statusEnum == ReadingStatus.FINISHED || dl.progressPercent >= 0.95f
        val ts = maxOf(dl.lastReadAt, dl.downloadedAt)
        val halfLife = if (isCompleted) 45.0 else 30.0
        val floor = if (isCompleted) 0.22 else 0.12
        val decay = decayFactor(ts, nowMs, halfLifeDays = halfLife, floor = floor)
        val baseWeight =
          when {
            isCompleted -> 4.8
            dl.progressPercent > 0f || dl.lastReadAt > 0L -> 2.6 + (dl.progressPercent.coerceIn(0f, 1f) * 2.2)
            else -> 2.3
          }
        val favBoost = if (dl.isFavorite && dl.bookId !in favoriteBookIds) 2.2 else 0.0
        val w = (baseWeight + favBoost) * decay
        dl.subjects.split("|").forEach { addSubject(it, w) }
        if (!dl.isImported) {
          dl.authors.split(",").forEach { addAuthor(it, w) }
        }
        addKeywords(dl.title, w * 0.55)
        addLanguage(dl.language, w * 0.4)
        val bookItem = dl.toBookItem()
        addClassifiedCategories(bookItem, w)
        val sessionBonus = sessionDurationBonusByBookId[dl.bookId] ?: 0.0
        if (isCompleted || dl.progressPercent >= 0.15f || dl.isFavorite || sessionBonus > 0.5) {
          considerAnchor(
            bookItem,
            (if (isCompleted) 5.2 else 3.4 + dl.progressPercent * 1.8) * decay + sessionBonus,
          )
        }
      }

      // 5. Reading Queue
      queue.forEach { q ->
        val decay = decayFactor(q.addedAt, nowMs, halfLifeDays = 30.0, floor = 0.12)
        val w = 2.0 * decay
        q.authors.split(",").forEach { addAuthor(it, w) }
        addKeywords(q.title, w * 0.55)
        knownBooksById[q.bookId]?.let { known ->
          known.subjects.forEach { addSubject(it, w) }
          addClassifiedCategories(known, w)
        }
      }

      // 6. Recent searches (explicit intent signal)
      recentSearches.forEach { rs ->
        val decay = decayFactor(rs.searchedAt, nowMs, halfLifeDays = 14.0, floor = 0.08)
        val w = 1.8 * decay
        val norm = SearchTextNormalizer.normalize(rs.query)
        if (norm.length >= 3) {
          addSubject(norm, w * 0.85)
          addKeywords(rs.query, w)
        }
      }

      // 7. Repeatedly explored categories
      exploredCategories.forEach { sig ->
        val decay = decayFactor(sig.lastExploredAt, nowMs, halfLifeDays = 21.0, floor = 0.08)
        val w = minOf(2.8, 0.75 + 0.65 * ln(1.0 + sig.count)) * decay
        val matchedCat = HomeCategoryId.entries.firstOrNull { it.name.equals(sig.categoryId, ignoreCase = true) }
        if (matchedCat != null && matchedCat.isTopicFilterable) {
          categoryWeights[matchedCat] = (categoryWeights[matchedCat] ?: 0.0) + w
          if (matchedCat.queryTerm.isNotBlank()) {
            addSubject(matchedCat.queryTerm, w * 0.75)
          }
        } else {
          addSubject(sig.categoryId, w * 0.8)
        }
      }

      // 8. Book opens / views (deliberately light for 1 click so clicks never override favorites/reading!)
      bookViews.forEach { view ->
        val decay = decayFactor(view.lastOpenedAt, nowMs, halfLifeDays = 10.0, floor = 0.05)
        val clickMultiplier =
          if (view.openCount <= 1) 1.0
          else minOf(2.6, 1.0 + 0.55 * ln(view.openCount.toDouble()))
        val w = 0.55 * clickMultiplier * decay
        view.subjects.split("|").forEach { addSubject(it, w) }
        view.authors.split(",").forEach { addAuthor(it, w * 0.85) }
        addKeywords(view.title, w * 0.5)
        addLanguage(view.language, w * 0.25)
        knownBooksById[view.bookId]?.let { addClassifiedCategories(it, w) }
      }

      // 9. Dismissed / "Not interested" books (negative damping + hard work exclusion)
      val dismissedAtMap = dismissedEntries.associate { it.bookId to it.dismissedAt }
      val allDismissedIds = dismissedIds + dismissedAtMap.keys
      allDismissedIds.forEach { bookId ->
        val known = knownBooksById[bookId]
        if (known != null) {
          dismissedWorkKeys += RecommendationEngine.canonicalWorkKey(known)
          val decay = decayFactor(dismissedAtMap[bookId] ?: nowMs, nowMs, halfLifeDays = 30.0, floor = 0.15)
          known.subjects.forEach { raw ->
            val norm = SearchTextNormalizer.normalize(raw)
            if (norm.length >= 3) {
              dismissedSubjectPenalties[norm] = (dismissedSubjectPenalties[norm] ?: 0.0) + (1.4 * decay)
            }
          }
          known.authors.forEach { raw ->
            val norm = SearchTextNormalizer.normalize(raw)
            if (norm.length >= 3 && norm != "unknown author") {
              dismissedAuthorPenalties[norm] = (dismissedAuthorPenalties[norm] ?: 0.0) + (1.8 * decay)
            }
          }
        }
      }

      val completed =
        downloaded
          .filter { it.statusEnum == ReadingStatus.FINISHED || it.progressPercent >= 0.95f }
          .map { SearchTextNormalizer.normalize(it.title) }
          .toSet()

      val owned = (downloaded.map { it.bookId } + queue.map { it.bookId }).toSet()
      val sortedSubjects = subjectWeights.entries.sortedByDescending { it.value }.map { it.key }
      val sortedAuthors = authorWeights.entries.sortedByDescending { it.value }.map { it.key }
      val sortedKeywords = keywordWeights.entries.sortedByDescending { it.value }.map { it.key }.take(24)

      val hasBehavior =
        downloaded.isNotEmpty() ||
          favorites.isNotEmpty() ||
          queue.isNotEmpty() ||
          recentSearches.isNotEmpty() ||
          preferredCategories.isNotEmpty() ||
          readingSessions.isNotEmpty() ||
          bookViews.isNotEmpty() ||
          exploredCategories.isNotEmpty()

      val orderedAnchors =
        anchorScored.values
          .sortedByDescending { it.second }
          .map { it.first }
          .take(4)

      return UserTasteProfile(
        favoriteSubjects = sortedSubjects.toCollection(LinkedHashSet()),
        favoriteAuthors = sortedAuthors.toCollection(LinkedHashSet()),
        preferredLanguage = appLanguageCode,
        completedTitles = completed,
        ownedBookIds = owned,
        recentKeywords = sortedKeywords,
        dismissedIds = allDismissedIds,
        subjectWeights = subjectWeights,
        authorWeights = authorWeights,
        categoryWeights = categoryWeights,
        keywordWeights = keywordWeights,
        languageWeights = languageWeights,
        dismissedSubjectPenalties = dismissedSubjectPenalties,
        dismissedAuthorPenalties = dismissedAuthorPenalties,
        dismissedWorkKeys = dismissedWorkKeys,
        anchorBooks = orderedAnchors,
        recentlyShownKeys = recentlyShownKeys,
        sessionSeed = sessionSeed,
        hasBehavioralHistory = hasBehavior,
      )
    }
  }
}

/**
 * YouTube-inspired local on-device recommendation & book-discovery engine.
 * - Multi-signal weighted taste modeling with exponential time decay
 * - Controlled deterministic session rotation (no random shuffling within the same session)
 * - Work/edition deduplication + author/category diversity caps
 * - Balance between familiar favorites and lesser-known long-tail discoveries
 */
object RecommendationEngine {

  private val EDITION_PAREN_REGEX =
    Regex(
      """\s*[\(\[](?:[^)\]]*\b(?:edition|ed\.?|annotated|illustrated|unabridged|reprint|revised|abridged|translation|translated|classic|pdf|epub|txt|html|mobi|ebook)\b[^)\]]*)[\)\]]""",
      RegexOption.IGNORE_CASE,
    )
  private val EDITION_SUFFIX_REGEX =
    Regex(
      """\s*[:\-–]\s*(?:\d+(?:st|nd|rd|th)\s+)?(?:revised\s+|annotated\s+|illustrated\s+)?edition\b.*$""",
      RegexOption.IGNORE_CASE,
    )

  private data class WorkKeyCacheInput(
    val title: String,
    val primaryAuthor: String,
    val isbn: String?,
  )

  private val canonicalWorkKeyCache: MutableMap<WorkKeyCacheInput, String> =
    java.util.Collections.synchronizedMap(
      object : java.util.LinkedHashMap<WorkKeyCacheInput, String>(1024, 0.75f, true) {
        override fun removeEldestEntry(
          eldest: MutableMap.MutableEntry<WorkKeyCacheInput, String>,
        ): Boolean = size > 1024
      },
    )

  fun clearCaches() {
    canonicalWorkKeyCache.clear()
  }

  /**
   * Produces a canonical work key that collapses different editions of the same book
   * (e.g., "The Republic" and "The Republic (2nd Edition)") while distinguishing separate works.
   */
  fun canonicalWorkKey(book: BookItem): String {
    val rawPrimaryAuthor = book.primaryAuthor
    val isbn = book.isbn13 ?: book.isbn10
    val cacheKey = WorkKeyCacheInput(book.title, rawPrimaryAuthor, isbn)
    canonicalWorkKeyCache[cacheKey]?.let { return it }

    var baseTitle = EDITION_PAREN_REGEX.replace(book.title, " ")
    baseTitle = EDITION_SUFFIX_REGEX.replace(baseTitle, " ").trim()
    val normTitle = BookItem.normalizeForDedup(baseTitle).ifBlank { BookItem.normalizeForDedup(book.title) }
    val normAuthor =
      if (rawPrimaryAuthor.equals("Unknown Author", ignoreCase = true) || rawPrimaryAuthor.isBlank()) {
        if (!isbn.isNullOrBlank()) "isbn_${isbn.filter { it.isDigit() }}" else "unknown"
      } else {
        val parts = SearchTextNormalizer.tokenize(rawPrimaryAuthor)
        val surnameOrLast = parts.lastOrNull()?.take(18) ?: BookItem.normalizeForDedup(rawPrimaryAuthor).take(24)
        surnameOrLast
      }
    val key = "work:$normTitle|$normAuthor"
    canonicalWorkKeyCache[cacheKey] = key
    return key
  }

  private fun deterministicRotationOffset(key: String, sessionSeed: Long): Double {
    if (sessionSeed <= 0L) return 0.0
    var h = 1125899906842597L xor sessionSeed
    for (i in 0 until key.length) {
      h = (h * 31L) + key[i].code
    }
    h = h xor (h ushr 17)
    val bucket = ((h and 0x7fffffffL) % 101L).toDouble() / 100.0 // 0.0..1.0
    return (bucket * 7.0) - 3.5 // -3.5..+3.5 deterministic per-session offset
  }

  private fun matchWeightForSubject(
    normSubject: String,
    profile: UserTasteProfile,
  ): Double {
    if (normSubject.isBlank()) return 0.0
    profile.subjectWeights[normSubject]?.let { return it }
    var best = 0.0
    if (profile.subjectWeights.isNotEmpty()) {
      for ((pref, weight) in profile.subjectWeights) {
        if (normSubject.contains(pref) || pref.contains(normSubject)) {
          if (weight > best) best = weight
        }
      }
    } else if (profile.favoriteSubjects.any { normSubject.contains(it) || it.contains(normSubject) }) {
      best = 3.0
    }
    return best
  }

  private fun matchWeightForAuthor(
    normAuthor: String,
    profile: UserTasteProfile,
  ): Double {
    if (normAuthor.length < 3) return 0.0
    profile.authorWeights[normAuthor]?.let { return it }
    var best = 0.0
    if (profile.authorWeights.isNotEmpty()) {
      for ((fav, weight) in profile.authorWeights) {
        if (normAuthor.contains(fav) || fav.contains(normAuthor)) {
          if (weight > best) best = weight
        }
      }
    } else if (profile.favoriteAuthors.any { normAuthor.contains(it) || it.contains(normAuthor) }) {
      best = 3.2
    }
    return best
  }

  private data class InternalScoredEntry(
    val entry: RecommendedBookEntry,
    val dismissPenalty: Double,
  )

  fun scoreRecommendation(
    book: BookItem,
    profile: UserTasteProfile,
  ): RecommendedBookEntry = scoreRecommendationInternal(book, profile).entry

  private fun scoreRecommendationInternal(
    book: BookItem,
    profile: UserTasteProfile,
  ): InternalScoredEntry {
    var raw = 48.0
    var primaryReasonType = RecommendationReasonType.POPULAR_PICK
    var matchedTopicLabel: String? = null
    val reasons = mutableListOf<String>()

    val bookSubjects = book.subjects.map { SearchTextNormalizer.normalize(it) }
    var bestSubjectIdx = -1
    var bestSubjectWeight = 0.0
    bookSubjects.forEachIndexed { idx, norm ->
      val w = matchWeightForSubject(norm, profile)
      if (w > bestSubjectWeight) {
        bestSubjectWeight = w
        bestSubjectIdx = idx
      }
    }

    val classification = HomeCategoryClassifier.classifyBook(book)
    val bestCatMatch =
      classification.matchedTopics
        .mapNotNull { cat -> profile.categoryWeights[cat]?.let { cat to it } }
        .maxByOrNull { it.second }

    val subjectSignal = maxOf(bestSubjectWeight, bestCatMatch?.second ?: 0.0)
    if (subjectSignal > 0.0) {
      val boost = minOf(32.0, minOf(subjectSignal, 1.0) * 8.0 + subjectSignal * 3.0)
      raw += boost
      val topicText =
        if (bestSubjectIdx >= 0) book.subjects[bestSubjectIdx]
        else bestCatMatch?.first?.queryTerm ?: "your interests"
      matchedTopicLabel = topicText
      reasons += "Matches your interest in $topicText"
      primaryReasonType = RecommendationReasonType.INTEREST_MATCH
    }

    var bestAuthorName: String? = null
    var bestAuthorWeight = 0.0
    book.authors.forEach { original ->
      val norm = SearchTextNormalizer.normalize(original)
      val w = matchWeightForAuthor(norm, profile)
      if (w > bestAuthorWeight) {
        bestAuthorWeight = w
        bestAuthorName = original
      }
    }
    if (bestAuthorName != null && bestAuthorWeight > 0.0) {
      raw += minOf(26.0, minOf(bestAuthorWeight, 1.0) * 7.0 + bestAuthorWeight * 2.6)
      reasons += "By $bestAuthorName, an author you read"
      if (bestAuthorWeight > bestSubjectWeight) {
        primaryReasonType = RecommendationReasonType.AUTHOR_AFFINITY
        matchedTopicLabel = bestAuthorName
      }
    }

    val normTitle = SearchTextNormalizer.normalize(book.title)
    val normDesc = book.description?.let { SearchTextNormalizer.normalize(it.take(280)) }.orEmpty()
    val matchingKeyword =
      if (profile.keywordWeights.isNotEmpty()) {
        profile.keywordWeights.entries
          .asSequence()
          .filter { (kw, _) -> normTitle.contains(kw) || bookSubjects.any { it.contains(kw) } || normDesc.contains(kw) }
          .maxByOrNull { it.value }
      } else {
        profile.recentKeywords
          .firstOrNull { kw -> normTitle.contains(kw) || bookSubjects.any { it.contains(kw) } }
          ?.let { java.util.AbstractMap.SimpleEntry(it, 1.5) }
      }
    if (matchingKeyword != null) {
      val kwW = matchingKeyword.value
      raw += minOf(16.0, minOf(kwW, 1.0) * 5.0 + kwW * 2.4)
      reasons += "Connected to your recent searches"
      if (subjectSignal <= 0.0 && bestAuthorWeight <= 0.0) {
        primaryReasonType = RecommendationReasonType.SEARCH_INTENT
        matchedTopicLabel = matchingKeyword.key
      }
    }

    // Language affinity
    val bookLangCode = book.language.lowercase().take(2)
    val langWeight = profile.languageWeights[bookLangCode]
      ?: if (book.language.lowercase().startsWith(profile.preferredLanguage.lowercase())) 1.5 else 0.0
    if (langWeight > 0.0) {
      raw += minOf(9.0, 4.5 + langWeight * 1.2)
      if (reasons.isEmpty()) {
        reasons += "In your preferred reading language"
        primaryReasonType = RecommendationReasonType.LANGUAGE_PICK
      }
    }

    // Negative affinity penalty from previously dismissed ("Not interested") subjects/authors
    var dismissPenalty = 0.0
    for (normSubj in bookSubjects) {
      dismissPenalty += (profile.dismissedSubjectPenalties[normSubj] ?: 0.0) * 3.0
    }
    for (origAuth in book.authors) {
      val normAuth = SearchTextNormalizer.normalize(origAuth)
      dismissPenalty += (profile.dismissedAuthorPenalties[normAuth] ?: 0.0) * 3.5
    }
    val appliedDismissPenalty = minOf(28.0, dismissPenalty)
    raw -= appliedDismissPenalty

    // Metadata richness & availability
    if (book.hasDownloadableFile) {
      raw += 5.0
      if (reasons.size < 2) reasons += "Downloadable for offline reading"
    }
    if (!book.description.isNullOrBlank()) raw += 3.0
    if (!book.coverUrl.isNullOrBlank()) raw += 2.5

    // Balanced Popularity + Long-Tail Discovery (so mega-popular titles don't crowd out niche gems)
    val popScore = book.comparablePopularityScore()
    val hasTasteFit = subjectSignal > 0.0 || bestAuthorWeight > 0.0 || matchingKeyword != null
    val popularityBoost = popScore * 7.5
    val longTailNoveltyBoost = if (hasTasteFit && popScore < 0.25) 4.0 else 0.0
    raw += popularityBoost + longTailNoveltyBoost

    val workKey = canonicalWorkKey(book)
    val recentImpressionPenalty =
      if (book.id in profile.recentlyShownKeys ||
        book.dedupKey in profile.recentlyShownKeys ||
        workKey in profile.recentlyShownKeys
      ) {
        -7.0
      } else {
        0.0
      }
    val ownedPenalty = if (book.id in profile.ownedBookIds) -6.0 else 0.0
    val coverRankingBoost = if (!book.coverUrl.isNullOrBlank()) 8.0 else 0.0
    val rotationDelta = deterministicRotationOffset(workKey, profile.sessionSeed)
    val rankingScore = raw + recentImpressionPenalty + ownedPenalty + rotationDelta + coverRankingBoost

    val finalScore = raw.toInt().coerceIn(48, 97)
    val explanation =
      when {
        reasons.isNotEmpty() -> reasons.distinct().take(2).joinToString(" • ")
        book.isFree -> "Popular open-access pick on ${book.providerName}"
        else -> "Curated edition via ${book.providerName}"
      }

    val entry =
      RecommendedBookEntry(
        book = book,
        matchScore = finalScore,
        reason = explanation,
        reasonType = primaryReasonType,
        matchedTopic = matchedTopicLabel,
        rawRelevanceScore = rankingScore,
        noveltyBonus = longTailNoveltyBoost,
      )
    return InternalScoredEntry(entry = entry, dismissPenalty = appliedDismissPenalty)
  }

  /**
   * Ranks personalized recommendations with:
   * 1. Dismissed & edition collapse ([canonicalWorkKey])
   * 2. Controlled diversity caps across categories & authors
   * 3. Deterministic session-based rotation for freshness across Home opens
   */
  fun rankRecommendations(
    candidates: List<BookItem>,
    profile: UserTasteProfile,
    limit: Int = 12,
    excludedWorkKeys: Set<String> = emptySet(),
    maxPerCategory: Int = 2,
    maxPerAuthor: Int = 2,
  ): List<RecommendedBookEntry> {
    if (candidates.isEmpty() || limit <= 0) return emptyList()

    val bestByWork = LinkedHashMap<String, BookItem>(candidates.size)
    val seenBookIds = HashSet<String>(candidates.size)
    for (book in candidates) {
      if (book.id in profile.dismissedIds) continue
      val wKey = canonicalWorkKey(book)
      if (wKey in profile.dismissedWorkKeys || wKey in excludedWorkKeys) continue
      val prev = bestByWork[wKey]
      if (prev == null) {
        if (book.id !in seenBookIds) {
          bestByWork[wKey] = book
          seenBookIds.add(book.id)
        }
      } else if (isBetterEdition(book, prev) && (book.id == prev.id || book.id !in seenBookIds)) {
        seenBookIds.remove(prev.id)
        bestByWork[wKey] = book
        seenBookIds.add(book.id)
      }
    }

    val scored =
      bestByWork.values
        .map { scoreRecommendationInternal(it, profile) }
        .sortedByDescending { it.entry.rawRelevanceScore }

    // Partition out negatively-damped candidates so dismissed-author/subject items never leapfrog
    // healthy candidates via category diversity slots.
    val healthy = scored.filter { it.dismissPenalty < 4.0 }.map { it.entry }
    val penalized = scored.filter { it.dismissPenalty >= 4.0 }.map { it.entry }

    // Cold-start balanced round-robin when user has zero history
    val effectiveMaxCat = if (!profile.hasBehavioralHistory) maxOf(1, min(maxPerCategory, 2)) else maxPerCategory
    val effectiveMaxAuthor = if (!profile.hasBehavioralHistory) 1 else maxPerAuthor

    val selectedHealthy =
      applyDiversitySelect(
        scored = healthy,
        limit = limit,
        maxPerCategory = effectiveMaxCat,
        maxPerAuthor = effectiveMaxAuthor,
      )
    if (selectedHealthy.size >= limit || penalized.isEmpty()) {
      return selectedHealthy
    }
    return (selectedHealthy + penalized).take(limit)
  }

  private fun isBetterEdition(incoming: BookItem, existing: BookItem): Boolean {
    val incScore =
      (if (incoming.coverUrl != null) 4 else 0) +
        (if (incoming.hasDownloadableFile) 3 else 0) +
        (if (!incoming.description.isNullOrBlank()) 2 else 0) +
        (if (incoming.isFree) 2 else 0) +
        (incoming.comparablePopularityScore() * 3.0).toInt()
    val extScore =
      (if (existing.coverUrl != null) 4 else 0) +
        (if (existing.hasDownloadableFile) 3 else 0) +
        (if (!existing.description.isNullOrBlank()) 2 else 0) +
        (if (existing.isFree) 2 else 0) +
        (existing.comparablePopularityScore() * 3.0).toInt()
    return incScore > extScore
  }

  private fun applyDiversitySelect(
    scored: List<RecommendedBookEntry>,
    limit: Int,
    maxPerCategory: Int,
    maxPerAuthor: Int,
  ): List<RecommendedBookEntry> {
    if (scored.size <= limit) return scored

    val selected = ArrayList<RecommendedBookEntry>(limit)
    val overflow = ArrayList<RecommendedBookEntry>()
    val catCounts = HashMap<HomeCategoryId, Int>()
    val authorCounts = HashMap<String, Int>()
    val selectedIds = HashSet<String>(limit)

    for (entry in scored) {
      if (selected.size >= limit) break
      val primaryCat = HomeCategoryClassifier.classifyTopics(entry.book).firstOrNull()
      val normAuthor = SearchTextNormalizer.normalize(entry.book.primaryAuthor)
      val catCount = primaryCat?.let { catCounts[it] ?: 0 } ?: 0
      val authCount = if (normAuthor.length >= 3 && normAuthor != "unknown author") authorCounts[normAuthor] ?: 0 else 0

      if (catCount < maxPerCategory && authCount < maxPerAuthor) {
        selected.add(entry)
        selectedIds.add(entry.book.id)
        if (primaryCat != null) catCounts[primaryCat] = catCount + 1
        if (normAuthor.length >= 3 && normAuthor != "unknown author") authorCounts[normAuthor] = authCount + 1
      } else {
        overflow.add(entry)
      }
    }

    if (selected.size < limit) {
      for (entry in overflow) {
        if (selected.size >= limit) break
        if (selectedIds.add(entry.book.id)) {
          selected.add(entry)
        }
      }
    }
    return selected
  }

  fun findSimilarBooks(
    target: BookItem,
    pool: List<BookItem>,
    limit: Int = 8,
    excludedWorkKeys: Set<String> = emptySet(),
    dismissedIds: Set<String> = emptySet(),
  ): List<BookItem> {
    val targetWorkKey = canonicalWorkKey(target)
    val targetAuthors = target.authors.map { SearchTextNormalizer.normalize(it) }.filter { it.length >= 3 }.toSet()
    val targetSubjects = target.subjects.map { SearchTextNormalizer.normalize(it) }.filter { it.length >= 3 }.toSet()
    val targetTokens = SearchTextNormalizer.tokenize(target.title).filter { it.length >= 3 }.toSet()
    val targetDescTokens =
      target.description?.let { SearchTextNormalizer.tokenize(it.take(260)).filter { t -> t.length >= 4 }.toSet() }.orEmpty()
    val targetTopics = HomeCategoryClassifier.classifyTopics(target)

    val dedupByWork = LinkedHashMap<String, Pair<BookItem, Int>>()
    for (candidate in pool) {
      if (candidate.id == target.id || candidate.id in dismissedIds || candidate.dedupKey == target.dedupKey) continue
      val candWorkKey = canonicalWorkKey(candidate)
      if (candWorkKey == targetWorkKey || candWorkKey in excludedWorkKeys) continue

      var sim = 0
      val candAuthors = candidate.authors.map { SearchTextNormalizer.normalize(it) }
      if (candAuthors.any { a -> targetAuthors.any { ta -> a.contains(ta) || ta.contains(a) } }) {
        sim += 38
      }
      val candSubjects = candidate.subjects.map { SearchTextNormalizer.normalize(it) }
      val subjOverlap = candSubjects.count { cs -> targetSubjects.any { ts -> cs.contains(ts) || ts.contains(cs) } }
      sim += min(subjOverlap * 16, 48)

      val candTopics = HomeCategoryClassifier.classifyTopics(candidate)
      val sharedTopics = candTopics.count { it in targetTopics }
      sim += min(sharedTopics * 14, 28)

      val candTokens = SearchTextNormalizer.tokenize(candidate.title)
      sim += min(candTokens.count { it in targetTokens } * 8, 24)

      if (targetDescTokens.isNotEmpty() && !candidate.description.isNullOrBlank()) {
        val candDescTokens = SearchTextNormalizer.tokenize(candidate.description.take(220))
        sim += min(candDescTokens.count { it in targetDescTokens } * 4, 16)
      }

      if (candidate.language.equals(target.language, ignoreCase = true)) sim += 6
      if (!candidate.publisher.isNullOrBlank() && candidate.publisher.equals(target.publisher, ignoreCase = true)) sim += 6

      if (sim > 0) {
        val prev = dedupByWork[candWorkKey]
        if (prev == null || sim > prev.second) {
          dedupByWork[candWorkKey] = candidate to sim
        }
      }
    }

    return dedupByWork.values
      .sortedByDescending { it.second }
      .map { it.first }
      .distinctBy { it.id }
      .take(limit)
  }

  private fun collapseEditionsByBest(books: Sequence<BookItem>): List<BookItem> {
    val bestByWork = LinkedHashMap<String, BookItem>()
    val seenIds = HashSet<String>()
    for (book in books) {
      val wKey = canonicalWorkKey(book)
      val prev = bestByWork[wKey]
      if (prev == null) {
        if (seenIds.add(book.id)) {
          bestByWork[wKey] = book
        }
      } else if (isBetterEdition(book, prev) && (book.id == prev.id || seenIds.add(book.id))) {
        if (book.id != prev.id) seenIds.remove(prev.id)
        bestByWork[wKey] = book
      }
    }
    return bestByWork.values.toList()
  }

  /**
   * Builds YouTube-style dynamic personalized discovery shelves with strict cross-section
   * deduplication ([claimedWorkKeys]) and empty-shelf suppression.
   */
  fun buildHomeDiscoveryBundle(
    pool: List<BookItem>,
    profile: UserTasteProfile,
    claimedWorkKeys: MutableSet<String> = HashSet(pool.size),
    maxForYou: Int = 10,
    maxPerSecondaryShelf: Int = 8,
  ): HomeDiscoveryBundle {
    if (pool.isEmpty()) return HomeDiscoveryBundle()

    val shelves = mutableListOf<DynamicHomeShelf>()

    // 1. Recommended for You (primary personalized diverse feed)
    val forYou =
      rankRecommendations(
        candidates = pool,
        profile = profile,
        limit = maxForYou,
        excludedWorkKeys = claimedWorkKeys,
        maxPerCategory = 2,
        maxPerAuthor = 2,
      )
    if (forYou.isNotEmpty()) {
      forYou.forEach { claimedWorkKeys.add(canonicalWorkKey(it.book)) }
      shelves += DynamicHomeShelf(type = DynamicHomeShelfType.FOR_YOU, entries = forYou)
    }

    // 2. Because you read <Title> (only when user has a strong anchor book & matching neighbors exist)
    var resolvedAnchorTitle: String? = null
    for (anchor in profile.anchorBooks) {
      val similar =
        findSimilarBooks(
          target = anchor,
          pool = pool,
          limit = maxPerSecondaryShelf,
          excludedWorkKeys = claimedWorkKeys,
          dismissedIds = profile.dismissedIds,
        )
      if (similar.isNotEmpty()) {
        resolvedAnchorTitle = anchor.title
        val entries =
          similar.map { book ->
            val base = scoreRecommendation(book, profile)
            base.copy(
              matchScore = maxOf(base.matchScore, 74),
              reason = "Because you read ${anchor.title}",
              reasonType = RecommendationReasonType.BECAUSE_YOU_READ,
              anchorBookTitle = anchor.title,
            )
          }
        entries.forEach { claimedWorkKeys.add(canonicalWorkKey(it.book)) }
        shelves +=
          DynamicHomeShelf(
            type = DynamicHomeShelfType.BECAUSE_YOU_READ,
            entries = entries,
            anchorTitle = anchor.title,
          )
        break
      }
    }

    // 3. Popular in Your Interests (only when user has explicit or inferred interests)
    val topCategory = profile.categoryWeights.maxByOrNull { it.value }?.key
    val topSubjectNorms = profile.subjectWeights.entries.sortedByDescending { it.value }.take(4).map { it.key }.toSet()
    val topInterestLabel = topCategory?.queryTerm ?: profile.favoriteSubjects.firstOrNull()
    if (profile.hasBehavioralHistory && (topCategory != null || topSubjectNorms.isNotEmpty())) {
      val interestCandidates =
        collapseEditionsByBest(
          pool
            .asSequence()
            .filter { book ->
              if (book.id in profile.dismissedIds) return@filter false
              val wKey = canonicalWorkKey(book)
              if (wKey in profile.dismissedWorkKeys || wKey in claimedWorkKeys) return@filter false
              val topics = HomeCategoryClassifier.classifyTopics(book)
              val matchesCat = topCategory != null && topCategory in topics
              val matchesSubj =
                book.subjects.any { s ->
                  val n = SearchTextNormalizer.normalize(s)
                  n.isNotBlank() && topSubjectNorms.any { ts -> n.contains(ts) || ts.contains(n) }
                }
              matchesCat || matchesSubj
            },
        )
      val interestPopular =
        interestCandidates
          .sortedByDescending { book ->
            val pop = book.comparablePopularityScore()
            val langBoost = if (book.language.lowercase().startsWith(profile.preferredLanguage.lowercase())) 0.15 else 0.0
            val coverBoost = if (!book.coverUrl.isNullOrBlank()) 0.55 else 0.0
            pop + langBoost + coverBoost
          }
          .take(maxPerSecondaryShelf)
          .map { book ->
            val label = topInterestLabel ?: "Your Interests"
            val base = scoreRecommendation(book, profile)
            base.copy(
              reason = "Popular in $label",
              reasonType = RecommendationReasonType.POPULAR_IN_INTEREST,
              matchedTopic = label,
            )
          }
      if (interestPopular.isNotEmpty()) {
        interestPopular.forEach { claimedWorkKeys.add(canonicalWorkKey(it.book)) }
        shelves +=
          DynamicHomeShelf(
            type = DynamicHomeShelfType.POPULAR_IN_INTERESTS,
            entries = interestPopular,
            focusTopic = topInterestLabel,
          )
      }
    }

    // 4. Discover Something New (controlled exploration outside the user's top-2 categories & top authors)
    val topConsumedCats = profile.categoryWeights.entries.sortedByDescending { it.value }.take(2).map { it.key }.toSet()
    val topConsumedAuthors = profile.authorWeights.entries.sortedByDescending { it.value }.take(4).map { it.key }.toSet()
    val discoveryCandidates =
      collapseEditionsByBest(
        pool
          .asSequence()
          .filter { book ->
            if (book.id in profile.dismissedIds || book.id in profile.ownedBookIds) return@filter false
            val wKey = canonicalWorkKey(book)
            wKey !in profile.dismissedWorkKeys && wKey !in claimedWorkKeys
          },
      )
    val rankedDiscoveryCandidates =
      discoveryCandidates
        .map { book ->
          val topics = HomeCategoryClassifier.classifyTopics(book)
          val outsideTopCats = topics.isNotEmpty() && topics.none { it in topConsumedCats }
          val normAuthor = SearchTextNormalizer.normalize(book.primaryAuthor)
          val novelAuthor = normAuthor.length < 3 || topConsumedAuthors.none { normAuthor.contains(it) || it.contains(normAuthor) }
          val langAligned = book.language.lowercase().startsWith(profile.preferredLanguage.lowercase())
          val lesserKnownBoost = if (book.comparablePopularityScore() < 0.35) 14.0 else 4.0
          val noveltyScore =
            (if (outsideTopCats) 32.0 else 0.0) +
              (if (novelAuthor) 16.0 else 0.0) +
              (if (langAligned) 10.0 else 0.0) +
              (if (book.isFree) 8.0 else 0.0) +
              (if (!book.coverUrl.isNullOrBlank()) 12.0 else 0.0) +
              lesserKnownBoost +
              deterministicRotationOffset(canonicalWorkKey(book), profile.sessionSeed + 17L)
          val topicLabel =
            topics.firstOrNull()?.queryTerm ?: book.subjects.firstOrNull()?.takeIf { it.isNotBlank() } ?: book.providerName
          Triple(book, noveltyScore, topicLabel)
        }
        .sortedByDescending { it.second }

    val discoveryPool =
      rankedDiscoveryCandidates.map { (book, noveltyScore, topicLabel) ->
        RecommendedBookEntry(
          book = book,
          matchScore = 70,
          reason = "Discover something new • $topicLabel",
          reasonType = RecommendationReasonType.DISCOVERY_GEM,
          matchedTopic = topicLabel,
          rawRelevanceScore = noveltyScore,
          noveltyBonus = noveltyScore,
        )
      }

    val discoverEntries =
      applyDiversitySelect(
        scored = discoveryPool,
        limit = maxPerSecondaryShelf,
        maxPerCategory = 1,
        maxPerAuthor = 1,
      ).map { placeholder ->
        val base = scoreRecommendation(placeholder.book, profile)
        base.copy(
          reason = placeholder.reason,
          reasonType = RecommendationReasonType.DISCOVERY_GEM,
          matchedTopic = placeholder.matchedTopic,
          rawRelevanceScore = placeholder.rawRelevanceScore,
          noveltyBonus = placeholder.noveltyBonus,
        )
      }
    if (discoverEntries.isNotEmpty()) {
      discoverEntries.forEach { claimedWorkKeys.add(canonicalWorkKey(it.book)) }
      shelves += DynamicHomeShelf(type = DynamicHomeShelfType.DISCOVER_SOMETHING_NEW, entries = discoverEntries)
    }

    return HomeDiscoveryBundle(
      recommendedEntries = forYou,
      shelves = shelves,
      topInterestLabel = topInterestLabel,
      anchorTitle = resolvedAnchorTitle,
    )
  }
}
