package com.xnotes.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.xnotes.R
import com.xnotes.core.model.HtmlPage
import com.xnotes.core.model.HtmlPageAssets
import com.xnotes.core.model.HtmlPageLayout
import com.xnotes.core.model.Page
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val HTML_LOCAL_HOST = "xnotes-html.local"

/**
 * Hosts the active interactive HTML page's live WebView over the paged canvas. The WebView exists
 * only while the user has explicitly started the page; leaving the page, pressing Stop, pressing
 * Annotate or backgrounding the app immediately tears it down after capturing a static snapshot.
 * The body is a sandboxed local-only WebView with no JS bridge, no file/content access, path-
 * confined asset serving and optional network only when the page explicitly allows it.
 *
 * The host header is drawn by [CanvasView] (via [Editor.htmlRuntime]) in the same frame as the
 * page, so it never lags or flickers during zoom/pan. The live WebView is placed at the page's
 * exact screen rect, even when that rect is larger than the viewport, and only its outer view
 * transform changes with zoom; its CSS viewport never changes.
 */
@Composable
internal fun HtmlPageHost(editor: Editor, modifier: Modifier = Modifier) {
    // These are read only to subscribe this small host layer to camera/content/page changes.
    editor.viewTick
    editor.contentVersion
    val st = editor.state
    val pageIndex = st.currentPageIndex()
    val page = st.document.pages.getOrNull(pageIndex) ?: return
    val html = page.htmlPage ?: return
    if (st.pageRects.getOrNull(pageIndex) == null) return
    val bodyViewport = htmlPageViewportRect(st, pageIndex, HtmlPageLayout.bodyRect(page)) ?: return
    if (bodyViewport.w <= 1.0 || bodyViewport.h <= 1.0) return

    val rt = editor.htmlRuntime
    rt.bind(page, html)
    val running = rt.running
    val reloadGen = rt.reloadGen
    val lifecycle = LocalLifecycleOwner.current

    // Backgrounding the app must not keep a simulation running or drain the battery.
    DisposableEffect(lifecycle, page, html) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && rt.running) {
                rt.running = false
                rt.annotating = false
                editor.onHtmlRuntimeChanged()
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    // CSS layout viewport is fixed to the page's own logical size; the physical WebView raster is
    // rendered at up to 2x that size so zoomed text/graphics stay crisp without ever reflowing.
    val (cssW, cssH) = remember(page.width, page.height) { HtmlPageLayout.viewportPx(page) }
    val (viewWpx, viewHpx) = remember(page.width, page.height) { HtmlPageLayout.renderPx(cssW, cssH) }

    Box(modifier.fillMaxSize().clipToBounds()) {
        if (running) {
            androidx.compose.runtime.key(page, html, reloadGen, viewWpx, viewHpx) {
                // A custom single-child Layout measures the AndroidView at the exact page-body size
                // ignoring viewport constraints: a zoomed page is larger than the screen, and
                // letting Compose clamp it would squash/lag the WebView while the canvas keeps the
                // true scale. The outer Box clips the overflow to the visible viewport.
                Layout(
                    modifier = Modifier.fillMaxSize(),
                    content = {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val wv = createSandboxedWebView(
                                    ctx = ctx,
                                    html = html,
                                    cssViewportW = cssW,
                                    cssViewportH = cssH,
                                    onGone = {
                                        if (rt.running) {
                                            rt.running = false
                                            rt.annotating = false
                                            editor.onHtmlRuntimeChanged()
                                        }
                                    },
                                )
                                HtmlPageFrame(ctx, wv, viewWpx, viewHpx, editor.view)
                            },
                            update = { frame ->
                                val wv = frame.webView
                                val key = "${html.entry}|${html.allowNetwork}|${html.directory?.absolutePath}|$reloadGen"
                                if (wv.tag != key) {
                                    wv.tag = key
                                    wv.settings.blockNetworkLoads = !html.allowNetwork
                                    wv.loadUrl(entryUrl(html))
                                }
                            },
                            onRelease = { frame ->
                                val wv = frame.webView
                                captureWebViewSnapshot(editor, page, html, wv)
                                runCatching { wv.stopLoading() }
                                runCatching { wv.loadUrl("about:blank") }
                                runCatching { wv.destroy() }
                            },
                        )
                    },
                ) { measurables, constraints ->
                    val w = bodyViewport.w.roundToInt().coerceAtLeast(1)
                    val h = bodyViewport.h.roundToInt().coerceAtLeast(1)
                    val placeable = measurables.first().measure(Constraints.fixed(w, h))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(bodyViewport.x.roundToInt(), bodyViewport.y.roundToInt())
                    }
                }
            }
        }

        if (rt.sourceEditorOpen) {
            HtmlSourceEditorDialog(editor, page, html, onClose = {
                rt.sourceEditorOpen = false
                editor.onHtmlRuntimeChanged()
            })
        }
    }
}

