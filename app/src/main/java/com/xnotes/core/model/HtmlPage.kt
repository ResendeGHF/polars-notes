package com.xnotes.core.model

import com.xnotes.core.geometry.Rect
import com.xnotes.format.BoundedInput
import com.xnotes.format.BoundedZip
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

/**
 * A dedicated interactive HTML page. The page keeps its imported site as a loose set of static
 * files in [directory] (index.html + local js/css/images), with [entry] naming the document to load.
 * [snapshotFile] is the latest captured raster used whenever the page is not actively running,
 * in page overviews/thumbnails, and in image/PDF exports.
 *
 * The runtime never hands a JavaScript bridge or file-system API to the page. It is loaded only
 * while the page is the active page, then stopped and replaced by its snapshot.
 */
class HtmlPage(
    var title: String,
    /** Extracted static site directory on disk; null when a saved page's assets were unavailable. */
    var directory: File?,
    /** Entry document relative to [directory], e.g. `index.html` or `sim/index.html`. */
    var entry: String = "index.html",
    /** Original link when imported from a URL, for the placeholder card. */
    var sourceUrl: String? = null,
    /** Whether the page may fetch external network resources. Off by default (offline-first). */
    var allowNetwork: Boolean = false,
    /** Latest captured WebView raster, or null before the first snapshot. */
    var snapshotFile: File? = null,
    /** Bumped every time [snapshotFile] is replaced so cached page surfaces know to rebuild. */
    var snapshotRevision: Int = 0,
) {
    val entryFile: File? get() = directory?.let { File(it, entry) }
}

/** Shared page-space geometry for an interactive HTML page: a host header above the simulation body. */
object HtmlPageLayout {
    const val HEADER_FRACTION = 0.065
    const val MIN_HEADER = 24.0

    /** Host chrome strip height in page-space content pixels. */
    fun headerHeight(page: Page): Double {
        val byHeight = page.height * HEADER_FRACTION
        val byWidth = page.width * 0.085
        return maxOf(MIN_HEADER, minOf(byHeight, byWidth)).coerceAtMost(page.height * 0.2)
    }

    /** Where the interactive body/snapshot sits on the page (below the host header). */
    fun bodyRect(page: Page): Rect {
        val top = headerHeight(page)
        return Rect(0.0, top, page.width, (page.height - top).coerceAtLeast(1.0))
    }

    fun headerRect(page: Page): Rect = Rect(0.0, 0.0, page.width, headerHeight(page))

    /**
     * Fixed physical viewport resolution for a page's HTML body, proportional to the page's own
     * size/orientation (never to the current canvas zoom). The WebView is laid out once at this
     * size and scaled as a whole, so zooming never reflows/resizes the page's elements.
     */
    fun viewportPx(page: Page, maxSide: Int = 2048): Pair<Int, Int> {
        val body = bodyRect(page)
        val w = body.w.coerceAtLeast(1.0)
        val h = body.h.coerceAtLeast(1.0)
        val longest = maxOf(w, h)
        val scale = if (longest > maxSide) maxSide / longest else 1.0
        return (w * scale).roundToInt().coerceAtLeast(1) to (h * scale).roundToInt().coerceAtLeast(1)
    }

    /**
     * Physical WebView raster resolution for a fixed CSS viewport returned by [viewportPx].
     * The CSS viewport stays identical (so layout never changes); the physical backing is bounded
     * by [maxAreaPixels] and [maxSide] so WebView tiles, snapshots and the view drawing cache
     * always stay within a practical memory budget (avoiding Chromium tile-memory loss and partial
     * captures), while smaller pages can render slightly above 1× for crisper zooming. Pages
     * larger than the budget render slightly below 1× without reflowing.
     */
    fun renderPx(
        cssW: Int,
        cssH: Int,
        maxSide: Int = 3584,
        maxAreaPixels: Int = 3_000_000,
    ): Pair<Int, Int> {
        val w = cssW.coerceAtLeast(1)
        val h = cssH.coerceAtLeast(1)
        val longest = maxOf(w, h)
        val area = w.toDouble() * h.toDouble()
        val sideScale = maxSide.toDouble() / longest
        val areaScale = kotlin.math.sqrt(maxAreaPixels.coerceAtLeast(1).toDouble() / area)
        val scale = minOf(1.25, sideScale, areaScale).coerceAtLeast(0.05)
        return (w * scale).roundToInt().coerceAtLeast(1) to (h * scale).roundToInt().coerceAtLeast(1)
    }

    /** Fit [srcW]×[srcH] inside [dst] preserving aspect ratio, centred. */
    fun fit(srcW: Int, srcH: Int, dst: Rect): Rect {
        if (srcW <= 0 || srcH <= 0 || dst.w <= 0.0 || dst.h <= 0.0) return dst
        val s = minOf(dst.w / srcW, dst.h / srcH)
        val w = srcW * s
        val h = srcH * s
        return Rect(dst.x + (dst.w - w) / 2.0, dst.y + (dst.h - h) / 2.0, w, h)
    }
}

