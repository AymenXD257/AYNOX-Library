package com.example.core.model

import com.example.core.network.CoverUrlHelper

/**
 * Deterministic composite identity, deduplication, and lazy-list key stabilization for [BookItem]s.
 * Guarantees unique, stable item IDs and Compose LazyList keys without falling back to list indices
 * while preserving legitimate distinct formats and editions.
 */
object BookIdentityHelper {

  fun buildDspaceItemId(
    providerId: String,
    uuid: String,
    handle: String,
    title: String,
    authors: List<String> = emptyList(),
    publishedDate: String? = null,
  ): String {
    val cleanUuid = uuid.trim()
    if (cleanUuid.isNotBlank()) {
      val token = sanitizeIdToken(cleanUuid, maxLen = 48)
      val suffix =
        if (token.length == cleanUuid.length && token.isNotBlank()) token
        else "${token}_${fnv1a64Hex(cleanUuid).take(8)}"
      return "${providerId}_u_$suffix"
    }
    val cleanHandle = handle.trim()
    if (cleanHandle.isNotBlank()) {
      val token = sanitizeIdToken(cleanHandle.replace('/', '_'), maxLen = 40)
      return "${providerId}_h_${token}_${fnv1a64Hex(cleanHandle).take(8)}"
    }
    val fingerprint = "$title\u0000${authors.joinToString(",")}\u0000${publishedDate.orEmpty()}"
    return "${providerId}_m_${fnv1a64Hex(fingerprint)}"
  }

  fun editionFingerprint(book: BookItem): String {
    val optsSig =
      book.downloadOptions
        .asSequence()
        .map { "${it.format.name}:${it.url}" }
        .sorted()
        .joinToString("|")
    val raw =
      buildString(128) {
        append(book.providerId).append('|')
        append(book.title.trim().lowercase()).append('|')
        append(book.primaryAuthor.trim().lowercase()).append('|')
        append(book.publishedDate.orEmpty().trim()).append('|')
        append(book.isbn13.orEmpty().trim()).append('|')
        append(book.isbn10.orEmpty().trim()).append('|')
        append(book.previewUrl.orEmpty().trim()).append('|')
        append(optsSig)
      }
    return fnv1a64Hex(raw).take(10)
  }

  fun disambiguateId(
    book: BookItem,
    usedIds: Set<String>,
  ): String {
    val baseId = book.id.ifBlank { "${book.providerId}_${fnv1a64Hex(book.title).take(10)}" }
    if (baseId !in usedIds) return baseId
    val edTag = editionFingerprint(book)
    val candidate = "${baseId}__ed_$edTag"
    if (candidate !in usedIds) return candidate
    val fmtTag = book.downloadOptions.firstOrNull()?.format?.name?.lowercase() ?: "rec"
    val fullHash = fnv1a64Hex("${book.providerName}|${book.accessLabel}|${book.fileSizeBytes ?: 0L}|$fmtTag|$edTag")
    var attempt = "${baseId}__${fmtTag}_${fullHash.take(8)}"
    var salt = 1
    while (attempt in usedIds) {
      attempt = "${baseId}__${fnv1a64Hex("$fullHash:$salt").take(10)}"
      salt++
    }
    return attempt
  }

  fun areSameSourceItem(a: BookItem, b: BookItem): Boolean {
    if (a === b) return true
    val aOpts = a.downloadOptions.mapTo(HashSet(a.downloadOptions.size)) { "${it.format.name}:${it.url}" }
    val bOpts = b.downloadOptions.mapTo(HashSet(b.downloadOptions.size)) { "${it.format.name}:${it.url}" }
    if (aOpts.isNotEmpty() && bOpts.isNotEmpty()) {
      if (aOpts == bOpts) return true
      if (a.providerId == b.providerId && aOpts.any { it in bOpts }) return true
    }
    val aTitle = BookItem.normalizeForDedup(a.title)
    val bTitle = BookItem.normalizeForDedup(b.title)
    if (aTitle.isNotBlank() && aTitle == bTitle) {
      val aDate = a.publishedDate?.trim().orEmpty()
      val bDate = b.publishedDate?.trim().orEmpty()
      val datesCompatible = aDate.isBlank() || bDate.isBlank() || aDate == bDate
      if (datesCompatible) {
        val aPreview = a.previewUrl?.trim()?.trimEnd('/').orEmpty()
        val bPreview = b.previewUrl?.trim()?.trimEnd('/').orEmpty()
        if (aPreview.isNotBlank() && aPreview == bPreview && a.providerId == b.providerId) return true
        if (a.dedupKey == b.dedupKey) return true
        if (a.id.isNotBlank() && a.id == b.id && a.providerId == b.providerId) return true
      }
    }
    return false
  }

