package com.xnotes.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xnotes.R
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.MermaidPng
import com.xnotes.core.model.MermaidTemplates
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import org.json.JSONObject

private const val MERMAID_HOST = "xnotes-mermaid.local"
private const val MERMAID_SCRIPT_PATH = "/mermaid.min.js"
private const val MERMAID_MAX_RASTER_SIDE = 2048
private const val MERMAID_MAX_PNG_BYTES = 16 * 1024 * 1024

private val MERMAID_HTML = """
<!doctype html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src 'none'">
<style>
html, body { margin: 0; padding: 0; width: 100%; min-height: 100%; background: #ffffff; }
body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
#wrap { display: flex; align-items: center; justify-content: center; min-height: 100vh; padding: 12px; box-sizing: border-box; }
#diagram { width: 100%; text-align: center; }
#diagram svg { max-width: 100%; height: auto; display: inline-block; }
</style>
</head>
<body>
<div id="wrap"><div id="diagram"></div></div>
<script src="/mermaid.min.js"></script>
<script>
(function () {
  var latest = 0;
  var lastSvg = '';
  var lastW = 0;
  var lastH = 0;
  var lastTheme = 'default';
  window.__mermaidResult = null;
  window.__mermaidPng = null;

  function bgFor(theme) {
    if (theme === 'dark') return '#1f2020';
    if (theme === 'neutral') return '#f5f5f5';
    if (theme === 'forest') return '#f4fbf4';
    return '#ffffff';
  }

  window.__mermaidRender = async function (id, source, theme) {
    latest = id;
    window.__mermaidResult = null;
    lastTheme = theme;
    document.documentElement.style.background = bgFor(theme);
    document.body.style.background = bgFor(theme);
    try {
      if (!window.mermaid) throw new Error('Mermaid failed to load');
      window.mermaid.initialize({
        startOnLoad: false,
        securityLevel: 'strict',
        theme: theme,
        htmlLabels: false,
        flowchart: { htmlLabels: false, useMaxWidth: true, curve: 'basis' },
        sequence: { useMaxWidth: true },
        class: { htmlLabels: false },
        er: { useMaxWidth: true },
        gantt: { useMaxWidth: true },
        pie: { useMaxWidth: true },
        journey: { useMaxWidth: true },
        timeline: { useMaxWidth: true },
        mindmap: { useMaxWidth: true },
        state: { useMaxWidth: true }
      });
      var rendered = await window.mermaid.render('mermaid-' + id, source);
      var svg = rendered && rendered.svg ? String(rendered.svg) : '';
      if (!svg) throw new Error('Empty diagram');
      if (id !== latest) return;
      var host = document.getElementById('diagram');
      host.innerHTML = svg;
      var el = host.querySelector('svg');
      if (el) {
        var vb = (el.getAttribute('viewBox') || '').trim().split(/[\s,]+/).filter(Boolean).map(Number);
        if (vb.length === 4 && vb[2] > 0 && vb[3] > 0) {
          lastW = Math.max(1, Math.round(vb[2]));
          lastH = Math.max(1, Math.round(vb[3]));
        } else {
          var rw = parseFloat(el.getAttribute('width')) || 0;
          var rh = parseFloat(el.getAttribute('height')) || 0;
          if (!rw || !rh) {
            var bb = el.getBBox();
            rw = bb.width;
            rh = bb.height;
          }
          lastW = Math.max(1, Math.round(rw));
          lastH = Math.max(1, Math.round(rh));
          el.setAttribute('viewBox', '0 0 ' + lastW + ' ' + lastH);
        }
        lastSvg = svg;
        el.removeAttribute('width');
        el.removeAttribute('height');
        el.style.maxWidth = '100%';
        el.style.height = 'auto';
        if (rendered.bindFunctions) {
          try { rendered.bindFunctions(host); } catch (_) { }
        }
      } else {
        lastW = 1;
        lastH = 1;
        lastSvg = svg;
      }
      window.__mermaidResult = { id: id, ok: true, width: lastW, height: lastH };
    } catch (err) {
      if (id !== latest) return;
      var hostErr = document.getElementById('diagram');
      if (hostErr) hostErr.innerHTML = '';
      lastSvg = '';
      lastW = 0;
      lastH = 0;
      var msg = err && err.message ? String(err.message) : String(err);
      window.__mermaidResult = { id: id, ok: false, error: msg.slice(0, 400) };
    }
  };

  window.__mermaidRaster = async function (id, maxSide) {
    window.__mermaidPng = null;
    try {
      if (!lastSvg) throw new Error('No diagram');
      var longest = Math.max(lastW, lastH, 1);
      var scale = maxSide / longest;
      if (scale > 1) scale = Math.min(6, scale);
      scale = Math.max(0.05, scale);
      var outW = Math.max(1, Math.min(maxSide, Math.round(lastW * scale)));
      var outH = Math.max(1, Math.min(maxSide, Math.round(lastH * scale)));
      var parser = new DOMParser();
      var doc = parser.parseFromString(lastSvg, 'image/svg+xml');
      var root = doc.documentElement;
      if (!root) throw new Error('Invalid SVG');
      root.setAttribute('width', String(lastW));
      root.setAttribute('height', String(lastH));
      root.style.maxWidth = 'none';
      var xml = new XMLSerializer().serializeToString(root);
      var blob = new Blob([xml], { type: 'image/svg+xml;charset=utf-8' });
      var url = URL.createObjectURL(blob);
      var img = new Image();
      try {
        await new Promise(function (resolve, reject) {
          img.onload = function () { resolve(); };
          img.onerror = function () { reject(new Error('Could not rasterize SVG')); };
          img.src = url;
        });
      } finally {
        URL.revokeObjectURL(url);
      }
      var canvas = document.createElement('canvas');
      canvas.width = outW;
      canvas.height = outH;
      var ctx = canvas.getContext('2d');
      if (!ctx) throw new Error('No canvas context');
      ctx.fillStyle = bgFor(lastTheme);
      ctx.fillRect(0, 0, outW, outH);
      ctx.drawImage(img, 0, 0, outW, outH);
      var data = canvas.toDataURL('image/png');
      var idx = data.indexOf(',');
      var b64 = idx >= 0 ? data.substring(idx + 1) : '';
      if (!b64) throw new Error('Empty PNG');
      window.__mermaidPng = { id: id, ok: true, png: b64, width: outW, height: outH };
    } catch (err) {
      var msg = err && err.message ? String(err.message) : String(err);
      window.__mermaidPng = { id: id, ok: false, error: msg.slice(0, 400) };
    }
  };
})();
</script>
</body>
</html>
""".trimIndent()

