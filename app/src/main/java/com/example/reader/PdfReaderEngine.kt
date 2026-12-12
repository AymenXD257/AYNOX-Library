package com.example.reader

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import java.io.Closeable
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

interface PdfPageBackend : Closeable {
  val pageCount: Int
  fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap
}

private class AndroidPdfPageBackend(file: File) : PdfPageBackend {
  private val closed = AtomicBoolean(false)
  private val renderLock = Any()
  private val pfd: ParcelFileDescriptor =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  private val renderer: PdfRenderer =
    try {
      PdfRenderer(pfd)
    } catch (t: Throwable) {
      runCatching { pfd.close() }
      throw t
    }

  override val pageCount: Int
    get() =
      synchronized(renderLock) {
        if (closed.get()) 0 else runCatching { renderer.pageCount }.getOrDefault(0)
      }

  override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap {
    synchronized(renderLock) {
      check(!closed.get()) { "PDF renderer has already been closed." }
      val total = renderer.pageCount
      check(total > 0) { "PDF contains no renderable pages." }
      val safeIndex = pageIndex.coerceIn(0, total - 1)
      return renderer.openPage(safeIndex).use { page ->
        val safeWidth = targetWidthPx.coerceIn(240, 2800)
        val height =
          ((page.height.toFloat() / page.width.coerceAtLeast(1)) * safeWidth)
            .toInt()
            .coerceIn(240, 4200)
        val bitmap = createBitmap(safeWidth, height)
        try {
          val canvas = Canvas(bitmap)
          canvas.drawColor(Color.WHITE)
          page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
          bitmap
        } catch (t: Throwable) {
          if (!bitmap.isRecycled) runCatching { bitmap.recycle() }
          throw t
        }
      }
    }
  }

  override fun close() {
    if (!closed.compareAndSet(false, true)) return
    synchronized(renderLock) {
      runCatching { renderer.close() }
      runCatching { pfd.close() }
    }
  }
}

