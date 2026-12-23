package com.phantom.tube.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.util.AttributeSet
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.phantom.tube.core.config.PhantomConfig
import com.phantom.tube.core.network.HttpCacheControl
import com.phantom.tube.core.network.HttpRequest
import com.phantom.tube.core.network.PhantomHttpClient

class PhantomBackgroundWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : WebView(context, attrs, defStyleAttr) {

    @Volatile
    var allowBackgroundExecution: Boolean = true

    private var isIdleSuspended: Boolean = false

    init {
        // Render directly to the hardware-accelerated window surface without allocating a duplicate offscreen FBO texture
        setLayerType(View.LAYER_TYPE_NONE, null)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            setRendererPriorityPolicy(RENDERER_PRIORITY_IMPORTANT, false)
        }
    }

    fun updateRendererPriority(important: Boolean, waivedWhenNotVisible: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val priority = if (important) RENDERER_PRIORITY_IMPORTANT else RENDERER_PRIORITY_BOUND
            setRendererPriorityPolicy(priority, waivedWhenNotVisible)
        }
    }

    fun suspendForIdleBackground() {
        allowBackgroundExecution = false
        if (isIdleSuspended) return
        isIdleSuspended = true
        updateRendererPriority(important = false, waivedWhenNotVisible = true)
        try {
            super.onWindowVisibilityChanged(View.GONE)
            super.onPause()
        } catch (_: Exception) {
        }
    }

    fun resumeFromIdleBackground() {
        if (!isIdleSuspended) return
        isIdleSuspended = false
        try {
            super.onWindowVisibilityChanged(View.VISIBLE)
            super.onResume()
            resumeTimers()
        } catch (_: Exception) {
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        // Keep WebContents visible while background playback session is allowed so Chromium does not
        // suspend WebMediaPlayer or MSE decoding on background pause/track transitions.
        if (visibility == View.VISIBLE || allowBackgroundExecution) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }

    override fun onPause() {
        if (allowBackgroundExecution) {
            resumeTimers()
        } else {
            super.onPause()
        }
    }
}

class PhantomPlayerController(context: Context) {
    private val appContext: Context = context.applicationContext
    private var webView: WebView? = null
    private var isReady = false
    private var pendingVideoId: String? = null
    private var pendingStartSeconds: Float = 0f
    private var isSurfaceCollapsed = false

    private var isRendererProtected: Boolean? = null

    fun attachWebView(view: WebView) {
        this.webView = view
        isRendererProtected = null
    }

    fun onRendererGone() {
        webView = null
        isReady = false
        isRendererProtected = null
    }

