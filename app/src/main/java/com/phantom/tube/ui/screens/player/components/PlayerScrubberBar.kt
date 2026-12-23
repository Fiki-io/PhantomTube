package com.phantom.tube.ui.screens.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phantom.tube.R
import com.phantom.tube.ui.components.PhantomIconButton
import com.phantom.tube.ui.components.PhantomIcons
import com.phantom.tube.ui.components.PhantomScrubber
import java.util.Locale

fun getShortQualityBadge(code: String): String {
    return when (code.lowercase()) {
        "auto" -> "Auto"
        "highres" -> "High"
        "hd2160" -> "4K"
        "hd1440" -> "1440p"
        "hd1080" -> "1080p"
        "hd720" -> "720p"
        "large" -> "480p"
        "medium" -> "360p"
        "small" -> "240p"
        "tiny" -> "144p"
        else -> if (code.endsWith("p")) code else code.take(5).uppercase()
    }
}

fun formatPlayerSeconds(totalSec: Long): String {
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }
}

@Composable
fun PlayerScrubberControls(
    currentTimeSecProvider: () -> Float,
    durationSecProvider: () -> Float,
    bufferedFractionProvider: () -> Float,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onSeek: (Float) -> Unit,
    onScrubbing: (Boolean, Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    trailingControls: @Composable RowScope.() -> Unit = {}
) {
    val currentSec = currentTimeSecProvider()
    val durSec = durationSecProvider()
    val bufFrac = bufferedFractionProvider()
    val progFrac = if (durSec > 0f) (currentSec / durSec).coerceIn(0f, 1f) else 0f
    val formattedCurrent = remember(currentSec.toLong()) { formatPlayerSeconds(currentSec.toLong()) }
    val formattedDuration = remember(durSec.toLong()) { formatPlayerSeconds(durSec.toLong()) }
    val textShadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.65f),
            offset = Offset(0f, 1f),
            blurRadius = 4f
        )
    }

    Box(
        modifier = modifier.padding(
            start = if (isFullscreen) 20.dp else 0.dp,
            end = if (isFullscreen) 20.dp else 0.dp,
            bottom = if (isFullscreen) 8.dp else 0.dp
        )
    ) {
        PhantomScrubber(
            progress = progFrac,
            bufferedFraction = bufFrac,
            showThumb = true,
            alignTrackToBottom = !isFullscreen,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isFullscreen) 28.dp else 24.dp)
                .align(Alignment.BottomCenter),
            onSeek = onSeek,
            onScrubbing = onScrubbing
        )

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = if (isFullscreen) 4.dp else 12.dp,
                    bottom = if (isFullscreen) 24.dp else 14.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formattedCurrent,
                style = TextStyle(
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    shadow = textShadow
                )
            )
            Text(
                text = " / $formattedDuration",
                style = TextStyle(
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    fontFeatureSettings = "tnum",
                    shadow = textShadow
                )
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = if (isFullscreen) 4.dp else 2.dp,
                    bottom = if (isFullscreen) 12.dp else 2.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            trailingControls()
            PhantomIconButton(
                icon = if (isFullscreen) PhantomIcons.FullscreenExit else PhantomIcons.Fullscreen,
                contentDescription = stringResource(
                    if (isFullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen
                ),
                size = 48.dp,
                iconSize = if (isFullscreen) 22.dp else 20.dp,
                modifier = Modifier.testTag("player_fullscreen_btn"),
                onClick = onToggleFullscreen
            )
        }
    }
}

@Composable
fun PlayerIdleProgressBar(
    currentTimeSecProvider: () -> Float,
    durationSecProvider: () -> Float,
    bufferedFractionProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val currentSec = currentTimeSecProvider()
    val durSec = durationSecProvider()
    val bufFrac = bufferedFractionProvider()
    val progFrac = if (durSec > 0f) (currentSec / durSec).coerceIn(0f, 1f) else 0f

    PhantomScrubber(
        progress = progFrac,
        bufferedFraction = bufFrac,
        showThumb = false,
        modifier = modifier
    )
}
