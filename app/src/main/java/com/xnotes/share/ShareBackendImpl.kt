package com.xnotes.share

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.insets
import com.xnotes.core.model.resolvedInvertColors
import com.xnotes.core.model.resolvedPageColor
import com.xnotes.core.util.DocumentKind
import com.xnotes.core.util.FileIds
import com.xnotes.core.vault.VaultNames
import com.xnotes.format.DocumentCodec
import com.xnotes.platform.AndroidImageCodec
import com.xnotes.platform.AndroidTextMeasurer
import com.xnotes.platform.FileIdentity
import com.xnotes.platform.PdfExporter
import com.xnotes.platform.PdfSource
import com.xnotes.settings.SettingsRepository
import java.io.File
import java.io.FileOutputStream

/**
 * [ShareServer.ShareBackend] over the app's storage: the granted SAF browse
 * root plus standalone PDFs next to the notes.
 *
 * Commit semantics: every version exposed here derives from the *stored*
 * file's size+mtime stamp, which only moves after a full write lands (the
 * editor persists via temp-encode-then-copy). Mid-stroke states live in RAM
 * and are never visible to this backend, so `/api/watch` and the PDF cache
 * only ever surface committed content — no live stroke streaming by design.
 * A small debounce in [startWatching] additionally guards against reading a
 * file mid-copy on flaky providers.
 */
class ShareBackendImpl(private val appContext: Context) : ShareServer.ShareBackend {

    private val saveLock = Any()
    private val monitorObj = Object()
    private val pdfCacheDir = File(appContext.cacheDir, "share-pdf").apply { mkdirs() }
    private val tmpDir = File(appContext.cacheDir, "share-tmp").apply { mkdirs() }
    private val grants: com.xnotes.share.db.GrantSource = com.xnotes.share.db.DeviceGrants.of(appContext)

    /** URIs recently served or watched; the commit poller only stats these. */
    private val observed = LinkedHashMap<String, String>()
    private var watching = false

    private val codec: DocumentCodec by lazy {
        DocumentCodec(AndroidImageCodec(), AndroidTextMeasurer())
    }

    private val linkIndex by lazy { com.xnotes.platform.NoteLinkIndex(appContext) }

    // --- ShareBackend ---

    private fun uriForId(id: String): String? = FileIdentity.uriForId(id)

    private fun versionOfUri(uri: String): String? {
        val stamp = stampOf(uri) ?: return null
        return ShareProtocol.etagFor(stamp.first, stamp.second)
    }

    override fun versionOf(uri: String): String? {
        val id = uri
        val resolved = uriForId(id) ?: return null
        if (!covered(id, resolved)) return null
        return versionOfUri(resolved)
    }

    override fun browseRootSet(): Boolean = browseRoot() != null

    /** Shared directly, or through an ancestor folder granted by its own stable id. */
    private fun covered(id: String, resolvedUri: String): Boolean {
        if (grants.isShared(id)) return true
        val root = browseRoot() ?: return false
        val tree = Uri.parse(root)
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return false
        val docId = runCatching { DocumentsContract.getDocumentId(Uri.parse(resolvedUri)) }.getOrNull() ?: return false
        val shared = grants.sharedUris()
        if (shared.isEmpty()) return false
        var at = docId.substringBeforeLast('/', "")
        while (at.isNotEmpty()) {
            val ancestorUri = DocumentsContract.buildDocumentUriUsingTree(tree, at).toString()
            val ancestorId = FileIdentity.idForUri(ancestorUri)
            if (ancestorId != null && ancestorId in shared) return true
            if (at == rootId) break
            val next = at.substringBeforeLast('/', "")
            if (next == at) break
            at = next
        }
        return false
    }

    override fun isShared(uri: String): Boolean {
        val resolved = uriForId(uri) ?: return false
        return covered(uri, resolved)
    }

    override fun displayNameFor(id: String): String? {
        val uri = uriForId(id) ?: return null
        return displayNameOf(uri)
    }

    override fun pdfBytes(uri: String): ShareServer.PdfSnapshot? {
        val id = uri
        val resolved = uriForId(id) ?: return null
        if (!covered(id, resolved)) return null
        val name = displayNameOf(resolved) ?: return null
        val version = versionOfUri(resolved) ?: return null
        touch(id, version)
        return when (kindOf(name)) {
            "pdf" -> {
                val bytes = readUri(resolved, 64L * 1024 * 1024) ?: return null
                ShareServer.PdfSnapshot(bytes, version, ensurePdfName(name))
            }
            "note" -> cachedNotePdf(resolved, name, version) ?: return null
            else -> null
        }
    }

