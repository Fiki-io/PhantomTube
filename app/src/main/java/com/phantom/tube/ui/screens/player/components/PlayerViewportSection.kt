package com.phantom.tube.ui.screens.player.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import com.phantom.tube.ui.components.PhantomIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.phantom.tube.R
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.phantom.tube.ui.components.IosSpringSpecs
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.phantom.tube.core.image.PhantomAsyncImage
import com.phantom.tube.core.image.PhantomImageRequest
import com.phantom.tube.core.theme.ObsidianDark
import com.phantom.tube.core.theme.OfflineNoticeBg
import com.phantom.tube.core.theme.OfflineNoticeBorder
import com.phantom.tube.core.theme.OfflineNoticeIcon
import com.phantom.tube.core.theme.SystemStatusBarColor
import com.phantom.tube.core.theme.TextPrimary
import com.phantom.tube.data.model.NextQueue
import com.phantom.tube.data.model.VideoItem
import com.phantom.tube.player.PhantomGhostSurface
import com.phantom.tube.player.PhantomPlayerBridge
import com.phantom.tube.player.PhantomPlayerController
import com.phantom.tube.player.PlayerState
import com.phantom.tube.player.StoryboardData
import com.phantom.tube.ui.components.SponsorSkipPill
import com.phantom.tube.ui.components.VideoQualityOption
import com.phantom.tube.ui.screens.player.SeekFeedbackDirection

@Composable
fun BoxScope.PlayerAmbientBackdrop(
    isSheetRendered: Boolean,
    isFullscreen: Boolean,
    thumbnailUrl: String,
    sheetProgressProvider: () -> Float,
    dragOffsetProvider: () -> Float,
    screenHeightPx: Float,
    isInPipMode: Boolean = false
) {
    if (!isSheetRendered || isFullscreen || isInPipMode) return
    val context = LocalContext.current

    // Stationary Status Bar Protection
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .graphicsLayer {
                val progress = sheetProgressProvider()
                alpha = (progress / 0.25f).coerceIn(0f, 1f)
            }
            .background(SystemStatusBarColor)
    )

    // Solid Sheet Background
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val progress = sheetProgressProvider()
                val sheetOff = (1f - progress) * screenHeightPx
                translationY = sheetOff
                alpha = (progress / 0.2f).coerceIn(0f, 1f)
            }
            .background(ObsidianDark)
    )

    // Ambient Mode Cinematic Glow
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(390.dp)
            .statusBarsPadding()
            .graphicsLayer {
                val progress = sheetProgressProvider()
                val sheetAlpha = (progress / 0.25f).coerceIn(0f, 1f)
                translationY = (1f - progress) * screenHeightPx
                alpha = (sheetAlpha * 0.90f).coerceIn(0f, 1f)
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
            .align(Alignment.TopCenter)
    ) {
        if (thumbnailUrl.isNotBlank()) {
            val ambientImageRequest = remember(thumbnailUrl, context) {
                PhantomImageRequest.Builder(context)
                    .data(thumbnailUrl)
                    .size(96, 54)
                    .allowRgb565(true)
                    .build()
            }
            PhantomAsyncImage(
                model = ambientImageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = 0.22f
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                    }
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            ObsidianDark.copy(alpha = 0.4f),
                            ObsidianDark
                        )
                    )
                )
        )
    }
}

