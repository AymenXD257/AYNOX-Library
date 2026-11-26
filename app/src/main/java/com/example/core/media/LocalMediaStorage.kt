package com.example.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.scale
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight zero-permission helper that copies images selected via Android Photo Picker
 * (ActivityResultContracts.PickVisualMedia) into app-private storage (filesDir),
 * downscaling large photos cleanly to keep memory and storage minimal.
 */
object LocalMediaStorage {

  const val DIR_WALLPAPERS = "wallpapers"
  const val DIR_SHELF_COVERS = "shelf_covers"

  suspend fun copySelectedImageToInternal(
    context: Context,
    sourceUri: Uri,
    folderName: String,
    filePrefix: String,
    maxDimensionPx: Int = 1080,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val dir = File(context.filesDir, folderName).apply { mkdirs() }
        val outFile = File(dir, "${filePrefix}_${System.currentTimeMillis()}.jpg")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use { stream ->
          BitmapFactory.decodeStream(stream, null, bounds)
        }

        val decodeOpts =
          if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            BitmapFactory.Options().apply {
              inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx, maxDimensionPx)
            }
          } else {
            BitmapFactory.Options()
          }

        val bitmap =
          context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
          } ?: error("Unable to decode selected image")

        try {
          val scaled = scaleDownIfNeeded(bitmap, maxDimensionPx)
          try {
            FileOutputStream(outFile).use { fos ->
              scaled.compress(Bitmap.CompressFormat.JPEG, 86, fos)
              fos.flush()
            }
          } finally {
            if (scaled !== bitmap) scaled.recycle()
          }
        } finally {
          bitmap.recycle()
        }

        outFile.absolutePath
      }
    }

  fun deleteManagedFileIfUnused(context: Context, path: String?, folderName: String) {
    if (path.isNullOrBlank()) return
    val managedDir = File(context.filesDir, folderName)
    val file = File(path)
    runCatching {
      if (file.exists() && file.canonicalPath.startsWith(managedDir.canonicalPath)) {
        file.delete()
      }
    }
  }

  private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
    var inSampleSize = 1
    if (height > reqHeight || width > reqWidth) {
      val halfHeight = height / 2
      val halfWidth = width / 2
      while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
        inSampleSize *= 2
      }
    }
    return inSampleSize.coerceAtLeast(1)
  }

  private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimensionPx: Int): Bitmap {
    val maxSide = maxOf(bitmap.width, bitmap.height)
    if (maxSide <= maxDimensionPx || maxSide <= 0) return bitmap
    val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
    val newW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
    return bitmap.scale(newW, newH)
  }
}