  fun mergeBooks(existing: BookItem, incoming: BookItem): BookItem {
    val mergedDownloads =
      (existing.downloadOptions + incoming.downloadOptions)
        .distinctBy { "${it.format.name}:${it.url}" }
    val mergedSubjects =
      if (incoming.subjects.any { it !in existing.subjects }) {
        (existing.subjects + incoming.subjects).distinct()
      } else {
        existing.subjects
      }
    val bestCover = CoverUrlHelper.selectBestCoverUrl(listOf(existing.coverUrl, incoming.coverUrl))
    val newSource =
      incoming.providerName.takeIf {
        it.isNotBlank() && it != existing.providerName && it !in existing.additionalSources
      }
    val useIncomingDl = (incoming.downloadCount ?: 0) > (existing.downloadCount ?: 0)
    val useIncomingLikes = (incoming.likesCount ?: 0) > (existing.likesCount ?: 0)
    val useIncomingViews = (incoming.viewsCount ?: 0) > (existing.viewsCount ?: 0)
    val useIncomingRating = incoming.weightedRatingScore() > existing.weightedRatingScore()
    val useIncomingCit = (incoming.citationsOrReadsCount ?: 0) > (existing.citationsOrReadsCount ?: 0)
    val useIncomingStars = (incoming.starsCount ?: 0) > (existing.starsCount ?: 0)
    val useIncomingReadLog = (incoming.readingLogAddsCount ?: 0) > (existing.readingLogAddsCount ?: 0)
    val useIncomingWant = (incoming.wantToReadAddsCount ?: 0) > (existing.wantToReadAddsCount ?: 0)
    val useIncomingEditions = (incoming.editionsCount ?: 0) > (existing.editionsCount ?: 0)

    return existing.copy(
      subtitle = existing.subtitle ?: incoming.subtitle,
      publisher = existing.publisher ?: incoming.publisher,
      isbn13 = existing.isbn13 ?: incoming.isbn13,
      isbn10 = existing.isbn10 ?: incoming.isbn10,
      description = existing.description ?: incoming.description,
      subjects = mergedSubjects,
      publishedDate = existing.publishedDate ?: incoming.publishedDate,
      pageCount = existing.pageCount ?: incoming.pageCount,
      coverUrl = bestCover,
      downloadOptions = mergedDownloads.ifEmpty { existing.downloadOptions },
      previewUrl = existing.previewUrl ?: incoming.previewUrl,
      license = existing.license ?: incoming.license,
      fileSizeBytes = existing.fileSizeBytes ?: incoming.fileSizeBytes,
      downloadCount = if (useIncomingDl) incoming.downloadCount else existing.downloadCount,
      downloadsSource = if (useIncomingDl) incoming.downloadsSource ?: existing.downloadsSource else existing.downloadsSource,
      likesCount = if (useIncomingLikes) incoming.likesCount else existing.likesCount,
      likesSource = if (useIncomingLikes) incoming.likesSource ?: existing.likesSource else existing.likesSource,
      viewsCount = if (useIncomingViews) incoming.viewsCount else existing.viewsCount,
      viewsSource = if (useIncomingViews) incoming.viewsSource ?: existing.viewsSource else existing.viewsSource,
      averageRating = if (useIncomingRating) incoming.averageRating else existing.averageRating,
      ratingsCount = if (useIncomingRating) incoming.ratingsCount else existing.ratingsCount,
      ratingsSource = if (useIncomingRating) incoming.ratingsSource ?: existing.ratingsSource else existing.ratingsSource,
      citationsOrReadsCount = if (useIncomingCit) incoming.citationsOrReadsCount else existing.citationsOrReadsCount,
      citationsSource = if (useIncomingCit) incoming.citationsSource ?: existing.citationsSource else existing.citationsSource,
      starsCount = if (useIncomingStars) incoming.starsCount else existing.starsCount,
      starsSource = if (useIncomingStars) incoming.starsSource ?: existing.starsSource else existing.starsSource,
      readingLogAddsCount = if (useIncomingReadLog) incoming.readingLogAddsCount else existing.readingLogAddsCount,
      readingLogSource = if (useIncomingReadLog) incoming.readingLogSource ?: existing.readingLogSource else existing.readingLogSource,
      wantToReadAddsCount = if (useIncomingWant) incoming.wantToReadAddsCount else existing.wantToReadAddsCount,
      wantToReadSource = if (useIncomingWant) incoming.wantToReadSource ?: existing.wantToReadSource else existing.wantToReadSource,
      editionsCount = if (useIncomingEditions) incoming.editionsCount else existing.editionsCount,
      editionsSource = if (useIncomingEditions) incoming.editionsSource ?: existing.editionsSource else existing.editionsSource,
      additionalSources = if (newSource != null) existing.additionalSources + newSource else existing.additionalSources,
    )
  }

