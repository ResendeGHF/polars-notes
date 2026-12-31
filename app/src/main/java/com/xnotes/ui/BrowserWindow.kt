package com.xnotes.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xnotes.R
import com.xnotes.settings.Preferences
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.io.ByteArrayInputStream

/** One request to open the floating browser. Supplied by a BrowserAnchorItem or the Insert menu. */
data class BrowserRequest(
    val title: String = "Browser",
    val url: String = "",
    /** Inline local HTML; loaded offline into a sandboxed virtual origin. */
    val html: String? = null,
    /** Distinguishes repeated requests for the same URL so an open window still reloads it. */
    val requestId: Long = System.nanoTime(),
)

private const val BROWSER_LOCAL_HOST = "xnotes-browser.local"
private val BROWSER_SEARCHES = mapOf(
    "ddg" to "https://duckduckgo.com/?q=",
    "google" to "https://www.google.com/search?q=",
    "bing" to "https://www.bing.com/search?q=",
    "brave" to "https://search.brave.com/search?q=",
)

internal fun browserInputToUrl(input: String, prefs: Preferences): String {
    val raw = input.trim()
    if (raw.isEmpty()) return prefs.browserHomepage
    if (raw.startsWith("https://", true) || raw.startsWith("http://", true)) return raw
    if (raw.equals("about:blank", true)) return "about:blank"
    if (raw.contains(' ') || (!raw.contains('.') && !raw.contains(':'))) {
        val engine = BROWSER_SEARCHES[prefs.browserSearchEngine] ?: BROWSER_SEARCHES.getValue("ddg")
        val query = java.net.URLEncoder.encode(raw, Charsets.UTF_8.name()).replace("+", "%20")
        return engine + query
    }
    return "https://$raw"
}

