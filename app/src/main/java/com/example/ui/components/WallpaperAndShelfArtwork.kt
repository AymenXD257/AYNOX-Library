package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import com.example.data.local.WallpaperPreset
import com.example.ui.theme.parseHexColorOrDefault
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ShelfCoverPreset(
  val id: String,
  val labelEn: String,
  val labelAr: String,
  val labelFr: String,
  val defaultColorHex: String,
  val icon: ImageVector,
) {
  UNIVERSITY("UNIVERSITY", "University", "الجامعة", "Université", "#3B82F6", Icons.Filled.School),
  PROGRAMMING("PROGRAMMING", "Programming", "البرمجة", "Programmation", "#0EA5E9", Icons.Filled.Code),
  NOVELS("NOVELS", "Novels", "الروايات", "Romans", "#EC4899", Icons.Filled.AutoStories),
  FAVORITES("FAVORITES", "Favorites", "المفضلة", "Favoris", "#F43F5E", Icons.Filled.Favorite),
  DEFAULT("DEFAULT", "Classic Shelf", "رف كلاسيكي", "Étagère", "#7C4DFF", Icons.Filled.FolderSpecial);

  companion object {
    fun fromId(id: String?): ShelfCoverPreset =
      entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DEFAULT
  }
}

val ShelfColorPaletteHex =
  listOf(
    "#7C4DFF",
    "#3B82F6",
    "#10B981",
    "#F59E0B",
    "#EC4899",
    "#F43F5E",
    "#8B5CF6",
    "#14B8A6",
  )

@Composable
fun rememberDecodedLocalBitmap(path: String?, maxSidePx: Int = 960): Bitmap? {
  val bitmap by
    produceState<Bitmap?>(initialValue = null, key1 = path, key2 = maxSidePx) {
      value =
        if (path.isNullOrBlank()) {
          null
        } else {
          withContext(Dispatchers.IO) {
            runCatching {
              val f = File(path)
              if (!f.exists() || !f.isFile) return@runCatching null
              val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
              BitmapFactory.decodeFile(f.absolutePath, bounds)
              var sample = 1
              while ((bounds.outWidth / sample) > maxSidePx || (bounds.outHeight / sample) > maxSidePx) {
                sample *= 2
              }
              BitmapFactory.decodeFile(
                f.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) },
              )
            }.getOrNull()
          }
        }
    }
  return bitmap
}

@Composable
fun AppWallpaperLayer(
  preset: WallpaperPreset,
  customPath: String?,
  isDarkTheme: Boolean,
  modifier: Modifier = Modifier,
) {
  val customBitmap = rememberDecodedLocalBitmap(customPath, maxSidePx = 1080)
  if (customBitmap != null) {
    Box(modifier = modifier.fillMaxSize()) {
      Image(
        bitmap = customBitmap.asImageBitmap(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      val scrimColor =
        MaterialTheme.colorScheme.background.copy(
          alpha = if (isDarkTheme) 0.74f else 0.78f,
        )
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(scrimColor),
      )
    }
    return
  }

  if (preset == WallpaperPreset.NONE) return

  Box(modifier = modifier.fillMaxSize()) {
    WallpaperPresetArtwork(
      preset = preset,
      modifier = Modifier.fillMaxSize(),
    )
    // Readability scrim tailored to active theme polarity
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(
            MaterialTheme.colorScheme.background.copy(
              alpha = if (isDarkTheme) 0.65f else 0.73f,
            ),
          ),
    )
  }
}