private sealed interface MermaidPreviewState {
    data object Loading : MermaidPreviewState
    data class Ready(val width: Int, val height: Int) : MermaidPreviewState
    data class Error(val message: String) : MermaidPreviewState
}

/** Full-screen editor for creating/editing a Mermaid diagram rendered offline by the bundled engine. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun MermaidEditorDialog(editor: Editor) {
    val request = editor.mermaidRequest ?: return
    val editingItem = request.item
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val initialSpec = remember(request) {
        editingItem?.let { MermaidPng.readSpec(it.image.file) }
    }
    var source by remember(request) {
        mutableStateOf(initialSpec?.source ?: MermaidTemplates.default.source)
    }
    var theme by remember(request, palette.isDark) {
        mutableStateOf(initialSpec?.theme ?: if (palette.isDark) "dark" else "default")
    }

    var webReady by remember { mutableStateOf(false) }
    val webViewRef = remember { arrayOfNulls<WebView>(1) }
    var previewState by remember { mutableStateOf<MermaidPreviewState>(MermaidPreviewState.Loading) }
    val renderCounter = remember { intArrayOf(0) }
    var renderedId by remember { mutableIntStateOf(0) }
    var renderedSource by remember { mutableStateOf<String?>(null) }
    var renderedTheme by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(source, theme, webReady) {
        val wv = webViewRef[0] ?: return@LaunchedEffect
        if (!webReady) return@LaunchedEffect
        previewState = MermaidPreviewState.Loading
        renderedSource = null
        renderedTheme = null
        val trimmed = MermaidPng.normalizeSource(source)
        if (trimmed.isEmpty()) {
            previewState = MermaidPreviewState.Error("")
            return@LaunchedEffect
        }
        delay(350)
        val id = ++renderCounter[0]
        val result = renderMermaidDiagram(wv, id, trimmed, theme)
        if (result == null) {
            previewState = MermaidPreviewState.Error(context.getString(R.string.mermaid_render_failed))
            return@LaunchedEffect
        }
        if (result.optBoolean("ok")) {
            val w = result.optInt("width", 1).coerceAtLeast(1)
            val h = result.optInt("height", 1).coerceAtLeast(1)
            renderedId = id
            renderedSource = source
            renderedTheme = theme
            previewState = MermaidPreviewState.Ready(w, h)
        } else {
            val msg = result.optString("error").trim()
            previewState = MermaidPreviewState.Error(
                if (msg.isEmpty()) context.getString(R.string.mermaid_render_failed)
                else context.getString(R.string.mermaid_render_error, msg),
            )
        }
    }

    fun canSubmit(): Boolean =
        !saving && previewState is MermaidPreviewState.Ready &&
            renderedSource == source && renderedTheme == theme &&
            MermaidPng.normalizeSource(source).isNotEmpty()

    fun submit() {
        if (!canSubmit()) return
        val trimmed = MermaidPng.normalizeSource(source)
        if (trimmed.isEmpty()) {
            saveError = context.getString(R.string.mermaid_source_empty)
            return
        }
        if (source.trim().length > MermaidPng.MAX_SOURCE_CHARS) {
            saveError = context.getString(R.string.mermaid_source_too_long)
            return
        }
        val wv = webViewRef[0] ?: return
        val ready = previewState as? MermaidPreviewState.Ready ?: return
        val id = renderedId
        saving = true
        saveError = null
        scope.launch {
            try {
                var pngBytes: ByteArray? = null
                var width = ready.width
                var height = ready.height
                val raster = rasterizeMermaidDiagram(wv, id, MERMAID_MAX_RASTER_SIDE)
                if (raster != null && raster.optBoolean("ok")) {
                    val b64 = raster.optString("png")
                    if (b64.isNotEmpty()) {
                        val decoded = withContext(Dispatchers.IO) {
                            runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                        }
                        if (decoded != null && decoded.size in 16..MERMAID_MAX_PNG_BYTES && isPngBytes(decoded)) {
                            pngBytes = decoded
                            width = raster.optInt("width", width).coerceAtLeast(1)
                            height = raster.optInt("height", height).coerceAtLeast(1)
                        }
                    }
                }
                if (pngBytes == null) {
                    val fallback = captureMermaidWebView(wv, mermaidBackgroundColor(theme))
                    if (fallback != null) {
                        pngBytes = fallback.first
                        width = fallback.second
                        height = fallback.third
                    }
                }
                if (pngBytes == null) {
                    saveError = context.getString(R.string.mermaid_raster_failed)
                    return@launch
                }
                val embedded = MermaidPng.embed(pngBytes, trimmed, theme)
                val file = withContext(Dispatchers.IO) { MermaidPng.writeImage(editor.paintWorkDir, embedded) }
                if (file == null) {
                    saveError = context.getString(R.string.mermaid_raster_failed)
                    return@launch
                }
                val image = ImageData(file, width, height)
                val ok = if (editingItem != null) editor.replaceMermaidDiagram(editingItem, image)
                else editor.insertMermaidDiagram(image)
                if (!ok) {
                    saveError = context.getString(R.string.mermaid_apply_failed)
                } else {
                    editor.closeMermaidEditor()
                }
            } catch (_: Throwable) {
                saveError = context.getString(R.string.mermaid_raster_failed)
            } finally {
                saving = false
            }
        }
    }

    val bgColor = mermaidBackgroundColor(theme)
    val shape = MaterialTheme.shapes.large
    val paneShape = RoundedCornerShape(12.dp)
    Dialog(
        onDismissRequest = { if (!saving) editor.closeMermaidEditor() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.98f)
                .widthIn(max = 1180.dp)
                .fillMaxHeight(0.94f)
                .imePadding()
                .clip(shape)
                .background(palette.menuBg.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header: icon badge, title, current theme and close.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surface.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(XnotesIcons.diagram, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(if (editingItem != null) R.string.mermaid_editor_edit else R.string.mermaid_editor_new),
                        color = palette.text.toComposeColor(),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${stringResource(R.string.mermaid_theme)}: ${stringResource(mermaidThemeLabel(theme))}",
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.surface.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(9.dp))
                        .clickable(enabled = !saving) { editor.closeMermaidEditor() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(XnotesIcons.close, stringResource(R.string.close), tint = palette.text.toComposeColor(), modifier = Modifier.size(18.dp))
                }
            }

            // Compact template + theme chooser card.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surface.toComposeColor())
                    .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(R.string.mermaid_templates),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(64.dp),
                    )
                    for (t in MermaidTemplates.all) {
                        MermaidChip(
                            label = stringResource(mermaidTemplateLabel(t.id)),
                            selected = source.trim() == t.source,
                            enabled = !saving,
                        ) {
                            source = t.source
                            saveError = null
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(R.string.mermaid_theme),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(64.dp),
                    )
                    for (th in MermaidPng.THEMES) {
                        MermaidChip(
                            label = stringResource(mermaidThemeLabel(th)),
                            selected = theme == th,
                            enabled = !saving,
                        ) {
                            theme = th
                            saveError = null
                        }
                    }
                }
            }

            // Side-by-side source editor and live preview.
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(paneShape)
                        .background(palette.surface.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), paneShape),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.mermaid_source),
                            color = palette.text.toComposeColor(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${source.length} / ${MermaidPng.MAX_SOURCE_CHARS}",
                            color = palette.textDim.toComposeColor(),
                            fontSize = 10.sp,
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (source.isEmpty()) {
                            Text(
                                stringResource(R.string.mermaid_source_placeholder),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                        BasicTextField(
                            value = source,
                            onValueChange = {
                                if (!saving) {
                                    if (it.length <= MermaidPng.MAX_SOURCE_CHARS) source = it
                                    saveError = null
                                }
                            },
                            enabled = !saving,
                            textStyle = TextStyle(
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                fontFamily = FontFamily.Monospace,
                            ),
                            cursorBrush = SolidColor(palette.accent.toComposeColor()),
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(paneShape)
                        .background(palette.surface.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), paneShape),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 10.dp, top = 9.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.mermaid_preview),
                            color = palette.text.toComposeColor(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val state = previewState
                        when (state) {
                            is MermaidPreviewState.Loading -> Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = palette.accent.toComposeColor(),
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 1.8.dp,
                                )
                                Text(
                                    stringResource(R.string.mermaid_rendering),
                                    color = palette.textDim.toComposeColor(),
                                    fontSize = 10.5.sp,
                                )
                            }
                            is MermaidPreviewState.Ready -> Text(
                                "${state.width} × ${state.height}",
                                color = palette.textDim.toComposeColor(),
                                fontSize = 10.5.sp,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.menuBg.toComposeColor())
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                            is MermaidPreviewState.Error -> Text(
                                if (state.message.isBlank()) stringResource(R.string.mermaid_source_empty) else state.message,
                                color = palette.danger.toComposeColor(),
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(androidx.compose.ui.graphics.Color(bgColor)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                var loaded = false
                                val wv = WebView(ctx).apply {
                                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = false
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.blockNetworkLoads = true
                                    settings.setSupportZoom(false)
                                    settings.builtInZoomControls = false
                                    settings.displayZoomControls = false
                                    settings.loadWithOverviewMode = true
                                    settings.useWideViewPort = true
                                    settings.textZoom = 100
                                    settings.javaScriptCanOpenWindowsAutomatically = false
                                    settings.setGeolocationEnabled(false)
                                    settings.mediaPlaybackRequiresUserGesture = true
                                    isVerticalScrollBarEnabled = false
                                    isHorizontalScrollBarEnabled = false
                                    overScrollMode = View.OVER_SCROLL_NEVER
                                    isFocusable = false
                                    isFocusableInTouchMode = false
                                    isLongClickable = false
                                    setOnLongClickListener { true }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                                            result?.cancel()
                                            return true
                                        }
                                        override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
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
                                            if (url.scheme == "data" || url.scheme == "blob") return null
                                            if (url.host?.lowercase() == MERMAID_HOST && url.path == MERMAID_SCRIPT_PATH) {
                                                val stream = runCatching { ctx.assets.open("mermaid/mermaid.min.js") }.getOrNull()
                                                    ?: return blockedMermaidResponse()
                                                val headers = HashMap<String, String>(4)
                                                headers["Cache-Control"] = "no-store"
                                                headers["X-Content-Type-Options"] = "nosniff"
                                                return WebResourceResponse("application/javascript", "utf-8", 200, "OK", headers, stream)
                                            }
                                            return blockedMermaidResponse()
                                        }

                                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                                        override fun onPageFinished(view: WebView, url: String?) {
                                            if (!loaded) {
                                                loaded = true
                                                webReady = true
                                            }
                                        }
                                    }
                                    loadDataWithBaseURL("https://$MERMAID_HOST/", MERMAID_HTML, "text/html", "utf-8", null)
                                }
                                webViewRef[0] = wv
                                wv
                            },
                            onRelease = { wv ->
                                if (webViewRef[0] === wv) webViewRef[0] = null
                                runCatching { wv.stopLoading() }
                                runCatching { wv.destroy() }
                            },
                        )
                        when (val state = previewState) {
                            is MermaidPreviewState.Loading -> if (renderedId == 0) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(color = palette.accent.toComposeColor(), modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                                    Text(stringResource(R.string.mermaid_rendering), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                                }
                            }
                            is MermaidPreviewState.Error -> if (state.message.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .padding(16.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.menuBg.toComposeColor())
                                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                ) {
                                    Text(
                                        state.message,
                                        color = palette.textDim.toComposeColor(),
                                        fontSize = 12.5.sp,
                                    )
                                }
                            }
                            is MermaidPreviewState.Ready -> Unit
                        }
                    }
                }
            }

            val err = saveError
            if (err != null) {
                Text(err, color = palette.danger.toComposeColor(), fontSize = 12.sp)
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(R.string.mermaid_hint),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { if (!saving) editor.closeMermaidEditor() }, enabled = !saving) {
                    Text(stringResource(R.string.cancel))
                }
                MermaidPrimaryButton(
                    enabled = canSubmit(),
                    saving = saving,
                    label = stringResource(if (editingItem != null) R.string.mermaid_update_action else R.string.mermaid_insert_action),
                    onClick = { submit() },
                )
            }
        }
    }
}

@Composable
private fun MermaidPrimaryButton(
    enabled: Boolean,
    saving: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val active = enabled || saving
    val shape = RoundedCornerShape(10.dp)
    val bg = if (active) palette.selectionBackground else palette.surface
    val fg = if (active) palette.selectionForeground else palette.disabled
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (saving) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CircularProgressIndicator(color = fg.toComposeColor(), modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.mermaid_saving), color = fg.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        } else {
            Text(label, color = fg.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun MermaidChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val bg = if (selected) palette.selectionBackground else palette.surface
    val edge = if (selected) palette.accent else palette.border
    val fg = if (selected) palette.selectionForeground else palette.text
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg.toComposeColor())
            .border(1.dp, edge.toComposeColor(), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = (if (enabled) fg else palette.disabled).toComposeColor(),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

private fun mermaidTemplateLabel(id: String): Int = when (id) {
    "sequence" -> R.string.mermaid_template_sequence
    "class" -> R.string.mermaid_template_class
    "state" -> R.string.mermaid_template_state
    "er" -> R.string.mermaid_template_er
    "gantt" -> R.string.mermaid_template_gantt
    "pie" -> R.string.mermaid_template_pie
    "mindmap" -> R.string.mermaid_template_mindmap
    else -> R.string.mermaid_template_flowchart
}

private fun mermaidThemeLabel(theme: String): Int = when (theme) {
    "neutral" -> R.string.mermaid_theme_neutral
    "dark" -> R.string.mermaid_theme_dark
    "forest" -> R.string.mermaid_theme_forest
    "base" -> R.string.mermaid_theme_base
    else -> R.string.mermaid_theme_default
}

private fun mermaidBackgroundColor(theme: String): Int = when (theme) {
    "dark" -> 0xFF1F2020.toInt()
    "neutral" -> 0xFFF5F5F5.toInt()
    "forest" -> 0xFFF4FBF4.toInt()
    else -> 0xFFFFFFFF.toInt()
}

private fun blockedMermaidResponse(): WebResourceResponse =
    WebResourceResponse(
        "text/plain",
        "utf-8",
        403,
        "Forbidden",
        mapOf("Cache-Control" to "no-store"),
        ByteArrayInputStream(ByteArray(0)),
    )

private suspend fun evaluateMermaidJs(wv: WebView, script: String): String? {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        return withContext(Dispatchers.Main) { evaluateMermaidJs(wv, script) }
    }
    return suspendCancellableCoroutine { cont ->
        try {
            wv.evaluateJavascript(script) { value ->
                if (cont.isActive) cont.resume(value)
            }
        } catch (_: Throwable) {
            if (cont.isActive) cont.resume(null)
        }
    }
}

private suspend fun awaitMermaidJsObject(
    wv: WebView,
    getter: String,
    expectedId: Int,
    timeoutMs: Long,
): JSONObject? {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (SystemClock.uptimeMillis() < deadline) {
        val raw = evaluateMermaidJs(wv, getter)
        if (!raw.isNullOrBlank() && raw != "null") {
            val obj = runCatching { JSONObject(raw) }.getOrNull()
            if (obj != null && obj.optInt("id", -1) == expectedId) return obj
        }
        delay(35)
    }
    return null
}

private suspend fun renderMermaidDiagram(
    wv: WebView,
    id: Int,
    source: String,
    theme: String,
): JSONObject? {
    val call = "if (window.__mermaidRender) { window.__mermaidRender($id, ${JSONObject.quote(source)}, ${JSONObject.quote(theme)}); } " +
        "else { window.__mermaidResult = { id: $id, ok: false, error: 'Mermaid engine unavailable' }; }"
    evaluateMermaidJs(wv, call)
    return awaitMermaidJsObject(wv, "window.__mermaidResult", id, 20_000L)
}

private suspend fun rasterizeMermaidDiagram(
    wv: WebView,
    id: Int,
    maxSide: Int,
): JSONObject? {
    val call = "if (window.__mermaidRaster) { window.__mermaidRaster($id, $maxSide); } " +
        "else { window.__mermaidPng = { id: $id, ok: false, error: 'Mermaid engine unavailable' }; }"
    evaluateMermaidJs(wv, call)
    val result = awaitMermaidJsObject(wv, "window.__mermaidPng", id, 30_000L)
    evaluateMermaidJs(wv, "window.__mermaidPng = null;")
    return result
}

private fun captureMermaidWebView(wv: WebView, bgColor: Int): Triple<ByteArray, Int, Int>? {
    val w = wv.width
    val h = wv.height
    if (w <= 0 || h <= 0 || w > 4096 || h > 4096) return null
    val bmp = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
    return try {
        val canvas = Canvas(bmp)
        canvas.drawColor(bgColor)
        runCatching { wv.draw(canvas) }.getOrNull() ?: return null
        val out = ByteArrayOutputStream()
        if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) return null
        Triple(out.toByteArray(), w, h)
    } catch (_: Throwable) {
        null
    } finally {
        if (!bmp.isRecycled) runCatching { bmp.recycle() }
    }
}

private fun isPngBytes(bytes: ByteArray): Boolean {
    if (bytes.size < 8) return false
    val sig = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
    for (i in sig.indices) if (bytes[i] != sig[i]) return false
    return true
}


/** Result of rendering Mermaid source headlessly through the bundled offline engine. */
internal data class MermaidRenderOutput(
    val png: ByteArray? = null,
    val width: Int = 0,
    val height: Int = 0,
    val error: String? = null,
)

