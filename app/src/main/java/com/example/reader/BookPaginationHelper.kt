package com.example.reader

import kotlin.math.max

data class ReaderPageSlice(
  val globalPageIndex: Int,
  val chapterIndex: Int,
  val chapterTitle: String,
  val isFirstPageOfChapter: Boolean,
  val pageInChapter: Int,
  val totalPagesInChapter: Int,
  val isRtl: Boolean,
  val paragraphs: List<ReaderParagraph>,
)

/**
 * Splits parsed chapters into responsive page slices for HorizontalPager so
 * users can swipe page-by-page smoothly in both LTR and Arabic RTL directions
 * while respecting current font size, line height, and margin settings.
 */
object BookPaginationHelper {

  private val WHITESPACE_REGEX = Regex("\\s+")

  private data class PaginationCacheKey(
    val docIdentityHash: Int,
    val docTitle: String,
    val chapterCount: Int,
    val fontSizeBits: Int,
    val lineHeightBits: Int,
    val marginBits: Int,
    val widthDpInt: Int,
    val heightDpInt: Int,
    val forceRtl: Boolean,
  )

  private val sliceCache =
    object : LinkedHashMap<PaginationCacheKey, List<ReaderPageSlice>>(6, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<PaginationCacheKey, List<ReaderPageSlice>>?): Boolean =
        size > 4
    }

  fun paginate(
    document: ParsedBookDocument,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    marginDp: Float,
    viewportWidthDp: Float = 360f,
    viewportHeightDp: Float = 560f,
    forceRtl: Boolean = false,
  ): List<ReaderPageSlice> {
    if (document.chapters.isEmpty()) return emptyList()

    val cacheKey =
      PaginationCacheKey(
        docIdentityHash = System.identityHashCode(document),
        docTitle = document.title,
        chapterCount = document.chapters.size,
        fontSizeBits = fontSizeSp.toRawBits(),
        lineHeightBits = lineHeightMultiplier.toRawBits(),
        marginBits = marginDp.toRawBits(),
        widthDpInt = viewportWidthDp.toInt(),
        heightDpInt = viewportHeightDp.toInt(),
        forceRtl = forceRtl,
      )
    synchronized(sliceCache) {
      sliceCache[cacheKey]?.let { return it }
    }

    val usableWidthDp = (viewportWidthDp - marginDp * 2f).coerceAtLeast(160f)
    val usableHeightDp = (viewportHeightDp - 48f).coerceAtLeast(180f)
    val avgCharWidthDp = (fontSizeSp * 0.52f).coerceAtLeast(6.0f)
    val charsPerLine = max(8, (usableWidthDp / avgCharWidthDp).toInt())
    val lineHeightDp = (fontSizeSp * lineHeightMultiplier).coerceAtLeast(14f)
    val maxLinesPerPage = max(2, (usableHeightDp / lineHeightDp).toInt() - 1)

    val allChapterSlices = ArrayList<List<Pair<String, List<ReaderParagraph>>>>(document.chapters.size)

    for (chapter in document.chapters) {
      val chapterPages = mutableListOf<List<ReaderParagraph>>()
      var currentParagraphs = mutableListOf<ReaderParagraph>()
      // Reserve proportional space for chapter title on page 1 of chapter
      val headerLines = if (fontSizeSp >= 32f) 1 else 2
      var usedLines = headerLines.coerceAtMost(maxLinesPerPage - 1).coerceAtLeast(0)

      for (para in chapter.paragraphs) {
        val paraText = para.text.trim()
        if (paraText.isEmpty()) continue
        val estimatedLines = max(1, (paraText.length + charsPerLine - 1) / charsPerLine) + 1

        if (currentParagraphs.isNotEmpty() && usedLines + estimatedLines > maxLinesPerPage) {
          chapterPages += currentParagraphs
          currentParagraphs = mutableListOf()
          usedLines = 0
        }

        if (estimatedLines > maxLinesPerPage && currentParagraphs.isEmpty()) {
          // Split long paragraphs proportionally to available lines & characters at any zoom level
          val words = paraText.split(WHITESPACE_REGEX)
          val wordsPerLine = max(2, charsPerLine / 5)
          val maxWordsPerPage = max(4, (maxLinesPerPage - 1).coerceAtLeast(1) * wordsPerLine)
          var start = 0
          while (start < words.size) {
            val end = (start + maxWordsPerPage).coerceAtMost(words.size)
            val chunk = words.subList(start, end).joinToString(" ")
            chapterPages += listOf(para.copy(text = chunk))
            start = end
          }
          usedLines = 0
        } else {
          currentParagraphs += para
          usedLines += estimatedLines
        }
      }

      if (currentParagraphs.isNotEmpty() || chapterPages.isEmpty()) {
        chapterPages += currentParagraphs
      }

      allChapterSlices += chapterPages.map { chapter.title to it }
    }

    val flat = mutableListOf<ReaderPageSlice>()
    allChapterSlices.forEachIndexed { chIdx, pages ->
      val chapter = document.chapters[chIdx]
      val rtl = forceRtl || document.isRtl || chapter.isRtl
      pages.forEachIndexed { pageInCh, (chTitle, paras) ->
        flat +=
          ReaderPageSlice(
            globalPageIndex = flat.size,
            chapterIndex = chIdx,
            chapterTitle = chTitle,
            isFirstPageOfChapter = pageInCh == 0,
            pageInChapter = pageInCh + 1,
            totalPagesInChapter = pages.size,
            isRtl = rtl,
            paragraphs = paras,
          )
      }
    }
    synchronized(sliceCache) {
      sliceCache[cacheKey] = flat
    }
    return flat
  }

  fun findGlobalPageForLocation(
    slices: List<ReaderPageSlice>,
    chapterIndex: Int,
    paragraphIndex: Int? = null,
  ): Int {
    if (slices.isEmpty()) return 0
    if (paragraphIndex != null) {
      val exact =
        slices.indexOfFirst { slice ->
          slice.chapterIndex == chapterIndex && slice.paragraphs.any { it.index == paragraphIndex }
        }
      if (exact >= 0) return exact
    }
    val chStart = slices.indexOfFirst { it.chapterIndex == chapterIndex }
    return if (chStart >= 0) chStart else 0
  }
}
