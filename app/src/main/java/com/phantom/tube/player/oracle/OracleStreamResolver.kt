package com.phantom.tube.player.oracle

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class ResolvedStream(
    val videoId: String,
    val url: String,
    val mime: String,
    val isLive: Boolean,
    val headers: Map<String, String>,
    val expiresAtEpochMs: Long
) {
    fun isValid(): Boolean {
        val now = System.currentTimeMillis()
        return url.isNotBlank() && now < expiresAtEpochMs
    }
}

/**
 * Coordinates ephemeral `:oracle` WebView resolution calls from the main process,
 * caches valid resolved URLs until close to expiry, and terminates `:oracle` immediately
 * after each resolve so Chromium never lingers in RAM.
 */
object OracleStreamResolver {

    private const val MAX_CACHE_ENTRIES = 16
    private const val EXPIRY_SAFETY_MARGIN_MS = 5 * 60 * 1000L
    private const val DEFAULT_TTL_MS = 2 * 60 * 60 * 1000L

    private val requestSeq = AtomicLong(0L)
    private val cache = ConcurrentHashMap<String, ResolvedStream>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var currentRequestId: Long = 0L

    @Volatile
    private var lastOraclePid: Int = -1

    @Volatile
    private var activeOnResolved: ((ResolvedStream) -> Unit)? = null

    @Volatile
    private var activeOnError: ((Int) -> Unit)? = null

    @Volatile
    private var activeOnDuration: ((Float) -> Unit)? = null

    @Volatile
    private var appContextRef: Context? = null

    private val messenger = Messenger(Handler(Looper.getMainLooper()) { msg: Message ->
        handleOracleMessage(msg)
        true
    })

    fun getCached(videoId: String): ResolvedStream? {
        val entry = cache[videoId] ?: return null
        if (!entry.isValid()) {
            cache.remove(videoId)
            return null
        }
        return entry
    }

    fun invalidate(videoId: String) {
        if (videoId.isNotBlank()) {
            cache.remove(videoId)
        }
    }

    fun clearCache() {
        cache.clear()
    }

    fun resolve(
        context: Context,
        videoId: String,
        forceRefresh: Boolean = false,
        onDuration: (Float) -> Unit = {},
        onResolved: (ResolvedStream) -> Unit,
        onError: (Int) -> Unit
    ) {
        val appCtx = context.applicationContext
        appContextRef = appCtx

        if (!forceRefresh) {
            getCached(videoId)?.let { cached ->
                mainHandler.post { onResolved(cached) }
                return
            }
        } else {
            cache.remove(videoId)
        }

        val reqId = requestSeq.incrementAndGet()
        currentRequestId = reqId
        activeOnResolved = onResolved
        activeOnError = onError
        activeOnDuration = onDuration

        val intent = Intent(appCtx, StreamOracleService::class.java).apply {
            action = StreamOracleService.ACTION_RESOLVE
            putExtra(StreamOracleService.EXTRA_MESSENGER, messenger)
            putExtra(StreamOracleService.EXTRA_REQUEST_ID, reqId)
            putExtra(StreamOracleService.EXTRA_VIDEO_ID, videoId)
        }
        try {
            appCtx.startService(intent)
        } catch (_: Exception) {
            mainHandler.post {
                if (currentRequestId == reqId) {
                    clearActiveCallbacks()
                    onError(5)
                }
            }
        }
    }

    fun cancelAndKill(context: Context? = appContextRef) {
        currentRequestId = requestSeq.incrementAndGet()
        clearActiveCallbacks()
        killOracleProcess(context)
    }

    private fun handleOracleMessage(msg: Message) {
        val data = msg.data ?: return
        val pid = data.getInt("pid", -1)
        if (pid > 0) lastOraclePid = pid
        val reqId = data.getLong("requestId", -1L)
        if (reqId != currentRequestId) return

        when (msg.what) {
            StreamOracleService.MSG_DURATION -> {
                val dur = data.getFloat("durationSec", 0f)
                if (dur > 0f) {
                    activeOnDuration?.invoke(dur)
                }
            }
            StreamOracleService.MSG_RESOLVED -> {
                val videoId = data.getString("videoId").orEmpty()
                val url = data.getString("url").orEmpty()
                val mime = data.getString("mime").orEmpty().ifBlank { "video/mp4" }
                val isLive = data.getBoolean("isLive", false)
                val headersBundle = data.getBundle("headers")
                val headers = LinkedHashMap<String, String>()
                headersBundle?.keySet()?.forEach { k ->
                    headersBundle.getString(k)?.let { v -> headers[k] = v }
                }

                val expiresAt = parseExpiryMs(url)
                val stream = ResolvedStream(
                    videoId = videoId,
                    url = url,
                    mime = mime,
                    isLive = isLive,
                    headers = headers,
                    expiresAtEpochMs = expiresAt
                )
                if (videoId.isNotBlank() && !isLive) {
                    if (cache.size >= MAX_CACHE_ENTRIES) {
                        cache.clear()
                    }
                    cache[videoId] = stream
                }

                val cb = activeOnResolved
                clearActiveCallbacks()
                killOracleProcess(appContextRef)
                cb?.invoke(stream)
            }
            StreamOracleService.MSG_ERROR -> {
                val errCode = data.getInt("errorCode", 5)
                val cb = activeOnError
                clearActiveCallbacks()
                killOracleProcess(appContextRef)
                cb?.invoke(errCode)
            }
        }
    }

    private fun killOracleProcess(context: Context?) {
        val ctx = context?.applicationContext
        if (ctx != null) {
            try {
                ctx.startService(
                    Intent(ctx, StreamOracleService::class.java).apply {
                        action = StreamOracleService.ACTION_KILL
                    }
                )
            } catch (_: Exception) {
            }
        }
        val pidToKill = lastOraclePid
        if (pidToKill > 0 && pidToKill != Process.myPid()) {
            lastOraclePid = -1
            mainHandler.postDelayed({
                try {
                    Process.killProcess(pidToKill)
                } catch (_: Exception) {
                }
            }, 350L)
        }
    }

    private fun clearActiveCallbacks() {
        activeOnResolved = null
        activeOnError = null
        activeOnDuration = null
    }

    private fun parseExpiryMs(url: String): Long {
        return try {
            val expireParam = Uri.parse(url).getQueryParameter("expire")?.toLongOrNull()
            if (expireParam != null && expireParam > 0L) {
                (expireParam * 1000L) - EXPIRY_SAFETY_MARGIN_MS
            } else {
                System.currentTimeMillis() + DEFAULT_TTL_MS
            }
        } catch (_: Exception) {
            System.currentTimeMillis() + DEFAULT_TTL_MS
        }
    }
}
