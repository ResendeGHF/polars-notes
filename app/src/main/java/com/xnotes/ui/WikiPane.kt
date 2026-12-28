package com.xnotes.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xnotes.R
import com.xnotes.core.model.Rgba
import com.xnotes.platform.ReaderHtml
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val WIKI_BASE = "https://polars.wiki/wiki/"
private const val WIKI_HOST = "polars.wiki"
private const val WIKI_INDEX = "index"

/**
 * The in-app Markdown wiki, reached from About. Pages live in `assets/wiki/<locale>` and link to
 * one another with ordinary relative Markdown links. Links stay inside the app; a small set of
 * `polars://` links open Preferences, replay setup, or start the interactive tutorial.
 */
@Composable
fun WikiPane(
    editor: Editor,
    onOpenPreferences: () -> Unit,
    onRunSetup: () -> Unit,
    onStartTutorial: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val config = LocalConfiguration.current
    val locale = when {
        config.locales[0].language.equals("pt", ignoreCase = true) -> "pt-BR"
        config.locales[0].language.equals("zh", ignoreCase = true) -> "zh-Hans"
        else -> "en"
    }
    var stack by remember { mutableStateOf(listOf(WIKI_INDEX)) }
    val page = stack.last()
    BackHandler {
        if (stack.size > 1) stack = stack.dropLast(1) else onClose()
    }
    val markdown by produceState<String?>(null, page, locale) {
        value = withContext(Dispatchers.IO) { loadWikiMarkdown(context, page, locale) }
    }
    fun openPage(raw: String) {
        val clean = raw.substringBefore('#').trim().trim('/').removeSuffix(".md")
        if (clean.isEmpty() || !clean.matches(Regex("[a-z0-9-]+"))) return
        if (clean != page) stack = stack + clean
    }
    fun handleLink(raw: String) {
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return
        when (uri.scheme?.lowercase()) {
            "polars" -> when ((uri.host ?: uri.path?.trim('/') ?: "").lowercase()) {
                "preferences" -> onOpenPreferences()
                "setup" -> onRunSetup()
                "tutorial" -> onStartTutorial()
                "close" -> onClose()
            }
            "http", "https" -> {
                if (uri.host.equals(WIKI_HOST, ignoreCase = true)) {
                    val path = uri.path.orEmpty()
                    if (path.contains("/")) openPage(path.substringAfterLast('/'))
                } else {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        }
    }
    val colors = remember(palette) {
        ReaderHtml.Colors(
            background = Rgba.toHex(palette.bg),
            text = Rgba.toHex(palette.text),
            muted = Rgba.toHex(palette.textDim),
            accent = Rgba.toHex(palette.accent),
            surface = Rgba.toHex(palette.surface),
            border = Rgba.toHex(palette.border),
        )
    }
    val labels = remember(context) {
        ReaderHtml.Labels(empty = context.getString(R.string.reader_empty))
    }
    val html = remember(markdown, colors, labels) {
        markdown?.let { ReaderHtml.page(ReaderHtml.markdown(it, labels), colors) }
    }
    val wikiTitle = stringResource(R.string.wiki_title)
    val pageTitle = remember(markdown, wikiTitle) {
        markdown?.lineSequence()?.firstOrNull { it.startsWith("# ") }?.removePrefix("# ")?.trim()
            ?: wikiTitle
    }
    Column(Modifier.fillMaxSize().background(palette.bg.toComposeColor())) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).background(palette.panel.toComposeColor())
                .padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                if (stack.size > 1) stack = stack.dropLast(1) else onClose()
            }) {
                Icon(
                    XnotesIcons.prev,
                    stringResource(R.string.back),
                    tint = palette.text.toComposeColor(),
                    modifier = Modifier.size(24.dp),
                )
            }
            Icon(
                XnotesIcons.bookOpen,
                null,
                tint = palette.accent.toComposeColor(),
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    pageTitle,
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.wiki_title),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
        val pageHtml = html
        if (pageHtml == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            WikiWebView(
                html = pageHtml,
                background = palette.bg.toComposeColor(),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                onLink = ::handleLink,
            )
        }
    }
}

private suspend fun loadWikiMarkdown(context: Context, page: String, locale: String): String {
    val safe = page.takeIf { it.matches(Regex("[a-z0-9-]+")) } ?: WIKI_INDEX
    val candidates = if (locale == "en") listOf("en") else listOf(locale, "en")
    val text = withContext(Dispatchers.IO) {
        candidates.firstNotNullOfOrNull { loc ->
            runCatching { context.assets.open("wiki/$loc/$safe.md").use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        }
    }
    return text ?: "# ${safe.replace('-', ' ')}\n\n[Back to index](index.md)"
}

@Composable
private fun WikiWebView(html: String, background: Color, modifier: Modifier, onLink: (String) -> Unit) {
    val linkNow = rememberUpdatedState(onLink)
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.setSupportZoom(true)
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.loadWithOverviewMode = false
                settings.useWideViewPort = true
                overScrollMode = View.OVER_SCROLL_ALWAYS
                isFocusable = true
                isFocusableInTouchMode = true
                setBackgroundColor(background.toArgb())
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url.toString()
                        val uri = request.url
                        if (url == "about:blank") return false
                        if (uri.scheme?.lowercase() != "https") return true
                        if (uri.host.equals(WIKI_HOST, ignoreCase = true) &&
                            (uri.path.isNullOrEmpty() || uri.path == "/" || uri.path == "/wiki/")) return false
                        linkNow.value(url)
                        return true
                    }
                }
            }
        },
        update = { wv ->
            wv.setBackgroundColor(background.toArgb())
            if (wv.tag != html) {
                wv.tag = html
                wv.scrollTo(0, 0)
                wv.loadDataWithBaseURL(WIKI_BASE, html, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() },
    )
}
