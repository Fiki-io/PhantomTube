package com.phantom.tube.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.phantom.tube.core.theme.YouTubeRed

/**
 * Scrubber timeline pemutar video:
 * - Unplayed: putih semi-transparan
 * - Buffered: putih sedikit lebih tebal
 * - Played: aksen YouTube Red
 * - Thumb: titik merah yang membesar dengan halo halus saat digeser
 */
@Composable
fun PhantomScrubber(
    progress: Float,           // 0.0f to 1.0f
    bufferedFraction: Float,   // 0.0f to 1.0f
    modifier: Modifier = Modifier,
    showThumb: Boolean = true,
    alignTrackToBottom: Boolean = false,
    onSeek: (Float) -> Unit = {},
    onScrubbing: (isScrubbing: Boolean, fraction: Float, touchX: Float) -> Unit = { _, _, _ -> }
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragTouchX by remember { mutableFloatStateOf(0f) }

    val activeFraction = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)
    val animatedTrackHeight by animateDpAsState(
        targetValue = if (isDragging) 5.dp else 3.dp,
        animationSpec = IosSpringSpecs.TopBarDp,
        label = "scrubber_track_height"
    )
    val animatedThumbRadius by animateDpAsState(
        targetValue = when {
            isDragging && alignTrackToBottom -> 7.5.dp
            isDragging -> 8.5.dp
            alignTrackToBottom -> 4.5.dp
            else -> 5.5.dp
        },
        animationSpec = IosSpringSpecs.TopBarDp,
        label = "scrubber_thumb_radius"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (showThumb) {
                    Modifier
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                if (size.width > 0) {
                                    val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    onSeek(fraction)
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    if (size.width > 0) {
                                        isDragging = true
                                        dragFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        dragTouchX = offset.x
                                        onScrubbing(true, dragFraction, offset.x)
                                    }
                                },
                                onDrag = { change, _ ->
                                    if (size.width > 0) {
                                        change.consume()
                                        dragFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        dragTouchX = change.position.x
                                        onScrubbing(true, dragFraction, change.position.x)
                                    }
                                },
                                onDragEnd = {
                                    isDragging = false
                                    onScrubbing(false, dragFraction, dragTouchX)
                                    onSeek(dragFraction)
                                },
                                onDragCancel = {
                                    isDragging = false
                                    onScrubbing(false, dragFraction, dragTouchX)
                                }
                            )
                        }
                } else Modifier
            )
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas

            val trackHeight = (if (!showThumb) size.height else animatedTrackHeight.toPx()).coerceAtMost(size.height)
            val thumbRadius = animatedThumbRadius.toPx()
            val yOffset = when {
                !showThumb -> 0f
                alignTrackToBottom -> {
                    val bottomClearance = 1.dp.toPx()
                    (size.height - trackHeight - bottomClearance).coerceAtLeast(0f)
                }
                else -> ((size.height - trackHeight) / 2f).coerceAtLeast(0f)
            }
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            // 1. Base Track (unplayed)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset(0f, yOffset),
                size = Size(size.width, trackHeight),
                cornerRadius = corner
            )

            // 2. Buffered Track
            val bufferWidth = (size.width * bufferedFraction.coerceIn(0f, 1f)).coerceIn(0f, size.width)
            if (bufferWidth > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.42f),
                    topLeft = Offset(0f, yOffset),
                    size = Size(bufferWidth, trackHeight),
                    cornerRadius = corner
                )
            }

            // 3. Played Progress Track
            val playedWidth = (size.width * activeFraction).coerceIn(0f, size.width)
            if (playedWidth > 0f) {
                drawRoundRect(
                    color = YouTubeRed,
                    topLeft = Offset(0f, yOffset),
                    size = Size(playedWidth, trackHeight),
                    cornerRadius = corner
                )
            }

            // 4. Scrubber Thumb
            if (showThumb) {
                val minX = thumbRadius
                val maxX = (size.width - thumbRadius).coerceAtLeast(minX)
                val thumbX = if (maxX >= minX) playedWidth.coerceIn(minX, maxX) else size.width / 2f
                val maxThumbY = (size.height - thumbRadius).coerceAtLeast(0f)
                val thumbY = (yOffset + trackHeight / 2f).let {
                    if (alignTrackToBottom) it.coerceAtMost(maxThumbY) else it
                }

                if (isDragging) {
                    drawCircle(
                        color = YouTubeRed.copy(alpha = 0.28f),
                        radius = thumbRadius + 6.dp.toPx(),
                        center = Offset(thumbX, thumbY)
                    )
                }

                drawCircle(
                    color = YouTubeRed,
                    radius = thumbRadius,
                    center = Offset(thumbX, thumbY)
                )
            }
        }
    }
}
