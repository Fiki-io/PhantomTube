package com.phantom.tube.player.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.phantom.tube.core.image.ImageSuccessResult
import com.phantom.tube.core.image.PhantomImageRequest
import com.phantom.tube.core.image.phantomImageLoader
import com.phantom.tube.MainActivity
import com.phantom.tube.PhantomApp
import com.phantom.tube.R
import com.phantom.tube.core.network.NetworkConnectivityObserver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PhantomMediaService : Service() {

    private val binder = LocalBinder()
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isNoisyReceiverRegistered: Boolean = false
    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                wasPlayingBeforeDisconnect = false
                unregisterBecomingNoisyReceiver()
                onPauseAction?.invoke()
            }
        }
    }
    private var currentTitle: String = "Phantom Player"
    private var currentChannel: String = ""
    private var isPlaying: Boolean = false
    private var isBufferingState: Boolean = false

    private var currentDurationMs: Long = 0L
    private var currentPositionMs: Long = 0L

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var currentBitmap: Bitmap? = null
    private var currentThumbnailUrl: String = ""
    private var lastNotifiedPlaying: Boolean? = null
    private var lastNotifiedTitle: String = ""
    private var lastNotifiedChannel: String = ""

    private lateinit var networkConnectivityObserver: NetworkConnectivityObserver
    private var offlineTimeoutJob: Job? = null
    private var idleStopJob: Job? = null
    private var isInForeground: Boolean = false
    private var wasPlayingBeforeDisconnect = false

    var onPlayAction: (() -> Unit)? = null
    var onPauseAction: (() -> Unit)? = null
    var onNextAction: (() -> Unit)? = null
    var onPreviousAction: (() -> Unit)? = null
    var onSeekAction: ((Long) -> Unit)? = null
    var onOfflineTimeoutAction: (() -> Unit)? = null

    companion object {
        const val CHANNEL_ID = "phantom_media_playback"
        const val NOTIFICATION_ID = 1001
        const val ACTION_PLAY = "com.phantom.tube.ACTION_PLAY"
        const val ACTION_PAUSE = "com.phantom.tube.ACTION_PAUSE"
        const val ACTION_NEXT = "com.phantom.tube.ACTION_NEXT"
        const val ACTION_PREVIOUS = "com.phantom.tube.ACTION_PREVIOUS"
        const val ACTION_STOP = "com.phantom.tube.ACTION_STOP"
        private const val IDLE_PAUSE_STOP_TIMEOUT_MS = 3 * 60 * 1000L
        private const val WAKE_LOCK_DEFAULT_MS = 15 * 60 * 1000L
        private const val WAKE_LOCK_MIN_MS = 2 * 60 * 1000L
        private const val WAKE_LOCK_MAX_MS = 2 * 60 * 60 * 1000L
        private const val WAKE_LOCK_BUFFER_MS = 90 * 1000L
    }

    inner class LocalBinder : Binder() {
        fun getService(): PhantomMediaService = this@PhantomMediaService
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.phantom.tube.core.util.LocaleHelper.wrapWithSavedLocale(newBase))
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        try {
            com.phantom.tube.player.offline.OfflineAudioPlayerManager.stop(this)
        } catch (_: Exception) {}

        networkConnectivityObserver = NetworkConnectivityObserver(this)
        createNotificationChannel()
        setupMediaSession()
        observeNetworkConnectivity()
        startForegroundCompat(buildNotification())
    }

    private fun registerBecomingNoisyReceiver() {
        if (isNoisyReceiverRegistered) return
        try {
            ContextCompat.registerReceiver(
                this,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isNoisyReceiverRegistered = true
        } catch (_: Exception) {}
    }

    private fun unregisterBecomingNoisyReceiver() {
        if (!isNoisyReceiverRegistered) return
        isNoisyReceiverRegistered = false
        try {
            unregisterReceiver(becomingNoisyReceiver)
        } catch (_: Exception) {}
    }

    private fun showNoInternetToast() {
        serviceScope.launch(Dispatchers.Main) {
            android.widget.Toast.makeText(
                this@PhantomMediaService,
                R.string.player_no_internet_notice,
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun observeNetworkConnectivity() {
        serviceScope.launch {
            networkConnectivityObserver.isConnectedFlow.collect { connected ->
                if (!connected) {
                    if (offlineTimeoutJob == null || offlineTimeoutJob?.isActive == false) {
                        offlineTimeoutJob = serviceScope.launch {
                            delay(5 * 60 * 1000L) // 5 minutes timeout
                            handleOfflineTimeout()
                        }
                    }
                } else {
                    offlineTimeoutJob?.cancel()
                    offlineTimeoutJob = null
                    if (wasPlayingBeforeDisconnect) {
                        wasPlayingBeforeDisconnect = false
                        onPlayAction?.invoke()
                    }
                }
            }
        }
    }

    private fun handleOfflineTimeout() {
        serviceScope.launch(Dispatchers.Main) {
            android.widget.Toast.makeText(
                this@PhantomMediaService,
                R.string.player_stopped_offline_timeout,
                android.widget.Toast.LENGTH_LONG
            ).show()
            onPauseAction?.invoke()
            onOfflineTimeoutAction?.invoke()
            unregisterBecomingNoisyReceiver()
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.settings_bg_playback),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.settings_bg_playback_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun setupMediaSession() {
        mediaSession = MediaSession(this, "PhantomMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    if (!networkConnectivityObserver.isConnected()) {
                        showNoInternetToast()
                        return
                    }
                    cancelIdleStopTimer()
                    updatePlaybackState(
                        playing = true,
                        currentPositionMs = currentPositionMs,
                        forceNotify = true,
                        isBuffering = false
                    )
                    onPlayAction?.invoke()
                }

                override fun onPause() {
                    wasPlayingBeforeDisconnect = false
                    unregisterBecomingNoisyReceiver()
                    updatePlaybackState(
                        playing = false,
                        currentPositionMs = currentPositionMs,
                        forceNotify = true,
                        isBuffering = false
                    )
                    onPauseAction?.invoke()
                }

                override fun onSkipToNext() {
                    if (!networkConnectivityObserver.isConnected()) {
                        showNoInternetToast()
                        return
                    }
                    cancelIdleStopTimer()
                    mediaSession?.isActive = true
                    if (!isInForeground) {
                        startForegroundCompat(buildNotification())
                    }
                    acquireWakeLock()
                    onNextAction?.invoke()
                }

                override fun onSkipToPrevious() {
                    if (!networkConnectivityObserver.isConnected()) {
                        showNoInternetToast()
                        return
                    }
                    cancelIdleStopTimer()
                    mediaSession?.isActive = true
                    if (!isInForeground) {
                        startForegroundCompat(buildNotification())
                    }
                    acquireWakeLock()
                    onPreviousAction?.invoke()
                }

                override fun onSeekTo(pos: Long) {
                    onSeekAction?.invoke(pos)
                }

                override fun onStop() {
                    wasPlayingBeforeDisconnect = false
                    unregisterBecomingNoisyReceiver()
                    onPauseAction?.invoke()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            })
            isActive = true
        }
    }

    fun updateMediaInfo(
        title: String,
        channel: String,
        durationMs: Long = 0L,
        playing: Boolean,
        thumbnailUrl: String = "",
        currentPositionMs: Long = -1L,
        isBuffering: Boolean = false
    ) {
        val metaChanged = (title != currentTitle || channel != currentChannel)
        currentTitle = title
        currentChannel = channel
        isPlaying = playing
        isBufferingState = isBuffering
        if (durationMs > 0L) {
            currentDurationMs = durationMs
        }
        if (currentPositionMs >= 0L) {
            this.currentPositionMs = currentPositionMs
        }

        if (thumbnailUrl.isNotBlank() && thumbnailUrl != currentThumbnailUrl) {
            currentThumbnailUrl = thumbnailUrl
            currentBitmap = null
            loadThumbnail(thumbnailUrl)
        } else {
            applyMetadata(currentBitmap)
            updatePlaybackState(playing, this.currentPositionMs, forceNotify = metaChanged, isBuffering = isBuffering)
        }
    }

    fun updateDuration(durationMs: Long, currentPositionMs: Long = -1L) {
        if (currentPositionMs >= 0L) {
            this.currentPositionMs = currentPositionMs
        }
        if (durationMs > 0L && durationMs != currentDurationMs) {
            currentDurationMs = durationMs
            applyMetadata(currentBitmap)
            updatePlaybackState(isPlaying, this.currentPositionMs, forceNotify = false, isBuffering = isBufferingState)
        }
    }

    private fun loadThumbnail(url: String) {
        applyMetadata(null)
        updatePlaybackState(isPlaying, this.currentPositionMs, forceNotify = true, isBuffering = isBufferingState)

        serviceScope.launch(Dispatchers.IO) {
            try {
                val imageRequest = PhantomImageRequest.Builder(this@PhantomMediaService)
                    .data(url)
                    .size(160, 90)
                    .bitmapConfig(Bitmap.Config.RGB_565)
                    .allowRgb565(true)
                    .build()
                val result = (phantomImageLoader.execute(imageRequest) as? ImageSuccessResult)?.drawable
                val bitmap = (result as? BitmapDrawable)?.bitmap
                if (bitmap != null && !bitmap.isRecycled) {
                    withContext(Dispatchers.Main) {
                        if (currentThumbnailUrl == url) {
                            currentBitmap = bitmap
                            applyMetadata(bitmap)
                            lastNotifiedPlaying = isPlaying
                            lastNotifiedTitle = currentTitle
                            lastNotifiedChannel = currentChannel
                            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                            notificationManager?.notify(NOTIFICATION_ID, buildNotification())
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun applyMetadata(bitmap: Bitmap?) {
        val metadataBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, currentChannel)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, currentDurationMs)

        if (bitmap != null && !bitmap.isRecycled) {
            metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bitmap)
        }
        mediaSession?.setMetadata(metadataBuilder.build())
    }

    fun updatePlaybackState(
        playing: Boolean,
        currentPositionMs: Long = -1L,
        forceNotify: Boolean = false,
        isBuffering: Boolean = false,
        keepForegroundForFocusResume: Boolean = false
    ) {
        val keepSessionActive = playing || isBuffering
        if (isBuffering && isPlaying && !networkConnectivityObserver.isConnected()) {
            wasPlayingBeforeDisconnect = true
        } else if (playing && !isBuffering) {
            wasPlayingBeforeDisconnect = false
        } else if (!playing && !isBuffering) {
            wasPlayingBeforeDisconnect = false
        }

        val stateChangedForNotification = (lastNotifiedPlaying != playing) ||
            (lastNotifiedTitle != currentTitle) ||
            (lastNotifiedChannel != currentChannel) ||
            forceNotify

        isPlaying = playing
        isBufferingState = isBuffering
        if (currentPositionMs >= 0L) {
            this.currentPositionMs = currentPositionMs
        }
        var postedByStartForeground = false
        if (keepSessionActive) {
            cancelIdleStopTimer()
            mediaSession?.isActive = true
            registerBecomingNoisyReceiver()
            acquireWakeLock()
            if (!isInForeground) {
                startForegroundCompat(buildNotification())
                lastNotifiedPlaying = playing
                lastNotifiedTitle = currentTitle
                lastNotifiedChannel = currentChannel
                postedByStartForeground = true
            }
        } else {
            unregisterBecomingNoisyReceiver()
            releaseWakeLock()
        }

        val state = when {
            isBuffering -> PlaybackState.STATE_BUFFERING
            playing -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        val playbackSpeed = if (playing && !isBuffering) 1.0f else 0.0f
        val playbackState = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SEEK_TO
            )
            .setState(state, this.currentPositionMs, playbackSpeed, SystemClock.elapsedRealtime())
            .build()
        mediaSession?.setPlaybackState(playbackState)

        if (!postedByStartForeground && stateChangedForNotification) {
            lastNotifiedPlaying = playing
            lastNotifiedTitle = currentTitle
            lastNotifiedChannel = currentChannel
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            notificationManager?.notify(NOTIFICATION_ID, buildNotification())
        }

        if (!keepSessionActive && !keepForegroundForFocusResume) {
            demoteForegroundIfActive()
            scheduleIdleStopTimer()
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isInForeground = true
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun demoteForegroundIfActive() {
        if (!isInForeground) return
        try {
            stopForeground(STOP_FOREGROUND_DETACH)
        } catch (_: Exception) {
        }
        isInForeground = false
    }

    private fun cancelIdleStopTimer() {
        idleStopJob?.cancel()
        idleStopJob = null
    }

    private fun scheduleIdleStopTimer() {
        if (idleStopJob?.isActive == true) return
        idleStopJob = serviceScope.launch {
            delay(IDLE_PAUSE_STOP_TIMEOUT_MS)
            if (!isPlaying) {
                releaseWakeLock()
                unregisterBecomingNoisyReceiver()
                mediaSession?.isActive = false
                try {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) {
                }
                isInForeground = false
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                notificationManager?.cancel(NOTIFICATION_ID)
                com.phantom.tube.core.util.PhantomMemoryOptimizer.trimNow(
                    context = applicationContext,
                    aggressiveGraphicsPurge = false
                )
                stopSelf()
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            getString(R.string.player_prev_video),
            getServicePendingIntent(ACTION_PREVIOUS)
        ).build()

        val playPauseAction = if (isPlaying) {
            Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                getString(R.string.player_pause),
                getServicePendingIntent(ACTION_PAUSE)
            ).build()
        } else {
            Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_play),
                getString(R.string.player_play),
                getServicePendingIntent(ACTION_PLAY)
            ).build()
        }

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            getString(R.string.player_next_video),
            getServicePendingIntent(ACTION_NEXT)
        ).build()

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(currentTitle)
            .setContentText(currentChannel)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openPendingIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .setOngoing(isPlaying)
            .setLargeIcon(currentBitmap)

        return builder.build()
    }

    private fun getServicePendingIntent(action: String): PendingIntent {
        val intent = Intent(this, PhantomMediaService::class.java).apply {
            this.action = action
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && action != ACTION_STOP) {
            PendingIntent.getForegroundService(this, action.hashCode(), intent, flags)
        } else {
            PendingIntent.getService(this, action.hashCode(), intent, flags)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Phantom:PlaybackWakeLock"
            )?.apply {
                setReferenceCounted(false)
            }
        }
        val targetTimeoutMs = if (currentDurationMs > 0L) {
            val remaining = (currentDurationMs - currentPositionMs).coerceAtLeast(0L)
            (remaining + WAKE_LOCK_BUFFER_MS).coerceIn(WAKE_LOCK_MIN_MS, WAKE_LOCK_MAX_MS)
        } else {
            WAKE_LOCK_DEFAULT_MS
        }
        try {
            wakeLock?.acquire(targetTimeoutMs)
        } catch (_: Exception) {}
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) {
                    it.release()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        wakeLock = null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_PLAY -> {
                if (!networkConnectivityObserver.isConnected()) {
                    if (!isInForeground) {
                        startForegroundCompat(buildNotification())
                    }
                    showNoInternetToast()
                    demoteForegroundIfActive()
                } else {
                    cancelIdleStopTimer()
                    updatePlaybackState(
                        playing = true,
                        currentPositionMs = currentPositionMs,
                        forceNotify = true,
                        isBuffering = false
                    )
                    onPlayAction?.invoke()
                }
            }
            ACTION_PAUSE -> {
                wasPlayingBeforeDisconnect = false
                isPlaying = false
                isBufferingState = false
                if (!isInForeground) {
                    startForegroundCompat(buildNotification())
                    lastNotifiedPlaying = false
                    lastNotifiedTitle = currentTitle
                    lastNotifiedChannel = currentChannel
                }
                unregisterBecomingNoisyReceiver()
                releaseWakeLock()
                updatePlaybackState(
                    playing = false,
                    currentPositionMs = currentPositionMs,
                    forceNotify = true,
                    isBuffering = false
                )
                onPauseAction?.invoke()
            }
            ACTION_NEXT -> {
                if (!isInForeground) {
                    startForegroundCompat(buildNotification())
                }
                if (!networkConnectivityObserver.isConnected()) {
                    showNoInternetToast()
                    demoteForegroundIfActive()
                } else {
                    cancelIdleStopTimer()
                    acquireWakeLock()
                    onNextAction?.invoke()
                }
            }
            ACTION_PREVIOUS -> {
                if (!isInForeground) {
                    startForegroundCompat(buildNotification())
                }
                if (!networkConnectivityObserver.isConnected()) {
                    showNoInternetToast()
                    demoteForegroundIfActive()
                } else {
                    cancelIdleStopTimer()
                    acquireWakeLock()
                    onPreviousAction?.invoke()
                }
            }
            ACTION_STOP -> {
                cancelIdleStopTimer()
                wasPlayingBeforeDisconnect = false
                unregisterBecomingNoisyReceiver()
                releaseWakeLock()
                onPauseAction?.invoke()
                stopForeground(STOP_FOREGROUND_REMOVE)
                isInForeground = false
                stopSelf()
            }
            else -> {
                if (!isInForeground) {
                    startForegroundCompat(buildNotification())
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val bgEnabled = (application as? PhantomApp)?.preferences?.backgroundPlaybackEnabled?.value ?: true
        if (!isPlaying || !bgEnabled) {
            cancelIdleStopTimer()
            releaseWakeLock()
            unregisterBecomingNoisyReceiver()
            stopForeground(STOP_FOREGROUND_REMOVE)
            isInForeground = false
            stopSelf()
        }
    }

    override fun onDestroy() {
        cancelIdleStopTimer()
        offlineTimeoutJob?.cancel()
        offlineTimeoutJob = null
        serviceScope.cancel()
        currentBitmap = null
        unregisterBecomingNoisyReceiver()
        releaseWakeLock()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        isInForeground = false
        super.onDestroy()
    }
}
