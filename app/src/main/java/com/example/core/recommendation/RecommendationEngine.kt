package com.example.core.recommendation

import com.example.core.model.BookItem
import com.example.core.search.SearchTextNormalizer
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.FavoriteBookEntity
import com.example.data.local.RecentSearchEntity
import com.example.data.local.ReadingQueueEntity
import com.example.data.local.ReadingStatus
import kotlin.math.min

data class RecommendedBookEntry(
  val book: BookItem,
  val matchScore: Int,
  val reason: String,
)

data class UserTasteProfile(
  val favoriteSubjects: Set<String> = emptySet(),
  val favoriteAuthors: Set<String> = emptySet(),
  val preferredLanguage: String = "en",
  val completedTitles: Set<String> = emptySet(),
  val ownedBookIds: Set<String> = emptySet(),
  val recentKeywords: List<String> = emptyList(),
  val dismissedIds: Set<String> = emptySet(),
) {
  companion object {
    fun fromLocalData(
      downloaded: List<DownloadedBookEntity>,
      favorites: List<FavoriteBookEntity>,
      queue: List<ReadingQueueEntity>,
      recentSearches: List<RecentSearchEntity>,
      preferredCategories: Set<String>,
      appLanguageCode: String,
      dismissedIds: Set<String>,
    ): UserTasteProfile {
      val subj = linkedSetOf<String>()
      preferredCategories.forEach { cat -> SearchTextNormalizer.normalize(cat).takeIf { it.isNotBlank() }?.let(subj::add) }
      downloaded.flatMap { it.subjects.split("|") }
        .map { SearchTextNormalizer.normalize(it) }
        .filter { it.length >= 3 }
        .forEach { subj += it }

      val authors = linkedSetOf<String>()
      downloaded.filter { !it.isImported }.flatMap { it.authors.split(",") }
        .map { SearchTextNormalizer.normalize(it) }
        .filter { it.length >= 3 }
        .forEach { authors += it }
      favorites.flatMap { it.authors.split(",") }
        .map { SearchTextNormalizer.normalize(it) }
        .filter { it.length >= 3 }
        .forEach { authors += it }

      val completed = downloaded
        .filter { it.statusEnum == ReadingStatus.FINISHED || it.progressPercent >= 0.95f }
        .map { SearchTextNormalizer.normalize(it.title) }
        .toSet()

      val owned = (downloaded.map { it.bookId } + queue.map { it.bookId }).toSet()
      val recent = recentSearches.map { SearchTextNormalizer.normalize(it.query) }.filter { it.length >= 3 }

      return UserTasteProfile(
        favoriteSubjects = subj,
        favoriteAuthors = authors,
        preferredLanguage = appLanguageCode,
        completedTitles = completed,
        ownedBookIds = owned,
        recentKeywords = recent,
        dismissedIds = dismissedIds,
      )
    }
  }
}

/**
 * Lightweight local recommendation scorer that computes real Match Scores (45%..97%)
 * and clear human-readable explanations from user library, favorites, searches, and language preferences.
 */
object RecommendationEngine {

  fun scoreRecommendation(
    book: BookItem,
    profile: UserTasteProfile,
  ): RecommendedBookEntry {
    var raw = 52
    val reasons = mutableListOf<String>()

    val bookSubjects = book.subjects.map { SearchTextNormalizer.normalize(it) }
    val matchingSubjectIdx =
      bookSubjects.indexOfFirst { norm ->
        norm.isNotEmpty() && profile.favoriteSubjects.any { pref -> norm.contains(pref) || pref.contains(norm) }
      }
    if (matchingSubjectIdx >= 0) {
      val matchingSubject = book.subjects[matchingSubjectIdx]
      raw += 20
      reasons += "Matches your interest in $matchingSubject"
    }

    val matchingAuthor =
      book.authors.firstOrNull { original ->
        val norm = SearchTextNormalizer.normalize(original)
        norm.length >= 3 && profile.favoriteAuthors.any { fav -> norm.contains(fav) || fav.contains(norm) }
      }
    if (matchingAuthor != null) {
      raw += 18
      reasons += "By $matchingAuthor, an author you read"
    }

    val normTitle = SearchTextNormalizer.normalize(book.title)
    val matchingSearch =
      profile.recentKeywords.firstOrNull { kw ->
        normTitle.contains(kw) || bookSubjects.any { it.contains(kw) }
      }
    if (matchingSearch != null) {
      raw += 12
      reasons += "Connected to your recent searches"
    }

    if (book.language.lowercase().startsWith(profile.preferredLanguage.lowercase())) {
      raw += 8
      if (reasons.isEmpty()) reasons += "In your preferred reading language"
    }

    if (book.hasDownloadableFile) {
      raw += 6
      reasons += "Downloadable for offline reading"
    }

    if (!book.description.isNullOrBlank()) raw += 4
    if (!book.coverUrl.isNullOrBlank()) raw += 3
    if ((book.downloadCount ?: 0) > 200) raw += 4

    val finalScore = raw.coerceIn(48, 97)
    val explanation =
      when {
        reasons.isNotEmpty() -> reasons.distinct().take(2).joinToString(" • ")
        book.isFree -> "Popular open-access pick on ${book.providerName}"
        else -> "Curated commercial edition via ${book.providerName}"
      }

    return RecommendedBookEntry(
      book = book,
      matchScore = finalScore,
      reason = explanation,
    )
  }

  fun rankRecommendations(
    candidates: List<BookItem>,
    profile: UserTasteProfile,
    limit: Int = 12,
  ): List<RecommendedBookEntry> =
    candidates
      .asSequence()
      .filter { it.id !in profile.dismissedIds }
      .distinctBy { it.dedupKey }
      .map { scoreRecommendation(it, profile) }
      .sortedByDescending { entry ->
        val ownedPenalty = if (entry.book.id in profile.ownedBookIds) -6 else 0
        entry.matchScore + ownedPenalty
      }
      .take(limit)
      .toList()

  fun findSimilarBooks(
    target: BookItem,
    pool: List<BookItem>,
    limit: Int = 8,
  ): List<BookItem> {
    val targetAuthors = target.authors.map { SearchTextNormalizer.normalize(it) }.filter { it.length >= 3 }.toSet()
    val targetSubjects = target.subjects.map { SearchTextNormalizer.normalize(it) }.filter { it.length >= 3 }.toSet()
    val targetTokens = SearchTextNormalizer.tokenize(target.title).toSet()

    return pool
      .asSequence()
      .filter { it.id != target.id && it.dedupKey != target.dedupKey }
      .distinctBy { it.dedupKey }
      .map { candidate ->
        var sim = 0
        val candAuthors = candidate.authors.map { SearchTextNormalizer.normalize(it) }
        if (candAuthors.any { a -> targetAuthors.any { ta -> a.contains(ta) || ta.contains(a) } }) {
          sim += 40
        }
        val candSubjects = candidate.subjects.map { SearchTextNormalizer.normalize(it) }
        val subjOverlap = candSubjects.count { cs -> targetSubjects.any { ts -> cs.contains(ts) || ts.contains(cs) } }
        sim += min(subjOverlap * 16, 48)
        val candTokens = SearchTextNormalizer.tokenize(candidate.title)
        sim += min(candTokens.count { it in targetTokens } * 8, 24)
        if (candidate.language.equals(target.language, ignoreCase = true)) sim += 6
        candidate to sim
      }
      .filter { it.second > 0 }
      .sortedByDescending { it.second }
      .map { it.first }
      .take(limit)
      .toList()
  }
}