class PdfReaderEngine internal constructor(
  private val backend: PdfPageBackend,
  context: Context? = null,
) : Closeable {
  constructor(file: File, context: Context? = null) : this(AndroidPdfPageBackend(file), context)

  private val mutex = Mutex()
  private val closed = AtomicBoolean(false)

  private val isLowRamDevice: Boolean =
    runCatching {
      val am = context?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      am?.isLowRamDevice == true
    }.getOrDefault(false)

  // Strict bounded 2-slot cache: holds at most active page + 1 curl neighbor at a time.
  private val cachedBitmaps = LinkedHashMap<Pair<Int, Boolean>, Bitmap>(2, 0.75f, true)
  private val cachedWidths = HashMap<Pair<Int, Boolean>, Int>(4)

  val pageCount: Int
    get() = if (closed.get()) 0 else runCatching { backend.pageCount }.getOrDefault(0)

  val cachedEntryCount: Int
    get() = cachedBitmaps.size

  fun maxSafeRenderWidthPx(requestedWidthPx: Int): Int {
    val ceiling = if (isLowRamDevice) 820 else 1180
    return requestedWidthPx.coerceIn(480, ceiling)
  }

  fun maxSafeZoomedRenderWidthPx(
    baseViewportWidthPx: Int,
    zoomScale: Float = 1f,
  ): Int {
    if (zoomScale <= 1.05f) return maxSafeRenderWidthPx(baseViewportWidthPx)
    val zoomedCeiling = if (isLowRamDevice) 1440 else 2560
    val desired = (baseViewportWidthPx.coerceAtLeast(480) * zoomScale.coerceIn(1f, 8f)).toInt()
    return desired.coerceIn(480, zoomedCeiling)
  }

  suspend fun renderPage(
    pageIndex: Int,
    targetWidthPx: Int = 1080,
    nightInvert: Boolean = false,
    zoomScale: Float = 1f,
  ): Bitmap =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        check(!closed.get()) { "PDF reader is closed." }
        val total = backend.pageCount
        check(total > 0) { "PDF has no readable pages." }
        val safeIndex = pageIndex.coerceIn(0, total - 1)
        val key = safeIndex to nightInvert
        val width = maxSafeZoomedRenderWidthPx(targetWidthPx, zoomScale)
        val widthTolerance = if (zoomScale <= 1.05f) 128 else 72
        cachedBitmaps[key]?.let { existing ->
          val existingWidth = cachedWidths[key] ?: existing.width
          if (!existing.isRecycled && kotlin.math.abs(existingWidth - width) <= widthTolerance) {
            return@withContext existing
          }
        }

        val rendered = renderWithOomFallback(safeIndex, width, nightInvert)
        cachedBitmaps[key] = rendered
        cachedWidths[key] = rendered.width
        trimCacheTo(maxEntries = 2, keepKey = key)
        rendered
      }
    }

  private fun renderWithOomFallback(
    safeIndex: Int,
    requestedWidth: Int,
    nightInvert: Boolean,
  ): Bitmap {
    var attemptWidth = requestedWidth
    var lastOom: OutOfMemoryError? = null
    repeat(3) {
      try {
        val raw = backend.renderPageBitmap(safeIndex, attemptWidth)
        return if (nightInvert) invertBitmap(raw) else raw
      } catch (oom: OutOfMemoryError) {
        lastOom = oom
        cachedBitmaps.clear()
        cachedWidths.clear()
        System.gc()
        attemptWidth = (attemptWidth / 2).coerceAtLeast(360)
      }
    }
    throw IllegalStateException("Insufficient memory to render PDF page ${safeIndex + 1}.", lastOom)
  }

  suspend fun getCachedOrRenderNeighbor(
    pageIndex: Int,
    targetWidthPx: Int = 1080,
    nightInvert: Boolean = false,
    zoomScale: Float = 1f,
  ): Bitmap? {
    if (closed.get() || pageIndex < 0 || pageIndex >= backend.pageCount) return null
    return renderPage(pageIndex, targetWidthPx, nightInvert, zoomScale)
  }

  suspend fun pruneCacheToActivePage(activePage: Int, nightInvert: Boolean) {
    withContext(Dispatchers.IO) {
      mutex.withLock {
        if (closed.get()) return@withLock
        val keepKey = activePage to nightInvert
        val iter = cachedBitmaps.entries.iterator()
        while (iter.hasNext()) {
          val entry = iter.next()
          if (entry.key != keepKey) {
            cachedWidths.remove(entry.key)
            iter.remove()
          }
        }
      }
    }
  }

  private fun trimCacheTo(maxEntries: Int, keepKey: Pair<Int, Boolean>) {
    val iter = cachedBitmaps.entries.iterator()
    while (cachedBitmaps.size > maxEntries && iter.hasNext()) {
      val entry = iter.next()
      if (entry.key != keepKey) {
        cachedWidths.remove(entry.key)
        iter.remove()
      }
    }
  }

  private fun invertBitmap(src: Bitmap): Bitmap {
    if (src.isMutable && src.width > 0 && src.height > 0) {
      val width = src.width
      val height = src.height
      val row = IntArray(width)
      for (y in 0 until height) {
        src.getPixels(row, 0, width, 0, y, width, 1)
        for (x in 0 until width) {
          row[x] = row[x] xor 0x00FFFFFF
        }
        src.setPixels(row, 0, width, 0, y, width, 1)
      }
      return src
    }
    return try {
      val paint = android.graphics.Paint()
      val matrix =
        android.graphics.ColorMatrix(
          floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
          ),
        )
      paint.colorFilter = android.graphics.ColorMatrixColorFilter(matrix)
      val out = createBitmap(src.width, src.height)
      Canvas(out).drawBitmap(src, 0f, 0f, paint)
      src.recycle()
      out
    } catch (oom: OutOfMemoryError) {
      if (!src.isRecycled) runCatching { src.recycle() }
      throw oom
    }
  }

  override fun close() {
    if (!closed.compareAndSet(false, true)) return
    cachedBitmaps.clear()
    cachedWidths.clear()
    runCatching { backend.close() }
  }
}