    fun setBackgroundExecutionAllowed(allowed: Boolean) {
        val target = webView as? PhantomBackgroundWebView ?: return
        target.allowBackgroundExecution = allowed
        if (allowed) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                target.resumeFromIdleBackground()
            } else {
                target.post { target.resumeFromIdleBackground() }
            }
        }
    }

    fun setIdleSuspended(suspended: Boolean) {
        val target = webView as? PhantomBackgroundWebView ?: return
        val applyAction = {
            if (suspended) {
                isRendererProtected = false
                target.suspendForIdleBackground()
                com.phantom.tube.core.util.PhantomMemoryOptimizer.trimNow(
                    context = appContext,
                    aggressiveGraphicsPurge = false
                )
            } else {
                target.resumeFromIdleBackground()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyAction()
        } else {
            target.post(applyAction)
        }
    }

    fun setBackgroundPriorityProtected(protected: Boolean) {
        if (isRendererProtected == protected) return
        isRendererProtected = protected
        val target = webView as? PhantomBackgroundWebView ?: return
        val applyPriority = {
            try {
                if (protected) {
                    target.resumeFromIdleBackground()
                    target.updateRendererPriority(important = true, waivedWhenNotVisible = false)
                } else {
                    target.updateRendererPriority(important = false, waivedWhenNotVisible = true)
                }
            } catch (_: Exception) {
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyPriority()
        } else {
            target.post(applyPriority)
        }
    }

    fun setBackgroundMode(backgrounded: Boolean, keepSponsorTick: Boolean) {
        PhantomRenderEngine.isBackgroundMode = backgrounded
        evaluateJs("if (window.setBackgroundMode) window.setBackgroundMode($backgrounded, $keepSponsorTick);")
    }

    fun onReady() {
        isReady = true
        val targetId = pendingVideoId
        if (targetId != null) {
            loadVideo(targetId, pendingStartSeconds)
            pendingVideoId = null
            pendingStartSeconds = 0f
        }
    }

    fun setPhysicalViewportCollapsed(collapsed: Boolean) {
        if (isSurfaceCollapsed == collapsed) return
        isSurfaceCollapsed = collapsed
        val target = webView ?: return
        target.post {
            try {
                val lp = target.layoutParams
                if (lp != null) {
                    val targetSize = if (collapsed) 1 else ViewGroup.LayoutParams.MATCH_PARENT
                    if (lp.width != targetSize || lp.height != targetSize) {
                        lp.width = targetSize
                        lp.height = targetSize
                        target.layoutParams = lp
                        target.requestLayout()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun loadVideo(videoId: String, startSeconds: Float = 0f) {
        setIdleSuspended(false)
        setBackgroundPriorityProtected(true)
        if (isReady && webView != null) {
            evaluateJs("window.loadVideo('${escapeJsArg(videoId)}', $startSeconds);")
        } else {
            pendingVideoId = videoId
            pendingStartSeconds = startSeconds
        }
    }

    fun play() {
        setIdleSuspended(false)
        setBackgroundPriorityProtected(true)
        evaluateJs("window.playVideo();")
    }

    fun pause() {
        evaluateJs("window.pauseVideo(false);")
    }

    fun pauseImmediate() {
        evaluateJs("window.pauseVideo(true);")
    }

    fun setFadeVolume(ratio: Float) {
        val clamped = ratio.coerceIn(0f, 1f)
        evaluateJs("if (window.setFadeVolume) window.setFadeVolume($clamped);")
    }

    fun seekTo(seconds: Float) {
        setIdleSuspended(false)
        evaluateJs("window.seekTo($seconds);")
    }

    fun setPlaybackRate(rate: Float) {
        evaluateJs("window.setPlaybackRate($rate);")
    }

    fun setLoop(loop: Boolean) {
        evaluateJs("window.setLoop($loop);")
    }

    fun setPlaybackQuality(quality: String) {
        evaluateJs("window.setPlaybackQuality('${escapeJsArg(quality)}');")
    }

    fun setCaptionsEnabled(enabled: Boolean, languageCode: String = "id") {
        evaluateJs("if (window.setCaptionsEnabled) window.setCaptionsEnabled($enabled, '${escapeJsArg(languageCode)}');")
    }

    fun setAudioOnly(enabled: Boolean) {
        setPhysicalViewportCollapsed(enabled)
        evaluateJs("if (window.setAudioOnly) window.setAudioOnly($enabled);")
    }

    fun setVideoSurfaceActive(active: Boolean, restoreQuality: String = "auto") {
        setPhysicalViewportCollapsed(!active)
        evaluateJs("if (window.setVideoSurfaceActive) window.setVideoSurfaceActive($active, '${escapeJsArg(restoreQuality)}');")
    }

    fun requestStoryboard() {
        evaluateJs("if (window.requestStoryboard) window.requestStoryboard();")
    }

    private fun escapeJsArg(value: String): String {
        val sb = StringBuilder(value.length + 4)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\'' -> sb.append("\\'")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '<' -> sb.append("\\u003C")
                '>' -> sb.append("\\u003E")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun evaluateJs(script: String) {
        val target = webView ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            target.evaluateJavascript(script, null)
        } else {
            target.post { target.evaluateJavascript(script, null) }
        }
    }

    fun release() {
        webView?.apply {
            try {
                (parent as? ViewGroup)?.removeView(this)
                stopLoading()
                clearHistory()
                clearCache(false)
                loadUrl("about:blank")
                removeAllViews()
                destroy()
            } catch (_: Exception) {
            }
        }
        webView = null
        isReady = false
        pendingVideoId = null
        isSurfaceCollapsed = false
        PhantomRenderEngine.isBackgroundMode = false
        com.phantom.tube.core.util.PhantomMemoryOptimizer.trimNow(
            context = appContext,
            aggressiveGraphicsPurge = true
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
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
            PhantomBackgroundWebView(ctx).apply {
                setBackgroundColor(Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )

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
                    setSupportZoom(false)
                    builtInZoomControls = false
                    displayZoomControls = false
                    setGeolocationEnabled(false)
                    setNeedInitialFocus(false)
                    textZoom = 100
                    layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
                    useWideViewPort = false
                    loadWithOverviewMode = false
                    setSupportMultipleWindows(false)

                    // Clean device WebView User-Agent while preserving native OS and Chromium versions
                    userAgentString = PhantomConfig.buildCleanWebViewUserAgent(userAgentString)
                }

                webChromeClient = WebChromeClient()

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        val uri = request.url ?: return true
                        val scheme = uri.scheme?.lowercase() ?: ""
                        if (uri.toString() == "about:blank") return false
                        if (scheme != "https") return true
                        val host = uri.host?.lowercase() ?: return true
                        val isAllowedHost = host == "appassets.androidplatform.net" ||
                            host == "youtube.com" ||
                            host.endsWith(".youtube.com") ||
                            host == "youtube-nocookie.com" ||
                            host.endsWith(".youtube-nocookie.com") ||
                            host == "youtu.be" ||
                            host.endsWith(".googlevideo.com") ||
                            host == "accounts.google.com" ||
                            host == "www.google.com"
                        return !isAllowedHost
                    }

                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        val cleanResp = PhantomRenderEngine.intercept(request)
                        if (cleanResp != null) return cleanResp

                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: android.webkit.RenderProcessGoneDetail?
                    ): Boolean {
                        android.util.Log.w(
                            "PhantomPlayerView",
                            "WebView renderer gone (didCrash=${detail?.didCrash()}, priority=${detail?.rendererPriorityAtExit()})"
                        )
                        controller.onRendererGone()
                        bridge.onErrorCallback(5)
                        return true
                    }
                }

                addJavascriptInterface(bridge, "PhantomBridge")
                controller.attachWebView(this)

                // Load with official HTTPS domain via in-memory virtual origin
                val startInt = startSeconds.toInt()
                val origin = PhantomConfig.getOrigin()
                loadUrl("$origin/engine/render?v=${Uri.encode(videoId)}&start=$startInt")
            }
        },
        update = { /* controller maintains internal state */ }
    )
}

object PhantomRenderEngine {
    private var customHttpClient: PhantomHttpClient? = null
    private val EMPTY_BYTES = ByteArray(0)
    private val NO_CONTENT_HEADERS = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Cache-Control" to "no-store"
    )

    fun init(client: PhantomHttpClient) {
        customHttpClient = client
    }

    private val defaultHttpClient by lazy {
        PhantomHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    private val httpClient: PhantomHttpClient
        get() = customHttpClient ?: defaultHttpClient

    private const val MAX_CSS_CACHE_ENTRIES = 8
    private val cssCache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    @Volatile
    var isBackgroundMode: Boolean = false

    fun clearCache() {
        cssCache.clear()
    }

    val CSS_RULES: String get() = PlayerWebAssets.getCssRules()


    fun intercept(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        val reqType = PhantomConfig.classifyRequestUrl(url, isBackgroundMode)
        if (reqType == 0) return null

        if (reqType == 4) {
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                204,
                "No Content",
                NO_CONTENT_HEADERS,
                java.io.ByteArrayInputStream(EMPTY_BYTES)
            )
        }

        if (request.method != "GET") return null

        if (reqType == 1) {
            val html = PlayerWebAssets.getHtml()
            val bytes = html.toByteArray(Charsets.UTF_8)
            val headers = mapOf(
                "Content-Type" to "text/html; charset=utf-8",
                "Access-Control-Allow-Origin" to "*",
                "Cache-Control" to "no-store, no-cache, must-revalidate"
            )
            return WebResourceResponse("text/html", "utf-8", 200, "OK", headers, java.io.ByteArrayInputStream(bytes))
        }

        val isEmbedHtml = (reqType == 2)
        val isPlayerCss = (reqType == 3)

        try {
            if (isPlayerCss) {
                val cached = cssCache[url]
                if (cached != null) {
                    val headers = mapOf(
                        "Content-Type" to "text/css; charset=utf-8",
                        "Access-Control-Allow-Origin" to "*"
                    )
                    return WebResourceResponse("text/css", "utf-8", 200, "OK", headers, java.io.ByteArrayInputStream(cached))
                }
            }

            val reqBuilder = HttpRequest.Builder()
                .url(url)
            if (isEmbedHtml) {
                reqBuilder.cacheControl(HttpCacheControl.FORCE_NETWORK)
            }
            for ((k, v) in request.requestHeaders) {
                // Strip Accept-Encoding and conditional cache headers so YouTube always returns 200 OK body
                val lower = k.lowercase()
                if (lower != "accept-encoding" &&
                    lower != "if-none-match" &&
                    lower != "if-modified-since" &&
                    lower != "cache-control" &&
                    lower != "pragma"
                ) {
                    reqBuilder.header(k, v)
                }
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null

                if (isPlayerCss) {
                    val rawCss = resp.body?.string() ?: ""
                    val modifiedCss = rawCss + "\n\n/* Phantom Clean Engine */\n" + CSS_RULES
                    val bytes = modifiedCss.toByteArray(Charsets.UTF_8)
                    if (cssCache.size >= MAX_CSS_CACHE_ENTRIES) {
                        cssCache.clear()
                    }
                    cssCache[url] = bytes
                    val headers = mapOf(
                        "Content-Type" to "text/css; charset=utf-8",
                        "Access-Control-Allow-Origin" to "*"
                    )
                    return WebResourceResponse("text/css", "utf-8", 200, "OK", headers, java.io.ByteArrayInputStream(bytes))
                }

                if (isEmbedHtml) {
                    val rawHtml = resp.body?.string() ?: ""
                    val styleNonceMatch = Regex("""<style[^>]*nonce=["']([^"']+)["']""").find(rawHtml)
                        ?: Regex("""nonce=["']([^"']+)["']""").find(rawHtml)
                    val styleNonce = styleNonceMatch?.groupValues?.get(1) ?: ""
                    val styleNonceAttr = if (styleNonce.isNotEmpty()) " nonce=\"$styleNonce\"" else ""

                    val scriptNonceMatch = Regex("""<script[^>]*nonce=["']([^"']+)["']""").find(rawHtml)
                        ?: Regex("""nonce=["']([^"']+)["']""").find(rawHtml)
                    val scriptNonce = scriptNonceMatch?.groupValues?.get(1) ?: ""
                    val scriptNonceAttr = if (scriptNonce.isNotEmpty()) " nonce=\"$scriptNonce\"" else ""

                    val styleToInject = "<style id=\"phantom-clean-engine\"$styleNonceAttr>$CSS_RULES</style>"
                    val scriptBody = PlayerWebAssets.getCleanEngineScript()
                    val scriptToInject = "<script id=\"phantom-clean-script\"$scriptNonceAttr>$scriptBody</script>"

                    val payload = styleToInject + scriptToInject
                    val headOpenMatch = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(rawHtml)
                    val modifiedHtml = when {
                        headOpenMatch != null ->
                            rawHtml.replaceRange(headOpenMatch.range, "${headOpenMatch.value}$payload")
                        rawHtml.contains("</head>") -> rawHtml.replace("</head>", "$payload</head>")
                        rawHtml.contains("<body") -> rawHtml.replace("<body", "$payload<body")
                        else -> payload + rawHtml
                    }

                    val bytes = modifiedHtml.toByteArray(Charsets.UTF_8)
                    val headers = mutableMapOf<String, String>()
                    for ((k, v) in resp.headers) {
                        val lower = k.lowercase()
                        // Strip CSP and encoding headers so injected styles and scripts run unhindered
                        if (lower != "content-encoding" &&
                            lower != "content-length" &&
                            !lower.contains("content-security-policy") &&
                            !lower.contains("x-content-security-policy") &&
                            !lower.contains("x-webkit-csp")
                        ) {
                            headers[k] = v
                        }
                    }
                    headers["Content-Type"] = "text/html; charset=utf-8"
                    headers["Access-Control-Allow-Origin"] = "*"
                    return WebResourceResponse("text/html", "utf-8", 200, "OK", headers, java.io.ByteArrayInputStream(bytes))
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("PhantomCleanEngine", "Intercept error for $url", e)
        }

        return null
    }
}
