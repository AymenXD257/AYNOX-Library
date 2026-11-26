package com.example.core.ai

import android.content.Context
import com.example.core.search.SearchTextNormalizer
import com.example.reader.ParsedBookDocument
import com.squareup.moshi.JsonClass
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.math.ln
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@JsonClass(generateAdapter = true)
data class BookCitation(
  val chunkIndex: Int = 0,
  val chapterIndex: Int = -1,
  val chapterTitle: String = "",
  val paragraphIndex: Int = -1,
  val pdfPageNumber: Int? = null,
  val quote: String = "",
) {
  fun displayLocationLabel(): String =
    when {
      pdfPageNumber != null -> "Page $pdfPageNumber"
      chapterIndex >= 0 && paragraphIndex >= 0 ->
        "${chapterTitle.ifBlank { "Chapter ${chapterIndex + 1}" }} • §${paragraphIndex + 1}"
      chapterIndex >= 0 -> chapterTitle.ifBlank { "Chapter ${chapterIndex + 1}" }
      else -> chapterTitle.ifBlank { "Excerpt" }
    }
}

data class BookChunk(
  val chunkId: String,
  val bookId: String,
  val chapterIndex: Int,
  val chapterTitle: String,
  val paragraphStartIndex: Int,
  val paragraphEndIndex: Int,
  val pdfPageNumber: Int? = null,
  val text: String,
)

data class BookExtractionResult(
  val chunks: List<BookChunk>,
  val extractedCharCount: Int,
  val isScannedOrEmpty: Boolean,
  val pageCount: Int,
)

object BookRagEngine {

  @Volatile
  private var pdfBoxInitialized = false

  private fun ensurePdfBox(context: Context?) {
    if (!pdfBoxInitialized && context != null) {
      runCatching {
        PDFBoxResourceLoader.init(context.applicationContext)
        pdfBoxInitialized = true
      }
    }
  }

  fun indexParsedDocument(
    bookId: String,
    doc: ParsedBookDocument,
    maxChunkChars: Int = 850,
  ): List<BookChunk> {
    val chunks = mutableListOf<BookChunk>()
    for (chapter in doc.chapters) {
      val paras = chapter.paragraphs
      if (paras.isEmpty()) continue
      val buffer = StringBuilder()
      var startPara = paras.first().index
      var endPara = startPara

      fun flush() {
        val text = buffer.toString().trim()
        if (text.isNotEmpty()) {
          chunks +=
            BookChunk(
              chunkId = "${bookId}_ch${chapter.index}_p${startPara}_${endPara}",
              bookId = bookId,
              chapterIndex = chapter.index,
              chapterTitle = chapter.title,
              paragraphStartIndex = startPara,
              paragraphEndIndex = endPara,
              pdfPageNumber = null,
              text = text,
            )
        }
        buffer.clear()
      }

      for (p in paras) {
        val clean = p.text.trim()
        if (clean.isEmpty()) continue
        if (buffer.isNotEmpty() && buffer.length + clean.length + 1 > maxChunkChars) {
          flush()
          startPara = p.index
        }
        if (buffer.isEmpty()) {
          startPara = p.index
        } else {
          buffer.append('\n')
        }
        buffer.append(clean)
        endPara = p.index
      }
      if (buffer.isNotEmpty()) {
        flush()
      }
    }
    return chunks
  }

  suspend fun extractPdfChunks(
    context: Context?,
    bookId: String,
    pdfFile: File,
    maxPagesToIndex: Int = 250,
    maxChunkChars: Int = 950,
  ): BookExtractionResult =
    withContext(Dispatchers.IO) {
      if (!pdfFile.exists()) {
        return@withContext BookExtractionResult(emptyList(), 0, isScannedOrEmpty = true, pageCount = 0)
      }
      ensurePdfBox(context)
      runCatching {
        PDDocument.load(pdfFile).use { document ->
          val totalPages = document.numberOfPages.coerceAtLeast(0)
          val pageLimit = totalPages.coerceAtMost(maxPagesToIndex)
          val stripper = PDFTextStripper().apply { sortByPosition = true }
          val chunks = mutableListOf<BookChunk>()
          var totalChars = 0

          for (page in 1..pageLimit) {
            stripper.startPage = page
            stripper.endPage = page
            val raw = stripper.getText(document).orEmpty()
            val cleaned =
              raw
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            if (cleaned.isEmpty()) continue
            totalChars += cleaned.length

            if (cleaned.length <= maxChunkChars) {
              chunks +=
                BookChunk(
                  chunkId = "${bookId}_pdf_p${page}_0",
                  bookId = bookId,
                  chapterIndex = 0,
                  chapterTitle = "Page $page",
                  paragraphStartIndex = 0,
                  paragraphEndIndex = 0,
                  pdfPageNumber = page,
                  text = cleaned,
                )
            } else {
              var offset = 0
              var part = 0
              while (offset < cleaned.length) {
                val end = (offset + maxChunkChars).coerceAtMost(cleaned.length)
                val slice = cleaned.substring(offset, end).trim()
                if (slice.isNotEmpty()) {
                  chunks +=
                    BookChunk(
                      chunkId = "${bookId}_pdf_p${page}_$part",
                      bookId = bookId,
                      chapterIndex = 0,
                      chapterTitle = "Page $page",
                      paragraphStartIndex = part,
                      paragraphEndIndex = part,
                      pdfPageNumber = page,
                      text = slice,
                    )
                }
                if (end >= cleaned.length) break
                offset = (end - 120).coerceAtLeast(offset + 1)
                part++
              }
            }
          }

          BookExtractionResult(
            chunks = chunks,
            extractedCharCount = totalChars,
            isScannedOrEmpty = chunks.isEmpty() || totalChars < 40,
            pageCount = totalPages,
          )
        }
      }.getOrElse { t ->
        if (t is kotlin.coroutines.cancellation.CancellationException) throw t
        BookExtractionResult(emptyList(), 0, isScannedOrEmpty = true, pageCount = 0)
      }
    }

