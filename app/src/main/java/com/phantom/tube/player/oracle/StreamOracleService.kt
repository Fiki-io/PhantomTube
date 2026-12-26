package com.phantom.tube.player.oracle

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.phantom.tube.core.config.PhantomConfig
import com.phantom.tube.core.network.HttpCacheControl
import com.phantom.tube.core.network.HttpRequest
import com.phantom.tube.core.network.PhantomHttpClient
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit

/**
 * Ephemeral headless stream resolver running in dedicated process `:oracle`.
 *
 * Forces YouTube's official IFrame player to fall back from SABR/MSE to a clean,
 * direct HTTPS media URL (`itag=18` MP4 360p for VOD, or `index.m3u8` HLS for livestreams)
 * by reporting `video/` codecs unsupported in `MediaSource.isTypeSupported` and `decodingInfo`.
 *
 * Immediately intercepts the resolved URL + headers, short-circuits the WebView request
 * with HTTP 204, sends the result back to the main process, and terminates its own process
 * so 100% of Chromium RAM is reclaimed by Android.
 */
class StreamOracleService : Service() {

    private var webView: WebView? = null
    private var replyMessenger: Messenger? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeRequestId: Long = 0L
    private var activeVideoId: String = ""
    private var urlDispatched: Boolean = false
    private var killRunnable: Runnable? = null

