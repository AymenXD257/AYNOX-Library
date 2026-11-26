package com.example.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withTranslation
import com.example.R
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderSettings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface PrintLaunchResult {
  data class Started(val jobName: String) : PrintLaunchResult
  data object DrmBlocked : PrintLaunchResult
  data class ServiceUnavailable(val reason: String) : PrintLaunchResult
  data class Error(val message: String) : PrintLaunchResult
}

data class PrintableBookRequest(
  val bookId: String,
  val title: String,
  val authors: String,
  val format: BookFormat,
  val localFile: File,
  val isDrmProtected: Boolean,
  val isRtl: Boolean,
)

/**
 * Native Android PrintManager + Printable PDF exporter supporting:
 * - Streaming PDF printing (supports All Pages, custom PageRanges, color/B&W, low bitmap RAM)
 * - Reflowable EPUB/HTML/TXT printable PDF rendering with user typography, bundled Arabic/Latin fonts,
 *   RTL direction, configurable margins & line height, running headers/page numbers, and cancellation.
 * - Publisher/DRM print restrictions enforcement without ever bypassing locks.
 */
object BookPrintManager {
  const val DEFAULT_PAGE_WIDTH_PT = 595 // A4 width in 1/72" PostScript points
  const val DEFAULT_PAGE_HEIGHT_PT = 842 // A4 height in 1/72" PostScript points

  fun launchSystemPrint(
    context: Context,
    request: PrintableBookRequest,
    settings: ReaderSettings,
    parsedDocument: ParsedBookDocument? = null,
  ): PrintLaunchResult {
    if (request.isDrmProtected) {
      return PrintLaunchResult.DrmBlocked
    }
    if (!request.localFile.exists() || request.localFile.length() <= 0L) {
      return PrintLaunchResult.Error("Offline file is missing from device storage.")
    }
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
      ?: return PrintLaunchResult.ServiceUnavailable("Android PrintManager service unavailable.")

    return try {
      val cleanTitle = request.title.ifBlank { "AYNOX-Library Book" }
      val jobName = "AYNOX-Library: $cleanTitle"
      val attributes =
        PrintAttributes.Builder()
          .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
          .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
          .build()

      val adapter: PrintDocumentAdapter =
        if (request.format == BookFormat.PDF) {
          PdfStreamingPrintAdapter(
            pdfFile = request.localFile,
            documentTitle = "${sanitizeFileName(cleanTitle)}.pdf",
          )
        } else {
          ReflowableBookPrintAdapter(
            context = context,
            request = request,
            settings = settings,
            preParsedDocument = parsedDocument,
            documentTitle = "${sanitizeFileName(cleanTitle)}.pdf",
          )
        }

      printManager.print(jobName, adapter, attributes)
      PrintLaunchResult.Started(jobName)
    } catch (t: Throwable) {
      val msg = t.localizedMessage ?: "Print spooler is unavailable on this device."
      if (t is UnsupportedOperationException || t is SecurityException || msg.contains("print", ignoreCase = true)) {
        PrintLaunchResult.ServiceUnavailable(msg)
      } else {
        PrintLaunchResult.Error(msg)
      }
    }
  }