  /**
   * Ensures every [BookItem] in the returned list has a unique, deterministic [BookItem.id].
   * Identical items are merged (combining download formats); colliding distinct editions are
   * preserved with deterministic composite edition suffixes (never list indices).
   */
  fun stabilizeBookList(
    items: List<BookItem>,
    usedIdsSeed: Set<String> = emptySet(),
    mergeSameItems: Boolean = true,
  ): List<BookItem> {
    if (items.isEmpty()) return emptyList()
    if (items.size == 1) {
      val onlyId = items[0].id
      if (onlyId.isNotBlank() && onlyId !in usedIdsSeed) return items
    } else if (usedIdsSeed.isEmpty()) {
      val seen = HashSet<String>(items.size * 2)
      var allUnique = true
      for (i in 0 until items.size) {
        val id = items[i].id
        if (id.isBlank() || !seen.add(id)) {
          allUnique = false
          break
        }
      }
      if (allUnique) return items
    } else {
      val seen = HashSet<String>(items.size * 2)
      var allUnique = true
      for (i in 0 until items.size) {
        val id = items[i].id
        if (id.isBlank() || id in usedIdsSeed || !seen.add(id)) {
          allUnique = false
          break
        }
      }
      if (allUnique) return items
    }

    val result = ArrayList<BookItem>(items.size)
    val indexById = HashMap<String, Int>(items.size + usedIdsSeed.size)
    val reservedIds = HashSet<String>(items.size + usedIdsSeed.size).apply { addAll(usedIdsSeed) }

    for (raw in items) {
      val currentId = raw.id
      if (currentId in usedIdsSeed && indexById[currentId] == null) {
        val disambiguated = disambiguateId(raw, reservedIds)
        reservedIds.add(disambiguated)
        indexById[disambiguated] = result.size
        result.add(raw.copy(id = disambiguated))
        continue
      }

      val existingIdx = indexById[currentId]
      if (existingIdx == null) {
        val safeId =
          if (currentId.isBlank() || currentId in reservedIds) {
            disambiguateId(raw, reservedIds)
          } else {
            currentId
          }
        val item = if (safeId == raw.id) raw else raw.copy(id = safeId)
        reservedIds.add(safeId)
        indexById[safeId] = result.size
        result.add(item)
      } else {
        val existing = result[existingIdx]
        if (mergeSameItems && areSameSourceItem(existing, raw)) {
          result[existingIdx] = mergeBooks(existing, raw)
        } else {
          // Legitimate distinct edition/format colliding on raw ID: preserve with composite edition ID
          val edId = disambiguateId(raw, reservedIds)
          reservedIds.add(edId)
          indexById[edId] = result.size
          result.add(raw.copy(id = edId))
        }
      }
    }
    return result
  }

  /**
   * Generic wrapper stabilization for items wrapping a [BookItem] (e.g. [RecommendedBookEntry],
   * [com.example.core.filter.ContentFilterCandidate]) so LazyRow/LazyColumn keys never collide.
   */
  inline fun <T> stabilizeWrappedBooks(
    items: List<T>,
    crossinline extractBook: (T) -> BookItem,
    crossinline replaceBook: (T, BookItem) -> T,
  ): List<T> {
    if (items.size <= 1) return items
    val fastSeen = HashSet<String>(items.size * 2)
    var allUnique = true
    for (i in 0 until items.size) {
      val id = extractBook(items[i]).id
      if (!fastSeen.add(id)) {
        allUnique = false
        break
      }
    }
    if (allUnique) return items

    val result = ArrayList<T>(items.size)
    val indexById = HashMap<String, Int>(items.size)
    val reservedIds = HashSet<String>(items.size)

    for (entry in items) {
      val book = extractBook(entry)
      val existingIdx = indexById[book.id]
      if (existingIdx == null) {
        reservedIds.add(book.id)
        indexById[book.id] = result.size
        result.add(entry)
      } else {
        val existingBook = extractBook(result[existingIdx])
        if (areSameSourceItem(existingBook, book)) {
          val merged = mergeBooks(existingBook, book)
          result[existingIdx] = replaceBook(result[existingIdx], merged)
        } else {
          val edId = disambiguateId(book, reservedIds)
          reservedIds.add(edId)
          indexById[edId] = result.size
          result.add(replaceBook(entry, book.copy(id = edId)))
        }
      }
    }
    return result
  }

  private fun sanitizeIdToken(raw: String, maxLen: Int): String {
    val sb = StringBuilder(minOf(raw.length, maxLen))
    for (i in 0 until raw.length) {
      val ch = raw[i]
      if (ch.isLetterOrDigit() || ch == '-' || ch == '_') {
        sb.append(ch)
        if (sb.length >= maxLen) break
      }
    }
    return sb.toString()
  }

  fun fnv1a64Hex(input: String): String {
    var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325UL.toLong()
    val prime = 0x100000001b3L
    for (i in 0 until input.length) {
      val ch = input[i].code
      hash = (hash xor (ch and 0xFF).toLong()) * prime
      if (ch > 0xFF) {
        hash = (hash xor ((ch ushr 8) and 0xFF).toLong()) * prime
      }
    }
    return java.lang.Long.toUnsignedString(hash, 16).padStart(16, '0')
  }
}
