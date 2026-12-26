package com.phantom.tube.player

import android.content.Context
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.phantom.tube.core.network.HttpCacheControl
import com.phantom.tube.core.network.HttpRequest
import com.phantom.tube.core.network.PhantomHttpClient
import com.phantom.tube.player.oracle.OracleStreamResolver
import com.phantom.tube.player.oracle.ResolvedStream
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.math.pow
import kotlin.math.roundToInt

private data class HlsVariant(
    val code: String,
    val url: String,
    val height: Int,
    val bandwidth: Long
)

/**
 * 100% Native Android [MediaPlayer] + [SurfaceView] player controller.
 *
 * Streams direct progressive MP4 (`itag=18`, 360p) for VOD and HLS (`index.m3u8`) for livestreams
 * (with native multi-resolution variant switching up to 1080p/4K when present in the master manifest),
 * resolved by the ephemeral `:oracle` process with zero in-process WebView.
 */
class PhantomPlayerController(context: Context) {

    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val playbackAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var resumeOnFocusGain: Boolean = false
    private var isDucked: Boolean = false
    @Volatile
    var isPausedByTransientFocus: Boolean = false
        private set
    private var duckRestoreRunnable: Runnable? = null

    private val hlsHttpClient: PhantomHttpClient by lazy {
        PhantomHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private var mediaPlayer: MediaPlayer? = null
    private var bridge: PhantomPlayerBridge? = null
    private var surfaceHolder: SurfaceHolder? = null
    private var surfaceContainer: VideoAspectContainer? = null
    private var surfaceView: SurfaceView? = null

    private var currentVideoId: String = ""
    private var pendingStartSec: Float = 0f
    private var activeStream: ResolvedStream? = null
    private var liveVariants: Map<String, HlsVariant> = emptyMap()
    private var liveVariantOrder: List<String> = NATIVE_LIVE_QUALITIES
    private var selectedLiveQuality: String = "hls"
    private var isPrepared: Boolean = false
    private var isPreparingOrResolving: Boolean = false
    private var isPlayingIntended: Boolean = false
    private var isAudioOnlyMode: Boolean = false
    private var isSurfaceWanted: Boolean = true
    private var isBackgroundMode: Boolean = false
    private var isZoomToFill: Boolean = false
    private var keepSponsorTick: Boolean = false
    private var isLooping: Boolean = false
    private var playbackRate: Float = 1.0f
    private var bufferedFraction: Float = 0f
    private var knownDurationSec: Float = 0f
    private var lastPositionSec: Float = 0f
    private var videoWidth: Int = 0
    private var videoHeight: Int = 0
    private var hasRetriedRefresh: Boolean = false
    private var readyNotified: Boolean = false
    private var isReleased: Boolean = false

    // Smooth audio fade state
    private var currentFadeVolume: Float = 1.0f
    private var sleepFadeFactor: Float = 1.0f
    private var fadeSeq: Int = 0
    private var fadeRunnable: Runnable? = null

    private var tickerRunnable: Runnable? = null

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        runOnMain {
            if (isReleased) return@runOnMain
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    Log.d(TAG, "AudioFocus LOST")
                    cancelDuckRestore()
                    hasAudioFocus = false
                    isDucked = false
                    resumeOnFocusGain = false
                    isPausedByTransientFocus = false
                    pauseInternal(immediate = true, abandonFocus = true)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    Log.d(TAG, "AudioFocus LOST_TRANSIENT (wasPlaying=$isPlayingIntended)")
                    cancelDuckRestore()
                    hasAudioFocus = false
                    isDucked = false
                    val wasPlaying = isPlayingIntended || (isPrepared && runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false))
                    resumeOnFocusGain = wasPlaying
                    isPausedByTransientFocus = wasPlaying
                    if (wasPlaying) {
                        pauseInternal(immediate = true, abandonFocus = false)
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    Log.d(TAG, "AudioFocus LOST_TRANSIENT_CAN_DUCK (ducking)")
                    // Never stop playback for short notifications / duckable audio.
                    // Lower volume to DUCK_VOLUME and schedule a safety restore in case the ROM
                    // omits AUDIOFOCUS_GAIN after the interrupting app abandons focus.
                    if (isPlayingIntended || (isPrepared && runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false))) {
                        isDucked = true
                        cancelAudioFade()
                        applyEffectiveVolume(currentFadeVolume)
                        scheduleDuckRestore()
                    }
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    Log.d(TAG, "AudioFocus GAIN (resume=$resumeOnFocusGain ducked=$isDucked)")
                    cancelDuckRestore()
                    hasAudioFocus = true
                    val wasDucked = isDucked
                    val shouldResume = resumeOnFocusGain
                    isDucked = false
                    resumeOnFocusGain = false
                    isPausedByTransientFocus = false
                    if (shouldResume) {
                        play()
                    } else if (wasDucked && isPrepared && isPlayingIntended) {
                        startVolumeFade(1f, 350L)
                    }
                }
            }
        }
    }

    private val videoSizeListener = MediaPlayer.OnVideoSizeChangedListener { player, w, h ->
        if (w > 0 && h > 0) {
            runOnMain {
                videoWidth = w
                videoHeight = h
                surfaceContainer?.setVideoSize(w, h)
                if (isPrepared && player === mediaPlayer) {
                    applyScalingModeInternal(player)
                }
            }
        }
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    private fun requestAudioFocus(): Int {
        val am = audioManager ?: return AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(playbackAudioAttributes)
            .setAcceptsDelayedFocusGain(true)
            // Request explicit callbacks (notified: true) so we duck cleanly for notifications
            // and auto-restore volume even on OEM ROMs that omit AUDIOFOCUS_GAIN.
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
            .build()
            .also { audioFocusRequest = it }
        return try {
            val result = am.requestAudioFocus(req)
            hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            result
        } catch (e: Exception) {
            Log.w(TAG, "requestAudioFocus failed", e)
            AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }
    }

    private fun abandonAudioFocus() {
        cancelDuckRestore()
        hasAudioFocus = false
        isDucked = false
        val am = audioManager ?: return
        audioFocusRequest?.let { req ->
            try {
                am.abandonAudioFocusRequest(req)
            } catch (_: Exception) {
            }
        }
    }

    private fun cancelDuckRestore() {
        duckRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        duckRestoreRunnable = null
    }

    private fun scheduleDuckRestore() {
        cancelDuckRestore()
        val r = Runnable {
            duckRestoreRunnable = null
            if (!isReleased && isDucked) {
                isDucked = false
                if (isPrepared && isPlayingIntended) {
                    startVolumeFade(1f, 450L)
                }
            }
        }
        duckRestoreRunnable = r
        mainHandler.postDelayed(r, DUCK_SAFETY_RESTORE_MS)
    }

    fun attachBridge(playerBridge: PhantomPlayerBridge) {
        this.bridge = playerBridge
        if (!readyNotified) {
            readyNotified = true
            runOnMain {
                if (!isReleased) {
                    bridge?.onReadyCallback?.invoke()
                }
            }
        }
    }

    internal fun attachSurface(container: VideoAspectContainer, view: SurfaceView, holder: SurfaceHolder) {
        this.surfaceContainer = container
        this.surfaceView = view
        this.surfaceHolder = holder
        container.setZoomToFill(isZoomToFill)
        container.setVideoSize(videoWidth, videoHeight)
        applyDisplaySurface()
        mediaPlayer?.let { mp ->
            if (isPrepared) {
                applyScalingModeInternal(mp)
            }
        }
    }

    fun detachSurface(holder: SurfaceHolder) {
        if (surfaceHolder === holder) {
            surfaceHolder = null
            try {
                mediaPlayer?.setDisplay(null)
            } catch (_: Exception) {
            }
        }
    }

    fun setZoomToFill(enabled: Boolean) {
        if (isZoomToFill == enabled) return
        isZoomToFill = enabled
        runOnMain {
            surfaceContainer?.setZoomToFill(enabled)
            mediaPlayer?.let { mp ->
                if (isPrepared) {
                    applyScalingModeInternal(mp)
                }
            }
        }
    }

    private fun applyScalingModeInternal(mp: MediaPlayer) {
        val mode = if (isZoomToFill) {
            MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
        } else {
            MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT
        }
        runCatching { mp.setVideoScalingMode(mode) }
    }

    private fun applyDisplaySurface() {
        val mp = mediaPlayer
        val shouldShowVideo = !isAudioOnlyMode && isSurfaceWanted && !isBackgroundMode
        val targetHolder = if (shouldShowVideo && surfaceHolder?.surface?.isValid == true) surfaceHolder else null
        try {
            mp?.setDisplay(targetHolder)
        } catch (_: Exception) {
        }
        // Use View.GONE when hidden/backgrounded so SurfaceFlinger releases BufferQueue RAM
        try {
            surfaceView?.let { sv ->
                val targetVis = if (shouldShowVideo) View.VISIBLE else View.GONE
                if (sv.visibility != targetVis) {
                    sv.visibility = targetVis
                    surfaceContainer?.requestLayout()
                }
            }
        } catch (_: Exception) {
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun setBackgroundExecutionAllowed(allowed: Boolean) {
        // Native MediaPlayer continues smoothly in background.
    }

    fun setIdleSuspended(suspended: Boolean) {
        if (suspended) {
            stopTimeTicker()
        } else if (isPrepared && isPlayingIntended) {
            startTimeTicker()
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun setBackgroundPriorityProtected(protected: Boolean) {
        // Managed by PhantomMediaService foreground state.
    }

    fun setBackgroundMode(backgrounded: Boolean, keepSponsorTick: Boolean) {
        isBackgroundMode = backgrounded
        this.keepSponsorTick = keepSponsorTick
        runOnMain {
            applyDisplaySurface()
            if (isPrepared && isPlayingIntended) {
                startTimeTicker()
            }
        }
    }

    fun onReady() {
        readyNotified = true
    }

    fun setPhysicalViewportCollapsed(collapsed: Boolean) {
        isSurfaceWanted = !collapsed
        runOnMain { applyDisplaySurface() }
    }

    fun loadVideo(videoId: String, startSeconds: Float = 0f) {
        val cleanId = videoId.trim()
        if (cleanId.isBlank()) return
        runOnMain {
            isReleased = false
            resumeOnFocusGain = false
            isDucked = false
            cancelAudioFade()
            stopTimeTicker()
            releaseMediaPlayerOnly()

            currentVideoId = cleanId
            pendingStartSec = startSeconds.coerceAtLeast(0f)
            lastPositionSec = pendingStartSec
            knownDurationSec = 0f
            bufferedFraction = 0f
            videoWidth = 0
            videoHeight = 0
            surfaceContainer?.setVideoSize(0, 0)
            isPrepared = false
            isPreparingOrResolving = true
            isPlayingIntended = true
            hasRetriedRefresh = false
            sleepFadeFactor = 1.0f
            activeStream = null
            liveVariants = emptyMap()
            liveVariantOrder = NATIVE_LIVE_QUALITIES
            selectedLiveQuality = "hls"

            applyDisplaySurface()
            bridge?.onStateChangeCallback?.invoke(3) // BUFFERING
            resolveAndPrepare(cleanId, forceRefresh = false)
        }
    }

    private fun resolveAndPrepare(videoId: String, forceRefresh: Boolean) {
        OracleStreamResolver.resolve(
            context = appContext,
            videoId = videoId,
            forceRefresh = forceRefresh,
            onDuration = { durSec ->
                if (videoId == currentVideoId && durSec > 0f) {
                    knownDurationSec = durSec
                }
            },
            onResolved = { stream ->
                if (isReleased || videoId != currentVideoId) return@resolve
                activeStream = stream
                prepareNativePlayer(stream, overrideUrl = stream.url)
                if (stream.isLive) {
                    fetchLiveHlsVariantsAsync(stream)
                }
            },
            onError = { code ->
                if (isReleased || videoId != currentVideoId) return@resolve
                isPreparingOrResolving = false
                isPlayingIntended = false
                Log.w(TAG, "Oracle resolve failed for $videoId (code=$code)")
                bridge?.onErrorCallback?.invoke(code)
            }
        )
    }

    private fun fetchLiveHlsVariantsAsync(stream: ResolvedStream) {
        val targetVideoId = stream.videoId
        val masterUrl = stream.url
        Thread({
            try {
                val reqBuilder = HttpRequest.Builder()
                    .url(masterUrl)
                    .cacheControl(HttpCacheControl.FORCE_NETWORK)
                for ((k, v) in stream.headers) {
                    if (!k.equals("Accept-Encoding", true) && !k.equals("Range", true)) {
                        reqBuilder.header(k, v)
                    }
                }
                hlsHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@Thread
                    val playlist = resp.body?.string().orEmpty()
                    val variants = parseHlsMasterVariants(masterUrl, playlist)
                    if (variants.isNotEmpty()) {
                        val order = listOf("hls") + variants.map { it.code }
                        val map = variants.associateBy { it.code }
                        runOnMain {
                            if (isReleased || currentVideoId != targetVideoId || activeStream?.isLive != true) {
                                return@runOnMain
                            }
                            liveVariants = map
                            liveVariantOrder = order
                            if (selectedLiveQuality != "hls" && !map.containsKey(selectedLiveQuality)) {
                                selectedLiveQuality = "hls"
                            }
                            bridge?.onQualityChangeCallback?.invoke(selectedLiveQuality, liveVariantOrder)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to fetch HLS master variants for $targetVideoId", e)
            }
        }, "PhantomHlsParser").apply { isDaemon = true }.start()
    }

    private fun parseHlsMasterVariants(masterUrl: String, playlist: String): List<HlsVariant> {
        val lines = playlist.lines().map { it.trim() }
        val byCode = LinkedHashMap<String, HlsVariant>()
        val resRegex = Regex("""RESOLUTION=\d+x(\d+)""", RegexOption.IGNORE_CASE)
        val bwRegex = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                val height = resRegex.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val bandwidth = bwRegex.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                var j = i + 1
                while (j < lines.size && (lines[j].isEmpty() || lines[j].startsWith("#"))) {
                    j++
                }
                if (j < lines.size && height > 0) {
                    val rawUri = lines[j]
                    val resolvedUrl = try {
                        URI(masterUrl).resolve(rawUri).toString()
                    } catch (_: Exception) {
                        rawUri
                    }
                    val code = when {
                        height >= 2160 -> "hd2160"
                        height >= 1440 -> "hd1440"
                        height >= 1080 -> "hd1080"
                        height >= 720 -> "hd720"
                        height >= 480 -> "large"
                        height >= 360 -> "medium"
                        height >= 240 -> "small"
                        else -> "tiny"
                    }
                    val existing = byCode[code]
                    if (existing == null || bandwidth > existing.bandwidth) {
                        byCode[code] = HlsVariant(code, resolvedUrl, height, bandwidth)
                    }
                }
                i = j
            }
            i++
        }
        return byCode.values.sortedByDescending { it.height }
    }

    private fun prepareNativePlayer(stream: ResolvedStream, overrideUrl: String) {
        runOnMain {
            releaseMediaPlayerOnly()
            try {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(playbackAudioAttributes)
                    isLooping = this@PhantomPlayerController.isLooping
                    setOnVideoSizeChangedListener(videoSizeListener)

                    setOnBufferingUpdateListener { _, percent ->
                        bufferedFraction = (percent.coerceIn(0, 100)) / 100f
                    }

                    setOnInfoListener { _, what, _ ->
                        when (what) {
                            MediaPlayer.MEDIA_INFO_BUFFERING_START -> {
                                if (isPlayingIntended) {
                                    bridge?.onStateChangeCallback?.invoke(3)
                                }
                                true
                            }
                            MediaPlayer.MEDIA_INFO_BUFFERING_END -> {
                                if (isPlayingIntended && isPrepared) {
                                    bridge?.onStateChangeCallback?.invoke(1)
                                }
                                true
                            }
                            else -> false
                        }
                    }

                    setOnPreparedListener { player ->
                        if (isReleased || stream.videoId != currentVideoId) {
                            runCatching { player.release() }
                            return@setOnPreparedListener
                        }
                        isPrepared = true
                        isPreparingOrResolving = false

                        val durMs = try { player.duration } catch (_: Exception) { -1 }
                        if (durMs > 0) {
                            knownDurationSec = durMs / 1000f
                        }

                        val pw = try { player.videoWidth } catch (_: Exception) { 0 }
                        val ph = try { player.videoHeight } catch (_: Exception) { 0 }
                        if (pw > 0 && ph > 0) {
                            this@PhantomPlayerController.videoWidth = pw
                            this@PhantomPlayerController.videoHeight = ph
                            surfaceContainer?.setVideoSize(pw, ph)
                        }

                        applyScalingModeInternal(player)
                        applyDisplaySurface()
                        applyPlaybackRateInternal(player, playbackRate)

                        val startMs = (pendingStartSec * 1000f).toInt()
                        if (startMs > 500 && !stream.isLive) {
                            try {
                                player.seekTo(startMs)
                            } catch (_: Exception) {
                            }
                        }

                        if (stream.isLive) {
                            bridge?.onQualityChangeCallback?.invoke(selectedLiveQuality, liveVariantOrder)
                        } else {
                            bridge?.onQualityChangeCallback?.invoke("medium", NATIVE_VOD_QUALITIES)
                        }
                        bridge?.onCaptionsAvailableCallback?.invoke(false)

                        if (isPlayingIntended) {
                            startPlaybackWithAudioFocus(player)
                        } else {
                            bridge?.onStateChangeCallback?.invoke(2) // PAUSED
                        }
                    }

                    setOnSeekCompleteListener {
                        emitTimeSnapshot()
                    }

                    setOnCompletionListener {
                        if (this@PhantomPlayerController.isLooping) {
                            return@setOnCompletionListener
                        }
                        stopTimeTicker()
                        isPlayingIntended = false
                        resumeOnFocusGain = false
                        abandonAudioFocus()
                        emitTimeSnapshot()
                        bridge?.onStateChangeCallback?.invoke(0) // ENDED
                    }

                    setOnErrorListener { _, what, extra ->
                        Log.w(TAG, "MediaPlayer error vid=$currentVideoId what=$what extra=$extra")
                        // If a specific live variant fails, fall back cleanly to master HLS playlist first
                        if (stream.isLive && selectedLiveQuality != "hls" && !isReleased) {
                            Log.w(TAG, "Live variant $selectedLiveQuality failed; falling back to master HLS")
                            selectedLiveQuality = "hls"
                            isPrepared = false
                            isPreparingOrResolving = true
                            bridge?.onQualityChangeCallback?.invoke("hls", liveVariantOrder)
                            bridge?.onStateChangeCallback?.invoke(3)
                            prepareNativePlayer(stream, overrideUrl = stream.url)
                            return@setOnErrorListener true
                        }
                        if (!hasRetriedRefresh && !isReleased && currentVideoId == stream.videoId) {
                            hasRetriedRefresh = true
                            val resumeSec = currentPosOrLast()
                            pendingStartSec = resumeSec
                            isPrepared = false
                            isPreparingOrResolving = true
                            OracleStreamResolver.invalidate(stream.videoId)
                            bridge?.onStateChangeCallback?.invoke(3)
                            resolveAndPrepare(stream.videoId, forceRefresh = true)
                            true
                        } else {
                            stopTimeTicker()
                            isPrepared = false
                            isPreparingOrResolving = false
                            isPlayingIntended = false
                            resumeOnFocusGain = false
                            abandonAudioFocus()
                            bridge?.onErrorCallback?.invoke(5)
                            true
                        }
                    }

                    setDataSource(appContext, Uri.parse(overrideUrl), stream.headers)
                }
                mediaPlayer = mp
                applyDisplaySurface()
                mp.prepareAsync()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to prepare MediaPlayer for ${stream.videoId}", e)
                isPrepared = false
                isPreparingOrResolving = false
                isPlayingIntended = false
                abandonAudioFocus()
                bridge?.onErrorCallback?.invoke(5)
            }
        }
    }

    private fun startPlaybackWithAudioFocus(mp: MediaPlayer) {
        val focusResult = requestAudioFocus()
        when (focusResult) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                cancelDuckRestore()
                isDucked = false
                resumeOnFocusGain = false
                isPausedByTransientFocus = false
                cancelAudioFade()
                try {
                    if (!mp.isPlaying) {
                        applyEffectiveVolume(0f)
                        mp.start()
                        startVolumeFade(1f, FADE_IN_DURATION_MS)
                    } else {
                        startVolumeFade(1f, 250L)
                    }
                    startTimeTicker()
                    emitTimeSnapshot()
                    bridge?.onStateChangeCallback?.invoke(1) // PLAYING
                } catch (_: Exception) {
                }
            }
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                resumeOnFocusGain = true
                isPausedByTransientFocus = true
                bridge?.onStateChangeCallback?.invoke(2) // PAUSED until call/focus finishes
            }
            else -> {
                isPlayingIntended = false
                resumeOnFocusGain = false
                isPausedByTransientFocus = false
                bridge?.onStateChangeCallback?.invoke(2)
            }
        }
    }

    // =====================================================
    // PLAYBACK CONTROLS
    // =====================================================

    fun play() {
        runOnMain {
            isPlayingIntended = true
            resumeOnFocusGain = false
            val mp = mediaPlayer
            if (mp == null || (!isPrepared && !isPreparingOrResolving)) {
                if (currentVideoId.isNotBlank()) {
                    loadVideo(currentVideoId, lastPositionSec)
                }
                return@runOnMain
            }
            if (!isPrepared) {
                bridge?.onStateChangeCallback?.invoke(3)
                return@runOnMain
            }
            startPlaybackWithAudioFocus(mp)
        }
    }

    fun pause() {
        runOnMain {
            cancelDuckRestore()
            resumeOnFocusGain = false
            isPausedByTransientFocus = false
            pauseInternal(immediate = false, abandonFocus = true)
        }
    }

    fun pauseImmediate() {
        runOnMain {
            cancelDuckRestore()
            resumeOnFocusGain = false
            isPausedByTransientFocus = false
            pauseInternal(immediate = true, abandonFocus = true)
        }
    }

    private fun pauseInternal(immediate: Boolean, abandonFocus: Boolean) {
        isPlayingIntended = false
        cancelAudioFade()
        stopTimeTicker()
        val mp = mediaPlayer
        if (mp == null || !isPrepared) {
            if (abandonFocus) abandonAudioFocus()
            bridge?.onStateChangeCallback?.invoke(2)
            return
        }
        try {
            if (!immediate && mp.isPlaying && currentFadeVolume > 0.05f) {
                startVolumeFade(0f, FADE_OUT_DURATION_MS) {
                    if (!isPlayingIntended) {
                        try {
                            if (mp.isPlaying) mp.pause()
                        } catch (_: Exception) {
                        }
                        if (abandonFocus) abandonAudioFocus()
                        emitTimeSnapshot()
                        bridge?.onStateChangeCallback?.invoke(2)
                    }
                }
            } else {
                if (mp.isPlaying) mp.pause()
                applyEffectiveVolume(0f)
                if (abandonFocus) abandonAudioFocus()
                emitTimeSnapshot()
                bridge?.onStateChangeCallback?.invoke(2)
            }
        } catch (_: Exception) {
            if (abandonFocus) abandonAudioFocus()
        }
    }

    fun setFadeVolume(ratio: Float) {
        runOnMain {
            sleepFadeFactor = ratio.coerceIn(0f, 1f)
            applyEffectiveVolume(currentFadeVolume)
        }
    }

    fun seekTo(seconds: Float) {
        runOnMain {
            val safeSec = seconds.coerceAtLeast(0f)
            lastPositionSec = safeSec
            pendingStartSec = safeSec
            val mp = mediaPlayer ?: return@runOnMain
            if (!isPrepared || activeStream?.isLive == true) return@runOnMain
            try {
                val targetMs = (safeSec * 1000f).toLong().coerceAtLeast(0L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    mp.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST_SYNC)
                } else {
                    mp.seekTo(targetMs.toInt())
                }
                emitTimeSnapshot()
            } catch (_: Exception) {
            }
        }
    }

    fun setPlaybackRate(rate: Float) {
        runOnMain {
            playbackRate = rate.coerceIn(0.25f, 2.0f)
            mediaPlayer?.let { mp ->
                if (isPrepared) {
                    applyPlaybackRateInternal(mp, playbackRate)
                }
            }
        }
    }

    private fun applyPlaybackRateInternal(mp: MediaPlayer, rate: Float) {
        try {
            val params: PlaybackParams = mp.playbackParams
            params.speed = rate
            mp.playbackParams = params
            if (!isPlayingIntended && mp.isPlaying) {
                mp.pause()
            }
        } catch (_: Exception) {
        }
    }

    fun setLoop(loop: Boolean) {
        isLooping = loop
        try {
            mediaPlayer?.isLooping = loop
        } catch (_: Exception) {
        }
    }

    fun setPlaybackQuality(quality: String) {
        runOnMain {
            val stream = activeStream ?: return@runOnMain
            if (!stream.isLive) {
                // VOD is strictly fixed to native 360p (itag=18)
                return@runOnMain
            }
            val targetCode = if (quality.equals("auto", true) || quality.equals("hls", true)) {
                "hls"
            } else {
                quality.lowercase()
            }
            val targetUrl = if (targetCode == "hls") {
                stream.url
            } else {
                liveVariants[targetCode]?.url ?: return@runOnMain
            }
            if (targetCode == selectedLiveQuality && isPrepared) return@runOnMain
            selectedLiveQuality = targetCode
            isPrepared = false
            isPreparingOrResolving = true
            isPlayingIntended = true
            bridge?.onQualityChangeCallback?.invoke(selectedLiveQuality, liveVariantOrder)
            bridge?.onStateChangeCallback?.invoke(3)
            prepareNativePlayer(stream, overrideUrl = targetUrl)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun setCaptionsEnabled(enabled: Boolean, languageCode: String = "id") {
        // Not used in direct native MP4/HLS mode.
    }

    fun setAudioOnly(enabled: Boolean) {
        isAudioOnlyMode = enabled
        runOnMain { applyDisplaySurface() }
    }

    @Suppress("UNUSED_PARAMETER")
    fun setVideoSurfaceActive(active: Boolean, restoreQuality: String = "medium") {
        isSurfaceWanted = active
        runOnMain { applyDisplaySurface() }
    }

    fun requestStoryboard() {
        // Storyboard is unavailable without persistent embed player response.
    }

    private fun applyEffectiveVolume(vol01: Float) {
        currentFadeVolume = vol01.coerceIn(0f, 1f)
        val duckFactor = if (isDucked) DUCK_VOLUME else 1f
        val eff = (currentFadeVolume * sleepFadeFactor * duckFactor).coerceIn(0f, 1f)
        try {
            mediaPlayer?.setVolume(eff, eff)
        } catch (_: Exception) {
        }
    }

    private fun cancelAudioFade() {
        fadeSeq++
        fadeRunnable?.let { mainHandler.removeCallbacks(it) }
        fadeRunnable = null
    }

    private fun startVolumeFade(target: Float, durationMs: Long, onComplete: (() -> Unit)? = null) {
        cancelAudioFade()
        val seq = fadeSeq
        val clampedTarget = target.coerceIn(0f, 1f)
        val startVol = currentFadeVolume
        if (kotlin.math.abs(clampedTarget - startVol) < 0.02f || durationMs <= 0L) {
            applyEffectiveVolume(clampedTarget)
            onComplete?.invoke()
            return
        }
        val startTs = SystemClock.elapsedRealtime()
        val isFadeIn = clampedTarget > startVol
        val step = object : Runnable {
            override fun run() {
                if (seq != fadeSeq || isReleased) return
                val elapsed = (SystemClock.elapsedRealtime() - startTs).toFloat()
                val t = (elapsed / durationMs.toFloat()).coerceIn(0f, 1f)
                val eased = if (isFadeIn) t * t else 1f - (1f - t).pow(1.5f)
                applyEffectiveVolume(startVol + (clampedTarget - startVol) * eased)
                if (t >= 1f) {
                    fadeRunnable = null
                    applyEffectiveVolume(clampedTarget)
                    onComplete?.invoke()
                } else {
                    mainHandler.postDelayed(this, 30L)
                }
            }
        }
        fadeRunnable = step
        mainHandler.post(step)
    }

    private fun currentPosOrLast(): Float {
        val mp = mediaPlayer ?: return lastPositionSec
        return if (isPrepared) {
            try {
                (mp.currentPosition / 1000f).coerceAtLeast(0f).also { lastPositionSec = it }
            } catch (_: Exception) {
                lastPositionSec
            }
        } else {
            lastPositionSec
        }
    }

    private fun emitTimeSnapshot() {
        if (isReleased) return
        val cur = currentPosOrLast()
        val dur = if (isPrepared && activeStream?.isLive != true) {
            try {
                val d = mediaPlayer?.duration ?: -1
                if (d > 0) (d / 1000f).also { knownDurationSec = it } else knownDurationSec
            } catch (_: Exception) {
                knownDurationSec
            }
        } else {
            knownDurationSec
        }
        bridge?.onTimeUpdateCallback?.invoke(currentVideoId, cur, dur, bufferedFraction)
    }

    private fun startTimeTicker() {
        stopTimeTicker()
        val r = object : Runnable {
            override fun run() {
                if (isReleased || !isPrepared || !isPlayingIntended) return
                emitTimeSnapshot()
                val intervalMs = when {
                    isBackgroundMode && keepSponsorTick -> 2500L
                    isBackgroundMode -> 5000L
                    else -> 500L
                }
                mainHandler.postDelayed(this, intervalMs)
            }
        }
        tickerRunnable = r
        mainHandler.post(r)
    }

    private fun stopTimeTicker() {
        tickerRunnable?.let { mainHandler.removeCallbacks(it) }
        tickerRunnable = null
    }

    private fun releaseMediaPlayerOnly() {
        try {
            mediaPlayer?.setDisplay(null)
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.reset()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }

    fun release() {
        runOnMain {
            isReleased = true
            isPlayingIntended = false
            resumeOnFocusGain = false
            isPausedByTransientFocus = false
            isPrepared = false
            isPreparingOrResolving = false
            cancelDuckRestore()
            cancelAudioFade()
            stopTimeTicker()
            abandonAudioFocus()
            OracleStreamResolver.cancelAndKill(appContext)
            releaseMediaPlayerOnly()
            surfaceHolder = null
            surfaceView = null
            surfaceContainer = null
            readyNotified = false
            bridge = null
        }
    }

    companion object {
        private const val TAG = "PhantomNativePlayer"
        private const val FADE_IN_DURATION_MS = 1200L
        private const val FADE_OUT_DURATION_MS = 360L
        private const val DUCK_VOLUME = 0.25f
        private const val DUCK_SAFETY_RESTORE_MS = 2200L
        private val NATIVE_VOD_QUALITIES = listOf("medium")
        private val NATIVE_LIVE_QUALITIES = listOf("hls")
    }
}

/**
 * Custom [FrameLayout] that deterministically sizes and centers its [SurfaceView] child
 * directly inside [onMeasure] and [onLayout].
 *
 * Eliminates stale layout-param races during portrait/landscape rotation, fullscreen toggles,
 * PiP transitions, floating mini-player resizing, and Audio-Only collapse/expand.
 */
internal class VideoAspectContainer(context: Context) : FrameLayout(context) {
    private var videoWidth: Int = 0
    private var videoHeight: Int = 0
    private var zoomToFill: Boolean = false

    fun setVideoSize(width: Int, height: Int) {
        val safeW = width.coerceAtLeast(0)
        val safeH = height.coerceAtLeast(0)
        if (safeW == videoWidth && safeH == videoHeight) return
        videoWidth = safeW
        videoHeight = safeH
        requestLayout()
        invalidate()
    }

    fun setZoomToFill(fill: Boolean) {
        if (zoomToFill == fill) return
        zoomToFill = fill
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxW = MeasureSpec.getSize(widthMeasureSpec)
        val maxH = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(maxW, maxH)

        if (childCount == 0) return
        val child = getChildAt(0)
        if (child.visibility == View.GONE || maxW <= 0 || maxH <= 0) {
            child.measure(
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY)
            )
            return
        }

        val (targetW, targetH) = if (zoomToFill || videoWidth <= 0 || videoHeight <= 0) {
            maxW to maxH
        } else {
            val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
            val containerRatio = maxW.toFloat() / maxH.toFloat()
            if (videoRatio > containerRatio) {
                maxW to (maxW / videoRatio).roundToInt().coerceIn(1, maxH)
            } else {
                (maxH * videoRatio).roundToInt().coerceIn(1, maxW) to maxH
            }
        }

        child.measure(
            MeasureSpec.makeMeasureSpec(targetW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(targetH, MeasureSpec.EXACTLY)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (childCount == 0) return
        val child = getChildAt(0)
        val parentW = right - left
        val parentH = bottom - top
        if (child.visibility == View.GONE || parentW <= 0 || parentH <= 0) {
            child.layout(0, 0, 0, 0)
            return
        }
        val cw = child.measuredWidth.coerceIn(0, parentW)
        val ch = child.measuredHeight.coerceIn(0, parentH)
        val childLeft = (parentW - cw) / 2
        val childTop = (parentH - ch) / 2
        child.layout(childLeft, childTop, childLeft + cw, childTop + ch)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || h != oldh) {
            post { requestLayout() }
        }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun PhantomGhostSurface(
    videoId: String,
    startSeconds: Float = 0f,
    modifier: Modifier = Modifier,
    controller: PhantomPlayerController,
    bridge: PhantomPlayerBridge
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val container = VideoAspectContainer(ctx).apply {
                setBackgroundColor(Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val surfaceView = SurfaceView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        controller.attachSurface(container, this@apply, holder)
                    }

                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                        controller.attachSurface(container, this@apply, holder)
                    }

                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        controller.detachSurface(holder)
                    }
                })
            }
            container.addView(surfaceView)
            controller.attachBridge(bridge)
            container
        },
        update = { container ->
            controller.attachBridge(bridge)
            container.requestLayout()
        }
    )
}

/**
 * Retained lightweight facade so existing app-level cache/init call sites remain binary-compatible.
 */
object PhantomRenderEngine {
    @Volatile
    var isBackgroundMode: Boolean = false

    @Suppress("UNUSED_PARAMETER")
    fun init(client: PhantomHttpClient) {
        // Native MediaPlayer + ephemeral :oracle do not require persistent in-process WebView engine
    }

    fun clearCache() {
        OracleStreamResolver.clearCache()
    }
}