    override fun rawBytes(uri: String): ShareServer.RawSnapshot? {
        val id = uri
        val resolved = uriForId(id) ?: return null
        if (!covered(id, resolved)) return null
        val name = displayNameOf(resolved) ?: return null
        val version = versionOfUri(resolved) ?: return null
        val bytes = readUri(resolved, 64L * 1024 * 1024) ?: return null
        val mime = when (kindOf(name)) {
            "pdf" -> "application/pdf"
            "note" -> "application/x-xnote"
            else -> "application/octet-stream"
        }
        return ShareServer.RawSnapshot(bytes, version, name, mime)
    }

    override fun replacePdf(uri: String, bytes: ByteArray, baseVersion: String): ShareServer.ReplaceResult {
        val id = uri
        if (bytes.isEmpty() || bytes.size > ShareProtocol.MAX_PUT_BYTES) {
            return ShareServer.ReplaceResult.Rejected(413, "size out of range")
        }
        if (!bytes.startsWithPdf()) {
            return ShareServer.ReplaceResult.Rejected(415, "not a pdf")
        }
        synchronized(saveLock) {
            val resolved = uriForId(id)
                ?: return ShareServer.ReplaceResult.Rejected(404, "no such file")
            if (!covered(id, resolved)) return ShareServer.ReplaceResult.Rejected(404, "no such file")
            val name = displayNameOf(resolved)
                ?: return ShareServer.ReplaceResult.Rejected(404, "no such file")
            val current = versionOfUri(resolved)
                ?: return ShareServer.ReplaceResult.Rejected(404, "no such file")
            if (current != baseVersion) {
                return ShareServer.ReplaceResult.Rejected(409, "stale base; re-fetch and rebase")
            }
            val ok = when (kindOf(name)) {
                "pdf" -> replaceRawPdf(resolved, bytes)
                "note" -> replaceEmbeddedPdf(resolved, bytes)
                else -> return ShareServer.ReplaceResult.Rejected(415, "canvas replace unsupported")
            }
            if (!ok) return ShareServer.ReplaceResult.Rejected(500, "write failed; device copy kept")
            touchIdentity(id)
            val next = versionOfUri(resolved) ?: current
            touch(id, next)
            synchronized(monitorObj) { (monitorObj as Object).notifyAll() }
            return ShareServer.ReplaceResult.Ok(next)
        }
    }

    override fun monitor(): Any = monitorObj

    // --- commit watcher ---

    /**
     * Start the background commit poller. It re-stats [observed] files every
     * 2 s and, after a 1.5 s debounce re-check, treats a stamp move as a
     * commit: the PDF cache entry is dropped and watchers are woken. Slow,
     * cheap, and independent of the editor's in-memory state.
     */
    fun startWatching() {
        synchronized(this) {
            if (watching) return
            watching = true
        }
        Thread(::pollLoop, "share-watch").apply { isDaemon = true; start() }
    }

    private fun pollLoop() {
        while (true) {
            try {
                Thread.sleep(2_000L)
            } catch (_: InterruptedException) {
                return
            }
            val snapshot: List<Pair<String, String>>
            synchronized(this) { snapshot = observed.toList() }
            if (snapshot.isEmpty()) continue
            var changed = false
            for ((uri, known) in snapshot) {
                val now = versionOf(uri) ?: continue
                if (now == known) continue
                try {
                    Thread.sleep(1_500L) // debounce: the copy must have settled
                } catch (_: InterruptedException) {
                    return
                }
                val settled = versionOf(uri) ?: continue
                if (settled == known) continue
                uriForId(uri)?.let { dropCachedPdf(it) }
                synchronized(this) { observed[uri] = settled }
                changed = true
            }
            if (changed) synchronized(monitorObj) { (monitorObj as Object).notifyAll() }
        }
    }

    // --- PDF export ---