/**
 * Renders [source] with the same sandboxed, network-blocked WebView host and bundled
 * mermaid.min.js the Mermaid code editor uses, returning the marked-ready PNG bytes and size.
 * Holds one temporary WebView only for the duration of the render and destroys it afterwards.
 */
@SuppressLint("SetJavaScriptEnabled")
internal suspend fun renderMermaidOffline(context: Context, source: String, theme: String): MermaidRenderOutput = withContext(Dispatchers.Main) {
    val trimmed = MermaidPng.normalizeSource(source)
    val cleanTheme = MermaidPng.normalizeTheme(theme)
    if (trimmed.isEmpty()) return@withContext MermaidRenderOutput(error = "Missing Mermaid source")
    var web: WebView? = null
    var attached: ViewGroup? = null
    try {
        val loaded = CompletableDeferred<Unit>()
        val wv = WebView(context).also { web = it }.apply {
            setBackgroundColor(mermaidBackgroundColor(cleanTheme))
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = false
                databaseEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                blockNetworkLoads = true
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                loadWithOverviewMode = true
                useWideViewPort = true
                textZoom = 100
                javaScriptCanOpenWindowsAutomatically = false
                setGeolocationEnabled(false)
                mediaPlaybackRequiresUserGesture = true
                cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
            }
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFocusable = false
            isFocusableInTouchMode = false
            isLongClickable = false
            setOnLongClickListener { true }
            webChromeClient = object : WebChromeClient() {
                override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    result?.cancel()
                    return true
                }
                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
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
                    if (url.scheme == "data" || url.scheme == "blob") return null
                    if (url.host?.lowercase() == MERMAID_HOST && url.path == MERMAID_SCRIPT_PATH) {
                        val stream = runCatching { context.assets.open("mermaid/mermaid.min.js") }.getOrNull()
                            ?: return blockedMermaidResponse()
                        val headers = HashMap<String, String>(4)
                        headers["Cache-Control"] = "no-store"
                        headers["X-Content-Type-Options"] = "nosniff"
                        return WebResourceResponse("application/javascript", "utf-8", 200, "OK", headers, stream)
                    }
                    return blockedMermaidResponse()
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                override fun onPageFinished(view: WebView, url: String?) {
                    if (!loaded.isCompleted) loaded.complete(Unit)
                }
            }
            measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, 1080, 1080)
        }
        val decor = ((context as? Activity)?.window?.decorView) as? ViewGroup
        if (decor != null) {
            runCatching {
                // Invisible but laid out, so SVG getBBox/DOM layout compute without showing a window.
                wv.visibility = View.INVISIBLE
                val lp: ViewGroup.LayoutParams = if (decor is android.widget.FrameLayout) {
                    android.widget.FrameLayout.LayoutParams(1080, 1080)
                } else {
                    ViewGroup.LayoutParams(1080, 1080)
                }
                decor.addView(wv, lp)
                attached = decor
            }
        }
        wv.loadDataWithBaseURL("https://$MERMAID_HOST/", MERMAID_HTML, "text/html", "utf-8", null)
        if (withTimeoutOrNull(15_000L) { loaded.await() } == null) {
            return@withContext MermaidRenderOutput(error = "Mermaid engine timed out")
        }
        val id = 1
        val rendered = withTimeoutOrNull(20_000L) { renderMermaidDiagram(wv, id, trimmed, cleanTheme) }
            ?: return@withContext MermaidRenderOutput(error = "Mermaid rendering timed out")
        if (!rendered.optBoolean("ok")) {
            val msg = rendered.optString("error").trim()
            return@withContext MermaidRenderOutput(error = msg.ifEmpty { "Could not render Mermaid diagram" })
        }
        var width = rendered.optInt("width", 1).coerceAtLeast(1)
        var height = rendered.optInt("height", 1).coerceAtLeast(1)
        var png: ByteArray? = null
        val raster = withTimeoutOrNull(30_000L) { rasterizeMermaidDiagram(wv, id, MERMAID_MAX_RASTER_SIDE) }
        if (raster != null && raster.optBoolean("ok")) {
            val b64 = raster.optString("png")
            if (b64.isNotEmpty()) {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                }
                if (decoded != null && decoded.size in 16..MERMAID_MAX_PNG_BYTES && isPngBytes(decoded)) {
                    png = decoded
                    width = raster.optInt("width", width).coerceAtLeast(1)
                    height = raster.optInt("height", height).coerceAtLeast(1)
                }
            }
        }
        if (png == null) {
            val fallback = captureMermaidWebView(wv, mermaidBackgroundColor(cleanTheme))
            if (fallback != null) {
                png = fallback.first
                width = fallback.second
                height = fallback.third
            }
        }
        val bytes = png ?: return@withContext MermaidRenderOutput(error = "Could not export the Mermaid diagram image")
        MermaidRenderOutput(png = bytes, width = width, height = height)
    } catch (t: Throwable) {
        MermaidRenderOutput(error = t.message ?: "Could not render Mermaid diagram")
    } finally {
        web?.let { wv ->
            runCatching { attached?.removeView(wv) }
            runCatching { wv.stopLoading() }
            runCatching { wv.destroy() }
        }
    }
}