@Composable
fun BoxScope.PlayerVideoViewportBox(
    video: VideoItem,
    isSheetRendered: Boolean,
    isFullscreen: Boolean,
    sheetProgressProvider: () -> Float,
    dragOffsetProvider: () -> Float,
    screenHeightPx: Float,
    dragModifier: Modifier,
    animatedZoomScale: Float,
    controller: PhantomPlayerController,
    bridge: PhantomPlayerBridge,
    playerState: PlayerState,
    isAudioOnly: Boolean,
    isControlsVisible: Boolean,
    isCaptionsEnabled: Boolean,
    hasCaptions: Boolean,
    isQualityMenuExpanded: Boolean,
    isZoomToFill: Boolean,
    doubleTapSeekSeconds: Int,
    canSkipPrevious: Boolean = true,
    seekAnimationSide: SeekFeedbackDirection?,
    seekAccumulatedSeconds: Int,
    showSponsorPill: Boolean,
    lastSkippedSeconds: Int,
    lastSkippedCategory: String,
    isManualSkipMode: Boolean,
    liveEndscreenVideos: List<VideoItem>,
    nextQueueData: NextQueue?,
    recommendedVideos: List<VideoItem>,
    isEndscreenDismissed: Boolean,
    isScrubbing: Boolean,
    scrubFraction: Float,
    scrubTouchX: Float,
    videoBoxWidthPx: Float,
    storyboardData: StoryboardData?,
    playerNoticeText: String?,
    currentTimeSecProvider: () -> Float,
    durationSecProvider: () -> Float,
    bufferedFractionProvider: () -> Float,
    isOfflineWaiting: Boolean = false,
    onViewportMeasured: (Float, Float) -> Unit,
    onDisableAudioOnly: () -> Unit,
    onSingleTapViewport: () -> Unit,
    onDoubleTapSeek: (Boolean) -> Unit,
    onManualSponsorSkip: () -> Unit,
    onUndoSponsorSkip: () -> Unit,
    onDismissEndscreen: () -> Unit,
    onEndscreenVideoClick: (VideoItem) -> Unit,
    onMinimizeOrExitFullscreen: () -> Unit,
    onToggleCaptions: () -> Unit,
    onToggleQualityMenu: (Boolean) -> Unit,
    onSelectQuality: (VideoQualityOption) -> Unit,
    onToggleZoom: () -> Unit,
    onCycleSpeed: () -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit = {},
    onOpenSettings: () -> Unit,
    onSkipPrevious: () -> Unit,
    onRewind10s: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onForward10s: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSeek: (Float) -> Unit,
    onScrubbing: (Boolean, Float, Float) -> Unit,
    isInPipMode: Boolean = false,
    isMinimized: Boolean = false,
    isFloatingMiniPlayer: Boolean = false,
    isBottomNavVisible: Boolean = true,
    onExpand: () -> Unit = {},
    onClose: () -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    var isControlsLocked by remember(video.id) { mutableStateOf(false) }

    var is2xSpeedActive by remember { mutableStateOf(false) }
    var savedSpeedBefore2x by remember { mutableFloatStateOf(1.0f) }
    var last2xReleaseTime by remember { mutableLongStateOf(0L) }
    val gestureScope = rememberCoroutineScope()

    val floatingOffsetX = remember { Animatable(0f) }
    val floatingOffsetY = remember { Animatable(0f) }
    var rawFloatX by remember { mutableFloatStateOf(0f) }
    var rawFloatY by remember { mutableFloatStateOf(0f) }
    val floatingScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx().coerceAtLeast(1f) }
    val miniWidthPx = with(density) { 200.dp.toPx() }
    val miniHeightPx = miniWidthPx * (9f / 16f)
    val horizontalMarginPx = with(density) { 14.dp.toPx() }
    val topSafeMarginPx = with(density) { 56.dp.toPx() }
    val bottomReservedPx = with(density) { (if (isBottomNavVisible) 92.dp else 16.dp).toPx() }
    val leftSnapX = -(screenWidthPx - miniWidthPx - horizontalMarginPx * 2f).coerceAtLeast(0f)
    val minOffsetY = -(screenHeightPx - miniHeightPx - topSafeMarginPx - bottomReservedPx).coerceAtLeast(0f)

    LaunchedEffect(isMinimized) {
        if (!isMinimized) {
            rawFloatX = 0f
            rawFloatY = 0f
            floatingOffsetX.snapTo(0f)
        }
    }

    LaunchedEffect(minOffsetY) {
        if (floatingOffsetY.value < minOffsetY) {
            floatingOffsetY.snapTo(minOffsetY)
        }
    }

    val isFloatingState = isMinimized && isFloatingMiniPlayer && !isInPipMode

    val videoBoxModifier = when {
        isInPipMode -> Modifier.fillMaxSize()
        isFullscreen && isSheetRendered -> Modifier
            .fillMaxSize()
            .graphicsLayer {
                val drag = dragOffsetProvider()
                val landscapeDragProg = (drag / 100f).coerceIn(0f, 1f)
                val landscapeScale = (1f - (drag / 1000f)).coerceIn(0.88f, 1f)
                scaleX = landscapeScale
                scaleY = landscapeScale
                translationY = drag
                if (landscapeDragProg > 0f) {
                    shape = RoundedCornerShape((landscapeDragProg * 20f).dp)
                    clip = true
                } else {
                    clip = false
                }
            }
        isFloatingState -> Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(
                end = 14.dp,
                bottom = if (isBottomNavVisible) 92.dp else 16.dp
            )
            .width(200.dp)
            .aspectRatio(16f / 9f)
            .offset {
                IntOffset(
                    x = (floatingOffsetX.value + rawFloatX).toInt(),
                    y = (floatingOffsetY.value + rawFloatY).toInt()
                )
            }
            .graphicsLayer {
                val curX = floatingOffsetX.value + rawFloatX
                val overRight = (curX - 0f).coerceAtLeast(0f)
                val overLeft = (leftSnapX - curX).coerceAtLeast(0f)
                val edgeOver = kotlin.math.max(overRight, overLeft)
                alpha = (1f - (edgeOver / (miniWidthPx * 0.85f))).coerceIn(0.15f, 1f)
                shadowElevation = 16f
                shape = RoundedCornerShape(14.dp)
                clip = true
            }
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
        else -> Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .offset {
                IntOffset(0, if (isSheetRendered) 0 else (screenHeightPx.toInt() * 2))
            }
            .graphicsLayer {
                val progress = sheetProgressProvider()
                translationY = if (isSheetRendered) {
                    (1f - progress) * screenHeightPx
                } else {
                    screenHeightPx * 2f
                }
                alpha = if (isSheetRendered) {
                    (progress * 1.25f).coerceIn(0f, 1f)
                } else {
                    0f
                }
            }
            .aspectRatio(16f / 9f)
            .align(Alignment.TopCenter)
    }

    Box(
        modifier = videoBoxModifier
            .then(if (isControlsLocked || !isSheetRendered || isFloatingState) Modifier else dragModifier)
            .background(Color.Black)
            .onGloballyPositioned { coords ->
                if (isSheetRendered) {
                    onViewportMeasured(coords.size.width.toFloat(), coords.size.height.toFloat())
                }
            }
            .zIndex(if (isFloatingState) 25f else if (isSheetRendered) 10f else 0f)
    ) {
        val isSurfaceCollapsed = isAudioOnly
        Box(
            modifier = if (isSurfaceCollapsed) {
                Modifier
                    .size(1.dp)
                    .alpha(0.01f)
                    .align(Alignment.TopStart)
            } else {
                Modifier
                    .matchParentSize()
                    .clipToBounds()
                    .graphicsLayer {
                        scaleX = animatedZoomScale
                        scaleY = animatedZoomScale
                        transformOrigin = TransformOrigin.Center
                    }
            }
        ) {
            PhantomGhostSurface(
                videoId = video.id,
                modifier = if (isSurfaceCollapsed) Modifier.size(1.dp) else Modifier.matchParentSize(),
                controller = controller,
                bridge = bridge
            )
        }

        if (isFloatingState) {
            FloatingMiniPlayerOverlay(
                isPlaying = playerState.isPlaying,
                currentTimeSecProvider = currentTimeSecProvider,
                durationSecProvider = durationSecProvider,
                onExpand = onExpand,
                onTogglePlayPause = onTogglePlayPause,
                onClose = onClose,
                onSkipNext = onSkipNext,
                onDrag = { deltaX, deltaY ->
                    rawFloatX += deltaX
                    val desiredY = (floatingOffsetY.value + rawFloatY + deltaY).coerceIn(minOffsetY, 0f)
                    rawFloatY = desiredY - floatingOffsetY.value
                },
                onDragEnd = {
                    val curX = floatingOffsetX.value + rawFloatX
                    val curY = (floatingOffsetY.value + rawFloatY).coerceIn(minOffsetY, 0f)
                    rawFloatX = 0f
                    rawFloatY = 0f
                    floatingScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        floatingOffsetX.snapTo(curX)
                        floatingOffsetY.snapTo(curY)
                        val dismissThreshold = miniWidthPx * 0.42f
                        if (curX > dismissThreshold) {
                            floatingOffsetX.animateTo(miniWidthPx + 120f, tween(180))
                            floatingOffsetX.snapTo(0f)
                            floatingOffsetY.snapTo(0f)
                            onClose()
                        } else if (curX < leftSnapX - dismissThreshold) {
                            floatingOffsetX.animateTo(leftSnapX - miniWidthPx - 120f, tween(180))
                            floatingOffsetX.snapTo(0f)
                            floatingOffsetY.snapTo(0f)
                            onClose()
                        } else {
                            val targetSnapX = if (curX < leftSnapX / 2f) leftSnapX else 0f
                            floatingOffsetX.animateTo(targetSnapX, IosSpringSpecs.Gentle)
                        }
                    }
                }
            )
        } else if (isSheetRendered && !isInPipMode) {
            AudioOnlyViewportOverlay(
                isAudioOnly = isAudioOnly,
                isControlsVisible = isControlsVisible && !isControlsLocked,
                onDisableAudioOnly = onDisableAudioOnly
            )

            // Gesture Touch Handler
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(doubleTapSeekSeconds, isControlsLocked, playerState.isPlaying) {
                        detectTapGestures(
                            onPress = {
                                if (isControlsLocked || !playerState.isPlaying) {
                                    tryAwaitRelease()
                                    return@detectTapGestures
                                }
                                var is2xTriggered = false
                                val speedJob = gestureScope.launch {
                                    delay(400)
                                    savedSpeedBefore2x = playerState.playbackSpeed
                                    is2xTriggered = true
                                    is2xSpeedActive = true
                                    try {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    } catch (_: Exception) {}
                                    onSetPlaybackSpeed(2.0f)
                                }
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    speedJob.cancel()
                                    if (is2xTriggered) {
                                        last2xReleaseTime = System.currentTimeMillis()
                                        is2xSpeedActive = false
                                        onSetPlaybackSpeed(savedSpeedBefore2x)
                                        try {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        } catch (_: Exception) {}
                                    }
                                }
                            },
                            onTap = {
                                if (System.currentTimeMillis() - last2xReleaseTime > 300L) {
                                    onSingleTapViewport()
                                }
                            },
                            onDoubleTap = { offset ->
                                if (isControlsLocked || is2xSpeedActive) return@detectTapGestures
                                try {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                } catch (_: Exception) {}
                                val isRewind = offset.x < size.width / 2
                                onDoubleTapSeek(isRewind)
                            }
                        )
                    }
            )

            PlayerLockedOverlay(
                visible = isControlsLocked && isControlsVisible,
                onUnlock = {
                    isControlsLocked = false
                }
            )

            AnimatedVisibility(
                visible = is2xSpeedActive,
                enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { -it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 2 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isFullscreen) 24.dp else 16.dp)
                    .zIndex(35f)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = PhantomIcons.FastForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.player_speed_2x),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            DoubleTapSeekFeedbackOverlay(
                seekAnimationSide = seekAnimationSide,
                seekAccumulatedSeconds = seekAccumulatedSeconds
            )

            PlayerBufferingErrorOverlay(
                isBuffering = playerState.isBuffering,
                errorCode = playerState.errorCode
            )

            val sponsorPillBottomPadding by animateDpAsState(
                targetValue = when {
                    isControlsVisible && !isControlsLocked && isFullscreen -> 68.dp
                    isControlsVisible && !isControlsLocked -> 50.dp
                    else -> 16.dp
                },
                animationSpec = IosSpringSpecs.TopBarDp,
                label = "sponsor_pill_bottom"
            )
            SponsorSkipPill(
                visible = showSponsorPill,
                skippedSeconds = lastSkippedSeconds,
                category = lastSkippedCategory,
                isManualMode = isManualSkipMode,
                onSkip = onManualSponsorSkip,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = if (isFullscreen) 24.dp else 12.dp,
                        bottom = sponsorPillBottomPadding.coerceAtLeast(0.dp)
                    )
                    .zIndex(32f),
                onUndo = onUndoSponsorSkip
            )

            val currentSec = currentTimeSecProvider()
            val durSec = durationSecProvider()
            val isNearEnd by remember(currentSec, durSec) {
                derivedStateOf {
                    durSec > 25f && (durSec - currentSec) in 0.5f..20f
                }
            }
            val endscreenCards = remember(liveEndscreenVideos, nextQueueData, recommendedVideos, video.id) {
                if (liveEndscreenVideos.isNotEmpty()) {
                    liveEndscreenVideos
                } else {
                    val regularRecs = recommendedVideos.filter {
                        it.id != video.id && !it.isPlaylist && it.playlistId.isNullOrBlank()
                    }.take(2)
                    nextQueueData?.effectiveEndscreens?.ifEmpty { regularRecs } ?: regularRecs
                }
            }
            PlayerEndscreenOverlay(
                visible = isNearEnd && !isEndscreenDismissed && !isControlsVisible && !isControlsLocked && endscreenCards.isNotEmpty(),
                items = endscreenCards,
                isFullscreen = isFullscreen,
                onDismiss = onDismissEndscreen,
                onVideoClick = onEndscreenVideoClick,
                modifier = Modifier.matchParentSize()
            )

            PlayerControlsOverlay(
                isControlsVisible = isControlsVisible && !isControlsLocked,
                isFullscreen = isFullscreen,
                playerState = playerState,
                isCaptionsEnabled = isCaptionsEnabled,
                hasCaptions = hasCaptions,
                isQualityMenuExpanded = isQualityMenuExpanded,
                isZoomToFill = isZoomToFill,
                videoTitle = video.title,
                channelTitle = video.channelTitle,
                doubleTapSeekSeconds = doubleTapSeekSeconds,
                canSkipPrevious = canSkipPrevious,
                currentTimeSecProvider = currentTimeSecProvider,
                durationSecProvider = durationSecProvider,
                bufferedFractionProvider = bufferedFractionProvider,
                onMinimizeOrExitFullscreen = onMinimizeOrExitFullscreen,
                onToggleCaptions = onToggleCaptions,
                onToggleQualityMenu = onToggleQualityMenu,
                onSelectQuality = onSelectQuality,
                onToggleZoom = onToggleZoom,
                onLockControls = {
                    isControlsLocked = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onCycleSpeed = onCycleSpeed,
                onOpenSettings = onOpenSettings,
                onSkipPrevious = onSkipPrevious,
                onRewind10s = onRewind10s,
                onTogglePlayPause = onTogglePlayPause,
                onForward10s = onForward10s,
                onSkipNext = onSkipNext,
                onToggleFullscreen = onToggleFullscreen,
                onSeek = onSeek,
                onScrubbing = onScrubbing
            )

            AnimatedVisibility(
                visible = !isControlsVisible || isControlsLocked,
                enter = fadeIn(tween(180, easing = LinearOutSlowInEasing)),
                exit = fadeOut(tween(150, easing = FastOutLinearInEasing)),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                PlayerIdleProgressBar(
                    currentTimeSecProvider = currentTimeSecProvider,
                    durationSecProvider = durationSecProvider,
                    bufferedFractionProvider = bufferedFractionProvider,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                )
            }

            ScrubPreviewCard(
                visible = isScrubbing,
                targetSeconds = scrubFraction * durSec,
                durationSeconds = durSec,
                touchX = scrubTouchX,
                parentWidthPx = videoBoxWidthPx,
                storyboardData = storyboardData,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = if (isFullscreen) 58.dp else 40.dp)
                    .zIndex(30f)
            )

            AnimatedVisibility(
                visible = isOfflineWaiting,
                enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { -it / 2 }),
                exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { -it / 2 }),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isFullscreen) 68.dp else 56.dp)
                    .zIndex(45f)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(OfflineNoticeBg)
                        .border(1.dp, OfflineNoticeBorder, RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = PhantomIcons.WifiOff,
                        contentDescription = null,
                        tint = OfflineNoticeIcon,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.player_offline_waiting),
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            PlayerToastNoticeOverlay(
                noticeText = playerNoticeText,
                isFullscreen = isFullscreen
            )
        }
    }
}