  suspend fun exportPrintablePdfToUri(
    context: Context,
    request: PrintableBookRequest,
    settings: ReaderSettings,
    destUri: Uri,
    parsedDocument: ParsedBookDocument? = null,
  ): Result<Int> =
    withContext(Dispatchers.IO) {
      if (request.isDrmProtected) {
        return@withContext Result.failure(
          SecurityException("Printing and printable PDF export are disabled by publisher or DRM restrictions."),
        )
      }
      if (!request.localFile.exists() || request.localFile.length() <= 0L) {
        return@withContext Result.failure(IllegalStateException("Local book file does not exist."))
      }
      runCatching {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
          if (request.format == BookFormat.PDF) {
            FileInputStream(request.localFile).use { inp -> inp.copyTo(out) }
            countPdfPages(request.localFile).coerceAtLeast(1)
          } else {
            val doc = parsedDocument ?: loadDocumentForPrint(request)
            generatePrintablePdfToStream(
              context = context,
              document = doc,
              settings = settings,
              output = out,
            ).getOrThrow()
          }
        } ?: throw IllegalStateException("Cannot write printable PDF to selected destination.")
      }
    }

  suspend fun loadDocumentForPrint(request: PrintableBookRequest): ParsedBookDocument =
    withContext(Dispatchers.IO) {
      when (request.format) {
        BookFormat.EPUB -> EpubParser.parse(request.localFile)
        BookFormat.HTML -> PlainTextParser.parse(request.localFile, isHtml = true, fallbackTitle = request.title)
        else -> PlainTextParser.parse(request.localFile, isHtml = false, fallbackTitle = request.title)
      }
    }

  /**
   * Renders reflowable chapters/paragraphs onto real multi-page vector PDF pages via Android PdfDocument
   * (with automatic Apache PDFBox vector fallback if native Skia PdfDocument is unavailable),
   * preserving reading font, RTL script direction, margins, line height, headers, and page numbers.
   */
  fun generatePrintablePdfToStream(
    context: Context,
    document: ParsedBookDocument,
    settings: ReaderSettings,
    output: OutputStream,
    pageWidthPt: Int = DEFAULT_PAGE_WIDTH_PT,
    pageHeightPt: Int = DEFAULT_PAGE_HEIGHT_PT,
    targetPages: Array<PageRange>? = null,
    isMonochrome: Boolean = false,
    isCancelled: () -> Boolean = { false },
  ): Result<Int> =
    runCatching {
      val marginPt = (settings.marginDp * 1.35f).coerceIn(24f, 72f)
      val headerReservedPt = 28f
      val footerReservedPt = 26f
      val contentWidth = (pageWidthPt - marginPt * 2f).roundToInt().coerceAtLeast(120)
      val contentTop = marginPt + headerReservedPt
      val contentBottom = pageHeightPt - marginPt - footerReservedPt

      val bodySizePt = (settings.fontSizeSp * 0.72f).coerceIn(9.5f, 22f)
      val headingSizePt = (bodySizePt + 3.5f).coerceAtMost(26f)
      val metaSizePt = 9f

      val baseTypeface = loadFontTypeface(context, settings.fontChoice)
      val arabicTypeface = loadArabicFallbackTypeface(context, settings.fontChoice)

      val fgColor = if (isMonochrome) android.graphics.Color.BLACK else "#1A1C24".toColorInt()
      val mutedColor = if (isMonochrome) android.graphics.Color.DKGRAY else "#5A6072".toColorInt()

      val bodyPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
          color = fgColor
          textSize = bodySizePt
          typeface = baseTypeface
        }
      val headingPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
          color = fgColor
          textSize = headingSizePt
          typeface = Typeface.create(baseTypeface, Typeface.BOLD)
        }
      val metaPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
          color = mutedColor
          textSize = metaSizePt
          typeface = baseTypeface
        }
      val dividerPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = "#D0D5E0".toColorInt()
          strokeWidth = 0.75f
        }

      // First pass: lay out into virtual page records so we know total page count cleanly
      // without retaining large bitmaps in memory.
      val laidOutPages = mutableListOf<PrintablePagePlan>()
      var currentItems = mutableListOf<PrintableBlock>()
      var currentChapterHeader = document.chapters.firstOrNull()?.title ?: document.title
      var cursorY = contentTop

      fun flushPage() {
        if (currentItems.isNotEmpty() || laidOutPages.isEmpty()) {
          laidOutPages +=
            PrintablePagePlan(
              pageNumber = laidOutPages.size + 1,
              chapterHeader = currentChapterHeader,
              blocks = currentItems,
            )
          currentItems = mutableListOf()
        }
        cursorY = contentTop
      }

      // Cover / Title Banner block on Page 1
      val docRtl = settings.forceRtl || document.isRtl || BookItem.containsArabicScript(document.title)
      val titleLayout =
        buildStaticLayout(
          text = document.title.ifBlank { "Untitled Book" },
          paint =
            TextPaint(headingPaint).apply {
              textSize = (headingSizePt + 4f).coerceAtMost(28f)
              typeface = Typeface.create(if (docRtl) arabicTypeface else baseTypeface, Typeface.BOLD)
            },
          width = contentWidth,
          lineMult = 1.25f,
          isRtl = docRtl,
          justify = false,
        )
      currentItems += PrintableBlock(x = marginPt, y = cursorY, layout = titleLayout, fontSizePt = titleLayout.paint.textSize, isRtl = docRtl)
      cursorY += titleLayout.height + 6f

      if (document.author.isNotBlank()) {
        val authorLayout =
          buildStaticLayout(
            text = document.author,
            paint =
              TextPaint(metaPaint).apply {
                textSize = bodySizePt.coerceAtLeast(10f)
                typeface = if (BookItem.containsArabicScript(document.author)) arabicTypeface else baseTypeface
              },
            width = contentWidth,
            lineMult = 1.2f,
            isRtl = docRtl,
            justify = false,
          )
        currentItems += PrintableBlock(x = marginPt, y = cursorY, layout = authorLayout, fontSizePt = authorLayout.paint.textSize, isRtl = docRtl)
        cursorY += authorLayout.height + 16f
      }

      for (chapter in document.chapters) {
        if (isCancelled()) throw InterruptedException("Print job cancelled.")
        currentChapterHeader = chapter.title.ifBlank { document.title }
        val chRtl = settings.forceRtl || chapter.isRtl || BookItem.containsArabicScript(chapter.title)

        if (chapter.index > 0 && currentItems.isNotEmpty()) {
          flushPage()
        }

        val chTitleLayout =
          buildStaticLayout(
            text = currentChapterHeader,
            paint =
              TextPaint(headingPaint).apply {
                typeface = Typeface.create(if (chRtl) arabicTypeface else baseTypeface, Typeface.BOLD)
              },
            width = contentWidth,
            lineMult = settings.lineHeightMultiplier.coerceIn(1.2f, 1.8f),
            isRtl = chRtl,
            justify = false,
          )
        if (cursorY + chTitleLayout.height > contentBottom && currentItems.isNotEmpty()) {
          flushPage()
        }
        currentItems += PrintableBlock(x = marginPt, y = cursorY, layout = chTitleLayout, fontSizePt = headingSizePt, isRtl = chRtl)
        cursorY += chTitleLayout.height + (bodySizePt * 0.8f)

        for (paragraph in chapter.paragraphs) {
          if (isCancelled()) throw InterruptedException("Print job cancelled.")
          val cleanText = paragraph.text.trim()
          if (cleanText.isEmpty()) continue
          val paraRtl = chRtl || BookItem.containsArabicScript(cleanText)
          val chosenPaint =
            TextPaint(if (paragraph.isHeading) headingPaint else bodyPaint).apply {
              if (paraRtl) {
                typeface =
                  if (paragraph.isHeading) Typeface.create(arabicTypeface, Typeface.BOLD)
                  else arabicTypeface
              }
            }
          val layout =
            buildStaticLayout(
              text = cleanText,
              paint = chosenPaint,
              width = contentWidth,
              lineMult = settings.lineHeightMultiplier,
              isRtl = paraRtl,
              justify = settings.textAlignJustify && !paragraph.isHeading,
            )

          val blockSpacing = bodySizePt * 0.55f
          if (cursorY + layout.height <= contentBottom || currentItems.isEmpty()) {
            currentItems += PrintableBlock(x = marginPt, y = cursorY, layout = layout, fontSizePt = chosenPaint.textSize, isRtl = paraRtl)
            cursorY += layout.height + blockSpacing
          } else {
            flushPage()
            currentItems += PrintableBlock(x = marginPt, y = cursorY, layout = layout, fontSizePt = chosenPaint.textSize, isRtl = paraRtl)
            cursorY += layout.height + blockSpacing
          }
        }
      }
      flushPage()

      val totalPageCount = laidOutPages.size.coerceAtLeast(1)
      val filteredPlans =
        if (targetPages == null || targetPages.any { it == PageRange.ALL_PAGES }) {
          laidOutPages
        } else {
          laidOutPages.filter { plan ->
            val zeroIdx = plan.pageNumber - 1
            targetPages.any { range -> zeroIdx in range.start..range.end }
          }.ifEmpty { laidOutPages }
        }

      try {
        writeNativePdfDocument(
          documentTitle = document.title,
          filteredPlans = filteredPlans,
          totalPageCount = totalPageCount,
          pageWidthPt = pageWidthPt,
          pageHeightPt = pageHeightPt,
          marginPt = marginPt,
          metaPaint = metaPaint,
          dividerPaint = dividerPaint,
          output = output,
          isCancelled = isCancelled,
        )
      } catch (nativeErr: Throwable) {
        if (nativeErr is InterruptedException) throw nativeErr
        writePdfBoxFallbackDocument(
          context = context,
          documentTitle = document.title,
          filteredPlans = filteredPlans,
          totalPageCount = totalPageCount,
          pageWidthPt = pageWidthPt,
          pageHeightPt = pageHeightPt,
          marginPt = marginPt,
          fontChoice = settings.fontChoice,
          output = output,
          isCancelled = isCancelled,
        )
      }
      totalPageCount
    }

  private fun writeNativePdfDocument(
    documentTitle: String,
    filteredPlans: List<PrintablePagePlan>,
    totalPageCount: Int,
    pageWidthPt: Int,
    pageHeightPt: Int,
    marginPt: Float,
    metaPaint: TextPaint,
    dividerPaint: Paint,
    output: OutputStream,
    isCancelled: () -> Boolean,
  ) {
    val pdf = PdfDocument()
    try {
      filteredPlans.forEachIndexed { outIdx, plan ->
        if (isCancelled()) throw InterruptedException("Print job cancelled.")
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, outIdx + 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(android.graphics.Color.WHITE)

        val headerY = marginPt + 10f
        val headerText = "${documentTitle.take(38)}  •  ${plan.chapterHeader.take(36)}"
        canvas.drawText(headerText, marginPt, headerY, metaPaint)
        canvas.drawLine(marginPt, marginPt + 16f, pageWidthPt - marginPt, marginPt + 16f, dividerPaint)

        for (block in plan.blocks) {
          canvas.withTranslation(block.x, block.y) {
            block.layout.draw(this)
          }
        }

        val footerLineY = pageHeightPt - marginPt - 16f
        canvas.drawLine(marginPt, footerLineY, pageWidthPt - marginPt, footerLineY, dividerPaint)
        val footerText = "Page ${plan.pageNumber} / $totalPageCount"
        val footerW = metaPaint.measureText(footerText)
        canvas.drawText(footerText, (pageWidthPt - footerW) / 2f, pageHeightPt - marginPt - 3f, metaPaint)

        pdf.finishPage(page)
      }
      pdf.writeTo(output)
      output.flush()
    } finally {
      runCatching { pdf.close() }
    }
  }

  private fun writePdfBoxFallbackDocument(
    context: Context,
    documentTitle: String,
    filteredPlans: List<PrintablePagePlan>,
    totalPageCount: Int,
    pageWidthPt: Int,
    pageHeightPt: Int,
    marginPt: Float,
    fontChoice: ReaderFontChoice,
    output: OutputStream,
    isCancelled: () -> Boolean,
  ) {
    PDFBoxResourceLoader.init(context.applicationContext)
    PDDocument().use { pdDoc ->
      val resId =
        when (fontChoice) {
          ReaderFontChoice.ARABIC_AMIRI -> R.font.amiri
          ReaderFontChoice.ARABIC_CAIRO -> R.font.cairo
          ReaderFontChoice.ARABIC_NOTO_NASKH -> R.font.noto_naskh_arabic
          ReaderFontChoice.SERIF -> R.font.playfair_display
          ReaderFontChoice.SANS -> R.font.plus_jakarta_sans
        }
      val embeddedFont =
        runCatching {
          openFontRawStream(context, resId).use { stream -> PDType0Font.load(pdDoc, stream) }
        }.getOrNull() ?: PDType1Font.HELVETICA

      val arabicFont =
        runCatching {
          openFontRawStream(context, R.font.amiri).use { stream -> PDType0Font.load(pdDoc, stream) }
        }.getOrNull() ?: embeddedFont

      for (plan in filteredPlans) {
        if (isCancelled()) throw InterruptedException("Print job cancelled.")
        val page = PDPage(PDRectangle(pageWidthPt.toFloat(), pageHeightPt.toFloat()))
        pdDoc.addPage(page)
        PDPageContentStream(pdDoc, page).use { stream ->
          // Header
          val headerFont = if (BookItem.containsArabicScript(plan.chapterHeader)) arabicFont else embeddedFont
          stream.beginText()
          stream.setFont(headerFont, 9f)
          stream.newLineAtOffset(marginPt, pageHeightPt - marginPt - 10f)
          runCatching { stream.showText("${documentTitle.take(38)} • ${plan.chapterHeader.take(36)}") }
          stream.endText()

          for (block in plan.blocks) {
            val blockFont = if (block.isRtl) arabicFont else embeddedFont
            val lineCount = block.layout.lineCount
            for (line in 0 until lineCount) {
              val start = block.layout.getLineStart(line)
              val end = block.layout.getLineEnd(line)
              val rawLine = block.layout.text.substring(start, end).replace("\n", "").trim()
              if (rawLine.isEmpty()) continue
              val baselineY = (pageHeightPt - (block.y + block.layout.getLineBaseline(line))).coerceIn(marginPt, pageHeightPt - marginPt)
              stream.beginText()
              stream.setFont(blockFont, block.fontSizePt.coerceIn(8f, 28f))
              stream.newLineAtOffset(block.x, baselineY)
              runCatching { stream.showText(rawLine) }
              stream.endText()
            }
          }

          // Footer
          stream.beginText()
          stream.setFont(embeddedFont, 9f)
          stream.newLineAtOffset(pageWidthPt / 2f - 28f, marginPt + 4f)
          runCatching { stream.showText("Page ${plan.pageNumber} / $totalPageCount") }
          stream.endText()
        }
      }
      pdDoc.save(output)
      output.flush()
    }
  }

  private fun buildStaticLayout(
    text: String,
    paint: TextPaint,
    width: Int,
    lineMult: Float,
    isRtl: Boolean,
    justify: Boolean,
  ): StaticLayout {
    val builder =
      StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(0f, lineMult.coerceIn(1.1f, 2.2f))
        .setIncludePad(false)
        .setTextDirection(if (isRtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
    if (justify) {
      if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        builder.setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
      } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        setLegacyInterWordJustification(builder)
      }
    }
    return builder.build()
  }

  @SuppressLint("WrongConstant")
  @Suppress("DEPRECATION")
  private fun setLegacyInterWordJustification(builder: StaticLayout.Builder) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
      builder.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
    }
  }

  @SuppressLint("ResourceType")
  private fun openFontRawStream(context: Context, @FontRes resId: Int) =
    context.resources.openRawResource(resId)

  private fun loadFontTypeface(context: Context, choice: ReaderFontChoice): Typeface {
    val resId =
      when (choice) {
        ReaderFontChoice.ARABIC_AMIRI -> R.font.amiri
        ReaderFontChoice.ARABIC_CAIRO -> R.font.cairo
        ReaderFontChoice.ARABIC_NOTO_NASKH -> R.font.noto_naskh_arabic
        ReaderFontChoice.SERIF -> R.font.playfair_display
        ReaderFontChoice.SANS -> R.font.plus_jakarta_sans
      }
    return runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull()
      ?: if (choice == ReaderFontChoice.SANS) Typeface.SANS_SERIF else Typeface.SERIF
  }

  private fun loadArabicFallbackTypeface(context: Context, choice: ReaderFontChoice): Typeface {
    val resId =
      when (choice) {
        ReaderFontChoice.ARABIC_AMIRI -> R.font.amiri
        ReaderFontChoice.ARABIC_NOTO_NASKH -> R.font.noto_naskh_arabic
        else -> R.font.cairo
      }
    return runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull() ?: Typeface.DEFAULT
  }

  private fun countPdfPages(file: File): Int =
    runCatching {
      ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer -> renderer.pageCount }
      }
    }.getOrDefault(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)

  private fun sanitizeFileName(raw: String): String =
    raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").replace(Regex("_+"), "_").trim('_').take(48).ifBlank { "book" }

  fun DownloadedBookEntity.toPrintableRequest(): PrintableBookRequest {
    val fmt = runCatching { BookFormat.valueOf(format) }.getOrDefault(BookFormat.EPUB)
    return PrintableBookRequest(
      bookId = bookId,
      title = title,
      authors = authors,
      format = fmt,
      localFile = File(localFilePath),
      isDrmProtected = isDrmProtected,
      isRtl = isRtl || BookItem.containsArabicScript(title),
    )
  }

  private data class PrintableBlock(
    val x: Float,
    val y: Float,
    val layout: StaticLayout,
    val fontSizePt: Float,
    val isRtl: Boolean,
  )

  private data class PrintablePagePlan(
    val pageNumber: Int,
    val chapterHeader: String,
    val blocks: List<PrintableBlock>,
  )

  private class PdfStreamingPrintAdapter(
    private val pdfFile: File,
    private val documentTitle: String,
  ) : PrintDocumentAdapter() {
    private var totalPages: Int = PrintDocumentInfo.PAGE_COUNT_UNKNOWN
    private var colorMode: Int = PrintAttributes.COLOR_MODE_COLOR

    override fun onLayout(
      oldAttributes: PrintAttributes?,
      newAttributes: PrintAttributes,
      cancellationSignal: CancellationSignal?,
      callback: LayoutResultCallback,
      extras: Bundle?,
    ) {
      if (cancellationSignal?.isCanceled == true) {
        callback.onLayoutCancelled()
        return
      }
      colorMode = newAttributes.colorMode
      totalPages = countPdfPages(pdfFile)
      val info =
        PrintDocumentInfo.Builder(documentTitle)
          .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
          .setPageCount(totalPages)
          .build()
      callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(
      pages: Array<out PageRange>,
      destination: ParcelFileDescriptor,
      cancellationSignal: CancellationSignal?,
      callback: WriteResultCallback,
    ) {
      if (cancellationSignal?.isCanceled == true) {
        callback.onWriteCancelled()
        return
      }
      val wantsAllPages =
        pages.isEmpty() ||
          pages.any { it == PageRange.ALL_PAGES } ||
          (totalPages > 0 && pages.size == 1 && pages[0].start <= 0 && pages[0].end >= totalPages - 1)

      if (wantsAllPages && colorMode != PrintAttributes.COLOR_MODE_MONOCHROME) {
        try {
          FileInputStream(pdfFile).use { input ->
            FileOutputStream(destination.fileDescriptor).use { output ->
              val buf = ByteArray(16 * 1024)
              while (true) {
                if (cancellationSignal?.isCanceled == true) {
                  callback.onWriteCancelled()
                  return
                }
                val read = input.read(buf)
                if (read == -1) break
                output.write(buf, 0, read)
              }
              output.flush()
            }
          }
          callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (t: Throwable) {
          callback.onWriteFailed(t.localizedMessage ?: "Failed to stream PDF to print spooler.")
        }
        return
      }

      // Page-range or monochrome print: stream one page bitmap at a time and immediately recycle
      val pdfOut = PdfDocument()
      try {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            val count = renderer.pageCount
            val selectedIndices =
              (0 until count).filter { idx ->
                pages.any { it == PageRange.ALL_PAGES || idx in it.start..it.end }
              }.ifEmpty { (0 until count).toList() }

            val monoPaint =
              if (colorMode == PrintAttributes.COLOR_MODE_MONOCHROME) {
                Paint().apply {
                  colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                }
              } else {
                null
              }

            selectedIndices.forEachIndexed { outIndex, pageIdx ->
              if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
              }
              renderer.openPage(pageIdx).use { page ->
                val targetW = page.width.coerceAtLeast(DEFAULT_PAGE_WIDTH_PT)
                val targetH = page.height.coerceAtLeast(DEFAULT_PAGE_HEIGHT_PT)
                // Keep print bitmap under ~1600px on long edge to avoid memory spikes
                val scale = minOf(1600f / maxOf(page.width, page.height).toFloat(), 2.0f).coerceAtLeast(1.0f)
                val bmpW = (page.width * scale).roundToInt().coerceAtLeast(1)
                val bmpH = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bmp = createBitmap(bmpW, bmpH)
                try {
                  bmp.eraseColor(android.graphics.Color.WHITE)
                  page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                  val info = PdfDocument.PageInfo.Builder(targetW, targetH, outIndex + 1).create()
                  val outPage = pdfOut.startPage(info)
                  val canvas: Canvas = outPage.canvas
                  canvas.drawBitmap(
                    bmp,
                    null,
                    android.graphics.Rect(0, 0, targetW, targetH),
                    monoPaint,
                  )
                  pdfOut.finishPage(outPage)
                } finally {
                  bmp.recycle()
                }
              }
            }
            FileOutputStream(destination.fileDescriptor).use { out ->
              pdfOut.writeTo(out)
              out.flush()
            }
            callback.onWriteFinished(pages)
          }
        }
      } catch (t: Throwable) {
        callback.onWriteFailed(t.localizedMessage ?: "Failed while rendering selected PDF pages.")
      } finally {
        pdfOut.close()
      }
    }
  }

  private class ReflowableBookPrintAdapter(
    private val context: Context,
    private val request: PrintableBookRequest,
    private val settings: ReaderSettings,
    private val preParsedDocument: ParsedBookDocument?,
    private val documentTitle: String,
  ) : PrintDocumentAdapter() {
    private var mediaWidthPt: Int = DEFAULT_PAGE_WIDTH_PT
    private var mediaHeightPt: Int = DEFAULT_PAGE_HEIGHT_PT
    private var isMonochrome: Boolean = false
    private var cachedDoc: ParsedBookDocument? = preParsedDocument

    override fun onLayout(
      oldAttributes: PrintAttributes?,
      newAttributes: PrintAttributes,
      cancellationSignal: CancellationSignal?,
      callback: LayoutResultCallback,
      extras: Bundle?,
    ) {
      if (cancellationSignal?.isCanceled == true) {
        callback.onLayoutCancelled()
        return
      }
      mediaWidthPt = ((newAttributes.mediaSize?.widthMils ?: 8268) * 72f / 1000f).roundToInt().coerceAtLeast(300)
      mediaHeightPt = ((newAttributes.mediaSize?.heightMils ?: 11693) * 72f / 1000f).roundToInt().coerceAtLeast(400)
      isMonochrome = newAttributes.colorMode == PrintAttributes.COLOR_MODE_MONOCHROME

      val info =
        PrintDocumentInfo.Builder(documentTitle)
          .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
          .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
          .build()
      callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
      pages: Array<out PageRange>,
      destination: ParcelFileDescriptor,
      cancellationSignal: CancellationSignal?,
      callback: WriteResultCallback,
    ) {
      try {
        val doc =
          cachedDoc ?: kotlinx.coroutines.runBlocking(Dispatchers.IO) {
            loadDocumentForPrint(request)
          }.also { cachedDoc = it }
        FileOutputStream(destination.fileDescriptor).use { out ->
          val pageRanges = pages.map { it }.toTypedArray()
          generatePrintablePdfToStream(
            context = context,
            document = doc,
            settings = settings,
            output = out,
            pageWidthPt = mediaWidthPt,
            pageHeightPt = mediaHeightPt,
            targetPages = pageRanges,
            isMonochrome = isMonochrome,
            isCancelled = { cancellationSignal?.isCanceled == true },
          ).getOrThrow()
        }
        if (cancellationSignal?.isCanceled == true) {
          callback.onWriteCancelled()
        } else {
          callback.onWriteFinished(pages)
        }
      } catch (_: InterruptedException) {
        callback.onWriteCancelled()
      } catch (t: Throwable) {
        callback.onWriteFailed(t.localizedMessage ?: "Printable PDF generation failed.")
      }
    }
  }
}
