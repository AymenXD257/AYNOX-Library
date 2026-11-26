package com.example.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Zero-permission manager for user profile avatars picked via Android Photo Picker
 * (ActivityResultContracts.PickVisualMedia). Crops & persists 512x512 JPEGs inside
 * app-private storage (filesDir/avatars/).
 */
object ProfilePhotoManager {

  const val DIR_AVATARS = "avatars"
  private const val AVATAR_OUTPUT_PX = 512

  suspend fun decodePreviewBitmap(
    context: Context,
    sourceUri: Uri,
    maxDimensionPx: Int = 1080,
  ): Result<Bitmap> =
    withContext(Dispatchers.IO) {
      runCatching { decodeOrientedBitmap(context, sourceUri, maxDimensionPx) }
    }

  suspend fun cropAndSaveAvatar(
    context: Context,
    sourceUri: Uri,
    zoom: Float = 1f,
    offsetNormX: Float = 0f,
    offsetNormY: Float = 0f,
    previousPath: String? = null,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val dir = File(context.filesDir, DIR_AVATARS).apply { mkdirs() }
        val outFile = File(dir, "avatar_${System.currentTimeMillis()}.jpg")
        val src = decodeOrientedBitmap(context, sourceUri, maxDimensionPx = 1440)
        val output = createBitmap(AVATAR_OUTPUT_PX, AVATAR_OUTPUT_PX)
        try {
          val canvas = Canvas(output)
          val minSide = min(src.width, src.height).toFloat().coerceAtLeast(1f)
          val safeZoom = zoom.coerceIn(1f, 4f)
          val cropSize = (minSide / safeZoom).coerceIn(16f, minSide)
          val maxShiftX = ((src.width - cropSize) / 2f).coerceAtLeast(0f)
          val maxShiftY = ((src.height - cropSize) / 2f).coerceAtLeast(0f)
          val centerX = (src.width / 2f) - (offsetNormX.coerceIn(-1f, 1f) * maxShiftX)
          val centerY = (src.height / 2f) - (offsetNormY.coerceIn(-1f, 1f) * maxShiftY)
          val left = (centerX - cropSize / 2f).coerceIn(0f, (src.width - cropSize).coerceAtLeast(0f))
          val top = (centerY - cropSize / 2f).coerceIn(0f, (src.height - cropSize).coerceAtLeast(0f))
          val srcRect =
            Rect(
              left.toInt(),
              top.toInt(),
              (left + cropSize).toInt().coerceAtMost(src.width),
              (top + cropSize).toInt().coerceAtMost(src.height),
            )
          val dstRect = RectF(0f, 0f, AVATAR_OUTPUT_PX.toFloat(), AVATAR_OUTPUT_PX.toFloat())
          val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
          canvas.drawBitmap(src, srcRect, dstRect, paint)

          FileOutputStream(outFile).use { fos ->
            output.compress(Bitmap.CompressFormat.JPEG, 90, fos)
            fos.flush()
          }
        } finally {
          src.recycle()
          output.recycle()
        }

        if (!previousPath.isNullOrBlank() && previousPath != outFile.absolutePath) {
          LocalMediaStorage.deleteManagedFileIfUnused(context, previousPath, DIR_AVATARS)
        }
        outFile.absolutePath
      }
    }

  fun deleteSavedAvatar(context: Context, currentPath: String?) {
    LocalMediaStorage.deleteManagedFileIfUnused(context, currentPath, DIR_AVATARS)
  }

  private fun decodeOrientedBitmap(
    context: Context,
    sourceUri: Uri,
    maxDimensionPx: Int,
  ): Bitmap {
    val orientation =
      runCatching {
        context.contentResolver.openInputStream(sourceUri)?.use { inp ->
          ExifInterface(inp).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
          )
        } ?: ExifInterface.ORIENTATION_NORMAL
      }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(sourceUri)?.use { inp ->
      BitmapFactory.decodeStream(inp, null, bounds)
    }

    val decodeOpts =
      if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        BitmapFactory.Options().apply {
          inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx, maxDimensionPx)
        }
      } else {
        BitmapFactory.Options()
      }

    val decoded =
      context.contentResolver.openInputStream(sourceUri)?.use { inp ->
        BitmapFactory.decodeStream(inp, null, decodeOpts)
      } ?: error("Unable to read selected image")

    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
      else -> return decoded
    }

    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (rotated !== decoded) decoded.recycle()
    return rotated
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
}