@Composable
fun WallpaperPresetArtwork(
  preset: WallpaperPreset,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    when (preset) {
      WallpaperPreset.NONE -> {
        drawRect(Color.Transparent)
      }
      WallpaperPreset.GALAXY_NEBULA -> {
        drawRect(
          brush =
            Brush.linearGradient(
              colors = listOf(Color(0xFF0A061C), Color(0xFF281259), Color(0xFF5D1F8E), Color(0xFF130B2E)),
              start = Offset.Zero,
              end = Offset(w, h),
            ),
        )
        drawCircle(
          brush = Brush.radialGradient(listOf(Color(0x88C084FC), Color.Transparent), center = Offset(w * 0.28f, h * 0.35f), radius = w * 0.55f),
          radius = w * 0.55f,
          center = Offset(w * 0.28f, h * 0.35f),
        )
        drawCircle(
          brush = Brush.radialGradient(listOf(Color(0x7738BDF8), Color.Transparent), center = Offset(w * 0.78f, h * 0.7f), radius = w * 0.45f),
          radius = w * 0.45f,
          center = Offset(w * 0.78f, h * 0.7f),
        )
        val stars = listOf(0.15f to 0.2f, 0.42f to 0.14f, 0.72f to 0.25f, 0.85f to 0.48f, 0.22f to 0.65f, 0.58f to 0.78f, 0.4f to 0.52f)
        stars.forEachIndexed { idx, (sx, sy) ->
          drawCircle(
            color = Color.White.copy(alpha = if (idx % 2 == 0) 0.75f else 0.45f),
            radius = if (idx % 3 == 0) 2.5f else 1.5f,
            center = Offset(w * sx, h * sy),
          )
        }
      }
      WallpaperPreset.SUNSET_PEAKS -> {
        drawRect(
          brush =
            Brush.verticalGradient(
              colors = listOf(Color(0xFF2A1449), Color(0xFF7C2D6D), Color(0xFFF97316), Color(0xFFFDE047)),
            ),
        )
        drawCircle(
          color = Color(0xAAFEF08A),
          radius = minOf(w, h) * 0.16f,
          center = Offset(w * 0.52f, h * 0.48f),
        )
        val backRidge =
          Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * 0.68f)
            lineTo(w * 0.28f, h * 0.52f)
            lineTo(w * 0.56f, h * 0.64f)
            lineTo(w * 0.84f, h * 0.48f)
            lineTo(w, h * 0.62f)
            lineTo(w, h)
            close()
          }
        drawPath(backRidge, color = Color(0xFF3F1D5B), style = Fill)
        val frontRidge =
          Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * 0.8f)
            lineTo(w * 0.35f, h * 0.66f)
            lineTo(w * 0.72f, h * 0.79f)
            lineTo(w, h * 0.7f)
            lineTo(w, h)
            close()
          }
        drawPath(frontRidge, color = Color(0xFF190C2B), style = Fill)
      }
      WallpaperPreset.FOREST_PATH -> {
        drawRect(
          brush =
            Brush.verticalGradient(
              colors = listOf(Color(0xFF0A241C), Color(0xFF154734), Color(0xFF226F54), Color(0xFF0C221B)),
            ),
        )
        drawCircle(
          brush = Brush.radialGradient(listOf(Color(0x66BBF7D0), Color.Transparent), center = Offset(w * 0.5f, h * 0.25f), radius = w * 0.45f),
          radius = w * 0.45f,
          center = Offset(w * 0.5f, h * 0.25f),
        )
        listOf(0.12f, 0.28f, 0.72f, 0.88f).forEachIndexed { i, xFrac ->
          val canopyW = w * 0.18f
          val baseTop = h * (0.28f + (i % 2) * 0.08f)
          val tree =
            Path().apply {
              moveTo(w * xFrac, baseTop)
              lineTo(w * xFrac - canopyW, h * 0.9f)
              lineTo(w * xFrac + canopyW, h * 0.9f)
              close()
            }
          drawPath(tree, color = Color(0x99061A14), style = Fill)
        }
      }
      WallpaperPreset.OCEAN_HORIZON -> {
        drawRect(
          brush =
            Brush.verticalGradient(
              colors = listOf(Color(0xFF082F49), Color(0xFF0284C7), Color(0xFF38BDF8), Color(0xFF0C4A6E)),
            ),
        )
        drawCircle(
          brush = Brush.radialGradient(listOf(Color(0x88E0F2FE), Color.Transparent), center = Offset(w * 0.7f, h * 0.3f), radius = w * 0.38f),
          radius = w * 0.38f,
          center = Offset(w * 0.7f, h * 0.3f),
        )
        val wave =
          Path().apply {
            moveTo(0f, h * 0.62f)
            cubicTo(w * 0.3f, h * 0.56f, w * 0.65f, h * 0.7f, w, h * 0.6f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
          }
        drawPath(wave, color = Color(0xAA075985), style = Fill)
      }
      WallpaperPreset.SAKURA_BLOOM -> {
        drawRect(
          brush =
            Brush.linearGradient(
              colors = listOf(Color(0xFF3D1732), Color(0xFF9D346C), Color(0xFFF472B6), Color(0xFFFCE7F3)),
              start = Offset(0f, 0f),
              end = Offset(w, h),
            ),
        )
        listOf(0.2f to 0.3f, 0.55f to 0.2f, 0.8f to 0.45f, 0.35f to 0.7f).forEachIndexed { idx, (px, py) ->
          drawCircle(
            color = Color(0x77FDF2F8),
            radius = w * (0.07f + (idx % 2) * 0.03f),
            center = Offset(w * px, h * py),
          )
        }
      }
      WallpaperPreset.AURORA_WAVES -> {
        drawRect(
          brush =
            Brush.linearGradient(
              colors = listOf(Color(0xFF0B1026), Color(0xFF311B92), Color(0xFF7C3AED), Color(0xFF0F766E)),
              start = Offset(0f, h),
              end = Offset(w, 0f),
            ),
        )
        val ribbon =
          Path().apply {
            moveTo(0f, h * 0.55f)
            cubicTo(w * 0.25f, h * 0.28f, w * 0.65f, h * 0.78f, w, h * 0.36f)
            lineTo(w, h * 0.56f)
            cubicTo(w * 0.65f, h * 0.94f, w * 0.25f, h * 0.48f, 0f, h * 0.74f)
            close()
          }
        drawPath(
          ribbon,
          brush = Brush.horizontalGradient(listOf(Color(0x8834D399), Color(0x88A78BFA), Color(0x88F472B6))),
          style = Fill,
        )
      }
    }
  }
}