    private val httpClient: PhantomHttpClient by lazy {
        PhantomHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                WebView.setDataDirectorySuffix("oracle")
            } catch (_: Throwable) {
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RESOLVE -> {
                replyMessenger = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_MESSENGER, Messenger::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_MESSENGER)
                }
                val requestId = intent.getLongExtra(EXTRA_REQUEST_ID, 0L)
                val videoId = intent.getStringExtra(EXTRA_VIDEO_ID).orEmpty().trim()
                if (videoId.isNotBlank()) {
                    startResolve(requestId, videoId)
                } else {
                    shutdownAndKillSelf()
                }
            }
            ACTION_KILL -> {
                shutdownAndKillSelf()
            }
        }
        return START_NOT_STICKY
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startResolve(requestId: Long, videoId: String) {
        activeRequestId = requestId
        activeVideoId = videoId
        urlDispatched = false
        scheduleAutoKill(RESOLVE_TIMEOUT_MS)

        destroyWebView()
        val wv = WebView(applicationContext).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(1, 1)
            layout(0, 0, 1, 1)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = false
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                allowFileAccess = false
                allowContentAccess = false
                offscreenPreRaster = false
                setGeolocationEnabled(false)
                setSupportZoom(false)
                userAgentString = PhantomConfig.buildCleanWebViewUserAgent(userAgentString)
            }

            webChromeClient = WebChromeClient()

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    return intercept(request)
                }
            }

            addJavascriptInterface(OracleJsBridge(), "OracleJsBridge")
        }
        webView = wv

        val origin = PhantomConfig.getOrigin()
        wv.loadUrl("$origin/oracle/resolve?v=${Uri.encode(videoId)}")
    }

    private fun intercept(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url?.toString().orEmpty()
        val lower = url.lowercase()

        if (lower.contains("/oracle/resolve")) {
            val html = buildHostHtml()
            return WebResourceResponse(
                "text/html",
                "utf-8",
                200,
                "OK",
                mapOf(
                    "Content-Type" to "text/html; charset=utf-8",
                    "Access-Control-Allow-Origin" to "*",
                    "Cache-Control" to "no-store"
                ),
                ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
            )
        }

        // Capture direct progressive MP4 (itag=18) or live HLS manifest (index.m3u8)
        if (lower.contains("googlevideo.com") &&
            request.method == "GET" &&
            !urlDispatched
        ) {
            val sabr = request.url?.getQueryParameter("sabr").orEmpty()
            val isDirectMp4 = url.contains("/videoplayback") && sabr.isBlank()
            val isLiveHls = url.contains("index.m3u8")
            if (isDirectMp4 || isLiveHls) {
                urlDispatched = true
                val headersBundle = Bundle().apply {
                    request.requestHeaders?.forEach { (k, v) ->
                        // Strip Range, Host, and Accept-Encoding so Android Stagefright/MediaPlayer
                        // receives uncompressed HLS manifests and manages byte ranges itself.
                        if (!k.equals("Range", true) &&
                            !k.equals("Host", true) &&
                            !k.equals("Accept-Encoding", true)
                        ) {
                            putString(k, v)
                        }
                    }
                }
                val mime = if (isLiveHls) {
                    "application/x-mpegURL"
                } else {
                    request.url?.getQueryParameter("mime").orEmpty().ifBlank { "video/mp4" }
                }
                sendEvent(MSG_RESOLVED, Bundle().apply {
                    putInt("pid", Process.myPid())
                    putLong("requestId", activeRequestId)
                    putString("videoId", activeVideoId)
                    putString("url", url)
                    putString("mime", mime)
                    putBoolean("isLive", isLiveHls)
                    putBundle("headers", headersBundle)
                })
                scheduleAutoKill(POST_RESOLVE_KILL_DELAY_MS)
                return emptyNoContent()
            }
        }

        // Drop ads, telemetry, thumbnails, fonts, and cast bloat to keep resolution ultra-fast
        val isBloat = lower.contains("doubleclick.net") ||
            lower.contains("googlesyndication.com") ||
            lower.contains("googleadservices.com") ||
            lower.contains("google-analytics.com") ||
            lower.contains("/youtubei/v1/log_event") ||
            lower.contains("/api/stats/") ||
            lower.contains("/ptracking") ||
            lower.contains("/error_204") ||
            lower.contains("/generate_204") ||
            lower.contains("cast_sender.js") ||
            lower.contains("ad_status.js") ||
            lower.contains("i.ytimg.com") ||
            lower.contains("yt3.ggpht.com") ||
            lower.contains("fonts.gstatic.com") ||
            lower.contains("fonts.googleapis.com")
        if (isBloat) {
            return emptyNoContent()
        }

        val isYtEmbed = (lower.contains("youtube.com") || lower.contains("youtube-nocookie.com")) &&
            (lower.contains("/embed/") || lower.contains("/embed?"))
        if (isYtEmbed && request.method == "GET") {
            try {
                val reqBuilder = HttpRequest.Builder()
                    .url(url)
                    .cacheControl(HttpCacheControl.FORCE_NETWORK)
                for ((k, v) in request.requestHeaders) {
                    val lk = k.lowercase()
                    if (lk != "accept-encoding" && lk != "if-none-match" && lk != "if-modified-since") {
                        reqBuilder.header(k, v)
                    }
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return null
                    val rawHtml = resp.body?.string().orEmpty()
                    val nonceMatch = Regex("""<script[^>]*nonce=["']([^"']+)["']""").find(rawHtml)
                        ?: Regex("""nonce=["']([^"']+)["']""").find(rawHtml)
                    val nonce = nonceMatch?.groupValues?.get(1).orEmpty()
                    val nonceAttr = if (nonce.isNotEmpty()) " nonce=\"$nonce\"" else ""
                    val scriptTag = "<script id=\"phantom-oracle-hook\"$nonceAttr>${DIRECT_MODE_JS}</script>"
                    val headMatch = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(rawHtml)
                    val modified = when {
                        headMatch != null -> rawHtml.replaceRange(headMatch.range, "${headMatch.value}$scriptTag")
                        rawHtml.contains("</head>") -> rawHtml.replace("</head>", "$scriptTag</head>")
                        else -> scriptTag + rawHtml
                    }
                    val headers = mutableMapOf<String, String>()
                    for ((k, v) in resp.headers) {
                        val lk = k.lowercase()
                        if (lk != "content-encoding" &&
                            lk != "content-length" &&
                            !lk.contains("content-security-policy") &&
                            !lk.contains("x-webkit-csp")
                        ) {
                            headers[k] = v
                        }
                    }
                    headers["Content-Type"] = "text/html; charset=utf-8"
                    headers["Access-Control-Allow-Origin"] = "*"
                    return WebResourceResponse(
                        "text/html",
                        "utf-8",
                        200,
                        "OK",
                        headers,
                        ByteArrayInputStream(modified.toByteArray(Charsets.UTF_8))
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Embed intercept failed for $url", e)
            }
        }
        return null
    }

    private fun emptyNoContent(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        204,
        "No Content",
        mapOf("Access-Control-Allow-Origin" to "*"),
        ByteArrayInputStream(ByteArray(0))
    )

    private inner class OracleJsBridge {
        @android.webkit.JavascriptInterface
        fun onPlayerError(errorCode: Int) {
            if (!urlDispatched) {
                urlDispatched = true
                sendEvent(MSG_ERROR, Bundle().apply {
                    putInt("pid", Process.myPid())
                    putLong("requestId", activeRequestId)
                    putString("videoId", activeVideoId)
                    putInt("errorCode", errorCode)
                })
                scheduleAutoKill(POST_RESOLVE_KILL_DELAY_MS)
            }
        }

        @android.webkit.JavascriptInterface
        fun onDuration(durationSec: Float) {
            if (durationSec > 0f) {
                sendEvent(MSG_DURATION, Bundle().apply {
                    putInt("pid", Process.myPid())
                    putLong("requestId", activeRequestId)
                    putString("videoId", activeVideoId)
                    putFloat("durationSec", durationSec)
                })
            }
        }
    }

    private fun sendEvent(what: Int, data: Bundle) {
        val target = replyMessenger ?: return
        try {
            val msg = Message.obtain(null, what).apply { this.data = data }
            target.send(msg)
        } catch (_: Exception) {
        }
    }

    private fun scheduleAutoKill(delayMs: Long) {
        killRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            if (!urlDispatched && delayMs == RESOLVE_TIMEOUT_MS) {
                sendEvent(MSG_ERROR, Bundle().apply {
                    putInt("pid", Process.myPid())
                    putLong("requestId", activeRequestId)
                    putString("videoId", activeVideoId)
                    putInt("errorCode", 5)
                })
            }
            shutdownAndKillSelf()
        }
        killRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun destroyWebView() {
        try {
            webView?.apply {
                stopLoading()
                loadUrl("about:blank")
                removeAllViews()
                destroy()
            }
        } catch (_: Exception) {
        }
        webView = null
    }

    private fun shutdownAndKillSelf() {
        killRunnable?.let { mainHandler.removeCallbacks(it) }
        killRunnable = null
        mainHandler.post {
            destroyWebView()
            stopSelf()
            mainHandler.postDelayed({
                Process.killProcess(Process.myPid())
            }, 80)
        }
    }

    override fun onDestroy() {
        destroyWebView()
        super.onDestroy()
    }

    private fun buildHostHtml(): String = """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<style>html,body,#player,iframe{margin:0;padding:0;width:1px;height:1px;overflow:hidden;background:#000;border:0;}</style>
<script>
try {
    Object.defineProperty(document, 'hidden', { get: function(){ return false; }, configurable: true });
    Object.defineProperty(document, 'visibilityState', { get: function(){ return 'visible'; }, configurable: true });
} catch(e) {}
</script>
</head>
<body>
<div id="player"></div>
<script>
var params = new URLSearchParams(window.location.search);
var videoId = params.get('v') || '';
var tag = document.createElement('script');
tag.src = 'https://www.youtube.com/iframe_api';
tag.onerror = function() {
    if (window.OracleJsBridge) window.OracleJsBridge.onPlayerError(999);
};
document.head.appendChild(tag);

function onYouTubeIframeAPIReady() {
    new YT.Player('player', {
        height: '1',
        width: '1',
        videoId: videoId,
        playerVars: {
            autoplay: 1,
            controls: 0,
            disablekb: 1,
            fs: 0,
            modestbranding: 1,
            rel: 0,
            playsinline: 1,
            enablejsapi: 1,
            origin: 'https://appassets.androidplatform.net',
            widget_referrer: 'https://appassets.androidplatform.net'
        },
        events: {
            onReady: function(ev) {
                try { ev.target.mute(); } catch(e) {}
                try {
                    var d = ev.target.getDuration();
                    if (d > 0 && window.OracleJsBridge) window.OracleJsBridge.onDuration(d);
                } catch(e) {}
                try { ev.target.playVideo(); } catch(e) {}
            },
            onError: function(ev) {
                if (window.OracleJsBridge) window.OracleJsBridge.onPlayerError(ev.data || 5);
            }
        }
    });
}
</script>
</body>
</html>
""".trimIndent()

    companion object {
        private const val TAG = "StreamOracleService"
        private const val RESOLVE_TIMEOUT_MS = 16_000L
        private const val POST_RESOLVE_KILL_DELAY_MS = 250L

        const val ACTION_RESOLVE = "com.phantom.tube.oracle.RESOLVE"
        const val ACTION_KILL = "com.phantom.tube.oracle.KILL"

        const val EXTRA_MESSENGER = "messenger"
        const val EXTRA_REQUEST_ID = "request_id"
        const val EXTRA_VIDEO_ID = "video_id"

        const val MSG_RESOLVED = 1
        const val MSG_ERROR = 2
        const val MSG_DURATION = 3

        // Reporting video/* unsupported in MSE/decodingInfo instructs YouTube's official
        // IFrame player to fall back cleanly to progressive MP4 (itag=18) for VOD or HLS (.m3u8) for live.
        private const val DIRECT_MODE_JS = """
(function() {
    try {
        Object.defineProperty(document, 'hidden', { get: function(){ return false; }, configurable: true });
        Object.defineProperty(document, 'visibilityState', { get: function(){ return 'visible'; }, configurable: true });
    } catch(e) {}
    function muteAll() {
        try {
            var vids = document.querySelectorAll('video, audio');
            for (var i = 0; i < vids.length; i++) {
                vids[i].muted = true;
                vids[i].volume = 0;
            }
        } catch(e) {}
    }
    ['play','playing','loadeddata','canplay','volumechange'].forEach(function(ev) {
        document.addEventListener(ev, muteAll, true);
    });
    try {
        if (window.MediaSource && MediaSource.isTypeSupported) {
            var origSup = MediaSource.isTypeSupported.bind(MediaSource);
            MediaSource.isTypeSupported = function(mime) {
                var lm = (typeof mime === 'string') ? mime.toLowerCase() : '';
                if (lm.indexOf('video/') === 0) return false;
                return origSup(mime);
            };
        }
        if (navigator.mediaCapabilities && navigator.mediaCapabilities.decodingInfo) {
            var origDec = navigator.mediaCapabilities.decodingInfo.bind(navigator.mediaCapabilities);
            navigator.mediaCapabilities.decodingInfo = function(cfg) {
                if (cfg && cfg.video) {
                    return Promise.resolve({ supported: false, smooth: false, powerEfficient: false });
                }
                return origDec(cfg);
            };
        }
    } catch(e) {}
})();
"""
    }
}
