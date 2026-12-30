package com.xnotes.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xnotes.R
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.HtmlPage
import com.xnotes.core.model.HtmlPageAssets
import com.xnotes.core.model.HtmlPageLayout
import com.xnotes.core.model.Page
import com.xnotes.ui.icons.XnotesIcons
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
 * Hosts the active interactive HTML page over the paged canvas. The WebView exists only while the
 * user has explicitly started the page; leaving the page, pressing Stop, pressing Annotate or
 * backgrounding the app immediately tears it down after capturing a static snapshot. The body is a
 * sandboxed local-only WebView with no JS bridge, no file/content access, path-confined asset
 * serving and optional network only when the page explicitly allows it.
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
    val pageRect = st.pageRects.getOrNull(pageIndex) ?: return
    val bodyViewport = viewportRect(st, pageIndex, HtmlPageLayout.bodyRect(page)) ?: return
    val headerViewport = viewportRect(st, pageIndex, HtmlPageLayout.headerRect(page)) ?: return
    if (bodyViewport.w <= 1.0 || bodyViewport.h <= 1.0) return

    val palette = LocalPalette.current
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current
    var running by remember(page, html) { mutableStateOf(false) }
    var annotating by remember(page, html) { mutableStateOf(false) }
    var reloadGen by remember(page, html) { mutableIntStateOf(0) }
    var editOpen by remember(page, html) { mutableStateOf(false) }

    // Backgrounding the app must not keep a simulation running or drain the battery.
    DisposableEffect(lifecycle, page) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) running = false
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    val bodyOffset = with(density) { IntOffset(bodyViewport.x.roundToInt(), bodyViewport.y.roundToInt()) }
    val bodyW = with(density) { bodyViewport.w.toFloat().toDp() }
    val bodyH = with(density) { bodyViewport.h.toFloat().toDp() }
    // The WebView's internal layout resolution is fixed to the page's own dimensions/aspect; only
    // the outer viewport container changes with zoom, and the WebView is scaled as a whole.
    val (viewWpx, viewHpx) = remember(page.width, page.height) { HtmlPageLayout.viewportPx(page) }
    val headerOffset = with(density) { IntOffset(headerViewport.x.roundToInt(), headerViewport.y.roundToInt()) }
    val headerW = with(density) { headerViewport.w.toFloat().toDp() }
    val headerH = with(density) { headerViewport.h.toFloat().toDp() }
    // The header is app chrome: its controls stay at a fixed screen size regardless of canvas
    // zoom. Only the page-space header rectangle (background/placement) follows the page.
    val headerBarHeight = maxOf(headerH, 28.dp)
    val headerTextSize = 11.sp
    val headerPad = 6.dp
    val headerGap = 4.dp
    val titlePad = 4.dp

    Box(modifier.fillMaxSize().clipToBounds()) {
        if (running) {
            androidx.compose.runtime.key(page, html, reloadGen, viewWpx, viewHpx) {
                AndroidView(
                    modifier = Modifier.offset { bodyOffset }.size(bodyW, bodyH),
                    factory = { ctx ->
                        val wv = createSandboxedWebView(
                            ctx = ctx,
                            html = html,
                            viewportW = viewWpx,
                            viewportH = viewHpx,
                            onGone = { running = false },
                        )
                        HtmlPageFrame(ctx, wv, viewWpx, viewHpx)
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
            }
        }

        // Host-owned header strip: always available to stop/reload/annotate/edit or navigate away,
        // so a simulation cannot trap the user's scroll/swipe gestures. Its controls never scale
        // with canvas zoom; only the header rectangle's page-space background follows the page.
        Box(
            modifier = Modifier
                .offset { headerOffset }
                .size(headerW, headerBarHeight)
                .background(palette.panel.toComposeColor())
                .border(1.dp, palette.border.toComposeColor()),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = headerPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(headerGap),
            ) {
                // Title takes the flexible middle; buttons stay compact so the strip never grows.
                Text(
                    html.title.ifBlank { "Interactive page" },
                    color = palette.text.toComposeColor(),
                    fontSize = headerTextSize,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = titlePad),
                )
                if (running) {
                    HostBarIcon(
                        icon = XnotesIcons.stop,
                        description = stringResource(R.string.html_stop),
                        tint = palette.text.toComposeColor(),
                        onClick = { running = false; annotating = false },
                    )
                    HostBarIcon(
                        icon = XnotesIcons.restore,
                        description = stringResource(R.string.html_reload),
                        tint = palette.textDim.toComposeColor(),
                        onClick = { reloadGen++ },
                    )
                } else {
                    HostBarIcon(
                        icon = XnotesIcons.play,
                        description = stringResource(R.string.html_run),
                        tint = palette.accent.toComposeColor(),
                        onClick = { annotating = false; running = true; reloadGen++ },
                    )
                    HostBarIcon(
                        icon = XnotesIcons.restore,
                        description = stringResource(R.string.html_reset),
                        tint = palette.textDim.toComposeColor(),
                        onClick = { annotating = false; running = true; reloadGen++ },
                    )
                }
                HostBarIcon(
                    icon = XnotesIcons.edit,
                    description = stringResource(R.string.html_annotate),
                    tint = if (annotating) palette.selectionForeground.toComposeColor() else palette.textDim.toComposeColor(),
                    background = if (annotating) palette.selectionBackground.toComposeColor() else ComposeColor.Transparent,
                    onClick = {
                        if (!annotating) {
                            running = false
                            annotating = true
                        } else {
                            annotating = false
                        }
                    },
                )
                HostBarIcon(
                    icon = XnotesIcons.textCode,
                    description = stringResource(R.string.html_edit_source),
                    tint = palette.textDim.toComposeColor(),
                    onClick = { running = false; annotating = false; editOpen = true },
                )
                HostBarIcon(
                    icon = XnotesIcons.prev,
                    description = stringResource(R.string.html_previous_page),
                    tint = palette.textDim.toComposeColor(),
                    onClick = { running = false; editor.goToPage((pageIndex - 1).coerceAtLeast(0)) },
                )
                HostBarIcon(
                    icon = XnotesIcons.next,
                    description = stringResource(R.string.html_next_page),
                    tint = palette.textDim.toComposeColor(),
                    onClick = { running = false; editor.goToPage((pageIndex + 1).coerceAtMost(st.document.pages.size - 1)) },
                )
            }
        }

        if (editOpen) {
            HtmlSourceEditorDialog(editor, page, html, onClose = { editOpen = false })
        }
    }
}