@Composable
fun ShelfCoverBannerArtwork(
  coverPresetId: String,
  colorHex: String,
  customCoverPath: String?,
  modifier: Modifier = Modifier,
) {
  val customBitmap = rememberDecodedLocalBitmap(customCoverPath, maxSidePx = 560)
  val baseColor = parseHexColorOrDefault(colorHex, Color(0xFF7C4DFF))
  val preset = ShelfCoverPreset.fromId(coverPresetId)

  Box(modifier = modifier) {
    if (customBitmap != null) {
      Image(
        bitmap = customBitmap.asImageBitmap(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(
              Brush.horizontalGradient(
                listOf(Color(0xB8090D1C), baseColor.copy(alpha = 0.45f)),
              ),
            ),
      )
    } else {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val endTint =
          when (preset) {
            ShelfCoverPreset.UNIVERSITY -> Color(0xFF1E3A8A)
            ShelfCoverPreset.PROGRAMMING -> Color(0xFF0F172A)
            ShelfCoverPreset.NOVELS -> Color(0xFF9D174D)
            ShelfCoverPreset.FAVORITES -> Color(0xFFBE123C)
            ShelfCoverPreset.DEFAULT -> Color(0xFF311B92)
          }
        drawRect(
          brush =
            Brush.linearGradient(
              colors = listOf(baseColor, endTint),
              start = Offset.Zero,
              end = Offset(w, h),
            ),
        )
        drawCircle(
          color = Color.White.copy(alpha = 0.12f),
          radius = h * 0.65f,
          center = Offset(w * 0.85f, h * 0.2f),
        )
        drawCircle(
          color = Color.White.copy(alpha = 0.08f),
          radius = h * 0.48f,
          center = Offset(w * 0.15f, h * 0.95f),
        )
      }
      Icon(
        imageVector = preset.icon,
        contentDescription = null,
        tint = Color.White.copy(alpha = 0.24f),
        modifier = Modifier.align(Alignment.CenterEnd).fillMaxSize(0.45f),
      )
    }
  }
}