/** What an HTML page export does with interactive pages. */
enum class HtmlExportMode { IMAGE, EXCLUDE, PLACEHOLDER }

/**
 * Safe handling of loose HTML page sites: bounded import (single .html or .zip), path-traversal
 * rejection, deterministic bundle asset walks and MIME lookup for the local-only WebView loader.
 */
object HtmlPageAssets {
    const val MAX_HTML_BYTES = 16L shl 20
    const val MAX_ENTRY_BYTES = 32L shl 20
    const val MAX_TOTAL_BYTES = 96L shl 20
    const val MAX_ENTRIES = 512
    const val MAX_RELATIVE_LENGTH = 240
    const val BUNDLE_ROOT = "assets/html-"
    const val BUNDLE_SNAPSHOT = "assets/html-snapshot-"

    private val LIMITS = BoundedZip.Limits(
        maxEntries = MAX_ENTRIES,
        maxEntryBytes = MAX_ENTRY_BYTES,
        maxTotalBytes = MAX_TOTAL_BYTES,
        maxRatio = 200.0,
    )

    /** Normalize and validate a ZIP/relative path, or null when it could escape its root. */
    fun safeRelative(raw: String): String? {
        if (raw.isEmpty() || raw.length > MAX_RELATIVE_LENGTH) return null
        if (raw.any { it.code < 0x20 || it.code == 0x7f }) return null
        var s = raw.replace('\\', '/')
        while (s.startsWith("./")) s = s.substring(2)
        if (s.startsWith("/")) return null
        if (s.endsWith("/")) s = s.dropLast(1)
        if (s.isEmpty()) return null
        val parts = s.split('/')
        if (parts.size > 12) return null
        for (part in parts) {
            if (part.isEmpty() || part == "." || part == ".." || part.length > 120) return null
            if (part.contains(':')) return null
        }
        return parts.joinToString("/")
    }

    fun isBundleRoot(name: String): Boolean =
        name.startsWith(BUNDLE_ROOT) && name.removePrefix(BUNDLE_ROOT).let { it.length == 3 && it.all(Char::isDigit) }

    fun isSnapshotEntry(name: String): Boolean =
        name.startsWith(BUNDLE_SNAPSHOT) && name.endsWith(".png") && name.removePrefix(BUNDLE_SNAPSHOT).removeSuffix(".png").let { it.length == 3 && it.all(Char::isDigit) }

    fun assetRootOf(name: String): String? {
        if (!name.startsWith(BUNDLE_ROOT)) return null
        val slash = name.indexOf('/', BUNDLE_ROOT.length)
        if (slash <= BUNDLE_ROOT.length) return null
        val root = name.substring(0, slash)
        return root.takeIf { isBundleRoot(it) }
    }

    fun isMacJunk(rel: String): Boolean =
        rel.startsWith("__MACOSX/") || rel == ".DS_Store" || rel.endsWith("/.DS_Store")

    /** All regular files under [dir], as safe relative names in stable order, bounded to the page cap. */
    fun walk(dir: File): List<String> {
        if (!dir.isDirectory) return emptyList()
        val root = runCatching { dir.canonicalFile }.getOrNull() ?: return emptyList()
        val out = ArrayList<String>()
        fun visit(d: File, prefix: String) {
            if (out.size >= MAX_ENTRIES) return
            val children = d.listFiles()?.sortedBy { it.name } ?: return
            for (f in children) {
                if (out.size >= MAX_ENTRIES) return
                val name = f.name
                if (name == "." || name == "..") continue
                val rel = safeRelative(if (prefix.isEmpty()) name else "$prefix/$name") ?: continue
                if (isMacJunk(rel)) continue
                if (f.isDirectory) {
                    visit(f, rel)
                } else if (f.isFile) {
                    val canonical = runCatching { f.canonicalFile }.getOrNull() ?: continue
                    if (canonical.path.startsWith(root.path + File.separator)) out.add(rel)
                }
            }
        }
        visit(root, "")
        return out
    }

    fun resolve(root: File, rel: String): File? {
        val safe = safeRelative(rel) ?: return null
        val rootCanonical = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val file = File(rootCanonical, safe)
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return null
        return canonical.takeIf { it.path.startsWith(rootCanonical.path + File.separator) }
    }

    fun mimeType(rel: String): String = when (rel.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js", "mjs", "cjs" -> "text/javascript"
        "json", "map" -> "application/json"
        "xml" -> "application/xml"
        "txt", "csv", "md", "glsl", "vert", "frag", "obj", "mtl", "svg" ->
            if (rel.endsWith(".svg", ignoreCase = true)) "image/svg+xml" else "text/plain"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "ico" -> "image/x-icon"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "wasm" -> "application/wasm"
        else -> "application/octet-stream"
    }

    fun isTextMime(mime: String): Boolean =
        mime.startsWith("text/") || mime == "application/json" || mime == "application/xml" ||
            mime == "application/javascript" || mime == "image/svg+xml"

