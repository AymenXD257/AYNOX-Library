package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Pure gesture and page-curl physics math shared between UI rendering and unit tests.
 */
object PageCurlPhysics {

  /**
   * Maps horizontal drag sign to page delta (+1 = next page, -1 = previous page) respecting LTR vs RTL.
   * - LTR: drag left (dx < 0) -> Next (+1); drag right (dx > 0) -> Previous (-1)
   * - RTL: drag right (dx > 0) -> Next (+1); drag left (dx < 0) -> Previous (-1)
   */
  fun resolveDragPageDelta(dragDx: Float, isRtl: Boolean): Int {
    if (abs(dragDx) < 0.5f) return 0
    return if (isRtl) {
      if (dragDx > 0f) 1 else -1
    } else {
      if (dragDx < 0f) 1 else -1
    }
  }

  /**
   * Maps an edge tap (onLeftEdge = true/false) to page delta (+1 = next, -1 = previous) respecting LTR vs RTL.
   */
  fun resolveEdgeTapDelta(isLeftEdge: Boolean, isRtl: Boolean): Int =
    if (isRtl) {
      if (isLeftEdge) 1 else -1
    } else {
      if (isLeftEdge) -1 else 1
    }

  /**
   * Computes normalized curl progress [0f, 1f] from drag distance relative to page width.
   */
  fun computeProgress(dragDistancePx: Float, widthPx: Float): Float {
    val safeWidth = widthPx.coerceAtLeast(1f)
    return (abs(dragDistancePx) / (safeWidth * 0.72f)).coerceIn(0f, 1f)
  }

  /**
   * Determines whether releasing a drag commits the page turn based on progress threshold or flick velocity.
   */
  fun shouldCommitTurn(
    progress: Float,
    directionalVelocityPxPerSec: Float,
    commitProgressThreshold: Float = 0.26f,
    commitVelocityThreshold: Float = 520f,
  ): Boolean {
    return progress >= commitProgressThreshold ||
      (progress > 0.04f && directionalVelocityPxPerSec >= commitVelocityThreshold)
  }

  fun computeShadowAlpha(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return (kotlin.math.sin(p * Math.PI).toFloat() * 0.42f).coerceIn(0f, 0.45f)
  }
}

/**
 * Computes the clipped reveal polygon, curled corner backface flap path, and crease line
 * for a lightweight Compose Canvas page curl.
 *
 * When turning forward in LTR (or turning backward in RTL), the fold peels from the right side.
 * When turning forward in RTL (or turning backward in LTR), the fold peels from the left side.
 */
internal data class CurlGeometry(
  val topLayerClip: Path,
  val backfaceFlap: Path,
  val creaseStart: Offset,
  val creaseEnd: Offset,
  val clipKeepLeftSide: Boolean,
)

internal fun buildCurlGeometry(
  width: Float,
  height: Float,
  progress: Float,
  anchorYRatio: Float,
  isRtl: Boolean,
  isForwardTurn: Boolean,
): CurlGeometry {
  val p = progress.coerceIn(0f, 1f)
  val safeY = anchorYRatio.coerceIn(0.12f, 0.88f)
  val skew = (0.5f - safeY) * height * 0.24f * kotlin.math.sin(p * Math.PI).toFloat().coerceAtLeast(0.15f)

  val clipKeepLeftSide = !isRtl
  val foldX =
    when {
      clipKeepLeftSide && isForwardTurn -> width * (1f - p)
      clipKeepLeftSide && !isForwardTurn -> width * p
      !clipKeepLeftSide && isForwardTurn -> width * p
      else -> width * (1f - p)
    }

  val topClip = Path()
  val flap = Path()

  return if (clipKeepLeftSide) {
    val topCreaseX = (foldX - skew).coerceIn(-width * 0.2f, width * 1.15f)
    val bottomCreaseX = (foldX + skew).coerceIn(-width * 0.2f, width * 1.15f)

    // Keep left region [0 .. creaseX] of the top layer
    topClip.moveTo(0f, 0f)
    topClip.lineTo(topCreaseX, 0f)
    topClip.lineTo(bottomCreaseX, height)
    topClip.lineTo(0f, height)
    topClip.close()

    val flapWidth = (width * kotlin.math.sin(p * Math.PI).toFloat() * 0.34f).coerceAtLeast(16f * p)
    val tipTopX = (topCreaseX - flapWidth * 0.85f).coerceAtLeast(-width * 0.2f)
    val tipBottomX = (bottomCreaseX - flapWidth * 1.05f).coerceAtLeast(-width * 0.2f)
    val midX = (tipTopX + tipBottomX) * 0.5f - flapWidth * 0.14f
    val midY = height * safeY

    flap.moveTo(topCreaseX, 0f)
    flap.lineTo(bottomCreaseX, height)
    flap.lineTo(tipBottomX, height)
    flap.quadraticTo(midX, midY, tipTopX, 0f)
    flap.close()

    CurlGeometry(
      topLayerClip = topClip,
      backfaceFlap = flap,
      creaseStart = Offset(topCreaseX, 0f),
      creaseEnd = Offset(bottomCreaseX, height),
      clipKeepLeftSide = true,
    )
  } else {
    val topCreaseX = (foldX + skew).coerceIn(-width * 0.15f, width * 1.2f)
    val bottomCreaseX = (foldX - skew).coerceIn(-width * 0.15f, width * 1.2f)

    // Keep right region [creaseX .. width] of the top layer
    topClip.moveTo(topCreaseX, 0f)
    topClip.lineTo(width, 0f)
    topClip.lineTo(width, height)
    topClip.lineTo(bottomCreaseX, height)
    topClip.close()

    val flapWidth = (width * kotlin.math.sin(p * Math.PI).toFloat() * 0.34f).coerceAtLeast(16f * p)
    val tipTopX = (topCreaseX + flapWidth * 0.85f).coerceAtMost(width * 1.2f)
    val tipBottomX = (bottomCreaseX + flapWidth * 1.05f).coerceAtMost(width * 1.2f)
    val midX = (tipTopX + tipBottomX) * 0.5f + flapWidth * 0.14f
    val midY = height * safeY

    flap.moveTo(topCreaseX, 0f)
    flap.lineTo(bottomCreaseX, height)
    flap.lineTo(tipBottomX, height)
    flap.quadraticTo(midX, midY, tipTopX, 0f)
    flap.close()

    CurlGeometry(
      topLayerClip = topClip,
      backfaceFlap = flap,
      creaseStart = Offset(topCreaseX, 0f),
      creaseEnd = Offset(bottomCreaseX, height),
      clipKeepLeftSide = false,
    )
  }
}