    private fun cachedNotePdf(uri: String, name: String, version: String): ShareServer.PdfSnapshot? {
        val key = cacheKey(uri)
        val cachedFile = File(pdfCacheDir, "$key.pdf")
        val versionFile = File(pdfCacheDir, "$key.version")
        if (cachedFile.exists() && versionFile.readTextOrNull() == version) {
            val bytes = runCatching { cachedFile.readBytes() }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                return ShareServer.PdfSnapshot(bytes, version, ensurePdfName(name))
            }
        }
        val bytes = exportNotePdf(uri) ?: return null
        runCatching {
            val tmp = File(pdfCacheDir, "$key.pdf.tmp")
            FileOutputStream(tmp).use { it.write(bytes) }
            if (!tmp.renameTo(cachedFile)) {
                cachedFile.delete()
                tmp.renameTo(cachedFile)
            }
            File(pdfCacheDir, "$key.version.tmp").writeText(version)
            File(pdfCacheDir, "$key.version.tmp").renameTo(versionFile)
        }
        return ShareServer.PdfSnapshot(bytes, version, ensurePdfName(name))
    }

    /**
     * Render the *stored* bundle to PDF on a worker thread. The source of
     * truth is the committed file bytes, so device edits appear on the
     * desktop exactly when the device's save commits them.
     */
    private fun exportNotePdf(uri: String): ByteArray? = try {
        val bundle = readUri(uri, ShareProtocol.MAX_PUT_BYTES) ?: return null
        val workPdf = File.createTempFile("share-src", ".pdf", tmpDir)
        val workImg = File(tmpDir, "share-img-${System.nanoTime()}").apply { mkdirs() }
        try {
            val doc = bundle.inputStream().use { codec.read(it, workPdf.parentFile, workImg) }
            val source = doc.pdfFile?.let { PdfSource.create(it) }
            try {
                // Templates live in the app process already, but the service can
                // outlive a warm start; init is cheap when already done.
                runCatching { com.xnotes.platform.TemplateLibrary.init(appContext) }
                val out = java.io.ByteArrayOutputStream()
                PdfExporter.export(
                    appContext, doc, source, out,
                    paperColor = { page -> exportPaper(doc, page) },
                    paintRuling = { page, r -> paintExportRuling(doc, page, r) },
                    title = doc.title.ifEmpty { "note" },
                )
                out.toByteArray().takeIf { it.isNotEmpty() }
            } finally {
                source?.close()
            }
        } finally {
            workPdf.delete()
            workImg.deleteRecursively()
        }
    } catch (_: Exception) {
        null
    }

    /**
     * The page as the device shows it: the note's own paper colour (or plain
     * white when it follows the theme, which the server cannot resolve),
     * lightness-inverted together with the ink when inversion is on.
     */
    private fun exportPaper(doc: com.xnotes.core.model.Document, page: com.xnotes.core.model.Page): Rgba {
        val paper = page.resolvedPageColor(doc, null) ?: Rgba(255, 255, 255)
        return if (page.resolvedInvertColors(doc)) paper.inverted() else paper
    }

    /** The note's template ruling over the whole paper, margins included. */
    private fun paintExportRuling(
        doc: com.xnotes.core.model.Document,
        page: com.xnotes.core.model.Page,
        r: com.xnotes.core.pal.Renderer,
    ) {
        val i = page.insets(doc)
        val cover = com.xnotes.core.geometry.Rect(-i.left, -i.top, i.left + page.width + i.right, i.top + page.height + i.bottom)
        com.xnotes.platform.TemplateLibrary.paint(r, doc, page, cover, cover)
        com.xnotes.core.model.OmissionPaint.paint(r, doc, page)
    }

    private fun dropCachedPdf(uri: String) {
        val key = cacheKey(uri)
        File(pdfCacheDir, "$key.pdf").delete()
        File(pdfCacheDir, "$key.version").delete()
    }

    private fun cacheKey(uri: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(uri.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(32)

    // --- PUT writers ---

    /**
     * Run [block] with the stored `.pnote` decoded. Asset files land in an
     * isolated temp dir that is removed afterwards; the returned document
     * must not escape the block with live asset references.
     */
    private inline fun <T> withNoteDoc(uri: String, block: (com.xnotes.core.model.Document) -> T): T? {
        val stored = readUri(uri, ShareProtocol.MAX_PUT_BYTES) ?: return null
        val workDir = File(tmpDir, "share-doc-${System.nanoTime()}").apply { mkdirs() }
        try {
            val doc = stored.inputStream().use { codec.read(it, workDir, workDir) }
            return block(doc)
        } catch (_: Exception) {
            return null
        } finally {
            workDir.deleteRecursively()
        }
    }

    /** Sealed rewrite of [doc] over [uri]: temp-encode, validate, copy, never truncate. */
    private fun storeNoteDoc(uri: String, doc: com.xnotes.core.model.Document): Boolean {
        val tmpNote = File.createTempFile("share-put", ".pnote", tmpDir)
        try {
            FileOutputStream(tmpNote).use { codec.write(doc, it) }
            if (!validates(tmpNote, doc.pages.size)) return false
            return copyFileToUri(tmpNote, uri)
        } catch (_: Exception) {
            return false
        } finally {
            tmpNote.delete()
        }
    }

    /** Swap the embedded source PDF of a `.pnote` bundle, preserving ink and markups on top. */
    private fun replaceEmbeddedPdf(uri: String, bytes: ByteArray): Boolean {
        return try {
            val newPdf = File.createTempFile("share-put", ".pdf", tmpDir)
            try {
                FileOutputStream(newPdf).use { it.write(bytes) }
                withNoteDoc(uri) { doc ->
                    if (doc.pdfFile == null) return@withNoteDoc false
                    doc.pdfFile = newPdf
                    storeNoteDoc(uri, doc)
                } != false
            } finally {
                newPdf.delete()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun replaceRawPdf(uri: String, bytes: ByteArray): Boolean = try {
        val tmp = File.createTempFile("share-put", ".pdf", tmpDir)
        try {
            FileOutputStream(tmp).use { it.write(bytes) }
            copyFileToUri(tmp, uri)
        } finally {
            tmp.delete()
        }
    } catch (_: Exception) {
        false
    }

    private fun validates(tmp: File, expectedPages: Int): Boolean = runCatching {
        tmp.inputStream().use { codec.peek(it)?.pages == expectedPages }
    }.getOrDefault(false)

    // --- companion canvas ---

    override fun canvasInfo(uri: String): ShareServer.ShareBackend.CanvasInfo? {
        val id = uri
        val resolved = uriForId(id) ?: return null
        if (!covered(id, resolved)) return null
        val version = versionOfUri(resolved) ?: return null
        val name = displayNameOf(resolved) ?: return null
        if (kindOf(name) != "note") return null
        val doc = withNoteDoc(resolved) { it } ?: return null
        val pt = 72.0 / doc.dpi
        return ShareServer.ShareBackend.CanvasInfo(
            version = version,
            title = doc.title.ifEmpty { name },
            dpi = doc.dpi,
            pages = doc.pages.map {
                ShareServer.ShareBackend.PageSpec(it.width * pt, it.height * pt)
            },
        )
    }

    override fun pageStrokes(uri: String, page: Int): ShareServer.ShareBackend.StrokesPage? {
        val id = uri
        val resolved = uriForId(id) ?: return null
        if (!covered(id, resolved)) return null
        val version = versionOfUri(resolved) ?: return null
        val name = displayNameOf(resolved) ?: return null
        if (kindOf(name) != "note") return null
        val doc = withNoteDoc(resolved) { it } ?: return null
        if (page !in doc.pages.indices) return null
        val pxToPt = 72.0 / doc.dpi
        val strokes = doc.pages[page].items
            .filterIsInstance<com.xnotes.core.model.Stroke>()
            .mapNotNull { ShareStrokes.toWire(it, pxToPt) }
        return ShareServer.ShareBackend.StrokesPage(strokes, version)
    }

    override fun appendStrokes(
        uri: String,
        page: Int,
        baseVersion: String,
        strokes: List<ShareStrokes.WireStroke>,
    ): ShareServer.ReplaceResult {
        val id = uri
        if (strokes.isEmpty() || strokes.size > ShareStrokes.MAX_STROKES_PER_POST) {
            return ShareServer.ReplaceResult.Rejected(400, "stroke batch out of range")
        }
        synchronized(saveLock) {
            val resolved = uriForId(id) ?: return ShareServer.ReplaceResult.Rejected(404, "no such file")
            if (!covered(id, resolved)) return ShareServer.ReplaceResult.Rejected(404, "no such file")
            val current = versionOfUri(resolved) ?: return ShareServer.ReplaceResult.Rejected(404, "no such file")
            if (current != baseVersion) {
                return ShareServer.ReplaceResult.Rejected(409, "stale base; re-fetch and rebase")
            }
            val name = displayNameOf(resolved) ?: return ShareServer.ReplaceResult.Rejected(404, "no such file")
            if (kindOf(name) != "note") {
                return ShareServer.ReplaceResult.Rejected(415, "strokes need a note")
            }
            val ok = withNoteDoc(resolved) { doc ->
                if (page !in doc.pages.indices) return@withNoteDoc false
                val ptToPx = doc.dpi / 72.0
                val native = strokes.map { ShareStrokes.toNative(it, ptToPx) }
                if (native.any { it == null }) return@withNoteDoc false
                doc.fileId = id
                doc.pages[page].items.addAll(native.filterNotNull())
                storeNoteDoc(resolved, doc)
            } == true
            if (!ok) return ShareServer.ReplaceResult.Rejected(500, "write failed; device copy kept")
            touchIdentity(id)
            val next = versionOfUri(resolved) ?: current
            touch(id, next)
            synchronized(monitorObj) { (monitorObj as Object).notifyAll() }
            return ShareServer.ReplaceResult.Ok(next)
        }
    }

    /**
     * Render one page of the committed snapshot to PNG for the companion
     * canvas background. Raw PDFs render straight from storage; notes render
     * from the cached export (which also carries the device's ink).
     */
    override fun pagePng(uri: String, page: Int, dpi: Int): ShareServer.ShareBackend.PagePng? {
        val id = uri
        if (page < 0 || dpi !in 36..300) return null
        val resolved = uriForId(id) ?: return null
        if (!covered(id, resolved)) return null
        val version = versionOfUri(resolved) ?: return null
        val name = displayNameOf(resolved) ?: return null
        touch(id, version)
        val key = "pg-${cacheKey(resolved)}-$page-$dpi"
        val cachedFile = File(pdfCacheDir, "$key.png")
        val versionFile = File(pdfCacheDir, "$key.version")
        if (cachedFile.exists() && versionFile.readTextOrNull() == version) {
            val bytes = runCatching { cachedFile.readBytes() }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                return ShareServer.ShareBackend.PagePng(bytes, version, page, dpi)
            }
        }
        val bytes = renderPagePng(resolved, name, page, dpi) ?: return null
        runCatching {
            val tmp = File(pdfCacheDir, "$key.png.tmp")
            FileOutputStream(tmp).use { it.write(bytes) }
            if (!tmp.renameTo(cachedFile)) {
                cachedFile.delete()
                tmp.renameTo(cachedFile)
            }
            File(pdfCacheDir, "$key.version.tmp").writeText(version)
            File(pdfCacheDir, "$key.version.tmp").renameTo(versionFile)
        }
        return ShareServer.ShareBackend.PagePng(bytes, version, page, dpi)
    }

    private fun renderPagePng(uri: String, name: String, page: Int, dpi: Int): ByteArray? = try {
        val pfd = when (kindOf(name)) {
            "pdf" -> appContext.contentResolver.openFileDescriptor(Uri.parse(uri), "r")
            "note" -> {
                val version = versionOfUri(uri) ?: return null
                cachedNotePdf(uri, name, version) ?: return null
                val snap = File(pdfCacheDir, "${cacheKey(uri)}.pdf")
                if (!snap.exists()) return null
                android.os.ParcelFileDescriptor.open(snap, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            }
            else -> return null
        } ?: return null
        pfd.use { fd ->
            val renderer = android.graphics.pdf.PdfRenderer(fd)
            try {
                if (page >= renderer.pageCount) return null
                renderer.openPage(page).use { p ->
                    val scale = dpi / 72f
                    val w = (p.width * scale).toInt().coerceIn(1, 4096)
                    val h = (p.height * scale).toInt().coerceIn(1, 4096)
                    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    p.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val out = java.io.ByteArrayOutputStream()
                    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    bmp.recycle()
                    out.toByteArray().takeIf { it.isNotEmpty() }
                }
            } finally {
                renderer.close()
            }
        }
    } catch (_: Exception) {
        null
    }

    // --- SAF helpers ---

    private data class ChildRow(
        val docId: String,
        val uri: String,
        val name: String,
        val isDir: Boolean,
        val size: Long,
        val mtime: Long,
        val id: String,
    )

    /** Reconcile a SAF folder's children with its ids.json sidecar and register the id index. */
    private fun reconcileFolder(treeUri: String, tree: Uri, folderDocId: String, folderUri: String): Pair<String, List<ChildRow>> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderDocId)
        val raw = ArrayList<Triple<String, String, Boolean>>()
        val meta = HashMap<String, Tuple4>()
        runCatching {
            appContext.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: ""
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    // Match Editor's sidecar population: keep other hidden entries tracked so a
                    // companion listing never drops their ids; only the sidecar dir and vault marker
                    // are internal. Hidden rows are filtered out of the visible entry list below.
                    if ((isDir && name == ".xnote") || name == VaultNames.MARKER) continue
                    val size = if (c.isNull(3)) 0L else c.getLong(3)
                    val mtime = if (c.isNull(4)) 0L else c.getLong(4)
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId).toString()
                    raw.add(Triple(childUri, name, isDir))
                    meta[childUri] = Tuple4(docId, size, mtime, isDir)
                }
            }
        }
        val stored = FileIdentity.readPlainFolder(appContext, treeUri, folderDocId) ?: FileIds.Folder()
        val selfId = FileIdentity.idForUri(folderUri)?.takeIf { FileIds.valid(it) }
            ?: stored.selfId.takeIf { FileIds.valid(it) }
            ?: FileIds.newId()
        val live = raw.map { (uri, name, isDir) ->
            val m = meta[uri]!!
            FileIds.Live(name, m.third, m.second, isDir)
        }
        val base = stored.copy(selfId = selfId)
        val rec = FileIds.reconcile(
            base,
            live,
            dirSelfId = { name ->
                val row = raw.firstOrNull { it.second == name && it.third }
                val childId = row?.let { meta[it.first]?.first } ?: ""
                if (childId.isEmpty()) "" else FileIdentity.readPlainFolder(appContext, treeUri, childId)?.selfId.orEmpty()
            },
        )
        if (rec.folder != stored) FileIdentity.writePlainFolder(appContext, treeUri, folderDocId, rec.folder)
        FileIdentity.register(folderUri, selfId, displayNameOf(folderUri).orEmpty(), true, folderDocId)
        val rows = raw.map { (uri, name, isDir) ->
            val m = meta[uri]!!
            val id = rec.idsByName[name] ?: FileIds.newId()
            FileIdentity.register(uri, id, name, isDir, folderDocId)
            ChildRow(m.first, uri, name, isDir, m.second, m.third, id)
        }
        return selfId to rows
    }

    private data class Tuple4(val first: String, val second: Long, val third: Long, val fourth: Boolean)

    /** Expose the shared tree by stable unique file ids; names/paths are resolved from those ids. */
    override fun listEntries(dirUri: String?, onlyShared: Boolean): List<ShareServer.ShareBackend.Entry> {
        val root = browseRoot() ?: return emptyList()
        val treeUri = root
        val tree = Uri.parse(treeUri)
        val rootDocId = DocumentsContract.getTreeDocumentId(tree)
        val dirDocId: String
        val folderUri: String
        if (dirUri.isNullOrEmpty()) {
            dirDocId = rootDocId
            folderUri = DocumentsContract.buildDocumentUriUsingTree(tree, rootDocId).toString()
        } else {
            val resolved = uriForId(dirUri) ?: return emptyList()
            if (!isUnderTree(resolved, root)) return emptyList()
            dirDocId = runCatching { DocumentsContract.getDocumentId(Uri.parse(resolved)) }.getOrNull() ?: return emptyList()
            folderUri = resolved
        }
        if (folderIsInVault(tree, dirDocId)) return emptyList()
        val (_, rows) = reconcileFolder(treeUri, tree, dirDocId, folderUri)
        val shared = grants.sharedUris()
        val sharedDocIds: Set<String> = if (onlyShared) {
            shared.mapNotNull { id -> uriForId(id)?.let { runCatching { DocumentsContract.getDocumentId(Uri.parse(it)) }.getOrNull() } }.toSet()
        } else emptySet()
        val inherited = onlyShared && sharedDocIds.any { sid -> dirDocId == sid || dirDocId.startsWith("$sid/") }
        val out = ArrayList<ShareServer.ShareBackend.Entry>()
        for (row in rows) {
            // Hidden files/folders stay out of the companion picker, like the explorer does.
            if (row.name.startsWith(".")) continue
            // Never expose an encrypted folder or its contents to a companion.
            if (row.isDir && hasVaultMarker(tree, row.docId)) continue
            if (onlyShared && !inherited) {
                val visible = if (row.isDir) {
                    row.id in shared || sharedDocIds.any { sid -> sid == row.docId || sid.startsWith("${row.docId}/") }
                } else {
                    row.id in shared
                }
                if (!visible) continue
            }
            out.add(
                ShareServer.ShareBackend.Entry(
                    row.id, row.name, row.size, row.mtime,
                    if (row.isDir) "dir" else kindOf(row.name), isDir = row.isDir,
                ),
            )
        }
        out.sortWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
        return out
    }

    private fun isUnderTree(fileUri: String, treeUri: String): Boolean = runCatching {
        val f = Uri.parse(fileUri)
        val t = Uri.parse(treeUri)
        if (f.authority != t.authority) return false
        val treeId = DocumentsContract.getTreeDocumentId(t)
        val fileId = DocumentsContract.getDocumentId(f)
        fileId == treeId || fileId.startsWith("$treeId/")
    }.getOrDefault(false)

    private fun browseRoot(): String? = runCatching {
        SettingsRepository(appContext).load().browseRoot
    }.getOrNull()

    private fun kindOf(name: String): String = when {
        name.endsWith(DocumentKind.NOTE.suffix, ignoreCase = true) -> "note"
        name.endsWith(DocumentKind.CANVAS.suffix, ignoreCase = true) -> "canvas"
        name.endsWith(".pdf", ignoreCase = true) -> "pdf"
        else -> "file"
    }

    private fun stampOf(uri: String): Pair<Long, Long>? = runCatching {
        appContext.contentResolver.query(
            Uri.parse(uri),
            arrayOf(
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null, null, null,
        )?.use {
            if (!it.moveToFirst()) return null
            val size = if (it.isNull(0)) -1L else it.getLong(0)
            val mtime = if (it.isNull(1)) 0L else it.getLong(1)
            if (size < 0 && mtime <= 0) null else size to mtime
        }
    }.getOrNull()

    /** Name/size/mtime/kind for one stable id, resolved through the unique-id index. */
    fun statEntry(id: String): ShareServer.ShareBackend.Entry? {
        val uri = uriForId(id) ?: return null
        if (!isUnderTree(uri, browseRoot() ?: return null)) return null
        val name = displayNameOf(uri) ?: return null
        if (name.startsWith(".") && name != VaultNames.MARKER) return null
        val dir = isDirUri(uri)
        val (size, mtime) = if (dir) (-1L to 0L) else stampOf(uri) ?: (-1L to 0L)
        return ShareServer.ShareBackend.Entry(id, name, size, mtime, if (dir) "folder" else kindOf(name), isDir = dir)
    }

    /** Resolve a pre-upgrade URI-keyed grant to the current file's stable id, if present. */
    fun fileIdForLegacyUri(legacyUri: String): String? {
        FileIdentity.idForUri(legacyUri)?.let { return it }
        val root = browseRoot() ?: return null
        if (!isUnderTree(legacyUri, root)) return null
        val tree = Uri.parse(root)
        val docId = runCatching { DocumentsContract.getDocumentId(Uri.parse(legacyUri)) }.getOrNull() ?: return null
        val parentId = docId.substringBeforeLast('/', "")
        if (parentId.isEmpty()) return null
        if (folderIsInVault(tree, parentId)) return null
        val parentFolderUri = DocumentsContract.buildDocumentUriUsingTree(tree, parentId).toString()
        runCatching { reconcileFolder(root, tree, parentId, parentFolderUri) }
        return FileIdentity.idForUri(legacyUri)
    }

    private fun touchIdentity(id: String) {
        val uri = uriForId(id) ?: return
        val root = browseRoot() ?: return
        val parent = FileIdentity.parentForId(id) ?: return
        val name = FileIdentity.nameForId(id) ?: displayNameOf(uri) ?: return
        val folder = FileIdentity.readPlainFolder(appContext, root, parent) ?: return
        val st = stampOf(uri)
        val updated = folder.copy(
            entries = folder.entries + (name to FileIds.Entry(
                id, st?.second ?: -1L, st?.first ?: -1L, isDirUri(uri),
            )),
        )
        if (updated != folder) FileIdentity.writePlainFolder(appContext, root, parent, updated)
    }

    private fun isDirUri(uri: String): Boolean = runCatching {
        appContext.contentResolver.query(
            Uri.parse(uri),
            arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE),
            null, null, null,
        )?.use {
            if (!it.moveToFirst()) false else it.getString(0) == DocumentsContract.Document.MIME_TYPE_DIR
        } ?: false
    }.getOrDefault(false)

    private fun displayNameOf(uri: String): String? = runCatching {
        appContext.contentResolver.query(
            Uri.parse(uri),
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use {
            if (!it.moveToFirst()) null else it.getString(0)
        }
    }.getOrNull()

    private fun readUri(uri: String, cap: Long): ByteArray? = try {
        appContext.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > cap) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    } catch (_: Exception) {
        null
    }

    /** Replace a shared file's bytes (sealed temp+copy, never a truncation of a good file). */
    fun writeRawBytes(id: String, bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        val uri = uriForId(id) ?: return false
        return try {
            val tmp = File.createTempFile("share-replace", null, appContext.cacheDir)
            try {
                tmp.writeBytes(bytes)
                val ok = copyFileToUri(tmp, uri)
                if (ok) touchIdentity(id)
                ok
            } finally {
                tmp.delete()
            }
        } catch (_: Exception) {
            false
        }
    }

    /** Delete a shared document by its stable id, purging its subtree identity, tasks, links and grants. */
    fun deleteDoc(id: String): Boolean {
        val uri = uriForId(id) ?: return false
        val goneIds = HashSet<String>(FileIdentity.idsUnder(uri))
        goneIds.add(id)
        val root = browseRoot()
        val parent = FileIdentity.parentForId(id)
        val name = FileIdentity.nameForId(id)
        val ok = try {
            DocumentsContract.deleteDocument(appContext.contentResolver, Uri.parse(uri))
        } catch (_: Exception) {
            false
        }
        if (ok) {
            for (gone in goneIds) {
                runCatching { com.xnotes.tasks.TaskStore.deleteForNoteBlocking(gone) }
                runCatching { linkIndex.remove(gone) }
            }
            runCatching {
                if (root != null && parent != null && name != null) {
                    val folder = FileIdentity.readPlainFolder(appContext, root, parent)
                    if (folder != null && (folder.entries.containsKey(name) || folder.entries.values.any { it.id == id })) {
                        val next = folder.copy(entries = folder.entries.filterNot { (k, v) -> k == name || v.id == id })
                        FileIdentity.writePlainFolder(appContext, root, parent, next)
                    }
                }
            }
            FileIdentity.forgetTree(uri)
            runCatching {
                kotlinx.coroutines.runBlocking {
                    com.xnotes.share.db.ShareStore.of(appContext).revokeFileIds(goneIds)
                }
                com.xnotes.share.db.DeviceGrants.of(appContext).refresh()
            }
        }
        return ok
    }

    /**
     * Create a file or folder under the stable id [dirUri] (or the browse root): returns the
     * new file's fresh unique id. A creation the user approved is shared from birth.
     */
    fun createDoc(dirUri: String?, name: String, isDir: Boolean): String? {
        return try {
            val treeUri = browseRoot() ?: return null
            val tree = Uri.parse(treeUri)
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val parentUri = if (dirUri.isNullOrEmpty()) {
                DocumentsContract.buildDocumentUriUsingTree(tree, rootId).toString()
            } else {
                uriForId(dirUri) ?: return null
            }
            if (!isUnderTree(parentUri, treeUri)) return null
            val parentId = DocumentsContract.getDocumentId(Uri.parse(parentUri))
            // Never let a companion create a plaintext-named file inside an encrypted folder; vault
            // contents are edited by the Android editor, which owns the key and physical mapping.
            if (folderIsInVault(tree, parentId)) return null
            val mime = if (isDir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream"
            val made = DocumentsContract.createDocument(appContext.contentResolver, Uri.parse(parentUri), mime, name) ?: return null
            val madeUri = made.toString()
            val actualName = displayNameOf(madeUri) ?: name
            val folder = FileIdentity.readPlainFolder(appContext, treeUri, parentId)
                ?: FileIds.Folder(selfId = FileIdentity.idForUri(parentUri) ?: FileIds.newId())
            val newId = FileIds.newId()
            val st = stampOf(madeUri)
            val updated = folder.copy(
                entries = folder.entries + (actualName to FileIds.Entry(newId, st?.second ?: -1L, st?.first ?: -1L, isDir)),
            )
            FileIdentity.writePlainFolder(appContext, treeUri, parentId, updated)
            FileIdentity.register(madeUri, newId, actualName, isDir, parentId)
            newId
        } catch (_: Exception) {
            null
        }
    }

    /** True when folder [docId] or an ancestor in [tree] carries a vault marker. */
    private fun folderIsInVault(tree: android.net.Uri, docId: String): Boolean {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return false
        var at = docId
        while (true) {
            if (hasVaultMarker(tree, at)) return true
            if (at == rootId) return false
            val parent = at.substringBeforeLast('/', "")
            if (parent.isEmpty() || parent == at) return false
            at = parent
        }
    }

    private fun hasVaultMarker(tree: android.net.Uri, dirId: String): Boolean = runCatching {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId)
        appContext.contentResolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(0) == VaultNames.MARKER) return@use true
            }
            false
        } ?: false
    }.getOrDefault(false)

    /** Same sealed-write shape the editor uses: temp first, copy over, never truncate a good file. */
    private fun copyFileToUri(tmp: File, uri: String): Boolean = try {
        appContext.contentResolver.openOutputStream(Uri.parse(uri), "wt")?.use { out ->
            tmp.inputStream().use { it.copyTo(out) }
            true
        } ?: false
    } catch (_: Exception) {
        false
    }

    private fun ensurePdfName(name: String): String {
        val stem = name.substringBeforeLast('.', name).ifEmpty { "note" }
        val clean = stem.replace(Regex("[^A-Za-z0-9._-]+"), "_").take(80).trim('_')
        return (clean.ifEmpty { "note" }) + ".pdf"
    }

    private fun ByteArray.startsWithPdf(): Boolean =
        size > 5 && this[0] == '%'.code.toByte() && this[1] == 'P'.code.toByte() &&
            this[2] == 'D'.code.toByte() && this[3] == 'F'.code.toByte()

    private fun File.readTextOrNull(): String? = runCatching { readText(Charsets.UTF_8) }.getOrNull()

    @Synchronized
    private fun touch(uri: String, version: String) {
        observed[uri] = version
        if (observed.size > 64) {
            val first = observed.keys.firstOrNull()
            if (first != null) observed.remove(first)
        }
    }
}