  suspend fun extractSinglePdfPageText(
    context: Context?,
    pdfFile: File,
    oneBasedPage: Int,
  ): String =
    withContext(Dispatchers.IO) {
      if (!pdfFile.exists() || oneBasedPage < 1) return@withContext ""
      ensurePdfBox(context)
      runCatching {
        PDDocument.load(pdfFile).use { document ->
          if (oneBasedPage > document.numberOfPages) return@use ""
          val stripper =
            PDFTextStripper().apply {
              sortByPosition = true
              startPage = oneBasedPage
              endPage = oneBasedPage
            }
          stripper.getText(document)
            .orEmpty()
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        }
      }.getOrElse { t ->
        if (t is kotlin.coroutines.cancellation.CancellationException) throw t
        ""
      }
    }

  fun retrieveRelevantChunks(
    query: String,
    chunks: List<BookChunk>,
    topK: Int = 5,
    maxTotalChars: Int = 4200,
  ): List<BookChunk> {
    if (chunks.isEmpty()) return emptyList()
    val normalizedQuery = SearchTextNormalizer.normalize(query)
    val queryTokens =
      SearchTextNormalizer.tokenize(query)
        .filter { it.length >= 2 }
        .distinct()

    if (queryTokens.isEmpty()) {
      return evenlySampleChunks(chunks, topK, maxTotalChars)
    }

    val normalizedDocs = chunks.map { SearchTextNormalizer.normalize(it.text + " " + it.chapterTitle) }
    val docFreq =
      queryTokens.associateWith { token ->
        normalizedDocs.count { docText -> docText.contains(token) }.coerceAtLeast(1)
      }
    val totalDocs = chunks.size.toDouble().coerceAtLeast(1.0)

    val scored =
      chunks.mapIndexed { idx, chunk ->
        val normText = normalizedDocs[idx]
        val normTitle = SearchTextNormalizer.normalize(chunk.chapterTitle)
        var score = 0.0

        if (normalizedQuery.length >= 4 && normText.contains(normalizedQuery)) {
          score += 12.0
        }
        for (token in queryTokens) {
          val tf = countOccurrences(normText, token)
          if (tf > 0) {
            val idf = ln(1.0 + (totalDocs / (docFreq[token] ?: 1)))
            score += (1.0 + ln(tf.toDouble())) * (1.0 + idf)
          }
          if (normTitle.contains(token)) {
            score += 2.5
          }
        }
        chunk to score
      }

    val positives = scored.filter { it.second > 0.0 }.sortedByDescending { it.second }.map { it.first }
    val chosenSource = if (positives.isNotEmpty()) positives else evenlySampleChunks(chunks, topK, maxTotalChars)

    val result = mutableListOf<BookChunk>()
    var budget = 0
    for (c in chosenSource) {
      if (result.size >= topK) break
      if (result.isNotEmpty() && budget + c.text.length > maxTotalChars) continue
      result += c
      budget += c.text.length
    }
    if (result.isEmpty()) {
      result += chosenSource.first()
    }
    return result
  }

  private fun evenlySampleChunks(
    chunks: List<BookChunk>,
    count: Int,
    maxTotalChars: Int,
  ): List<BookChunk> {
    if (chunks.size <= count) {
      val acc = mutableListOf<BookChunk>()
      var budget = 0
      for (c in chunks) {
        if (acc.isNotEmpty() && budget + c.text.length > maxTotalChars) break
        acc += c
        budget += c.text.length
      }
      return acc
    }
    val step = (chunks.size - 1).toFloat() / (count - 1).coerceAtLeast(1)
    val selected = mutableListOf<BookChunk>()
    var budget = 0
    for (i in 0 until count) {
      val idx = (i * step).toInt().coerceIn(0, chunks.lastIndex)
      val c = chunks[idx]
      if (selected.isNotEmpty() && budget + c.text.length > maxTotalChars) break
      if (selected.none { it.chunkId == c.chunkId }) {
        selected += c
        budget += c.text.length
      }
    }
    return selected
  }

  private fun countOccurrences(haystack: String, needle: String): Int {
    if (needle.isEmpty()) return 0
    var count = 0
    var start = 0
    while (true) {
      val idx = haystack.indexOf(needle, start)
      if (idx < 0) break
      count++
      start = idx + needle.length
    }
    return count
  }
}
