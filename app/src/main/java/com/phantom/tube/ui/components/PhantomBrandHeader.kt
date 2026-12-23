package com.phantom.tube.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phantom.tube.R
import com.phantom.tube.core.theme.BrandMarkAmbientCrimson
import com.phantom.tube.core.theme.BrandMarkAmbientWhite
import com.phantom.tube.core.theme.BrandMarkBgBottom
import com.phantom.tube.core.theme.BrandMarkBgTop
import com.phantom.tube.core.theme.BrandMarkFillBottom
import com.phantom.tube.core.theme.BrandMarkFillMid
import com.phantom.tube.core.theme.BrandMarkFillTop
import com.phantom.tube.core.theme.BrandMarkGhostFill
import com.phantom.tube.core.theme.BrandMarkGlassSheen
import com.phantom.tube.core.theme.BrandMarkInnerRim
import com.phantom.tube.core.theme.BrandMarkRimCrimson
import com.phantom.tube.core.theme.BrandMarkRimMid
import com.phantom.tube.core.theme.BrandMarkRimTop
import com.phantom.tube.core.theme.BrandTextFillBottom
import com.phantom.tube.core.theme.BrandTextFillMid
import com.phantom.tube.core.theme.BrandTextFillTop
import com.phantom.tube.core.theme.BrandTextGlowOuter
import com.phantom.tube.core.theme.BrandTextSheenPeak
import com.phantom.tube.core.theme.PhantomBrandFontFamily

private const val EMBLEM_GRID_SIZE = 108f
private const val ENTRY_SHEEN_DURATION_MS = 1400

@Composable
fun PhantomBrandHeader(
    modifier: Modifier = Modifier,
    markSize: Dp = 34.dp
) {
    // Run a single subtle specular arrival sweep instead of a permanent 60-120fps loop.
    val sheenAnim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        sheenAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = ENTRY_SHEEN_DURATION_MS,
                easing = LinearEasing
            )
        )
    }

    Row(
        modifier = modifier.testTag("top_bar_brand_header"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PhantomBrandMark(
            size = markSize,
            sheenCycleProvider = { sheenAnim.value },
            contentDescription = stringResource(R.string.app_logo_desc)
        )

        Spacer(modifier = Modifier.width(10.dp))

        PhantomWordmark(
            text = stringResource(R.string.app_brand_name),
            sheenProgressProvider = { sheenAnim.value }
        )
    }
}

@Composable
fun PhantomBrandMark(
    size: Dp,
    sheenCycle: Float,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    PhantomBrandMark(
        size = size,
        sheenCycleProvider = { sheenCycle },
        contentDescription = contentDescription,
        modifier = modifier
    )
}

@Composable
private fun PhantomBrandMark(
    size: Dp,
    sheenCycleProvider: () -> Float,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val emblemPath = remember { buildPhantomMonogramPath() }

    Box(
        modifier = modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription }
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val corner = CornerRadius(w * 0.29f, h * 0.29f)
                val borderStroke = (w * 0.036f).coerceAtLeast(1.2f)
                val inset = borderStroke / 2f
                val innerTopLeft = Offset(inset, inset)
                val innerSize = Size(w - borderStroke, h - borderStroke)
                val scaleX = w / EMBLEM_GRID_SIZE
                val scaleY = h / EMBLEM_GRID_SIZE

                val ambientRadius = this.size.minDimension * 0.78f
                val whiteCenter = Offset(w * 0.32f, h * 0.28f)
                val crimsonCenter = Offset(w * 0.72f, h * 0.76f)
                val ambientWhiteBrush = Brush.radialGradient(
                    colors = listOf(BrandMarkAmbientWhite, Color.Transparent),
                    center = whiteCenter,
                    radius = ambientRadius
                )
                val ambientCrimsonBrush = Brush.radialGradient(
                    colors = listOf(BrandMarkAmbientCrimson, Color.Transparent),
                    center = crimsonCenter,
                    radius = ambientRadius
                )
                val bgBrush = Brush.verticalGradient(
                    colors = listOf(BrandMarkBgTop, BrandMarkBgBottom),
                    startY = 0f,
                    endY = h
                )
                val glassSheenBrush = Brush.linearGradient(
                    colors = listOf(BrandMarkGlassSheen, Color.Transparent),
                    start = Offset.Zero,
                    end = Offset(w * 0.78f, h * 0.68f)
                )
                val monogramFillBrush = Brush.verticalGradient(
                    colors = listOf(BrandMarkFillTop, BrandMarkFillMid, BrandMarkFillBottom),
                    startY = 26f,
                    endY = 84f
                )
                val outerRimBrush = Brush.linearGradient(
                    colors = listOf(BrandMarkRimTop, BrandMarkRimMid, BrandMarkRimCrimson),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
                val innerRimStroke = Stroke(width = 1.6f, join = StrokeJoin.Round)
                val borderStrokeStyle = Stroke(width = borderStroke)
                val glintStrokeStyle = Stroke(width = borderStroke * 1.15f)

                onDrawBehind {
                    drawCircle(
                        brush = ambientWhiteBrush,
                        radius = ambientRadius,
                        center = whiteCenter
                    )
                    drawCircle(
                        brush = ambientCrimsonBrush,
                        radius = ambientRadius,
                        center = crimsonCenter
                    )

                    // Smoked liquid-glass squircle base + upper-left reflection
                    drawRoundRect(
                        brush = bgBrush,
                        topLeft = innerTopLeft,
                        size = innerSize,
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        brush = glassSheenBrush,
                        topLeft = innerTopLeft,
                        size = innerSize,
                        cornerRadius = corner
                    )

                    // Offset crimson-tinted "phantom" afterimage layer
                    withTransform({
                        translate(left = w * 0.052f, top = h * 0.032f)
                        scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
                    }) {
                        drawPath(
                            path = emblemPath,
                            color = BrandMarkGhostFill
                        )
                    }

                    // Primary geometric "P + Play" monogram with metallic fill & luminous rim
                    withTransform({
                        scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
                    }) {
                        drawPath(
                            path = emblemPath,
                            brush = monogramFillBrush
                        )
                        drawPath(
                            path = emblemPath,
                            color = BrandMarkInnerRim,
                            style = innerRimStroke
                        )
                    }

                    // Edge-lit outer squircle rim border
                    drawRoundRect(
                        brush = outerRimBrush,
                        topLeft = innerTopLeft,
                        size = innerSize,
                        cornerRadius = corner,
                        style = borderStrokeStyle
                    )

                    val progress = sheenCycleProvider()
                    if (progress in 0.02f..0.98f) {
                        val glintX = w * (progress * 1.4f - 0.2f)
                        val band = w * 0.38f
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    BrandTextSheenPeak.copy(alpha = 0.75f),
                                    Color.Transparent
                                ),
                                start = Offset(glintX - band, 0f),
                                end = Offset(glintX + band, h * 0.85f)
                            ),
                            topLeft = innerTopLeft,
                            size = innerSize,
                            cornerRadius = corner,
                            style = glintStrokeStyle
                        )
                    }
                }
            }
    )
}

