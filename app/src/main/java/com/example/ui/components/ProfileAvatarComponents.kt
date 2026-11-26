package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.example.core.i18n.LocalAynoxStrings
import com.example.core.media.ProfilePhotoManager
import java.io.File

@Composable
fun UserProfileAvatar(
  avatarPath: String?,
  displayName: String,
  size: Dp = 44.dp,
  showCameraBadge: Boolean = false,
  onClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val trimmedPath = remember(avatarPath) { avatarPath?.trim()?.takeIf { it.isNotEmpty() } }
  var imageLoaded by remember(trimmedPath) { mutableStateOf(false) }
  var imageFailed by remember(trimmedPath) { mutableStateOf(false) }
  val initial = remember(displayName) {
    displayName.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()
  }

  Box(
    modifier =
      modifier
        .size(size)
        .let { m -> if (onClick != null) m.clickable(onClick = onClick) else m },
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.primaryContainer,
      modifier =
        Modifier
          .fillMaxSize()
          .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), CircleShape),
    ) {
      Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        if (!imageLoaded) {
          if (initial.isNotBlank()) {
            Text(
              text = initial,
              style =
                if (size >= 52.dp) MaterialTheme.typography.titleLarge
                else MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          } else {
            Icon(
              imageVector = Icons.Filled.Person,
              contentDescription = displayName,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(size * 0.55f),
            )
          }
        }
        if (trimmedPath != null && !imageFailed) {
          val request =
            remember(trimmedPath, context) {
              ImageRequest.Builder(context)
                .data(File(trimmedPath))
                .size(192, 192)
                .crossfade(false)
                .build()
            }
          AsyncImage(
            model = request,
            contentDescription = displayName,
            contentScale = ContentScale.Crop,
            onState = { state ->
              when (state) {
                is AsyncImagePainter.State.Success -> {
                  imageLoaded = true
                  imageFailed = false
                }
                is AsyncImagePainter.State.Error -> {
                  imageLoaded = false
                  imageFailed = true
                }
                else -> Unit
              }
            },
            modifier = Modifier.fillMaxSize().clip(CircleShape),
          )
        }
      }
    }

    if (showCameraBadge) {
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        modifier =
          Modifier
            .align(Alignment.BottomEnd)
            .size((size * 0.34f).coerceAtLeast(20.dp))
            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Filled.CameraAlt,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size((size * 0.2f).coerceAtLeast(12.dp)),
          )
        }
      }
    }
  }
}

@Composable
fun ProfilePhotoCropDialog(
  sourceUri: Uri,
  onDismiss: () -> Unit,
  onConfirmSave: (zoom: Float, offsetNormX: Float, offsetNormY: Float) -> Unit,
) {
  val context = LocalContext.current
  val strings = LocalAynoxStrings.current
  var previewBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
  var loadError by remember(sourceUri) { mutableStateOf<String?>(null) }
  var zoom by remember(sourceUri) { mutableFloatStateOf(1.1f) }
  var offsetNormX by remember(sourceUri) { mutableFloatStateOf(0f) }
  var offsetNormY by remember(sourceUri) { mutableFloatStateOf(0f) }
  var boxWidthPx by remember { mutableFloatStateOf(240f) }
  var boxHeightPx by remember { mutableFloatStateOf(240f) }

  LaunchedEffect(sourceUri) {
    loadError = null
    ProfilePhotoManager.decodePreviewBitmap(context, sourceUri)
      .onSuccess { previewBitmap = it }
      .onFailure { loadError = it.localizedMessage ?: "Failed to load image" }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(strings.cropPhotoTitle) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().testTag("profile_crop_dialog"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(240.dp)
              .clip(RoundedCornerShape(16.dp))
              .background(Color.Black.copy(alpha = 0.85f))
              .onSizeChanged {
                boxWidthPx = it.width.toFloat().coerceAtLeast(1f)
                boxHeightPx = it.height.toFloat().coerceAtLeast(1f)
              }
              .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                  change.consume()
                  val sens = 2.2f / (boxWidthPx.coerceAtLeast(1f))
                  offsetNormX = (offsetNormX + dragAmount.x * sens).coerceIn(-1f, 1f)
                  offsetNormY = (offsetNormY + dragAmount.y * sens).coerceIn(-1f, 1f)
                }
              },
          contentAlignment = Alignment.Center,
        ) {
          when {
            previewBitmap != null -> {
              val bmp = previewBitmap!!
              Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = strings.cropPhotoTitle,
                contentScale = ContentScale.Crop,
                modifier =
                  Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                      scaleX = zoom,
                      scaleY = zoom,
                      translationX = offsetNormX * (boxWidthPx * 0.28f),
                      translationY = offsetNormY * (boxHeightPx * 0.28f),
                    ),
              )
            }
            loadError != null -> {
              Text(loadError!!, style = MaterialTheme.typography.bodySmall, color = Color.White, modifier = Modifier.padding(12.dp))
            }
            else -> {
              CircularProgressIndicator(color = Color.White)
            }
          }

          // Circular mask overlay
          Canvas(modifier = Modifier.fillMaxSize()) {
            val circleRadius = size.minDimension * 0.44f
            val circlePath =
              Path().apply {
                addOval(
                  androidx.compose.ui.geometry.Rect(
                    left = (size.width / 2f) - circleRadius,
                    top = (size.height / 2f) - circleRadius,
                    right = (size.width / 2f) + circleRadius,
                    bottom = (size.height / 2f) + circleRadius,
                  ),
                )
              }
            clipPath(circlePath, clipOp = ClipOp.Difference) {
              drawRect(color = Color.Black.copy(alpha = 0.56f))
            }
            drawCircle(
              color = Color.White.copy(alpha = 0.9f),
              radius = circleRadius,
              style = Stroke(width = 2.dp.toPx()),
            )
          }
        }

        Text(
          text = strings.cropDragHint,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(strings.zoomLabel, style = MaterialTheme.typography.labelMedium)
            Text("${String.format(java.util.Locale.US, "%.1fx", zoom)}", style = MaterialTheme.typography.labelMedium)
          }
          Slider(
            value = zoom,
            onValueChange = { zoom = it },
            valueRange = 1f..3.5f,
            modifier = Modifier.testTag("profile_crop_zoom_slider"),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmSave(zoom, offsetNormX, offsetNormY) },
        enabled = previewBitmap != null,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("profile_crop_save_btn"),
      ) {
        Text(strings.save)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("profile_crop_cancel_btn"),
      ) {
        Text(strings.cancel)
      }
    },
  )
}