private fun entryUrl(html: HtmlPage): String {
    val encoded = html.entry.split('/').joinToString("/") { Uri.encode(it) }
    return "https://$HTML_LOCAL_HOST/$encoded"
}

/**
 * Container whose only child is the WebView laid out once at its fixed physical render viewport.
 * When the canvas zooms/pans the container resizes/moves, and the WebView is scaled as a single
 * view, so the page's CSS layout never changes. Touch routing keeps single-finger interaction and
 * scrolling inside the page, while any two-finger gesture is handed to the canvas as a normal page
 * pinch/zoom/pan (the WebView gets a cancel and stops seeing that gesture).
 */
private class HtmlPageFrame(
    ctx: Context,
    val webView: WebView,
    private val fixedW: Int,
    private val fixedH: Int,
    private val canvasView: View,
) : FrameLayout(ctx) {
    private var forwardingToCanvas = false

    init {
        clipChildren = true
        addView(webView, LayoutParams(fixedW, fixedH))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(1),
            MeasureSpec.getSize(heightMeasureSpec).coerceAtLeast(1),
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val cw = (right - left).coerceAtLeast(1)
        val ch = (bottom - top).coerceAtLeast(1)
        val child = webView
        // Lay the WebView out exactly once at its fixed logical viewport. Re-measuring or
        // re-laying it out on every zoom frame can make WebView re-layout its document; only the
        // view transform below changes while the canvas zooms or pans.
        if (child.width != fixedW || child.height != fixedH) {
            child.measure(
                MeasureSpec.makeMeasureSpec(fixedW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(fixedH, MeasureSpec.EXACTLY),
            )
            child.layout(0, 0, fixedW, fixedH)
        }
        child.pivotX = 0f
        child.pivotY = 0f
        child.translationX = 0f
        child.translationY = 0f
        child.scaleX = cw.toFloat() / fixedW.toFloat()
        child.scaleY = ch.toFloat() / fixedH.toFloat()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (forwardingToCanvas) {
            forwardToCanvas(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                forwardingToCanvas = false
            }
            return true
        }
        if (ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN && ev.pointerCount >= 2) {
            // A second finger begins a page pinch: cancel the WebView gesture, then replay a
            // synthetic single-pointer DOWN followed by this POINTER_DOWN to the canvas view so
            // its normal interaction controller starts the exact same pinch as on a regular page.
            cancelWebViewGesture(ev)
            forwardingToCanvas = true
            val down = singlePointerDown(ev) ?: return true
            try {
                forwardToCanvas(down)
                forwardToCanvas(ev)
            } finally {
                down.recycle()
            }
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun cancelWebViewGesture(ev: MotionEvent) {
        val cancel = MotionEvent.obtain(ev)
        cancel.action = MotionEvent.ACTION_CANCEL
        try {
            super.dispatchTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
    }

    private fun singlePointerDown(ev: MotionEvent): MotionEvent? {
        if (ev.pointerCount < 1) return null
        val props = Array(1) { MotionEvent.PointerProperties() }
        val coords = Array(1) { MotionEvent.PointerCoords() }
        ev.getPointerProperties(0, props[0])
        ev.getPointerCoords(0, coords[0])
        return MotionEvent.obtain(
            ev.downTime,
            ev.eventTime,
            MotionEvent.ACTION_DOWN,
            1,
            props,
            coords,
            ev.metaState,
            ev.buttonState,
            ev.xPrecision,
            ev.yPrecision,
            ev.deviceId,
            ev.edgeFlags,
            ev.source,
            ev.flags,
        )
    }

    private fun forwardToCanvas(ev: MotionEvent) {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val cLoc = IntArray(2)
        canvasView.getLocationOnScreen(cLoc)
        val copy = MotionEvent.obtain(ev)
        try {
            copy.offsetLocation((loc[0] - cLoc[0]).toFloat(), (loc[1] - cLoc[1]).toFloat())
            canvasView.dispatchTouchEvent(copy)
        } finally {
            copy.recycle()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createSandboxedWebView(
    ctx: Context,
    html: HtmlPage,
    cssViewportW: Int,
    cssViewportH: Int,
    onGone: () -> Unit,
): WebView = LocalHtmlWebView(ctx).apply {
    setBackgroundColor(Color.WHITE)
    settings.apply {
        javaScriptEnabled = true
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
        // Local files are served through the https:// virtual host below, so blockNetworkLoads is
        // left alone (it would also block the virtual host); shouldInterceptRequest and the offline
        // CSP header are the network gate instead.
        blockNetworkLoads = false
        cacheMode = WebSettings.LOAD_NO_CACHE
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        safeBrowsingEnabled = true
        setGeolocationEnabled(false)
        // Force the page's CSS layout viewport to the fixed page viewport injected into the HTML,
        // not a device-dependent wide/desktop viewport. The canvas scales the WebView as one view.
        useWideViewPort = true
        loadWithOverviewMode = true
        textZoom = 100
        setSupportZoom(false)
        builtInZoomControls = false
        displayZoomControls = false
    }
    overScrollMode = View.OVER_SCROLL_NEVER
    isVerticalScrollBarEnabled = false
    isHorizontalScrollBarEnabled = false
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
    webChromeClient = object : WebChromeClient() {
        override fun onJsAlert(view: WebView?, url: String?, message: String?, result: android.webkit.JsResult?): Boolean {
            result?.cancel()
            return true
        }
        override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: android.webkit.JsResult?): Boolean {
            result?.cancel()
            return true
        }
        override fun onJsPrompt(
            view: WebView?,
            url: String?,
            message: String?,
            defaultValue: String?,
            result: android.webkit.JsPromptResult?,
        ): Boolean {
            result?.cancel()
            return true
        }
    }
    webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url
            val host = url.host?.lowercase()
            if (host != HTML_LOCAL_HOST) {
                // Never let a page navigate/fetch local app files; external resources only when opted in.
                if (html.allowNetwork && (url.scheme == "https" || url.scheme == "http")) return null
                return blockedResponse()
            }
            if (url.scheme == "data" || url.scheme == "blob") return null
            if (url.scheme != "https" && url.scheme != "http") return blockedResponse()
            val raw = url.path.orEmpty().removePrefix("/").ifEmpty { html.entry }
            val rel = HtmlPageAssets.safeRelative(Uri.decode(raw)) ?: return blockedResponse()
            val dir = html.directory ?: return blockedResponse()
            val file = HtmlPageAssets.resolve(dir, rel) ?: return blockedResponse()
            if (!file.isFile) {
                return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(ByteArray(0)))
            }
            val mime = HtmlPageAssets.mimeType(rel)
            val rawStream = runCatching { FileInputStream(file) }.getOrNull() ?: return blockedResponse()
            val stream = if (mime == "text/html") {
                val bytes = runCatching {
                    rawStream.use { com.xnotes.format.BoundedInput.readAtMost(it, HtmlPageAssets.MAX_HTML_BYTES) }
                }.getOrNull() ?: return blockedResponse()
                val fitted = HtmlPageAssets.fitDocumentToViewport(String(bytes, Charsets.UTF_8), cssViewportW, cssViewportH)
                ByteArrayInputStream(fitted.toByteArray(Charsets.UTF_8))
            } else rawStream
            val headers = HashMap<String, String>(4)
            headers["Cache-Control"] = "no-store"
            headers["X-Content-Type-Options"] = "nosniff"
            if (mime == "text/html" && !html.allowNetwork) {
                // Offline pages keep local scripts/data working but cannot reach remote origins,
                // including WebSocket/EventSource paths that bypass request interception.
                headers["Content-Security-Policy"] =
                    "default-src 'self' data: blob: 'unsafe-inline' 'unsafe-eval' 'wasm-unsafe-eval'; " +
                    "connect-src 'self' data: blob:; img-src 'self' data: blob:; " +
                    "media-src 'self' data: blob:; font-src 'self' data:; " +
                    "frame-src 'self' data: blob:; worker-src 'self' blob:"
            }
            return WebResourceResponse(
                mime,
                if (HtmlPageAssets.isTextMime(mime)) "utf-8" else null,
                200,
                "OK",
                headers,
                stream,
            )
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            // Keep navigation inside the local site; never follow external links inside the frame.
            return url.host?.lowercase() != HTML_LOCAL_HOST
        }

        override fun onPageFinished(view: WebView, url: String?) {
            (view as? LocalHtmlWebView)?.loaded = true
        }

        override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
            onGone()
            runCatching { view?.destroy() }
            return true
        }
    }
    setOnLongClickListener { true }
    isHapticFeedbackEnabled = false
    loaded = false
}

/** WebView subclass carrying only whether the current document finished loading for snapshots. */
private class LocalHtmlWebView(ctx: Context) : WebView(ctx) {
    @Volatile var loaded: Boolean = false
}

private fun blockedResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(ByteArray(0)))

private fun captureWebViewSnapshot(editor: Editor, page: Page, html: HtmlPage, wv: WebView) {
    val local = wv as? LocalHtmlWebView ?: return
    if (!local.loaded) return
    val w = wv.width
    val h = wv.height
    if (w <= 0 || h <= 0 || w > 4096 || h > 4096) return
    val bmp = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return
    runCatching { wv.draw(Canvas(bmp)) }.onFailure {
        bmp.recycle()
        return
    }
    editor.captureHtmlSnapshot(page, html, bmp)
}

@Composable
private fun HtmlSourceEditorDialog(editor: Editor, page: Page, html: HtmlPage, onClose: () -> Unit) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var title by remember(html) { mutableStateOf(html.title) }
    var allowNetwork by remember(html) { mutableStateOf(html.allowNetwork) }
    var source by remember(html) { mutableStateOf<String?>(null) }
    var saving by remember(html) { mutableStateOf(false) }
    LaunchedEffect(html) {
        source = withContext(Dispatchers.IO) { editor.readHtmlSource(page) } ?: ""
    }
    Dialog(
        onDismissRequest = { if (!saving) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = MaterialTheme.shapes.large
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 760.dp)
                .clip(shape)
                .background(palette.menuBg.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.html_edit_source), color = palette.text.toComposeColor(), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            BasicTextField(
                value = title,
                onValueChange = { title = it.take(120) },
                singleLine = true,
                textStyle = TextStyle(color = palette.text.toComposeColor(), fontSize = 15.sp),
                cursorBrush = SolidColor(palette.accent.toComposeColor()),
                modifier = Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(8.dp))
                    .background(palette.surface.toComposeColor()).padding(horizontal = 12.dp, vertical = 10.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Switch(checked = allowNetwork, onCheckedChange = { allowNetwork = it })
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.html_allow_network), color = palette.text.toComposeColor(), fontSize = 14.sp)
                    Text(stringResource(R.string.html_allow_network_hint), color = palette.textDim.toComposeColor(), fontSize = 11.5.sp)
                }
            }
            val current = source
            if (current == null) {
                Spacer(Modifier.height(120.dp))
                Text(stringResource(R.string.loading), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
            } else {
                BasicTextField(
                    value = current,
                    onValueChange = { source = it },
                    textStyle = TextStyle(
                        color = palette.text.toComposeColor(),
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                    ),
                    cursorBrush = SolidColor(palette.accent.toComposeColor()),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 420.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.surface.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose, enabled = !saving) { Text(stringResource(R.string.cancel)) }
                TextButton(
                    enabled = !saving && source != null,
                    onClick = {
                        val text = source ?: return@TextButton
                        saving = true
                        scope.launch {
                            val ok = editor.saveHtmlSource(page, title, text, allowNetwork)
                            saving = false
                            if (ok) onClose()
                        }
                    },
                ) { Text(stringResource(R.string.save)) }
            }
        }
    }
}