@Composable
private fun PhantomWordmark(
    text: String,
    sheenProgressProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var textHeightPx by remember { mutableFloatStateOf(64f) }
    val glowBlurPx = with(density) { 5.dp.toPx() }

    val baseStyle = remember {
        TextStyle(
            fontFamily = PhantomBrandFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.5.sp,
            letterSpacing = 2.6.sp
        )
    }

    val fillBrush = remember(textHeightPx) {
        Brush.verticalGradient(
            colors = listOf(BrandTextFillTop, BrandTextFillMid, BrandTextFillBottom),
            startY = 0f,
            endY = textHeightPx.coerceAtLeast(1f)
        )
    }

    val sheenProgress = sheenProgressProvider()
    val showSheen = sheenProgress in 0.02f..0.98f

    Box(
        modifier = modifier.onSizeChanged { size ->
            if (size.height > 0 && size.height.toFloat() != textHeightPx) {
                textHeightPx = size.height.toFloat()
            }
        },
        contentAlignment = Alignment.CenterStart
    ) {
        // Primary liquid-chrome fill with a single lightweight edge halo
        Text(
            text = text,
            maxLines = 1,
            style = baseStyle.copy(
                brush = fillBrush,
                shadow = Shadow(
                    color = BrandTextGlowOuter,
                    offset = Offset.Zero,
                    blurRadius = glowBlurPx
                )
            )
        )

        // Optional entry specular sweep, removed from the tree once idle
        if (showSheen) {
            val alpha = kotlin.math.sin(sheenProgress * Math.PI).toFloat().coerceIn(0f, 1f) * 0.5f
            Text(
                text = text,
                maxLines = 1,
                style = baseStyle.copy(
                    color = BrandTextSheenPeak.copy(alpha = alpha)
                ),
                modifier = Modifier.clearAndSetSemantics {}
            )
        }
    }
}

private fun buildPhantomMonogramPath(): Path {
    return Path().apply {
        fillType = PathFillType.EvenOdd
        // Outer sculpted geometric "P" contour with tapered play-apex bowl & diagonal blade stem
        moveTo(27f, 82f)
        lineTo(27f, 29f)
        quadraticBezierTo(27f, 25f, 31f, 25f)
        lineTo(54f, 25f)
        quadraticBezierTo(58f, 25f, 61.5f, 27.2f)
        lineTo(82.5f, 41.2f)
        quadraticBezierTo(86.5f, 44f, 82.5f, 46.8f)
        lineTo(61.5f, 60.8f)
        quadraticBezierTo(58f, 63f, 54f, 63f)
        lineTo(41f, 63f)
        lineTo(41f, 73.5f)
        quadraticBezierTo(41f, 75.8f, 39f, 77.2f)
        lineTo(30.2f, 83.2f)
        quadraticBezierTo(27f, 85.2f, 27f, 82f)
        close()

        // Inner negative-space Play triangle cutout
        moveTo(41f, 35.5f)
        lineTo(41f, 52.5f)
        lineTo(65.5f, 44f)
        close()
    }
}