@Composable
private fun HostBarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: ComposeColor,
    background: ComposeColor = ComposeColor.Transparent,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(12.dp))
    }
}

private fun viewportRect(st: com.xnotes.canvas.CanvasState, pageIndex: Int, pageSpace: Rect): Rect? {
    val page = st.document.pages.getOrNull(pageIndex) ?: return null
    val content = st.fromPageSpaceRect(pageIndex, pageSpace)
    val tl = st.contentToViewport(Pt(content.left, content.top))
    val br = st.contentToViewport(Pt(content.right, content.bottom))
    return Rect(minOf(tl.x, br.x), minOf(tl.y, br.y), kotlin.math.abs(br.x - tl.x), kotlin.math.abs(br.y - tl.y))
}

private fun entryUrl(html: HtmlPage): String {
    val encoded = html.entry.split('/').joinToString("/") { Uri.encode(it) }
    return "https://$HTML_LOCAL_HOST/$encoded"
}

/**
 * Lightweight container whose only child is the WebView laid out once at the page's fixed logical
 * viewport size. When the canvas zooms/pans the container resizes/moves, and the WebView is scaled
 * as a single view, so the page's CSS viewport never changes and elements never reflow or resize.
 */
private class HtmlPageFrame(ctx: Context, val webView: WebView, private val fixedW: Int, private val fixedH: Int) : FrameLayout(ctx) {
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
        child.measure(
            MeasureSpec.makeMeasureSpec(fixedW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(fixedH, MeasureSpec.EXACTLY),
        )
        child.layout(0, 0, fixedW, fixedH)
        child.pivotX = 0f
        child.pivotY = 0f
        child.translationX = 0f
        child.translationY = 0f
        child.scaleX = cw.toFloat() / fixedW.toFloat()
        child.scaleY = ch.toFloat() / fixedH.toFloat()
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createSandboxedWebView(
    ctx: Context,
    html: HtmlPage,
    viewportW: Int,
    viewportH: Int,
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
                val fitted = HtmlPageAssets.fitDocumentToViewport(String(bytes, Charsets.UTF_8), viewportW, viewportH)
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
