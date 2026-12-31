package com.xnotes.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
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
import androidx.compose.runtime.key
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
import com.xnotes.core.model.BrowserAnchorItem
import com.xnotes.settings.Preferences
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.io.ByteArrayInputStream
import kotlin.math.roundToInt

/** One request to open the floating browser. Supplied by a BrowserAnchorItem or the Insert menu. */
data class BrowserRequest(
    val title: String = "Browser",
    val url: String = "",
    /** Inline local HTML; loaded offline into a sandboxed virtual origin. */
    val html: String? = null,
    /** Optional background colour applied to inline HTML. */
    val htmlColor: com.xnotes.core.model.Rgba? = null,
    /** Per-item network permission; effective only when Browser preferences allow internet too. */
    val allowNetwork: Boolean = true,
    /** Per-item history/cookie persistence permission; effective only when global private mode is off. */
    val allowStorage: Boolean = false,
    /** The note-local browser icon that owns this sandboxed session, or null for an ephemeral tab. */
    val anchor: BrowserAnchorItem? = null,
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

private fun isAllowedSubresource(url: String, prefs: Preferences, networkAllowed: Boolean): Boolean {
    val raw = url.trim()
    val scheme = raw.substringBefore(':', "").lowercase()
    if (scheme == "data" || scheme == "blob") return true
    if (!networkAllowed) return false
    return isAllowedBrowserUrl(raw, prefs)
}

/** Per-session runtime: preserved across minimize/background because it holds only in-memory state. */
private class BrowserRuntime(
    val request: BrowserRequest,
    val initialUrl: String,
    restored: BrowserSessionData,
) {
    var address by mutableStateOf(restored.currentUrl.ifBlank { initialUrl })
    var pageTitle by mutableStateOf(restored.title.ifBlank { request.title })
    var currentUrl by mutableStateOf(restored.currentUrl.ifBlank { initialUrl })
    var loading by mutableStateOf(restored.currentUrl.isBlank() && request.html == null)
    var progress by mutableIntStateOf(0)
    var history by mutableStateOf(restored.history)
    var historyIndex by mutableIntStateOf(if (restored.history.isEmpty()) -1 else restored.historyIndex.coerceIn(0, restored.history.lastIndex))
    var blocked by mutableStateOf(false)
    var offlineBlocked by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var cookies: Map<String, String> = restored.cookies
    var zoomPercent by mutableIntStateOf(100)
    var baseScale: Float = 0f
    var web: WebView? = null
    /** True once this session's snapshot was saved and its native stores cleared. */
    var tornDown: Boolean = false
}

/**
 * Only one browser sandbox may be live process-wide at a time; opening another session evicts and
 * clears the previous one synchronously so cookie jars/data never overlap across panes or notes.
 */
private object BrowserSessionArbiter {
    private var active: Any? = null
    private var evict: (() -> Unit)? = null

    fun claim(key: Any, onEvict: () -> Unit) {
        if (active != null && active !== key) {
            val old = evict
            active = null
            evict = null
            runCatching { old?.invoke() }
        }
        active = key
        evict = onEvict
    }

    fun release(key: Any) {
        if (active === key) {
            active = null
            evict = null
        }
    }
}

private fun applyHtmlBackground(html: String, color: com.xnotes.core.model.Rgba?): String {
    if (color == null) return html
    val css = "<style>html,body{background-color:${com.xnotes.core.model.Rgba.toHex(color)} !important;}</style>"
    val head = Regex("(?i)<head[^>]*>").find(html)
    if (head != null) {
        val end = head.range.last + 1
        return html.substring(0, end) + css + html.substring(end)
    }
    return css + html
}

private fun recordUrl(rt: BrowserRuntime, url: String) {
    val clean = url.trim()
    if (!BrowserPolicy.isWebUrl(clean)) return
    val (history, index) = BrowserPolicy.recordVisit(rt.history, rt.historyIndex, clean)
    if (history !== rt.history || index != rt.historyIndex) {
        rt.history = history
        rt.historyIndex = index
    }
}

private fun collectCookies(web: WebView?, history: List<String>, currentUrl: String): Map<String, String> {
    if (web == null) return emptyMap()
    val cm = CookieManager.getInstance()
    val urls = LinkedHashSet<String>()
    if (BrowserPolicy.isWebUrl(currentUrl)) urls.add(currentUrl)
    for (u in history.asReversed()) if (BrowserPolicy.isWebUrl(u)) urls.add(u)
    val out = LinkedHashMap<String, String>()
    var total = 0
    for (u in urls) {
        if (out.size >= BrowserPolicy.MAX_HISTORY) break
        val cookie = runCatching { cm.getCookie(u) }.getOrNull()?.trim().orEmpty()
        if (cookie.isEmpty()) continue
        if (total + cookie.length > BrowserPolicy.MAX_COOKIE_CHARS) continue
        out[u] = cookie
        total += cookie.length
    }
    return out
}

private fun restoreCookies(cm: CookieManager, cookies: Map<String, String>) {
    for ((url, cookieString) in cookies) {
        val secure = url.trim().lowercase().startsWith("https://")
        for (token in cookieString.split(';')) {
            val pair = token.trim()
            if (!pair.contains('=')) continue
            val header = pair + "; path=/" + (if (secure) "; Secure" else "") + "; HttpOnly"
            runCatching { cm.setCookie(url, header) }
        }
    }
}

/** Wipe every native browser data store so nothing is collected or retained between sessions. */
private fun clearBrowserWebData(context: Context) {
    runCatching {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(false)
        cm.removeAllCookies(null)
        cm.flush()
    }
    runCatching { WebStorage.getInstance().deleteAllData() }
    runCatching {
        val db = WebViewDatabase.getInstance(context)
        db.clearFormData()
        db.clearHttpAuthUsernamePassword()
        db.clearUsernamePassword()
    }
}

/**
 * Floating browser over the canvas, built on the OS-updated sandboxed system WebView/Chromium.
 *
 * Security model: browser preferences are a global read-only policy inherited by every session.
 * Internet requires both the global Offline-only switch off and the item's own allowNetwork flag;
 * history/cookies persist only when the item allows storage (and global private mode is off) and
 * live solely inside the note's browser icon. By default everything is ephemeral: no DOM storage,
 * no disk cache, cookies rejected, and every native store is cleared when the WebView is destroyed.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun BrowserWindow(editor: Editor, modifier: Modifier = Modifier) {
    val request = editor.browserRequest ?: return
    editor.prefsVersion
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
    val prefsState = rememberUpdatedState(prefs)

    val networkAllowed = BrowserPolicy.networkAllowed(prefs, request.allowNetwork)
    val storageAllowed = BrowserPolicy.storageAllowed(prefs, request.allowStorage)
    val initialUrl = request.url.ifBlank { if (request.html == null) prefs.browserHomepage else "" }
    val restored = remember(request.requestId) {
        val anchor = request.anchor
        if (storageAllowed && anchor != null) {
            BrowserPolicy.decodeSession(anchor.sessionJson) ?: BrowserSessionData()
        } else BrowserSessionData()
    }
    val rt = remember(request.requestId) { BrowserRuntime(request, initialUrl, restored) }
    val activeRtRef = remember { arrayOfNulls<BrowserRuntime>(1) }
    var generation by remember(request.requestId) { mutableIntStateOf(0) }

    fun teardownRuntime(target: BrowserRuntime) {
        if (target.tornDown && target.web == null) return
        val p = prefsState.value
        val anchor = target.request.anchor
        val storage = BrowserPolicy.storageAllowed(p, target.request.allowStorage)
        if (anchor != null) {
            if (storage) {
                val cookies = if (target.web != null) collectCookies(target.web, target.history, target.currentUrl) else target.cookies
                target.cookies = cookies
                val data = BrowserSessionData(
                    currentUrl = target.currentUrl,
                    title = target.pageTitle,
                    history = target.history,
                    historyIndex = target.historyIndex,
                    cookies = cookies,
                    anchorAllowNetwork = anchor.allowNetwork,
                    anchorAllowStorage = anchor.allowStorage,
                )
                editor.updateBrowserSession(anchor, BrowserPolicy.encodeSession(data))
            } else {
                target.cookies = emptyMap()
                if (anchor.sessionJson.isNotEmpty()) editor.updateBrowserSession(anchor, "")
            }
        } else {
            target.cookies = emptyMap()
        }
        target.web?.let { wv ->
            runCatching { wv.stopLoading() }
            runCatching { wv.clearCache(true) }
            runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
            runCatching { wv.destroy() }
        }
        target.web = null
        target.tornDown = true
        clearBrowserWebData(context)
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> lifecycleActive = false
                Lifecycle.Event.ON_START -> lifecycleActive = true
                else -> Unit
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(rt, minimized, lifecycleActive) {
        val prev = activeRtRef[0]
        if (prev != null && prev !== rt) {
            teardownRuntime(prev)
            // Reopening the same icon while its window is open keeps that icon's latest sandbox state.
            if (prev.request.anchor != null && prev.request.anchor === rt.request.anchor) {
                rt.address = prev.address
                rt.pageTitle = prev.pageTitle
                rt.currentUrl = prev.currentUrl
                rt.history = prev.history
                rt.historyIndex = prev.historyIndex
                rt.cookies = prev.cookies
            }
        }
        activeRtRef[0] = rt
        if (minimized || !lifecycleActive) {
            teardownRuntime(rt)
            BrowserSessionArbiter.release(rt)
            generation = 0
        } else {
            if (prev != null && prev !== rt) BrowserSessionArbiter.release(prev)
            BrowserSessionArbiter.claim(rt) {
                teardownRuntime(rt)
                editor.closeBrowser()
            }
            if (rt.web == null) {
                // A restored WebView must start from a clean native cookie store; teardown marked
                // the previous one torn down, so allow creating a fresh sandbox.
                rt.tornDown = false
                generation++
            }
        }
    }
    LaunchedEffect(request.requestId) {
        val anchor = request.anchor ?: return@LaunchedEffect
        if (!BrowserPolicy.storageAllowed(prefsState.value, request.allowStorage) && anchor.sessionJson.isNotEmpty()) {
            editor.updateBrowserSession(anchor, "")
        }
    }
    LaunchedEffect(networkAllowed, storageAllowed) {
        // Live policy updates: existing session keeps its page but future navigation/cookies obey new prefs.
        rt.web?.let { wv ->
            runCatching { wv.settings.blockNetworkLoads = !networkAllowed }
            runCatching { CookieManager.getInstance().setAcceptCookie(storageAllowed) }
            runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(wv, prefsState.value.browserThirdPartyCookies && storageAllowed) }
            runCatching { wv.settings.javaScriptEnabled = prefsState.value.browserJavaScript }
            runCatching { wv.settings.safeBrowsingEnabled = prefsState.value.browserSafeBrowsing }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val active = activeRtRef[0]
            if (active != null) {
                teardownRuntime(active)
                BrowserSessionArbiter.release(active)
                activeRtRef[0] = null
            }
            editor.closeBrowser()
        }
    }

    fun urlAllowed(target: String): Boolean {
        val p = prefsState.value
        if (!BrowserPolicy.networkAllowed(p, request.allowNetwork) && !target.equals("about:blank", true)) return false
        return isAllowedBrowserUrl(target, p)
    }

    fun loadTarget(target: String) {
        val clean = target.trim()
        if (!BrowserPolicy.networkAllowed(prefsState.value, request.allowNetwork) && !clean.equals("about:blank", true)) {
            rt.offlineBlocked = true
            rt.blocked = false
            rt.loading = false
            return
        }
        if (!isAllowedBrowserUrl(clean, prefsState.value)) {
            rt.offlineBlocked = false
            rt.blocked = true
            rt.loading = false
            return
        }
        rt.offlineBlocked = false
        rt.blocked = false
        rt.failed = false
        rt.loading = true
        if (BrowserPolicy.isWebUrl(clean)) {
            rt.currentUrl = clean
            rt.address = clean
            recordUrl(rt, clean)
        }
        rt.web?.loadUrl(clean)
    }

    fun loadAddress() {
        val target = browserInputToUrl(rt.address, prefsState.value)
        loadTarget(target)
    }

    fun loadRequest(wv: WebView) {
        val p = prefsState.value
        val inline = request.html
        val restoredWeb = BrowserPolicy.isWebUrl(rt.currentUrl) &&
            BrowserPolicy.networkAllowed(p, request.allowNetwork)
        if (inline != null && !restoredWeb) {
            rt.loading = true
            rt.blocked = false
            rt.offlineBlocked = false
            rt.failed = false
            val doc = if (inline.contains("<html", ignoreCase = true)) {
                inline
            } else {
                "<!doctype html><html><head><meta charset=\"utf-8\">" +
                    "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head><body>" +
                    inline + "</body></html>"
            }
            wv.loadDataWithBaseURL("https://$BROWSER_LOCAL_HOST/", applyHtmlBackground(doc, request.htmlColor), "text/html", "utf-8", null)
            return
        }
        val target = rt.currentUrl.ifBlank { initialUrl.ifBlank { p.browserHomepage } }
        if (!BrowserPolicy.networkAllowed(p, request.allowNetwork) && !target.equals("about:blank", true)) {
            rt.offlineBlocked = true
            rt.loading = false
            return
        }
        if (!isAllowedBrowserUrl(target, p)) {
            rt.blocked = true
            rt.loading = false
            return
        }
        rt.loading = true
        rt.blocked = false
        rt.offlineBlocked = false
        rt.failed = false
        if (BrowserPolicy.isWebUrl(target)) {
            rt.currentUrl = target
            recordUrl(rt, target)
        }
        wv.loadUrl(target)
    }

    val canBack = rt.historyIndex > 0
    val canForward = rt.historyIndex >= 0 && rt.historyIndex < rt.history.lastIndex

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
                                rt.pageTitle.ifBlank { request.title },
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(if (!networkAllowed) R.string.browser_offline else R.string.browser_secure) +
                                    " · ${rt.zoomPercent}%",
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
                            val idx = rt.historyIndex
                            if (idx > 0) {
                                val next = idx - 1
                                val target = rt.history[next]
                                rt.historyIndex = next
                                rt.address = target
                                rt.currentUrl = target
                                rt.blocked = false
                                rt.offlineBlocked = false
                                rt.failed = false
                                rt.loading = true
                                rt.web?.loadUrl(target)
                            }
                        }
                        BrowserHeaderIcon(
                            XnotesIcons.next,
                            stringResource(R.string.browser_forward),
                            if (canForward) palette.text else palette.disabled,
                        ) {
                            val idx = rt.historyIndex
                            if (idx >= 0 && idx < rt.history.lastIndex) {
                                val next = idx + 1
                                val target = rt.history[next]
                                rt.historyIndex = next
                                rt.address = target
                                rt.currentUrl = target
                                rt.blocked = false
                                rt.offlineBlocked = false
                                rt.failed = false
                                rt.loading = true
                                rt.web?.loadUrl(target)
                            }
                        }
                        BrowserHeaderIcon(XnotesIcons.restore, stringResource(R.string.browser_reload), palette.textDim) {
                            val wv = rt.web ?: return@BrowserHeaderIcon
                            if (request.html != null && !BrowserPolicy.isWebUrl(rt.currentUrl)) loadRequest(wv) else wv.reload()
                        }
                        BrowserHeaderIcon(XnotesIcons.home, stringResource(R.string.browser_home), palette.textDim) {
                            rt.address = prefsState.value.browserHomepage
                            if (request.html == null || BrowserPolicy.isWebUrl(rt.currentUrl)) {
                                loadTarget(prefsState.value.browserHomepage)
                            }
                        }
                        BrowserHeaderIcon(XnotesIcons.zoomOut, stringResource(R.string.browser_zoom_out), palette.textDim) {
                            rt.web?.zoomOut()
                        }
                        BrowserHeaderIcon(XnotesIcons.zoomIn, stringResource(R.string.browser_zoom_in), palette.textDim) {
                            rt.web?.zoomIn()
                        }
                        Box(
                            Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(8.dp))
                                .background(palette.surface.toComposeColor())
                                .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                value = rt.address,
                                onValueChange = { rt.address = it.take(2048) },
                                singleLine = true,
                                textStyle = TextStyle(color = palette.text.toComposeColor(), fontSize = 12.5.sp),
                                cursorBrush = SolidColor(palette.accent.toComposeColor()),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        BrowserHeaderIcon(XnotesIcons.next, stringResource(R.string.browser_go), palette.accent) { loadAddress() }
                    }
                    if (rt.loading) {
                        LinearProgressIndicator(
                            progress = { rt.progress.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = palette.accent.toComposeColor(),
                        )
                    }
                    if (rt.offlineBlocked || rt.blocked || rt.failed) {
                        Text(
                            stringResource(
                                when {
                                    rt.offlineBlocked -> R.string.browser_internet_disabled
                                    rt.blocked -> R.string.browser_blocked
                                    else -> R.string.browser_load_failed
                                },
                            ),
                            color = palette.danger.toComposeColor(),
                            fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth().background(palette.menuBg.toComposeColor()).padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (lifecycleActive && generation > 0) {
                            key(generation, rt.request.requestId) {
                                AndroidView(
                                    modifier = Modifier.fillMaxSize(),
                                    factory = { ctx ->
                                        val p = prefsState.value
                                        val allowNet = BrowserPolicy.networkAllowed(p, request.allowNetwork)
                                        val allowStore = BrowserPolicy.storageAllowed(p, request.allowStorage)
                                        val wv = hardenedBrowserWebView(ctx, p, allowNet, allowStore)
                                        rt.web = wv
                                        wv.webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) { rt.progress = newProgress }
                                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                                if (!title.isNullOrBlank()) rt.pageTitle = title
                                            }
                                        }
                                        wv.webViewClient = object : WebViewClient() {
                                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                                rt.loading = true
                                                rt.blocked = false
                                                rt.offlineBlocked = false
                                                rt.failed = false
                                                if (!url.isNullOrBlank() && BrowserPolicy.isWebUrl(url)) {
                                                    rt.currentUrl = url
                                                    rt.address = url
                                                    recordUrl(rt, url)
                                                }
                                            }
                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                rt.loading = false
                                                if (rt.baseScale <= 0f) {
                                                    runCatching { view?.scale }.getOrNull()
                                                        ?.takeIf { it > 0f }?.let { rt.baseScale = it }
                                                }
                                                if (!url.isNullOrBlank() && BrowserPolicy.isWebUrl(url)) {
                                                    rt.currentUrl = url
                                                    if (rt.address.isBlank() || rt.address == request.url) rt.address = url
                                                    recordUrl(rt, url)
                                                }
                                            }
                                            override fun onScaleChanged(view: WebView?, oldScale: Float, newScale: Float) {
                                                if (rt.baseScale <= 0f) rt.baseScale = oldScale.coerceAtLeast(0.01f)
                                                if (newScale > 0f) {
                                                    rt.zoomPercent = ((newScale / rt.baseScale) * 100f)
                                                        .roundToInt().coerceIn(25, 500)
                                                }
                                            }
                                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && request?.isForMainFrame == true) {
                                                    rt.failed = true
                                                    rt.loading = false
                                                }
                                            }
                                            @Deprecated("Deprecated in Java")
                                            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                                                    rt.failed = true
                                                    rt.loading = false
                                                }
                                            }
                                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                                val u = request?.url?.toString() ?: return true
                                                return !handleNavigation(u)
                                            }
                                            @Deprecated("Deprecated in Java")
                                            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                                                val u = url ?: return true
                                                return !handleNavigation(u)
                                            }
                                            private fun handleNavigation(u: String): Boolean {
                                                val pNow = prefsState.value
                                                if (!BrowserPolicy.networkAllowed(pNow, request.allowNetwork) && !u.equals("about:blank", true)) {
                                                    rt.offlineBlocked = true
                                                    rt.blocked = false
                                                    return false
                                                }
                                                if (!isAllowedBrowserUrl(u, pNow)) {
                                                    rt.offlineBlocked = false
                                                    rt.blocked = true
                                                    return false
                                                }
                                                rt.blocked = false
                                                rt.offlineBlocked = false
                                                return true
                                            }
                                            override fun shouldInterceptRequest(view: WebView?, req: WebResourceRequest?): WebResourceResponse? {
                                                val url = req?.url?.toString() ?: return blockedBrowserResponse()
                                                val pNow = prefsState.value
                                                val allowNetNow = BrowserPolicy.networkAllowed(pNow, request.allowNetwork)
                                                return if (isAllowedSubresource(url, pNow, allowNetNow)) null else blockedBrowserResponse()
                                            }
                                        }
                                        val cm = CookieManager.getInstance()
                                        cm.setAcceptCookie(allowStore)
                                        runCatching { cm.setAcceptThirdPartyCookies(wv, p.browserThirdPartyCookies && allowStore) }
                                        val restore = if (allowStore) rt.cookies else emptyMap()
                                        val handler = Handler(Looper.getMainLooper())
                                        cm.removeAllCookies {
                                            handler.post {
                                                if (rt.web === wv) {
                                                    if (allowStore) {
                                                        restoreCookies(cm, restore)
                                                        runCatching { cm.flush() }
                                                    }
                                                    loadRequest(wv)
                                                }
                                            }
                                        }
                                        wv
                                    },
                                    update = { wv ->
                                        val p = prefsState.value
                                        val allowNet = BrowserPolicy.networkAllowed(p, request.allowNetwork)
                                        val allowStore = BrowserPolicy.storageAllowed(p, request.allowStorage)
                                        runCatching { wv.settings.javaScriptEnabled = p.browserJavaScript }
                                        runCatching { wv.settings.safeBrowsingEnabled = p.browserSafeBrowsing }
                                        runCatching { wv.settings.blockNetworkLoads = !allowNet }
                                        runCatching { CookieManager.getInstance().setAcceptCookie(allowStore) }
                                        runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(wv, p.browserThirdPartyCookies && allowStore) }
                                    },
                                )
                            }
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
private fun hardenedBrowserWebView(ctx: Context, prefs: Preferences, networkAllowed: Boolean, storageAllowed: Boolean): WebView = WebView(ctx).apply {
    setBackgroundColor(android.graphics.Color.WHITE)
    settings.apply {
        javaScriptEnabled = prefs.browserJavaScript
        // No DOM storage/IndexedDB: only explicit bounded cookie/history snapshots may persist.
        domStorageEnabled = false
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
        cacheMode = WebSettings.LOAD_NO_CACHE
        blockNetworkLoads = !networkAllowed
    }
    CookieManager.getInstance().setAcceptCookie(storageAllowed)
    runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(this, prefs.browserThirdPartyCookies && storageAllowed) }
    setOnLongClickListener { true }
    isHorizontalScrollBarEnabled = false
    overScrollMode = android.view.View.OVER_SCROLL_IF_CONTENT_SCROLLS
}

private fun blockedBrowserResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(ByteArray(0)))
