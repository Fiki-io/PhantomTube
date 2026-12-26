package com.phantom.tube.ui.screens.player.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import java.util.Locale
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.KeyboardArrowDown
import com.phantom.tube.ui.components.PhantomIcons
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.phantom.tube.R
import com.phantom.tube.core.theme.AudioOnlyBackdrop
import com.phantom.tube.core.theme.MenuBorderSubtle
import com.phantom.tube.core.theme.MenuSurfaceDark
import com.phantom.tube.core.theme.PlayerErrorSurface
import com.phantom.tube.core.theme.PlayerOverlayControlActiveBg
import com.phantom.tube.core.theme.PlayerSeekRippleScrim
import com.phantom.tube.core.theme.TextMuted
import com.phantom.tube.core.theme.TextPrimary
import com.phantom.tube.core.theme.YouTubeRed
import com.phantom.tube.core.theme.phantomGlassSurface
import com.phantom.tube.core.theme.phantomSurface
import com.phantom.tube.player.PlayerState
import com.phantom.tube.ui.components.ALL_STANDARD_QUALITIES
import com.phantom.tube.ui.components.IosSpringSpecs
import com.phantom.tube.ui.components.PhantomIconButton
import com.phantom.tube.ui.components.PhantomMotion
import com.phantom.tube.ui.components.VideoQualityOption
import com.phantom.tube.ui.components.getLocalizedQualityLabel
import com.phantom.tube.ui.components.iosBounceClick
import com.phantom.tube.ui.screens.player.SeekFeedbackDirection