/**
 * Lightweight Jetpack Compose interactive page-curl container shared by EPUB and PDF readers.
 *
 * - Supports finger-driven corner & edge curl drags with realistic backface shading and cast shadow.
 * - Supports directional edge tap zones without blocking child scrolling, text selection, or paragraph clicks.
 * - Honors RTL Arabic vs LTR English/French progression automatically.
 */
@Composable
fun PageCurlReaderBox(
  pageCount: Int,
  currentPage: Int,
  isRtl: Boolean,
  curlEnabled: Boolean,
  gesturesEnabled: Boolean,
  paperColor: Color,
  isDarkTheme: Boolean,
  onPageChanged: (Int) -> Unit,
  onCurlStarted: (targetPage: Int) -> Unit = {},
  onCurlSettled: (settledPage: Int) -> Unit = {},
  modifier: Modifier = Modifier,
  pageContent: @Composable (pageIndex: Int) -> Unit,
) {
  val safeCount = pageCount.coerceAtLeast(1)
  val clampedCurrent = currentPage.coerceIn(0, safeCount - 1)
  val scope = rememberCoroutineScope()

  val latestCurrentPage by rememberUpdatedState(clampedCurrent)
  val latestPageCount by rememberUpdatedState(safeCount)
  val latestIsRtl by rememberUpdatedState(isRtl)
  val latestCurlEnabled by rememberUpdatedState(curlEnabled)
  val latestGesturesEnabled by rememberUpdatedState(gesturesEnabled)

  val curlAnim = remember { Animatable(0f) }
  var dragProgress by remember { mutableFloatStateOf(-1f) }
  // +1 = flipping to currentPage + 1, -1 = pulling currentPage - 1 back, 0 = idle
  var activeDelta by remember { mutableIntStateOf(0) }
  var anchorYRatio by remember { mutableFloatStateOf(0.75f) }
  var isAnimatingTurn by remember { mutableStateOf(false) }

  LaunchedEffect(clampedCurrent) {
    if (!isAnimatingTurn && activeDelta != 0) {
      activeDelta = 0
      dragProgress = -1f
      curlAnim.snapTo(0f)
    }
  }

  fun triggerEdgeTapTurn(isLeftEdge: Boolean) {
    if (!latestGesturesEnabled || isAnimatingTurn) return
    val delta = PageCurlPhysics.resolveEdgeTapDelta(isLeftEdge, latestIsRtl)
    val target = latestCurrentPage + delta
    if (target !in 0 until latestPageCount) return

    if (!latestCurlEnabled) {
      onPageChanged(target)
      onCurlSettled(target)
      return
    }

    scope.launch {
      isAnimatingTurn = true
      activeDelta = delta
      anchorYRatio = 0.72f
      onCurlStarted(target)
      curlAnim.snapTo(0f)
      curlAnim.animateTo(1f, animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing))
      onPageChanged(target)
      activeDelta = 0
      curlAnim.snapTo(0f)
      isAnimatingTurn = false
      onCurlSettled(target)
    }
  }

  BoxWithConstraints(
    modifier =
      modifier
        .fillMaxSize()
        .clipToBounds()
        .pointerInput(Unit) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!latestGesturesEnabled || isAnimatingTurn) return@awaitEachGesture

            val widthPx = size.width.toFloat().coerceAtLeast(1f)
            val heightPx = size.height.toFloat().coerceAtLeast(1f)
            val touchSlop = viewConfiguration.touchSlop

            var totalDx = 0f
            var totalDy = 0f
            var decidedHorizontal = false
            var abortedVertical = false
            var lastEventTimeMs = down.uptimeMillis
            var velocityPxPerSec = 0f

            while (true) {
              val event = awaitPointerEvent()
              val pressedCount = event.changes.count { it.pressed }
              val anyConsumed = event.changes.any { it.isConsumed }
              if (pressedCount > 1 || (anyConsumed && !decidedHorizontal)) {
                if (decidedHorizontal) {
                  val interruptProgress = if (dragProgress >= 0f) dragProgress else curlAnim.value
                  dragProgress = -1f
                  scope.launch {
                    curlAnim.snapTo(interruptProgress)
                    curlAnim.animateTo(0f, tween(160))
                    activeDelta = 0
                    onCurlSettled(latestCurrentPage)
                  }
                }
                return@awaitEachGesture
              }

              val change = event.changes.firstOrNull { it.pressed } ?: break

              val delta = change.positionChange()
              totalDx += delta.x
              totalDy += delta.y

              if (!decidedHorizontal && !abortedVertical) {
                val distSq = totalDx * totalDx + totalDy * totalDy
                if (distSq > touchSlop * touchSlop) {
                  if (!change.isConsumed && abs(totalDx) > abs(totalDy) * 1.15f) {
                    val pageDelta = PageCurlPhysics.resolveDragPageDelta(totalDx, latestIsRtl)
                    val target = latestCurrentPage + pageDelta
                    if (pageDelta != 0 && target in 0 until latestPageCount) {
                      decidedHorizontal = true
                      activeDelta = pageDelta
                      anchorYRatio = (change.position.y / heightPx).coerceIn(0.12f, 0.88f)
                      onCurlStarted(target)
                      change.consume()
                    } else {
                      return@awaitEachGesture
                    }
                  } else {
                    abortedVertical = true
                    return@awaitEachGesture
                  }
                }
              }
              if (decidedHorizontal) {
                change.consume()
                val dtMs = (change.uptimeMillis - lastEventTimeMs).coerceAtLeast(1L)
                if (abs(delta.x) > 0.2f) {
                  velocityPxPerSec = (delta.x / dtMs) * 1000f
                }
                lastEventTimeMs = change.uptimeMillis
                anchorYRatio = (change.position.y / heightPx).coerceIn(0.12f, 0.88f)

                val dirMatches =
                  (activeDelta == 1 && ((latestIsRtl && totalDx > 0f) || (!latestIsRtl && totalDx < 0f))) ||
                    (activeDelta == -1 && ((latestIsRtl && totalDx < 0f) || (!latestIsRtl && totalDx > 0f)))
                val rawProgress = if (dirMatches) PageCurlPhysics.computeProgress(totalDx, widthPx) else 0f
                val progress = if (latestCurlEnabled) rawProgress else rawProgress * 0.45f
                dragProgress = progress
              }
            }

            if (decidedHorizontal) {
              val target = (latestCurrentPage + activeDelta).coerceIn(0, latestPageCount - 1)
              val dirSign =
                if ((activeDelta == 1 && !latestIsRtl) || (activeDelta == -1 && latestIsRtl)) -1f else 1f
              val directionalVelocity = velocityPxPerSec * dirSign
              val currentProgress = if (dragProgress >= 0f) dragProgress else curlAnim.value
              val commit = PageCurlPhysics.shouldCommitTurn(currentProgress, directionalVelocity)
              dragProgress = -1f

              scope.launch {
                isAnimatingTurn = true
                try {
                  curlAnim.snapTo(currentProgress)
                  if (commit && target != latestCurrentPage) {
                    if (latestCurlEnabled) {
                      curlAnim.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
                    }
                    onPageChanged(target)
                    activeDelta = 0
                    curlAnim.snapTo(0f)
                    onCurlSettled(target)
                  } else {
                    curlAnim.animateTo(0f, tween(durationMillis = 190, easing = FastOutSlowInEasing))
                    activeDelta = 0
                    onCurlSettled(latestCurrentPage)
                  }
                } finally {
                  activeDelta = 0
                  dragProgress = -1f
                  isAnimatingTurn = false
                }
              }
            }
          }
        },
  ) {
    val progress = if (dragProgress >= 0f) dragProgress else curlAnim.value
    val isCurling = activeDelta != 0 && progress > 0.001f
    val isForwardTurn = activeDelta == 1

    val bottomPageIndex: Int? =
      when {
        !isCurling -> null
        activeDelta == 1 -> (clampedCurrent + 1).takeIf { it < safeCount }
        activeDelta == -1 -> clampedCurrent
        else -> null
      }
    val topPageIndex: Int =
      when {
        isCurling && activeDelta == -1 -> (clampedCurrent - 1).coerceAtLeast(0)
        else -> clampedCurrent
      }

    // Layer 1: Underlying revealed page (only composed while curling!)
    if (bottomPageIndex != null && curlEnabled) {
      Box(modifier = Modifier.fillMaxSize()) {
        pageContent(bottomPageIndex)
      }
    }

    val backfaceColor =
      if (isDarkTheme) lerp(paperColor, Color(0xFF282D36), 0.35f)
      else lerp(paperColor, Color(0xFFE7DFCF), 0.55f)
    val backfaceEdgeColor =
      if (isDarkTheme) lerp(paperColor, Color.Black, 0.25f)
      else lerp(paperColor, Color(0xFFCBBFA9), 0.65f)

    // Layer 2: Active / peeling top page clipped along curl fold
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .drawWithContent {
            if (!isCurling || !curlEnabled) {
              drawContent()
            } else {
              val geom =
                buildCurlGeometry(
                  width = size.width,
                  height = size.height,
                  progress = progress,
                  anchorYRatio = anchorYRatio,
                  isRtl = isRtl,
                  isForwardTurn = isForwardTurn,
                )

              clipPath(geom.topLayerClip) {
                this@drawWithContent.drawContent()
              }

              val shadowAlpha = PageCurlPhysics.computeShadowAlpha(progress)
              val shadowWidth = (size.width * 0.08f).coerceIn(18f, 56f)
              val shadowStartX =
                if (geom.clipKeepLeftSide) geom.creaseStart.x else (geom.creaseStart.x - shadowWidth)
              drawRect(
                brush =
                  Brush.horizontalGradient(
                    colors =
                      if (geom.clipKeepLeftSide) listOf(Color.Black.copy(alpha = shadowAlpha), Color.Transparent)
                      else listOf(Color.Transparent, Color.Black.copy(alpha = shadowAlpha)),
                    startX = shadowStartX,
                    endX = shadowStartX + shadowWidth,
                  ),
              )

              drawPath(
                path = geom.backfaceFlap,
                brush =
                  Brush.linearGradient(
                    colors = listOf(backfaceColor, backfaceEdgeColor),
                    start = geom.creaseStart,
                    end =
                      Offset(
                        x = if (geom.clipKeepLeftSide) geom.creaseStart.x - size.width * 0.22f else geom.creaseStart.x + size.width * 0.22f,
                        y = size.height * anchorYRatio,
                      ),
                  ),
              )

              drawLine(
                color = Color.White.copy(alpha = if (isDarkTheme) 0.14f else 0.42f),
                start = geom.creaseStart,
                end = geom.creaseEnd,
                strokeWidth = 2.2f,
              )
            }
          },
    ) {
      pageContent(topPageIndex)
    }

    // Idle edge-zone tap handlers (52.dp physical Left/Right gutters, >= 48dp accessibility target)
    if (gesturesEnabled) {
      val leftInteraction = remember { MutableInteractionSource() }
      val rightInteraction = remember { MutableInteractionSource() }

      val leftIsNext = isRtl
      val leftCanTurn = if (leftIsNext) clampedCurrent < safeCount - 1 else clampedCurrent > 0
      val rightCanTurn = if (leftIsNext) clampedCurrent > 0 else clampedCurrent < safeCount - 1

      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier = Modifier.fillMaxSize()) {
          if (leftCanTurn) {
            Box(
              modifier =
                Modifier
                  .align(Alignment.CenterStart)
                  .fillMaxHeight()
                  .width(52.dp)
                  .testTag("reader_tap_zone_left")
                  .semantics { contentDescription = if (leftIsNext) "Next page zone" else "Previous page zone" }
                  .clickable(
                    interactionSource = leftInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = { triggerEdgeTapTurn(isLeftEdge = true) },
                  ),
            )
          }

          if (rightCanTurn) {
            Box(
              modifier =
                Modifier
                  .align(Alignment.CenterEnd)
                  .fillMaxHeight()
                  .width(52.dp)
                  .testTag("reader_tap_zone_right")
                  .semantics { contentDescription = if (leftIsNext) "Previous page zone" else "Next page zone" }
                  .clickable(
                    interactionSource = rightInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = { triggerEdgeTapTurn(isLeftEdge = false) },
                  ),
            )
          }
        }
      }
    }
  }
}