    /**
     * Import [input] as an HTML page into a fresh directory under [parent]. Accepts a single HTML
     * document or a ZIP containing index.html plus local assets. Bounded in entries, bytes, path
     * depth and compression ratio; any unsafe entry fails the whole import rather than escaping.
     */
    fun import(input: InputStream, name: String, parent: File): HtmlPage? {
        if (!parent.isDirectory && !parent.mkdirs()) return null
        val dir = File(parent, "html-${UUID.randomUUID()}")
        if (!dir.mkdirs()) return null
        val lower = name.lowercase()
        val title = name.substringBeforeLast('.').ifBlank { "Interactive page" }
        val buffered = BufferedInputStream(input, 64 * 1024)
        buffered.mark(4)
        val m0 = buffered.read()
        val m1 = buffered.read()
        buffered.reset()
        val looksZip = (m0 == 'P'.code && m1 == 'K'.code) || lower.endsWith(".zip")
        try {
            if (!looksZip) {
                if (!lower.endsWith(".html") && !lower.endsWith(".htm") && lower.contains('.')) return fail(dir)
                val bytes = BoundedInput.readAtMost(buffered, MAX_HTML_BYTES) ?: return fail(dir)
                File(dir, "index.html").writeBytes(bytes)
                return HtmlPage(title = title, directory = dir, entry = "index.html")
            }
            val bounded = BoundedZip.Reader(LIMITS)
            var bestEntry: String? = null
            var bestDepth = Int.MAX_VALUE
            ZipInputStream(buffered).use { zis ->
                var entry = bounded.nextEntry(zis)
                var files = 0
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val raw = entry.name
                        val rel = safeRelative(raw)
                        if (rel == null) return fail(dir) // traversal / invalid path: reject the archive
                        if (!isMacJunk(rel)) {
                            if (++files > MAX_ENTRIES) return fail(dir)
                            val out = resolve(dir, rel) ?: return fail(dir)
                            out.parentFile?.mkdirs()
                            FileOutputStream(out).use { bounded.copyTo(zis, it) }
                            val lname = rel.substringAfterLast('/').lowercase()
                            if (lname == "index.html" || lname == "index.htm") {
                                val depth = rel.count { it == '/' }
                                if (depth < bestDepth || (depth == bestDepth && rel < (bestEntry ?: ""))) {
                                    bestDepth = depth
                                    bestEntry = rel
                                }
                            }
                        }
                    }
                    bounded.drain(zis)
                    zis.closeEntry()
                    entry = bounded.nextEntry(zis)
                }
            }
            val entryName = bestEntry ?: findShallowestHtml(dir) ?: return fail(dir)
            return HtmlPage(title = title, directory = dir, entry = entryName)
        } catch (_: Throwable) {
            return fail(dir)
        } finally {
            runCatching { buffered.close() }
        }
    }

    private fun findShallowestHtml(dir: File): String? =
        walk(dir).filter { it.endsWith(".html", true) || it.endsWith(".htm", true) }
            .minWithOrNull(compareBy<String>({ it.count { c -> c == '/' } }, { it }))

    private val VIEWPORT_META = Regex("(?is)<meta\\b[^>]*\\bname\\s*=\\s*(['\"]?)viewport\\1[^>]*>")
    private val HEAD_CLOSE = Regex("(?is)</head\\s*>")
    private val HEAD_OPEN = Regex("(?is)<head\\b[^>]*>")
    private val HTML_OPEN = Regex("(?is)<html\\b[^>]*>")

    /**
     * Force a local HTML document to the page's fixed CSS viewport (width × height in page units)
     * so it lays out like a browser window of exactly the page's size/proportion. Replaces any
     * author viewport meta and resets default body margin, while leaving document overflow
     * scrollable so content taller or wider than the page can be reached rather than clipped.
     */
    fun fitDocumentToViewport(html: String, viewportW: Int, viewportH: Int): String {
        val w = viewportW.coerceAtLeast(1)
        val h = viewportH.coerceAtLeast(1)
        val injected = "<meta name=\"viewport\" content=\"width=$w, height=$h, user-scalable=no\">" +
            "<style id=\"xnotes-html-fit\">html,body{margin:0!important;padding:0!important;width:100%!important;}" +
            "body{min-height:100vh!important;}</style>"
        var out = VIEWPORT_META.replace(html, "")
        val close = HEAD_CLOSE.find(out)
        out = if (close != null) {
            out.substring(0, close.range.first) + injected + out.substring(close.range.first)
        } else {
            val open = HEAD_OPEN.find(out)
            if (open != null) {
                out.substring(0, open.range.last + 1) + injected + out.substring(open.range.last + 1)
            } else {
                val root = HTML_OPEN.find(out)
                if (root != null) {
                    out.substring(0, root.range.last + 1) + "<head>$injected</head>" + out.substring(root.range.last + 1)
                } else injected + out
            }
        }
        return out
    }

    private fun fail(dir: File): HtmlPage? {
        runCatching { dir.deleteRecursively() }
        return null
    }
}
