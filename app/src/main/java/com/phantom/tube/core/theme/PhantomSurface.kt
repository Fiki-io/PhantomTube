package com.phantom.tube.core.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val DefaultBorderColor = Color.White.copy(alpha = 0.12f)

private val MiniGlassBgBrush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to BubbleDockInnerSheen.compositeOver(BubbleDockBg),
        0.48f to BubbleDockBg,
        1.0f to BubbleDockBgBottom
    )
)
private val MiniGlassBorderBrush = Brush.verticalGradient(
    colors = listOf(BubbleDockTopHighlight, BubbleDockEdgeHighlight, BubbleDockBottomRim)
)

private val SheetGlassBgBrush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to GlassSheetInnerSheen.compositeOver(GlassSheetBgTop),
        0.22f to GlassSheetBgTop,
        1.0f to GlassSheetBgBottom
    )
)
private val SheetGlassBorderBrush = Brush.verticalGradient(
    colors = listOf(GlassSheetTopRim, GlassSheetEdgeRim, GlassSheetBottomRim)
)

fun Modifier.phantomSurface(
    shape: Shape = RoundedCornerShape(12.dp),
    borderWidth: Dp = 1.dp,
    tintColor: Color = YouTubeSurface,
    surfaceAlpha: Float = 0.95f,
    accentGlow: Color? = null
): Modifier = this
    .clip(shape)
    .background(
        color = tintColor.copy(alpha = surfaceAlpha),
        shape = shape
    )
    .border(
        width = borderWidth,
        color = accentGlow?.copy(alpha = 0.45f) ?: DefaultBorderColor,
        shape = shape
    )

fun Modifier.phantomGlassSurface(
    shape: Shape = RoundedCornerShape(16.dp),
    shadowElevation: Dp = 8.dp,
    borderWidth: Dp = 0.85.dp
): Modifier {
    val base = if (shadowElevation > 0.dp) {
        this.shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = BubbleDockAmbientShadow,
            spotColor = BubbleDockAmbientShadow
        )
    } else {
        this
    }
    return base
        .clip(shape)
        .background(brush = MiniGlassBgBrush, shape = shape)
        .border(
            width = borderWidth,
            brush = MiniGlassBorderBrush,
            shape = shape
        )
}

fun Modifier.phantomGlassSheet(
    shape: Shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    borderWidth: Dp = 0.85.dp
): Modifier = this
    .clip(shape)
    .background(brush = SheetGlassBgBrush, shape = shape)
    .border(
        width = borderWidth,
        brush = SheetGlassBorderBrush,
        shape = shape
    )