@Composable
fun BoxScope.AudioOnlyViewportOverlay(
    isAudioOnly: Boolean,
    isControlsVisible: Boolean,
    onDisableAudioOnly: () -> Unit
) {
    if (!isAudioOnly) return
    val haptic = LocalHapticFeedback.current

    val pillBottomPadding by animateDpAsState(
        targetValue = if (isControlsVisible) 54.dp else 18.dp,
        animationSpec = IosSpringSpecs.TopBarDp,
        label = "audio_only_pill_bottom"
    )
    val pillShape = remember { RoundedCornerShape(20.dp) }

    Box(
        modifier = Modifier
            .matchParentSize()
            .background(AudioOnlyBackdrop),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = !isControlsVisible,
            enter = PhantomMotion.PlayerControlsEnter,
            exit = PhantomMotion.PlayerControlsExit
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .phantomGlassSurface(shape = CircleShape, shadowElevation = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = PhantomIcons.Headphones,
                        contentDescription = null,
                        tint = YouTubeRed,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.settings_audio_only_player_title),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.settings_audio_only_player_desc),
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = pillBottomPadding.coerceAtLeast(0.dp))
            .zIndex(28f)
            .phantomGlassSurface(shape = pillShape, shadowElevation = 10.dp)
            .iosBounceClick(scaleDown = 0.92f) {
                onDisableAudioOnly()
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = PhantomIcons.Headphones,
                contentDescription = null,
                tint = YouTubeRed,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = stringResource(R.string.player_audio_only_show_video),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun BoxScope.PlayerLockedOverlay(
    visible: Boolean,
    onUnlock: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val unlockPillShape = remember { RoundedCornerShape(24.dp) }
    AnimatedVisibility(
        visible = visible,
        enter = PhantomMotion.OverlayPillEnter,
        exit = PhantomMotion.OverlayPillExit,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 24.dp)
            .zIndex(65f)
    ) {
        Box(
            modifier = Modifier
                .phantomGlassSurface(shape = unlockPillShape, shadowElevation = 14.dp)
                .iosBounceClick(scaleDown = 0.92f) {
                    onUnlock()
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                .padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = PhantomIcons.LockOpen,
                    contentDescription = stringResource(R.string.player_unlock_screen),
                    tint = YouTubeRed,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.player_screen_locked_tap_to_unlock),
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}


@Composable
fun BoxScope.DoubleTapSeekFeedbackOverlay(
    seekAnimationSide: SeekFeedbackDirection?,
    seekAccumulatedSeconds: Int
) {
    val rewindShape = remember { RoundedCornerShape(topEndPercent = 100, bottomEndPercent = 100) }
    val forwardShape = remember { RoundedCornerShape(topStartPercent = 100, bottomStartPercent = 100) }

    AnimatedVisibility(
        visible = seekAnimationSide == SeekFeedbackDirection.REWIND,
        enter = PhantomMotion.SeekFeedbackEnter,
        exit = PhantomMotion.SeekFeedbackExit,
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.42f)
            .align(Alignment.CenterStart)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(rewindShape)
                .background(PlayerSeekRippleScrim),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = PhantomIcons.FastRewind,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                AnimatedContent(
                    targetState = seekAccumulatedSeconds,
                    transitionSpec = { PhantomMotion.IconSwapTransition },
                    label = "seek_rewind_seconds"
                ) { seconds ->
                    Text(
                        text = "-${stringResource(R.string.settings_seek_seconds, seconds.toString())}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    AnimatedVisibility(
        visible = seekAnimationSide == SeekFeedbackDirection.FORWARD,
        enter = PhantomMotion.SeekFeedbackEnter,
        exit = PhantomMotion.SeekFeedbackExit,
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.42f)
            .align(Alignment.CenterEnd)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(forwardShape)
                .background(PlayerSeekRippleScrim),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = PhantomIcons.FastForward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                AnimatedContent(
                    targetState = seekAccumulatedSeconds,
                    transitionSpec = { PhantomMotion.IconSwapTransition },
                    label = "seek_forward_seconds"
                ) { seconds ->
                    Text(
                        text = "+${stringResource(R.string.settings_seek_seconds, seconds.toString())}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun BoxScope.PlayerBufferingErrorOverlay(
    isBuffering: Boolean,
    errorCode: String?
) {
    AnimatedVisibility(
        visible = isBuffering,
        enter = PhantomMotion.PopScaleEnter,
        exit = PhantomMotion.PopScaleExit,
        modifier = Modifier.align(Alignment.Center)
    ) {
        CircularProgressIndicator(
            color = YouTubeRed,
            strokeWidth = 3.dp,
            modifier = Modifier.size(48.dp)
        )
    }

    AnimatedVisibility(
        visible = !isBuffering && errorCode != null,
        enter = PhantomMotion.OverlayPillEnter,
        exit = PhantomMotion.OverlayPillExit,
        modifier = Modifier.align(Alignment.Center)
    ) {
        Box(
            modifier = Modifier
                .phantomSurface(
                    shape = RoundedCornerShape(16.dp),
                    borderWidth = 1.dp,
                    tintColor = PlayerErrorSurface,
                    surfaceAlpha = 0.90f
                )
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text(
                text = errorCode.orEmpty(),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun BoxScope.PlayerToastNoticeOverlay(
    noticeText: String?,
    isFullscreen: Boolean
) {
    val toastTopPadding by animateDpAsState(
        targetValue = if (isFullscreen) 68.dp else 56.dp,
        animationSpec = IosSpringSpecs.TopBarDp,
        label = "player_toast_top"
    )
    val toastShape = remember { RoundedCornerShape(20.dp) }
    AnimatedVisibility(
        visible = noticeText != null,
        enter = PhantomMotion.OverlayPillEnter,
        exit = PhantomMotion.OverlayPillExit,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = toastTopPadding.coerceAtLeast(0.dp))
            .zIndex(50f)
    ) {
        Box(
            modifier = Modifier
                .phantomGlassSurface(shape = toastShape, shadowElevation = 12.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = noticeText.orEmpty(),
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun BoxScope.PlayerControlsOverlay(
    isControlsVisible: Boolean,
    isFullscreen: Boolean,
    playerState: PlayerState,
    isCaptionsEnabled: Boolean,
    hasCaptions: Boolean,
    isQualityMenuExpanded: Boolean,
    isZoomToFill: Boolean,
    videoTitle: String = "",
    channelTitle: String = "",
    doubleTapSeekSeconds: Int = 10,
    canSkipPrevious: Boolean = true,
    currentTimeSecProvider: () -> Float,
    durationSecProvider: () -> Float,
    bufferedFractionProvider: () -> Float,
    onMinimizeOrExitFullscreen: () -> Unit,
    onToggleCaptions: () -> Unit,
    onToggleQualityMenu: (Boolean) -> Unit,
    onSelectQuality: (VideoQualityOption) -> Unit,
    onToggleZoom: () -> Unit,
    onLockControls: () -> Unit,
    onCycleSpeed: () -> Unit,
    onOpenSettings: () -> Unit,
    onSkipPrevious: () -> Unit,
    onRewind10s: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onForward10s: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSeek: (Float) -> Unit,
    onScrubbing: (Boolean, Float, Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val centerControlsScale by animateFloatAsState(
        targetValue = if (isControlsVisible) 1.0f else 0.90f,
        animationSpec = IosSpringSpecs.Gentle,
        label = "centerControlsScale"
    )
    val menuShape = remember { RoundedCornerShape(14.dp) }
    val chipShape = remember { RoundedCornerShape(14.dp) }

    AnimatedVisibility(
        visible = isControlsVisible,
        enter = PhantomMotion.PlayerControlsEnter,
        exit = PhantomMotion.PlayerControlsExit,
        modifier = Modifier.matchParentSize()
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.62f),
                        0.28f to Color.Black.copy(alpha = 0.14f),
                        0.50f to Color.Black.copy(alpha = 0.06f),
                        0.72f to Color.Black.copy(alpha = 0.20f),
                        1.0f to Color.Black.copy(alpha = 0.84f)
                    )
                )
        ) {
            // Top Bar: clean borderless icons + title in fullscreen
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(
                        start = if (isFullscreen) 16.dp else 4.dp,
                        end = if (isFullscreen) 16.dp else 4.dp,
                        top = if (isFullscreen) 10.dp else 2.dp
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PlayerTopActionIcon(
                        icon = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.player_minimize),
                        iconSize = 26.dp,
                        testTag = "player_minimize_btn",
                        onClick = onMinimizeOrExitFullscreen
                    )

                    if (isFullscreen && videoTitle.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Text(
                                text = videoTitle,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            if (channelTitle.isNotBlank()) {
                                Text(
                                    text = channelTitle,
                                    color = Color.White.copy(alpha = 0.68f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    val ccActive = isCaptionsEnabled && hasCaptions
                    val ccTint by animateColorAsState(
                        targetValue = when {
                            ccActive -> YouTubeRed
                            !hasCaptions -> Color.White.copy(alpha = 0.36f)
                            else -> Color.White.copy(alpha = 0.90f)
                        },
                        animationSpec = IosSpringSpecs.ColorFade,
                        label = "cc_tint"
                    )
                    PlayerTopActionIcon(
                        icon = PhantomIcons.ClosedCaption,
                        contentDescription = stringResource(
                            if (isCaptionsEnabled) R.string.player_captions_turn_off
                            else R.string.player_captions_turn_on
                        ),
                        tint = ccTint,
                        isActiveDotVisible = ccActive,
                        testTag = "player_cc_btn",
                        onClick = onToggleCaptions
                    )

                    if (isFullscreen) {
                        val zoomTint by animateColorAsState(
                            targetValue = if (isZoomToFill) YouTubeRed else Color.White.copy(alpha = 0.90f),
                            animationSpec = IosSpringSpecs.ColorFade,
                            label = "zoom_tint"
                        )
                        PlayerTopActionIcon(
                            icon = if (isZoomToFill) PhantomIcons.FitScreen else PhantomIcons.CropFree,
                            contentDescription = stringResource(
                                if (isZoomToFill) R.string.player_zoom_original
                                else R.string.player_zoom_fill
                            ),
                            tint = zoomTint,
                            isActiveDotVisible = isZoomToFill,
                            testTag = "player_zoom_btn",
                            onClick = onToggleZoom
                        )
                    }

                    PlayerTopActionIcon(
                        icon = Icons.Default.Lock,
                        contentDescription = stringResource(R.string.player_lock_screen),
                        iconSize = 20.dp,
                        testTag = "player_lock_btn",
                        onClick = onLockControls
                    )

                    PlayerTopActionIcon(
                        icon = Icons.Default.Settings,
                        contentDescription = stringResource(R.string.nav_settings),
                        iconSize = 21.dp,
                        testTag = "player_settings_btn",
                        onClick = onOpenSettings
                    )
                }
            }

            // Center Transport Controls: 3 clean buttons in portrait, 5 roomy buttons in fullscreen
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        scaleX = centerControlsScale
                        scaleY = centerControlsScale
                    },
                horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 22.dp else 28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PhantomIconButton(
                    icon = PhantomIcons.SkipPrevious,
                    contentDescription = stringResource(R.string.player_prev_video),
                    size = 48.dp,
                    iconSize = 26.dp,
                    tint = if (canSkipPrevious) TextPrimary else TextPrimary.copy(alpha = 0.35f),
                    modifier = Modifier.testTag("player_prev_btn"),
                    onClick = onSkipPrevious
                )

                if (isFullscreen) {
                    val rewindIcon = when (doubleTapSeekSeconds) {
                        5 -> PhantomIcons.Replay5
                        10 -> PhantomIcons.Replay10
                        30 -> PhantomIcons.Replay30
                        else -> PhantomIcons.FastRewind
                    }
                    PhantomIconButton(
                        icon = rewindIcon,
                        contentDescription = "-${stringResource(R.string.settings_seek_seconds, doubleTapSeekSeconds.toString())}",
                        size = 48.dp,
                        iconSize = 26.dp,
                        modifier = Modifier.testTag("player_rewind_btn"),
                        onClick = onRewind10s
                    )
                }

                val playBtnSize = if (isFullscreen) 72.dp else 64.dp
                val playIconSize = if (isFullscreen) 38.dp else 34.dp
                Box(
                    modifier = Modifier
                        .size(playBtnSize)
                        .phantomGlassSurface(shape = CircleShape, shadowElevation = 12.dp)
                        .testTag("player_play_pause_btn")
                        .iosBounceClick(scaleDown = 0.88f) {
                            try {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } catch (_: Exception) {}
                            onTogglePlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = playerState.isPlaying,
                        transitionSpec = { PhantomMotion.IconSwapTransition },
                        label = "player_main_play_pause"
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) PhantomIcons.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(
                                if (playing) R.string.player_pause else R.string.player_play
                            ),
                            tint = TextPrimary,
                            modifier = Modifier.size(playIconSize)
                        )
                    }
                }

                if (isFullscreen) {
                    val forwardIcon = when (doubleTapSeekSeconds) {
                        5 -> PhantomIcons.Forward5
                        10 -> PhantomIcons.Forward10
                        30 -> PhantomIcons.Forward30
                        else -> PhantomIcons.FastForward
                    }
                    PhantomIconButton(
                        icon = forwardIcon,
                        contentDescription = "+${stringResource(R.string.settings_seek_seconds, doubleTapSeekSeconds.toString())}",
                        size = 48.dp,
                        iconSize = 26.dp,
                        modifier = Modifier.testTag("player_forward_btn"),
                        onClick = onForward10s
                    )
                }

                PhantomIconButton(
                    icon = PhantomIcons.SkipNext,
                    contentDescription = stringResource(R.string.player_next_video),
                    size = 48.dp,
                    iconSize = 26.dp,
                    modifier = Modifier.testTag("player_next_btn"),
                    onClick = onSkipNext
                )
            }

            // Bottom Scrubber & Fullscreen (with subtle Speed + Quality pills in fullscreen)
            PlayerScrubberControls(
                currentTimeSecProvider = currentTimeSecProvider,
                durationSecProvider = durationSecProvider,
                bufferedFractionProvider = bufferedFractionProvider,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onSeek = onSeek,
                onScrubbing = onScrubbing,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                trailingControls = {
                    if (isFullscreen) {
                        val formattedSpeed = remember(playerState.playbackSpeed) {
                            String.format(Locale.getDefault(), "%.2f", playerState.playbackSpeed)
                                .trimEnd('0')
                                .trimEnd('.', ',') + "x"
                        }
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("player_speed_chip")
                                .iosBounceClick(scaleDown = 0.92f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCycleSpeed()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(chipShape)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = formattedSpeed,
                                    transitionSpec = { PhantomMotion.IconSwapTransition },
                                    label = "speed_badge"
                                ) { speedLabel ->
                                    Text(
                                        text = speedLabel,
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Box {
                            val currentQualityBadge = remember(playerState.currentQuality) {
                                getShortQualityBadge(playerState.currentQuality)
                            }
                            val qualityBg by animateColorAsState(
                                targetValue = if (isQualityMenuExpanded) PlayerOverlayControlActiveBg else Color.White.copy(alpha = 0.14f),
                                animationSpec = IosSpringSpecs.ColorFade,
                                label = "quality_pill_bg"
                            )
                            val qualityColor by animateColorAsState(
                                targetValue = if (isQualityMenuExpanded) YouTubeRed else Color.White,
                                animationSpec = IosSpringSpecs.ColorFade,
                                label = "quality_pill_color"
                            )
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("player_quality_chip")
                                    .iosBounceClick(scaleDown = 0.92f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleQualityMenu(!isQualityMenuExpanded)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(chipShape)
                                        .background(qualityBg)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = currentQualityBadge,
                                        color = qualityColor,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = isQualityMenuExpanded,
                                onDismissRequest = { onToggleQualityMenu(false) },
                                modifier = Modifier
                                    .background(MenuSurfaceDark, menuShape)
                                    .border(0.75.dp, MenuBorderSubtle, menuShape)
                            ) {
                                val qualityOptions = remember(playerState.availableQualities) {
                                    val isLiveHls = playerState.availableQualities.any { it.equals("hls", ignoreCase = true) }
                                    if (isLiveHls) {
                                        val livePresets = listOf(
                                            VideoQualityOption("hls", "Auto (HLS)", "Live"),
                                            VideoQualityOption("hd2160", "2160p", "4K"),
                                            VideoQualityOption("hd1440", "1440p", "QHD"),
                                            VideoQualityOption("hd1080", "1080p", "Full HD"),
                                            VideoQualityOption("hd720", "720p", "HD"),
                                            VideoQualityOption("large", "480p", null),
                                            VideoQualityOption("medium", "360p", null),
                                            VideoQualityOption("small", "240p", null),
                                            VideoQualityOption("tiny", "144p", null)
                                        )
                                        val avail = playerState.availableQualities.map { it.lowercase() }.toSet()
                                        livePresets.filter { it.code == "hls" || avail.contains(it.code) }
                                    } else {
                                        listOf(VideoQualityOption("medium", "360p", null))
                                    }
                                }

                                qualityOptions.forEach { opt ->
                                    val isSelected = (opt.code == playerState.currentQuality)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = getLocalizedQualityLabel(opt.code),
                                                color = if (isSelected) YouTubeRed else TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        leadingIcon = if (isSelected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = stringResource(R.string.player_selected),
                                                    tint = YouTubeRed,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = { onSelectQuality(opt) },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun PlayerTopActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = Color.White.copy(alpha = 0.92f),
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
    isActiveDotVisible: Boolean = false,
    testTag: String = "",
    onClick: () -> Unit
) {
    val modifierWithTag = if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier
    Box(
        modifier = modifierWithTag
            .size(48.dp)
            .clip(CircleShape)
            .iosBounceClick(scaleDown = 0.88f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
        if (isActiveDotVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
        }
    }
}
