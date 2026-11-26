package com.example.reader

import com.example.core.model.BookItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PlainTextParser {
  private const val MAX_HTML_CHARS = 4 * 1024 * 1024

  suspend fun parse(file: File, isHtml: Boolean, fallbackTitle: String): ParsedBookDocument =
    withContext(Dispatchers.IO) {
      val paragraphs =
        if (isHtml) {
          val rawHtml = readBoundedUtf8Text(file, MAX_HTML_CHARS)
          EpubParser.extractParagraphsFromHtml(rawHtml)
        } else {
          val list = mutableListOf<ReaderParagraph>()
          val paraBuilder = StringBuilder()
          fun flushParagraph() {
            val text = paraBuilder.toString().trim()
            paraBuilder.clear()
            if (text.isNotBlank()) {
              val isHeading = text.length < 70 && (text.startsWith("CHAPTER", true) || text.startsWith("الفصل"))
              list += ReaderParagraph(index = list.size, text = text, isHeading = isHeading, headingLevel = if (isHeading) 1 else 0)
            }
          }
          file.bufferedReader(Charsets.UTF_8).use { reader ->
            while (true) {
              val line = reader.readLine() ?: break
              val trimmed = line.trim()
              if (trimmed.isEmpty()) {
                flushParagraph()
              } else {
                if (paraBuilder.isNotEmpty()) paraBuilder.append('\n')
                paraBuilder.append(line.trimEnd())
                // Safety guard for giant single-line files without blank-line breaks
                if (paraBuilder.length >= 2400) flushParagraph()
              }
            }
          }
          flushParagraph()
          list
        }

      // Split long single-stream books into manageable 45-paragraph sections for smooth navigation
      val chunkSize = 45
      val chapters =
        paragraphs
          .chunked(chunkSize)
          .mapIndexed { idx, chunk ->
            val firstHeading = chunk.firstOrNull { it.isHeading }?.text
            val reindexed = chunk.mapIndexed { pIdx, p -> p.copy(index = pIdx) }
            val rtl = reindexed.take(3).any { BookItem.containsArabicScript(it.text) }
            ReaderChapter(
              index = idx,
              title = firstHeading ?: "Section ${idx + 1}",
              paragraphs = reindexed,
              isRtl = rtl,
            )
          }
          .ifEmpty {
            listOf(
              ReaderChapter(
                index = 0,
                title = fallbackTitle,
                paragraphs = listOf(ReaderParagraph(0, "Empty document.")),
              ),
            )
          }

      val isRtl = chapters.any { it.isRtl } || BookItem.containsArabicScript(fallbackTitle)
      ParsedBookDocument(
        title = fallbackTitle,
        author = "Offline Document",
        language = if (isRtl) "ar" else "en",
        isRtl = isRtl,
        chapters = chapters,
      )
    }

  private fun readBoundedUtf8Text(file: File, maxChars: Int): String {
    val sb = StringBuilder()
    val buf = CharArray(8192)
    file.bufferedReader(Charsets.UTF_8).use { reader ->
      while (sb.length < maxChars) {
        val toRead = minOf(buf.size, maxChars - sb.length)
        val n = reader.read(buf, 0, toRead)
        if (n <= 0) break
        sb.append(buf, 0, n)
      }
    }
    return sb.toString()
  }
}