/** Only secure web, plain HTTP when explicitly allowed, or the empty blank page may load. */
internal fun isAllowedBrowserUrl(url: String, prefs: Preferences): Boolean {
    val raw = url.trim()
    if (raw.equals("about:blank", ignoreCase = true) && !raw.contains('/')) {
        return java.net.URI(raw).scheme.equals("about", ignoreCase = true)
    }
    val uri = runCatching { java.net.URI(raw) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host ?: uri.authority?.substringAfterLast('@')?.substringBefore(':') ?: return false
    if (host.isBlank()) return false
    return when (scheme) {
        "https" -> true
        "http" -> !prefs.browserHttpsOnly
        else -> false
    }
}

private fun isAllowedSubresource(url: String, prefs: Preferences, offlineHtml: Boolean): Boolean {
    val raw = url.trim()
    val scheme = raw.substringBefore(':', "").lowercase()
    if (scheme == "data" || scheme == "blob") return true
    if (offlineHtml) return false
    return isAllowedBrowserUrl(raw, prefs)
}

/**
 * Minimal floating browser over the canvas. It owns a single hardened system WebView (no JS bridge,
 * no file/content access, safe browsing, isolated cookies, mixed content blocked) created only while
 * this composable is open, collapsed, or backgrounded, and destroyed the moment it leaves.
 *
 * It is deliberately built on Android's sandboxed, OS-updated WebView/Chromium: embedding
 * Firefox/IronFox GeckoView would add a huge native engine that cannot be fetched or built in this
 * offline app and would dwarf the core APK.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun BrowserWindow(editor: Editor, modifier: Modifier = Modifier) {
    val request = editor.browserRequest ?: return
    val prefs = editor.preferences
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var xFraction by remember(editor) { mutableFloatStateOf(0.06f) }
    var yFraction by remember(editor) { mutableFloatStateOf(0.08f) }
    var widthFraction by remember(editor) { mutableFloatStateOf(0.88f) }
    var heightFraction by remember(editor) { mutableFloatStateOf(0.78f) }
    var minimized by remember(editor) { mutableStateOf(false) }
    var lifecycleActive by remember(editor) { mutableStateOf(true) }
    val initialUrl = request.url.ifBlank { if (request.html == null) prefs.browserHomepage else "" }
    var address by remember(request) { mutableStateOf(initialUrl) }
    var pageTitle by remember(request) { mutableStateOf(request.title) }
    var currentUrl by remember(request) { mutableStateOf(initialUrl) }
    var loading by remember(request) { mutableStateOf(request.html == null) }
    var progress by remember(request) { mutableIntStateOf(0) }
    var canBack by remember(request) { mutableStateOf(false) }
    var canForward by remember(request) { mutableStateOf(false) }
    var blocked by remember(request) { mutableStateOf(false) }
    var failed by remember(request) { mutableStateOf(false) }
    val webRef = remember { arrayOfNulls<WebView>(1) }
    val lastNav = remember { arrayOfNulls<String>(1) }
    val offlineHtml = request.html != null
    val prefsNow by rememberUpdatedState(prefs)
    val offlineNow by rememberUpdatedState(offlineHtml)

    fun destroyWeb() {
        webRef[0]?.let { wv ->
            runCatching { wv.stopLoading() }
            runCatching { wv.loadUrl("about:blank") }
            runCatching { (wv.parent as? android.view.ViewGroup)?.removeView(wv) }
            runCatching { wv.destroy() }
        }
        webRef[0] = null
        if (prefs.browserPrivateMode) {
            runCatching { CookieManager.getInstance().removeAllCookies(null) }
            runCatching { CookieManager.getInstance().flush() }
        }
    }
    fun syncNav() {
        val wv = webRef[0] ?: return
        canBack = wv.canGoBack()
        canForward = wv.canGoForward()
        val live = wv.url?.takeIf { it != "about:blank" && !it.startsWith("data:") }
        if (live != null) currentUrl = live
    }
    fun loadTarget(wv: WebView, target: String) {
        if (!isAllowedBrowserUrl(target, prefs)) {
            blocked = true
            return
        }
        blocked = false
        failed = false
        lastNav[0] = target
        wv.loadUrl(target)
    }
    fun loadAddress() {
        val target = browserInputToUrl(address, prefs)
        if (!isAllowedBrowserUrl(target, prefs)) {
            blocked = true
            return
        }
        loadTarget(webRef[0] ?: return, target)
    }
    fun loadRequest(wv: WebView) {
        if (request.html != null) {
            loading = true
            blocked = false
            failed = false
            val doc = if (request.html.contains("<html", ignoreCase = true)) {
                request.html
            } else {
                "<!doctype html><html><head><meta charset=\"utf-8\">" +
                    "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head><body>" +
                    request.html + "</body></html>"
            }
            wv.loadDataWithBaseURL("https://$BROWSER_LOCAL_HOST/", doc, "text/html", "utf-8", null)
        } else {
            val target = currentUrl.ifBlank { request.url.ifBlank { prefs.browserHomepage } }
            loading = true
            blocked = false
            failed = false
            loadTarget(wv, target)
        }
    }

    // Destroy the WebView while collapsed or backgrounded so no engine memory or timers remain.
    DisposableEffect(lifecycle, minimized, lifecycleActive) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (webRef[0] != null) destroyWeb()
                    lifecycleActive = false
                }
                Lifecycle.Event.ON_START -> {
                    if (!lifecycleActive) lifecycleActive = true
                }
                else -> Unit
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        if (minimized || !lifecycleActive) destroyWeb()
        onDispose {
            lifecycle.lifecycle.removeObserver(observer)
            if (minimized || !lifecycleActive) destroyWeb()
        }
    }

    // A new request reuses the open window: navigate the existing WebView once, or let it be
    // loaded fresh when the window is restored from collapsed/background.
    LaunchedEffect(request) {
        if (minimized || !lifecycleActive) return@LaunchedEffect
        webRef[0]?.let { loadRequest(it) }
    }

    DisposableEffect(Unit) {
        onDispose {
            destroyWeb()
            editor.closeBrowser()
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().padding(LocalToolbarCover.current).padding(4.dp)) {
        val margin = 4.dp
        val availW = (maxWidth - margin * 2).coerceAtLeast(240.dp)
        val availH = (maxHeight - margin * 2).coerceAtLeast(220.dp)
        val minW = minOf(320.dp, availW)
        val minH = minOf(280.dp, availH)
        val width = (availW * widthFraction).coerceIn(minW, availW)
        val height = if (minimized) 48.dp else (availH * heightFraction).coerceIn(minH, availH)
        val left = margin + (availW - width).coerceAtLeast(0.dp) * xFraction
        val top = margin + (availH - height).coerceAtLeast(0.dp) * yFraction
        val availWPx = with(density) { availW.toPx() }.coerceAtLeast(1f)
        val availHPx = with(density) { availH.toPx() }.coerceAtLeast(1f)
        val widthNow by rememberUpdatedState(with(density) { width.toPx() })
        val heightNow by rememberUpdatedState(with(density) { height.toPx() })
        val xNow by rememberUpdatedState(xFraction)
        val yNow by rememberUpdatedState(yFraction)
        val wNow by rememberUpdatedState(widthFraction)
        val hNow by rememberUpdatedState(heightFraction)
        val moveMod = Modifier.pointerInput(availWPx, availHPx) {
            var sx = 0f
            var sy = 0f
            detectDragGestures(onDragStart = { sx = xNow; sy = yNow }, onDrag = { change, drag ->
                change.consume()
                val tx = (availWPx - widthNow).coerceAtLeast(0f)
                val ty = (availHPx - heightNow).coerceAtLeast(0f)
                if (tx > 0.5f) sx = (sx + drag.x / tx).coerceIn(0f, 1f)
                if (ty > 0.5f) sy = (sy + drag.y / ty).coerceIn(0f, 1f)
                xFraction = sx
                yFraction = sy
            })
        }
        val resizeMod = Modifier.pointerInput(availWPx, availHPx) {
            var sw = 0f
            var sh = 0f
            detectDragGestures(onDragStart = { sw = availWPx * wNow; sh = availHPx * hNow }, onDrag = { change, drag ->
                change.consume()
                val minWPx = with(density) { minW.toPx() }
                val minHPx = with(density) { minH.toPx() }
                sw = (sw + drag.x).coerceIn(minWPx, availWPx)
                sh = (sh + drag.y).coerceIn(minHPx, availHPx)
                widthFraction = (sw / availWPx).coerceIn(0.25f, 1f)
                heightFraction = (sh / availHPx).coerceIn(0.25f, 1f)
            })
        }
        val shape = RoundedCornerShape(14.dp)
        Box(
            Modifier.offset(left, top).size(width, height).clip(shape)
                .background(palette.menuBg.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .keepsTouches(),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().height(46.dp).background(palette.panel.toComposeColor()).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.weight(1f).height(46.dp).then(moveMod),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(palette.accent.toComposeColor()),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(XnotesIcons.globe, null, tint = palette.onAccent.toComposeColor(), modifier = Modifier.size(15.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                pageTitle.ifBlank { request.title },
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(if (request.html != null) R.string.browser_offline else R.string.browser_secure),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 9.5.sp,
                                maxLines = 1,
                            )
                        }
                    }
                    BrowserHeaderIcon(
                        if (minimized) XnotesIcons.chevronDown else XnotesIcons.minus,
                        stringResource(if (minimized) R.string.lean_restore else R.string.lean_minimize),
                        palette.textDim,
                    ) { minimized = !minimized }
                    BrowserHeaderIcon(XnotesIcons.close, stringResource(R.string.close), palette.text) { editor.closeBrowser() }
                }
                if (!minimized) {
                    Row(
                        Modifier.fillMaxWidth().height(40.dp).background(palette.menuBg.toComposeColor()).padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        BrowserHeaderIcon(
                            XnotesIcons.prev,
                            stringResource(R.string.browser_back),
                            if (canBack) palette.text else palette.disabled,
                        ) {
                            if (webRef[0]?.canGoBack() == true) {
                                webRef[0]?.goBack()
                                syncNav()
                            }
                        }
                        BrowserHeaderIcon(
                            XnotesIcons.next,
                            stringResource(R.string.browser_forward),
                            if (canForward) palette.text else palette.disabled,
                        ) {
                            if (webRef[0]?.canGoForward() == true) {
                                webRef[0]?.goForward()
                                syncNav()
                            }
                        }
                        BrowserHeaderIcon(XnotesIcons.restore, stringResource(R.string.browser_reload), palette.textDim) {
                            val wv = webRef[0] ?: return@BrowserHeaderIcon
                            if (request.html != null) loadRequest(wv) else {
                                wv.reload()
                            }
                        }
                        BrowserHeaderIcon(XnotesIcons.home, stringResource(R.string.browser_home), palette.textDim) {
                            address = prefs.browserHomepage
                            if (request.html == null) loadTarget(webRef[0] ?: return@BrowserHeaderIcon, prefs.browserHomepage)
                        }
                        Box(
                            Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(8.dp))
                                .background(palette.surface.toComposeColor())
                                .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                value = address,
                                onValueChange = { address = it.take(2048) },
                                singleLine = true,
                                textStyle = TextStyle(color = palette.text.toComposeColor(), fontSize = 12.5.sp),
                                cursorBrush = SolidColor(palette.accent.toComposeColor()),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        BrowserHeaderIcon(XnotesIcons.next, stringResource(R.string.browser_go), palette.accent) { loadAddress() }
                    }
                    if (loading) {
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = palette.accent.toComposeColor(),
                        )
                    }
                    if (blocked || failed) {
                        Text(
                            stringResource(if (blocked) R.string.browser_blocked else R.string.browser_load_failed),
                            color = palette.danger.toComposeColor(),
                            fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth().background(palette.menuBg.toComposeColor()).padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (lifecycleActive) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    hardenedBrowserWebView(ctx, prefs, offlineHtml = offlineHtml).apply {
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                                if (!title.isNullOrBlank()) pageTitle = title
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                                loading = true
                                                blocked = false
                                                failed = false
                                                if (!url.isNullOrBlank() && url != "about:blank" && !url.startsWith("data:")) {
                                                    currentUrl = url
                                                    address = url
                                                }
                                                syncNav()
                                            }
                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                loading = false
                                                if (!url.isNullOrBlank() && url != "about:blank" && !url.startsWith("data:")) {
                                                    currentUrl = url
                                                    if (address.isBlank() || address == request.url) address = url
                                                }
                                                syncNav()
                                            }
                                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && request?.isForMainFrame == true) {
                                                    failed = true
                                                    loading = false
                                                }
                                            }
                                            @Deprecated("Deprecated in Java")
                                            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                                                    failed = true
                                                    loading = false
                                                }
                                            }
                                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                                val u = request?.url?.toString() ?: return true
                                                if (!isAllowedBrowserUrl(u, prefsNow)) {
                                                    blocked = true
                                                    return true
                                                }
                                                blocked = false
                                                return false
                                            }
                                            @Deprecated("Deprecated in Java")
                                            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                                                val u = url ?: return true
                                                if (!isAllowedBrowserUrl(u, prefsNow)) {
                                                    blocked = true
                                                    return true
                                                }
                                                blocked = false
                                                return false
                                            }
                                            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                                val url = request?.url?.toString() ?: return blockedBrowserResponse()
                                                return if (isAllowedSubresource(url, prefsNow, offlineHtml = offlineNow)) null else blockedBrowserResponse()
                                            }
                                        }
                                        webRef[0] = this
                                        loadRequest(this)
                                    }
                                },
                                update = { wv ->
                                    wv.settings.javaScriptEnabled = prefs.browserJavaScript
                                    wv.settings.safeBrowsingEnabled = prefs.browserSafeBrowsing
                                    wv.settings.cacheMode = if (prefs.browserPrivateMode) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                                    wv.settings.blockNetworkLoads = offlineHtml
                                    CookieManager.getInstance().setAcceptCookie(!prefs.browserPrivateMode)
                                    CookieManager.getInstance().setAcceptThirdPartyCookies(wv, prefs.browserThirdPartyCookies && !prefs.browserPrivateMode)
                                },
                            )
                        }
                        Box(
                            Modifier.align(Alignment.BottomEnd).size(34.dp).then(resizeMod),
                            contentAlignment = Alignment.BottomEnd,
                        ) {
                            Icon(
                                XnotesIcons.grip,
                                stringResource(R.string.browser_resize),
                                tint = palette.textDim.toComposeColor(),
                                modifier = Modifier.padding(5.dp).size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserHeaderIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, tint: com.xnotes.core.model.Rgba, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = tint.toComposeColor(), modifier = Modifier.size(16.dp))
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun hardenedBrowserWebView(ctx: Context, prefs: Preferences, offlineHtml: Boolean): WebView = WebView(ctx).apply {
    setBackgroundColor(android.graphics.Color.WHITE)
    settings.apply {
        javaScriptEnabled = prefs.browserJavaScript
        domStorageEnabled = !prefs.browserPrivateMode
        databaseEnabled = false
        allowFileAccess = false
        allowContentAccess = false
        @Suppress("DEPRECATION")
        allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        allowUniversalAccessFromFileURLs = false
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        mediaPlaybackRequiresUserGesture = true
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        safeBrowsingEnabled = prefs.browserSafeBrowsing
        setGeolocationEnabled(false)
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        loadWithOverviewMode = true
        useWideViewPort = true
        textZoom = 100
        cacheMode = if (prefs.browserPrivateMode) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        // Inline HTML is completely offline: no network stack at all, only inline/data assets.
        if (offlineHtml) blockNetworkLoads = true
    }
    CookieManager.getInstance().setAcceptCookie(!prefs.browserPrivateMode)
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, prefs.browserThirdPartyCookies && !prefs.browserPrivateMode)
    setOnLongClickListener { true }
    isHorizontalScrollBarEnabled = false
    overScrollMode = android.view.View.OVER_SCROLL_IF_CONTENT_SCROLLS
}

private fun blockedBrowserResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(ByteArray(0)))
