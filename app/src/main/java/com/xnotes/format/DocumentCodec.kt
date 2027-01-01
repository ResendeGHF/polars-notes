package com.xnotes.format

import com.xnotes.core.geometry.Flip
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.AudioData
import com.xnotes.core.model.AudioItem
import com.xnotes.core.model.Bookmark
import com.xnotes.core.model.BoxStyle
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.ConnectorEnd
import com.xnotes.core.model.ConnectorItem
import com.xnotes.core.model.CutEdge
import com.xnotes.core.model.Document
import com.xnotes.core.model.FunctionSpec
import com.xnotes.core.model.HtmlPage
import com.xnotes.core.model.HtmlPageAssets
import com.xnotes.core.model.ImageCrop
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.Model3D
import com.xnotes.core.model.Layer
import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanProject
import com.xnotes.core.model.deepCopyLean
import com.xnotes.core.model.LayerStack
import com.xnotes.core.model.NoteLinkItem
import com.xnotes.core.model.Orientation
import com.xnotes.core.model.Page
import com.xnotes.core.model.PaintItem
import com.xnotes.core.model.PaintLayer
import com.xnotes.core.model.PaintPapers
import com.xnotes.core.model.PaintProfiles
import com.xnotes.core.model.PagePattern
import com.xnotes.core.model.PageTemplates
import com.xnotes.core.model.PageSize
import com.xnotes.core.model.PageSizeChoice
import com.xnotes.core.model.PageMargins
import com.xnotes.core.model.PageStyle
import com.xnotes.core.model.PageTurn
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.BlankSpan
import com.xnotes.core.model.Room
import com.xnotes.core.model.Routing
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.ShapeLabel
import com.xnotes.core.model.StickyNoteItem
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.SyncMark
import com.xnotes.core.model.TapeItem
import com.xnotes.core.model.TapeMode
import com.xnotes.core.model.TapePattern
import com.xnotes.core.model.TapeShape
import com.xnotes.core.model.TextItem
import com.xnotes.core.model.TextStyle
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.ImageCodec
import com.xnotes.core.pal.TextMeasurer
import com.xnotes.core.text.CharStyle
import com.xnotes.core.text.TextFlow
import com.xnotes.core.pdf.PdfPageGeometry
import com.xnotes.paint.PaintReferences
import com.xnotes.core.stroke.Sample
import com.xnotes.core.stroke.StrokeEngine
import com.xnotes.core.shapes.Axis
import com.xnotes.core.shapes.Elbow
import com.xnotes.core.shapes.FreePath
import com.xnotes.core.shapes.Head
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.tools.InkPalette
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.core.util.Svg
import com.xnotes.core.vector.PathFlattener
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Thrown when a file is not a valid `.pnote` bundle. */
class XNoteFormatException(message: String) : Exception(message)

/**
 * Reads and writes the native `.pnote` bundle (spec 08): a ZIP with a deflated
 * `manifest.json` plus stored binary assets (`assets/image-NNN.png`,
 * `assets/source.pdf`). Strokes are kept as editable vector samples; nothing is
 * flattened. Loading is forgiving — unknown item kinds are skipped and missing
 * fields take model defaults.
 */
class DocumentCodec(
    private val imageCodec: ImageCodec,
    private val textMeasurer: TextMeasurer,
    /** How page [Int] of a document's PDF maps to its points as displayed, when the PDF is at hand, for the markups' PDF coordinates. */
    private val pdfGeometry: (Document, Int) -> PdfPageGeometry? = { _, _ -> null },
) {

    /** Thrown out of [write] when [isCancelled] turns true mid-copy, so the caller can discard the partial file. */
    class WriteCancelled : Exception()

    /** Where a [write] spent its time, for the debug overlay: the deflated manifest (and the flow
     *  entry with it) against the stored assets streamed in behind it. Milliseconds. */
    class WriteTiming {
        var manifestMs = 0L
        var assetsMs = 0L

        /** Of [manifestMs], the part spent inside the deflater; the rest generated the JSON.
         *  [manifestBytes] is the uncompressed size that went in. */
        var deflateMs = 0L
        var manifestBytes = 0L
    }

    /** Where a [read] spent its time, the mirror of [WriteTiming]. Milliseconds. */
    class ReadTiming {
        /** Inside the inflater and the stream under it, reading the manifest entry. */
        var inflateMs = 0L

        /** Turning that text into the model: everything in the manifest parse that is not [inflateMs]. */
        var parseMs = 0L

        /** Streaming the images and the embedded PDF out to their own files. */
        var assetsMs = 0L

        /** Re-simplifying ink from a writer older than sample reduction, which builds every
         *  stroke's ribbon to do it. Zero for anything this build wrote. */
        var compactMs = 0L
    }

    /** Times what a read spends inside the inflater, so parsing can be told apart from it. */
    private class InflateProbe(private val source: InputStream) : InputStream() {
        var nanos = 0L

        override fun read(): Int {
            val t = System.nanoTime()
            val v = source.read()
            nanos += System.nanoTime() - t
            return v
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val t = System.nanoTime()
            val n = source.read(b, off, len)
            nanos += System.nanoTime() - t
            return n
        }

        override fun close() = Unit
    }

    /** Times what the manifest spends being compressed, so the two halves of [WriteTiming.manifestMs]
     *  can be told apart. Never closes what it wraps: the zip entry outlives it. */
    private class DeflateProbe(private val out: OutputStream) : OutputStream() {
        var nanos = 0L
        var bytes = 0L

        override fun write(b: Int) {
            val t = System.nanoTime()
            out.write(b)
            nanos += System.nanoTime() - t
            bytes++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            val t = System.nanoTime()
            out.write(b, off, len)
            nanos += System.nanoTime() - t
            bytes += len
        }

        override fun flush() = out.flush()

        override fun close() = Unit
    }

    fun write(
        doc: Document,
        out: OutputStream,
        timing: WriteTiming? = null,
        isCancelled: () -> Boolean = { false },
    ) {
        val started = System.nanoTime()
        // Named up front by the same walk the manifest makes, so the entries can go in before it.
        val assets = imageAssets(doc)
        // Walked once for the whole save: a recording's file can be swapped for its .m4a meanwhile.
        val audio = audioAssets(doc)
        ZipOutputStream(java.io.BufferedOutputStream(out, 128 * 1024)).use { zos ->
            // ALWAYS LEVEL 1. Do not put this back to the default 6, ever, however tempting the
            // file size looks. A manifest is nearly all sample digits and they compress about as
            // well either way: measured on a 17 page handwriting note, level 6 spent 1649 ms
            // deflating against level 1's 315 ms, for a file ~18% bigger. Saving is time the user
            // waits through; disk is cheap. Never trade their seconds for a few megabytes.
            zos.setLevel(java.util.zip.Deflater.BEST_SPEED)
            // Assets first and the manifest LAST, which is what lets a later save replace the
            // manifest in place: nothing sits behind it, so it can grow or shrink without moving a
            // byte of the (possibly enormous) PDF ahead of it. See [ZipTail]. Entry order means
            // nothing to a reader, which matches entries by name, so old builds read this fine.
            // Each image, packaged template and the source PDF streams straight from its file, never
            // as a byte[], so a note full of large assets doesn't materialize them in the heap on
            // every save. [isCancelled] lets a long copy abort (e.g. import cancel).
            for ((name, file) in storedEntries(doc, assets, audio)) zos.putStored(name, file, isCancelled)
            val assetsDone = System.nanoTime()
            writeTail(zos, doc, assets, timing, audio)
            timing?.assetsMs = (assetsDone - started) / 1_000_000L
            timing?.manifestMs = (System.nanoTime() - assetsDone) / 1_000_000L
        }
    }

    /**
     * The entries that follow the assets: the flow, when there is one, and the manifest. Split out
     * because [ZipTail] rewrites exactly this part of an existing bundle in place, and the two must
     * produce the same thing.
     */
    internal fun writeTail(
        zos: ZipOutputStream,
        doc: Document,
        assets: List<Pair<String, File>>,
        timing: WriteTiming? = null,
        audio: List<Pair<String, File>> = audioAssets(doc),
    ) {
        // The flow lives in its own ODF entry, written only when non-empty (or carrying
        // custom defaults) so untouched notes stay byte-identical to old readers.
        if (!doc.flow.isEmpty || !com.xnotes.core.text.FlowDefaults.of(doc.flow).isEmpty) {
            zos.putDeflated(FlowXml.ENTRY_NAME, FlowXml.write(doc.flow))
        }
        // The templates the styles name ride along, so the note draws the same without them installed.
        for ((key, text) in usedTemplates(doc)) {
            zos.putDeflated("$TEMPLATE_DIR$key$TEMPLATE_EXT", text.toByteArray(Charsets.UTF_8))
        }
        // Text markups, in their own XFDF entry written only when there are any, like the flow.
        if (doc.pages.any { it.markups.isNotEmpty() }) {
            zos.putDeflated(MarkupsXfdf.ENTRY_NAME, MarkupsXfdf.write(doc.pages) { geometryOf(doc, doc.pages[it]) })
        }
        // The manifest streams straight into the deflater: a dense note's JSON is never
        // materialized as an org.json DOM, a String, or a byte[] (three copies per save).
        zos.putNextEntry(ZipEntry("manifest.json").apply { method = ZipEntry.DEFLATED })
        val probe = DeflateProbe(zos)
        val w = java.io.BufferedWriter(java.io.OutputStreamWriter(probe, Charsets.UTF_8), 32 * 1024)
        writeManifest(JsonWrite(w), doc, assets, audio)
        w.flush()
        zos.closeEntry()
        timing?.deflateMs = probe.nanos / 1_000_000L
        timing?.manifestBytes = probe.bytes
    }

    /** [page]'s map into PDF user space: its source page's, else its own points with y up. */
    private fun geometryOf(doc: Document, page: Page): PdfPageGeometry =
        page.pdfKey?.let { pdfGeometry(doc, it) } ?: PdfPageGeometry.flipped(page.height * 72.0 / doc.dpi)

    /** The embedded templates [doc]'s styles name, in key order; built-in rulings need none. */
    internal fun usedTemplates(doc: Document): List<Pair<String, String>> =
        usedTemplateKeys(doc).mapNotNull { k -> doc.templates[k]?.let { k to it } }

    private fun usedTemplateKeys(doc: Document): Set<String> {
        val keys = sortedSetOf<String>()
        doc.style.template?.let { keys.add(it) }
        for (page in doc.pages) page.style.template?.let { keys.add(it) }
        return keys
    }

    /**
     * Every STORED entry ahead of the tail, in the order it is written: [images], the recordings,
     * the packaged templates the styles name, then the source PDF. An in-place save checks a bundle
     * against this.
     */
    internal fun storedEntries(
        doc: Document,
        images: List<Pair<String, File>>,
        audio: List<Pair<String, File>> = audioAssets(doc),
    ): List<Pair<String, File>> {
        val out = ArrayList(images)
        out.addAll(audio)
        for (key in usedTemplateKeys(doc)) doc.templatePackages[key]?.let { out.add("$TEMPLATE_ASSET$key$TEMPLATE_EXT" to it) }
        doc.pdfFile?.let { out.add("assets/source.pdf" to it) }
        out.addAll(htmlAssets(doc))
        out.addAll(modelAssets(doc).map { it.second to it.third })
        return out
    }

    /** The raw 3D model files of interactive image frames, in page order; the writer's map matches this walk. */
    internal fun modelAssets(doc: Document): List<Triple<ImageItem, String, File>> {
        val out = ArrayList<Triple<ImageItem, String, File>>()
        for (page in doc.pages) {
            for (item in page.items) {
                if (item !is ImageItem) continue
                val model = item.model ?: continue
                val file = model.file?.takeIf { it.isFile } ?: continue
                out.add(Triple(item, Model3D.assetName(out.size, model.extension), file))
            }
        }
        return out
    }

    /** The self-contained site entries and snapshots of every HTML page, in page order. */
    internal fun htmlAssets(doc: Document): List<Pair<String, File>> {
        val out = ArrayList<Pair<String, File>>()
        var index = 0
        for (page in doc.pages) {
            val h = page.htmlPage ?: continue
            val root = HtmlPageAssets.BUNDLE_ROOT + "%03d".format(index)
            h.directory?.let { dir ->
                if (dir.isDirectory) {
                    for (rel in HtmlPageAssets.walk(dir)) {
                        val file = HtmlPageAssets.resolve(dir, rel) ?: continue
                        out.add("$root/$rel" to file)
                    }
                }
            }
            h.snapshotFile?.takeIf { it.isFile }?.let { out.add(HtmlPageAssets.BUNDLE_SNAPSHOT + "%03d.png".format(index) to it) }
            index++
        }
        return out
    }

    /**
     * The image entries a document needs, named in the order the manifest mentions them. The
     * manifest walks the same pages and items and takes the names from this list positionally, so
     * there is one naming walk rather than two that could drift apart.
     */
    internal fun imageAssets(doc: Document): List<Pair<String, File>> {
        val out = ArrayList<Pair<String, File>>()
        for (page in doc.pages) {
            for (item in page.items) {
                if (item is ImageItem) {
                    // Readers match assets by manifest name (any extension); .svg keeps the bundle
                    // honest and older readers skip the item they can't decode.
                    val ext = if (Svg.isSvgFile(item.image.file)) "svg" else "png"
                    out.add("assets/image-%03d.%s".format(out.size, ext) to item.image.file)
                } else if (item is PaintItem) {
                    for (layer in item.layers.take(PaintItem.MAX_LAYERS)) {
                        out.add("assets/image-%03d.png".format(out.size) to layer.image.file)
                    }
                    item.preview?.takeIf { it.file.isFile }?.let { preview ->
                        val ext = preview.file.extension.lowercase().takeIf { it == "jpg" || it == "jpeg" || it == "png" || it == "webp" } ?: "jpg"
                        out.add("assets/image-%03d.%s".format(out.size, ext) to preview.file)
                    }
                }
            }
        }
        return out
    }

    /**
     * The recordings' entries, walked and named like [imageAssets]': the manifest takes them
     * positionally from this list. Each keeps its own format's extension, which a reader reads back.
     */
    internal fun audioAssets(doc: Document): List<Pair<String, File>> {
        val out = ArrayList<Pair<String, File>>()
        for (page in doc.pages) {
            for (item in page.items) {
                if (item !is AudioItem) continue
                out.add("$AUDIO_ASSET%03d.%s".format(out.size, audioExt(item.audio.ext)) to item.audio.file)
            }
        }
        return out
    }

    // --- model -> streaming json ---

    private fun writeManifest(j: JsonWrite, doc: Document, assets: List<Pair<String, File>>, audio: List<Pair<String, File>>) {
        j.beginObject()
        j.name("format").value(FORMAT)
        j.name("version").value(VERSION)
        j.name("writer").value(WRITER)
        doc.fileId.takeIf { it.isNotEmpty() }?.let { j.name("file_id").value(it) }
        doc.created?.let { j.name("created").value(java.time.Instant.ofEpochMilli(it).toString()) }
        j.name("dpi").value(doc.dpi)
        j.name("has_pdf").value(doc.pdfFile != null)
        // Header-only counts let export dialogs know about interactive HTML pages without unpacking.
        val htmlPages = doc.pages.count { it.htmlPage != null }
        if (htmlPages > 0) j.name("html_pages").value(htmlPages)
        if (doc.leanProjects.isNotEmpty()) j.name("lean_count").value(doc.leanProjects.size)
        j.name("bookmarks").beginArray()
        for (b in doc.bookmarks) {
            j.beginObject()
            j.name("page").value(b.page)
            j.name("label").value(b.label)
            j.endObject()
        }
        j.endArray()
        j.name("pages").beginArray()
        val nextAsset = intArrayOf(0)
        val nextAudio = intArrayOf(0)
        val nextHtml = intArrayOf(0)
        val modelNames = java.util.IdentityHashMap<ImageItem, String>()
        for ((item, name, _) in modelAssets(doc)) modelNames[item] = name
        for (page in doc.pages) writePage(j, page, assets, nextAsset, audio, nextAudio, nextHtml, modelNames)
        j.endArray()
        writeStyle(j, doc.style)
        writeMargins(j, doc.margins)
        if (doc.leanProjects.isNotEmpty()) writeLeanProjects(j, doc.leanProjects)
        doc.newPageSize?.let { writeNewPageSize(j, it) }
        doc.mathStudioJson?.takeIf { it.isNotEmpty() }?.let { j.name("math_studio").value(it) }
        LayerJson.write(j, doc.layers)
        j.endObject()
    }

    private fun writeLeanProjects(j: JsonWrite, projects: List<LeanProject>) {
        j.name("lean_projects").beginArray()
        for (p in projects.take(MAX_LEAN_PROJECTS)) {
            j.beginObject()
            j.name("id").value(p.id.take(120))
            j.name("name").value(p.name.take(120))
            j.name("toolchain").value(p.toolchain.take(120))
            j.name("active_file").value(p.activeFile.coerceAtLeast(0))
            if (p.serverUrl.isNotBlank()) j.name("server_url").value(p.serverUrl.take(2048))
            if (p.backendMode.isNotBlank()) j.name("backend_mode").value(p.backendMode.take(32))
            j.name("status").value(p.status.take(32))
            if (p.cachedGoal.isNotBlank()) j.name("goal").value(p.cachedGoal.take(MAX_LEAN_GOAL_CHARS))
            if (p.updatedAt > 0L) j.name("updated_at").value(p.updatedAt.toDouble())
            j.name("files").beginArray()
            for (f in p.files.take(MAX_LEAN_FILES)) {
                j.beginObject()
                j.name("name").value(f.name.take(120))
                j.name("source").value(f.source.take(MAX_LEAN_SOURCE_CHARS))
                j.endObject()
            }
            j.endArray()
            j.endObject()
        }
        j.endArray()
    }

    private fun parseLeanProjects(p: JsonPull, into: MutableList<LeanProject>) {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) { p.skipValue(); return }
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) { p.skipValue(); continue }
            var id = ""
            var name = "Untitled.lean"
            var toolchain = LeanProject.DEFAULT_TOOLCHAIN
            var active = 0
            var serverUrl = ""
            var backendMode = ""
            var status = "unchecked"
            var goal = ""
            var updatedAt = 0L
            val files = ArrayList<LeanFile>()
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "id" -> id = stringOr(p, "").take(120)
                    "name" -> name = stringOr(p, name).take(120).ifBlank { "Untitled.lean" }
                    "toolchain" -> toolchain = stringOr(p, toolchain).take(120).ifBlank { LeanProject.DEFAULT_TOOLCHAIN }
                    "active_file" -> active = intOr(p, 0).coerceAtLeast(0)
                    "server_url" -> serverUrl = stringOrNull(p)?.take(2048).orEmpty()
                    "backend_mode" -> backendMode = stringOr(p, "").take(32)
                    "status" -> status = stringOr(p, "unchecked").take(32)
                    "goal" -> goal = stringOr(p, "").take(MAX_LEAN_GOAL_CHARS)
                    "updated_at" -> updatedAt = doubleOr(p, 0.0).toLong()
                    "files" -> {
                        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) { p.skipValue(); continue }
                        p.beginArray()
                        while (p.hasNext()) {
                            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) { p.skipValue(); continue }
                            var fn = "Main.lean"
                            var src = ""
                            p.beginObject()
                            while (p.hasNext()) {
                                when (p.nextName()) {
                                    "name" -> fn = stringOr(p, "Main.lean").take(120).ifBlank { "Main.lean" }
                                    "source" -> src = stringOr(p, "").take(MAX_LEAN_SOURCE_CHARS)
                                    else -> p.skipValue()
                                }
                            }
                            p.endObject()
                            if (files.size < MAX_LEAN_FILES) files.add(LeanFile(fn, src))
                        }
                        p.endArray()
                    }
                    else -> p.skipValue()
                }
            }
            p.endObject()
            if (files.isEmpty()) files.add(LeanFile("Main.lean", ""))
            if (into.size < MAX_LEAN_PROJECTS) {
                into.add(LeanProject(
                    id = id.ifBlank { java.util.UUID.randomUUID().toString() },
                    name = name, files = files, activeFile = active.coerceIn(0, files.lastIndex),
                    toolchain = toolchain, serverUrl = serverUrl, status = status, cachedGoal = goal, updatedAt = updatedAt,
                    backendMode = backendMode,
                ))
            }
        }
        p.endArray()
    }

    private fun writePage(
        j: JsonWrite,
        page: Page,
        assets: List<Pair<String, File>>,
        nextAsset: IntArray,
        audio: List<Pair<String, File>>,
        nextAudio: IntArray,
        nextHtml: IntArray,
        modelNames: Map<ImageItem, String>,
    ) {
        j.beginObject()
        j.name("width").value(page.width)
        j.name("height").value(page.height)
        j.name("pdf_page")
        page.pdfPage?.let { j.value(it) } ?: j.nullValue()
        if (page.pdfPage != null && page.pdfTurn != 0) j.name("pdf_turn").value(page.pdfTurn)
        if (page.cover) j.name("cover").value(true)
        j.name("items").beginArray()
        // Ids only for what a connector on this page glues to; a page without connectors writes none.
        val ids = GlueIds.of(page.items)
        for (item in page.items) {
            when (item) {
                is Stroke -> writeStroke(j, item)
                is ImageItem -> {
                    // The name was decided by [imageAssets]' walk of these same items; taking it
                    // from there keeps the entry and the manifest agreeing by construction.
                    val name = assets.getOrNull(nextAsset[0]++)?.first ?: continue
                    writeImage(j, item, name, ids[item], modelNames[item])
                }
                is PaintItem -> {
                    val first = nextAsset[0]
                    val count = minOf(item.layers.size, PaintItem.MAX_LAYERS) + if (item.preview?.file?.isFile == true) 1 else 0
                    if (assets.size < first + count) continue
                    writePaint(j, item, assets, nextAsset, ids[item])
                }
                is AudioItem -> {
                    val name = audio.getOrNull(nextAudio[0]++)?.first ?: continue
                    writeAudio(j, item, name)
                }
                is TextItem -> writeText(j, item, ids[item])
                is ShapeItem -> writeShape(j, item, ids[item])
                is ConnectorItem -> writeConnector(j, item, ids)
                is TableItem -> writeTable(j, item)
                is TapeItem -> writeTape(j, item)
                is NoteLinkItem -> writeNoteLink(j, item, ids[item])
                is StickyNoteItem -> writeSticky(j, item, ids[item])
                is com.xnotes.core.model.MathStudioInstanceItem -> writeMathInstance(j, item, ids[item])
                is com.xnotes.core.model.LeanAnchorItem -> writeLeanAnchor(j, item, ids[item])
                is com.xnotes.core.model.BrowserAnchorItem -> writeBrowserAnchor(j, item, ids[item])
                else -> {} // unrecognized kind: not written
            }
        }
        j.endArray()
        writeStyle(j, page.style)
        writeMargins(j, page.margins)
        page.linkBorder?.let {
            j.name("link_border")
            writeRgba(j, it)
        }
        writeRooms(j, page.rooms)
        page.htmlPage?.let { h ->
            val index = nextHtml[0]++
            j.name("html_page").beginObject()
            j.name("title").value(h.title)
            j.name("entry").value(h.entry)
            h.sourceUrl?.takeIf { it.isNotBlank() }?.let { j.name("source_url").value(it) }
            if (h.allowNetwork) j.name("allow_network").value(true)
            j.name("asset_root").value(HtmlPageAssets.BUNDLE_ROOT + "%03d".format(index))
            h.snapshotFile?.takeIf { it.isFile }?.let {
                j.name("snapshot").value(HtmlPageAssets.BUNDLE_SNAPSHOT + "%03d.png".format(index))
            }
            j.endObject()
        }
        j.endObject()
    }

    /** The room Insert space opened on a page and Omit's hidden bands, written only when there is some. */
    private fun writeRooms(j: JsonWrite, rooms: List<Room>) {
        if (rooms.isEmpty()) return
        j.name("rooms").beginArray()
        for (r in rooms) {
            j.beginObject()
            j.name("at").value(r.at)
            j.name("size").value(r.size)
            if (r.sideways) j.name("sideways").value(true)
            r.color?.let { c ->
                j.name("color")
                writeRgba(j, c)
            }
            if (r.omitted > 0.0) j.name("omitted").value(r.omitted)
            if (r.omissionId != 0) j.name("omission_id").value(r.omissionId)
            if (r.revealed) j.name("revealed").value(true)
            if (r.blankSpans.isNotEmpty()) {
                j.name("blank_spans").beginArray()
                for (span in r.blankSpans) {
                    j.beginObject()
                    j.name("at").value(span.at)
                    j.name("size").value(span.size)
                    span.color?.let { c ->
                        j.name("color")
                        writeRgba(j, c)
                    }
                    j.endObject()
                }
                j.endArray()
            }
            j.endObject()
        }
        j.endArray()
    }

    /** The edges room cut an item along, each its point and outward normal, written only when it was cut. */
    private fun writeCuts(j: JsonWrite, cuts: List<CutEdge>) {
        if (cuts.isEmpty()) return
        j.name("cuts").beginArray()
        for (c in cuts) j.beginArray().value(c.x).value(c.y).value(c.nx).value(c.ny).endArray()
        j.endArray()
    }

    private fun writeStroke(j: JsonWrite, s: Stroke) {
        // Per-sample time and kept width are only meaningful to the speed pen, so they're written as
        // optional 4th and 5th elements only then; every other stroke serializes unchanged.
        val withTime = s.config.speedStrength > 0.0
        j.beginObject()
        j.name("kind").value(Stroke.KIND)
        j.name("tool").value(s.tool.id)
        j.name("config").beginObject()
        j.name("base_width").value(s.config.baseWidth)
        j.name("pressure_enabled").value(s.config.pressureEnabled)
        j.name("pressure_min_factor").value(s.config.pressureMinFactor)
        j.name("direction_strength").value(s.config.directionStrength)
        j.name("rgba")
        writeRgba(j, s.config.rgba)
        // New style fields are written only when set, so a plain pen/calligraphy
        // stroke's config is byte-for-byte what older versions wrote.
        if (s.config.speedStrength != 0.0) j.name("speed_strength").value(s.config.speedStrength)
        if (s.config.speedSmoothing != StrokeEngine.DEFAULT_SPEED_SMOOTHING) j.name("speed_smoothing").value(s.config.speedSmoothing)
        if (s.config.speedTop != StrokeEngine.SPEED_HI) j.name("speed_top").value(s.config.speedTop)
        if (s.config.taperEnabled) {
            j.name("taper_enabled").value(true)
            j.name("taper_min_factor").value(s.config.taperMinFactor)
        }
        if (s.config.neon) {
            j.name("neon").value(true)
            j.name("neon_strength").value(s.config.neonStrength)
        }
        // Dash runs matter only to the dashed pen, so a plain stroke's config is unchanged.
        if (s.tool == Tool.DASHED) {
            j.name("dash_length").value(s.config.dashLength)
            j.name("dash_gap").value(s.config.dashGap)
        }
        // Strength matters only to the highlighter; baked per-stroke so a note reopens unchanged.
        if (s.tool == Tool.HIGHLIGHTER) {
            j.name("highlighter_alpha").value(s.config.highlighterAlpha)
            if (s.config.highlighterInverse) j.name("highlighter_inverse").value(true)
            if (s.config.highlighterSquareTip) j.name("highlighter_square_tip").value(true)
            if (s.config.highlighterBehind) j.name("highlighter_behind").value(true)
        }
        if (s.config.opacityEnabled) j.name("opacity").value(s.config.opacity)
        j.endObject()
        // Samples are ~97% of a dense manifest's bytes, so they go out through [JsonWrite.samplePoint], which rounds them: 0.01
        // content px (2dp) and 0.001 pressure (3dp) are far below anything visible, and a
        // 500 Hz note shrinks ~2.3x. Rounding is idempotent, so re-saves stay byte-stable.
        j.name("samples").beginArray()
        s.forEachSample { x, y, p, t, w ->
            j.samplePoint(x, y, p, if (withTime) t else null, if (withTime && w > 0.0) w else null)
        }
        j.endArray()
        // The speed pen's gesture-speed scale (zoom ÷ density at pen-down) reconstructs its
        // width on reload; written alongside the per-sample times, only for that tool.
        if (withTime) j.name("speed_scale").value(s.speedScale)
        // The zoom the stroke was drawn at, as the scale on the ink low-pass lengths, so it
        // re-smooths on load exactly as it did under the pen. Written only when it is not the
        // 100%-zoom default, which is most ink.
        if (s.smoothScale != 1.0) j.name("smooth_scale").value(s.smoothScale)
        // Straight-line strokes must reload un-smoothed, else the EMA pulls their far end inward.
        if (s.straight) j.name("straight").value(true)
        writeCuts(j, s.cuts)
        s.sync?.let { writeSync(j, it) }
        if (s.locked) j.name("locked").value(true)
        s.link?.let { j.name("link").value(it) }
        s.group?.let { j.name("group").value(it) }
        if (s.layer != 0) j.name("layer").value(s.layer)
        if (s.omittedBy != 0) j.name("omitted_by").value(s.omittedBy)
        j.endObject()
    }

    private fun writeImage(j: JsonWrite, item: ImageItem, assetName: String, id: Int?, modelName: String? = null) {
        j.beginObject()
        j.name("kind").value(ImageItem.KIND)
        // Only on an item a connector glues to.
        id?.let { j.name("id").value(it) }
        j.name("asset").value(assetName)
        j.name("rect").beginArray().value(item.rect.x).value(item.rect.y).value(item.rect.w).value(item.rect.h).endArray()
        j.name("src_w").value(item.image.width)
        j.name("src_h").value(item.image.height)
        // Additive fields: written only when turned, so older readers stay compatible.
        if (item.orientation != 0) j.name("orientation").value(item.orientation)
        if (item.angle != 0.0) j.name("angle").value(item.angle)
        if (item.flip != Flip.NONE) j.name("flip").value(item.flip.id)
        item.part?.let { j.name("part").beginArray().value(it.x).value(it.y).value(it.w).value(it.h).endArray() }
        if (item.uid.isNotEmpty()) j.name("uid").value(item.uid)
        item.sync?.let { writeSync(j, it) }
        if (item.locked) j.name("locked").value(true)
        item.link?.let { j.name("link").value(it) }
        item.group?.let { j.name("group").value(it) }
        if (item.layer != 0) j.name("layer").value(item.layer)
        if (item.omittedBy != 0) j.name("omitted_by").value(item.omittedBy)
        if (item.paper) j.name("paper").value(true)
        val model = item.model
        if (model != null && modelName != null) {
            j.name("model").beginObject()
            j.name("asset").value(modelName)
            j.name("format").value(model.extension)
            model.title.takeIf { it.isNotBlank() }?.let { j.name("title").value(it.take(120)) }
            j.endObject()
        }
        j.endObject()
    }

    private fun writePaint(
        j: JsonWrite,
        item: PaintItem,
        assets: List<Pair<String, java.io.File>>,
        nextAsset: IntArray,
        id: Int?,
    ) {
        j.beginObject()
        j.name("kind").value(PaintItem.KIND)
        id?.let { j.name("id").value(it) }
        j.name("rect").beginArray().value(item.rect.x).value(item.rect.y).value(item.rect.w).value(item.rect.h).endArray()
        j.name("paint_w").value(item.width)
        j.name("paint_h").value(item.height)
        if (item.angle != 0.0) j.name("angle").value(item.angle)
        PaintReferences.normalize(item.reference)?.let { j.name("reference").value(it) }
        if (!item.referenceVisible) j.name("reference_visible").value(false)
        if (item.dpi != PaintPapers.DPI) j.name("paint_dpi").value(item.dpi)
        if (item.colorProfile != PaintProfiles.DEFAULT_ID) j.name("paint_profile").value(item.colorProfile)
        PaintJson.writeLayers(j, item, assets, nextAsset)
        PaintJson.writePreview(j, item, assets, nextAsset)
        if (item.uid.isNotEmpty()) j.name("uid").value(item.uid)
        item.sync?.let { writeSync(j, it) }
        if (item.locked) j.name("locked").value(true)
        item.link?.let { j.name("link").value(it) }
        item.group?.let { j.name("group").value(it) }
        if (item.layer != 0) j.name("layer").value(item.layer)
        if (item.omittedBy != 0) j.name("omitted_by").value(item.omittedBy)
        j.endObject()
    }

    private fun writeAudio(j: JsonWrite, a: AudioItem, assetName: String) {
        j.beginObject()
        j.name("kind").value(AudioItem.KIND)
        j.name("asset").value(assetName)
        j.name("rect").beginArray().value(a.rect.x).value(a.rect.y).value(a.rect.w).value(a.rect.h).endArray()
        j.name("rid").value(a.rid)
        j.name("name").value(a.name)
        j.name("duration_ms").value(a.audio.durationMs)
        if (a.uid.isNotEmpty()) j.name("uid").value(a.uid)
        if (a.audio.peaks.isNotEmpty()) j.name("peaks").value(java.util.Base64.getEncoder().encodeToString(a.audio.peaks))
        a.transcript?.let { j.name("transcript").value(it) }
        if (a.locked) j.name("locked").value(true)
        a.group?.let { j.name("group").value(it) }
        if (a.layer != 0) j.name("layer").value(a.layer)
        if (a.omittedBy != 0) j.name("omitted_by").value(a.omittedBy)
        j.endObject()
    }

    /** Only on an item added during a recording, so every other item writes exactly as before. */
    private fun writeSync(j: JsonWrite, m: SyncMark) {
        j.name("rec").value(m.rid)
        j.name("rec_ms").value(m.ms)
    }

    /**
     * The first fields are a plain box as every version reads it: where its text starts, what it
     * wraps at, its words and one style. What only a rich box has follows, each field only when set.
     */
    private fun writeText(j: JsonWrite, t: TextItem, id: Int?) {
        // Published whole, so a keystroke landing mid-write cannot tear it.
        val c = t.content
        val flow = c.frozen
        val box = t.box
        j.beginObject()
        j.name("kind").value(TextItem.KIND)
        id?.let { j.name("id").value(it) }
        j.name("pos").beginArray().value(t.pos.x).value(t.pos.y).endArray()
        j.name("width").value(if (t.autoWidth) c.w else t.width)
        j.name("text").value(c.plain)
        j.name("rgba")
        writeRgba(j, c.frame.defaultColor)
        j.name("point_size").value(flow.defaultSizePt)
        if (flow.defaultFace != TextItem.DEFAULT_FACE) j.name("font_face").value(flow.defaultFace.id)
        if (flow.defaultColor == null) j.name("auto_color").value(true)
        if (t.autoWidth) j.name("auto_width").value(true)
        if (isRich(flow)) j.name("flow").value(String(FlowXml.write(flow), Charsets.UTF_8))
        box.fill?.let {
            j.name("box_fill")
            writeRgba(j, it)
        }
        box.border?.let {
            j.name("box_border")
            writeRgba(j, it)
        }
        if (box.borderWidth != 0.0) j.name("box_border_width").value(box.borderWidth)
        if (box.corner != 0.0) j.name("box_corner").value(box.corner)
        if (t.math) j.name("math").value(true)
        if (t.uid.isNotEmpty()) j.name("uid").value(t.uid)
        t.sync?.let { writeSync(j, it) }
        if (t.locked) j.name("locked").value(true)
        t.link?.let { j.name("link").value(it) }
        t.group?.let { j.name("group").value(it) }
        if (t.layer != 0) j.name("layer").value(t.layer)
        if (t.omittedBy != 0) j.name("omitted_by").value(t.omittedBy)
        j.endObject()
    }

    /** Whether [flow] holds anything its plain text and the box's one style do not say. */
    private fun isRich(flow: TextFlow): Boolean =
        flow.paragraphs.any { p -> !p.isDefaultStyle() || p.runs.any { it.style != CharStyle.DEFAULT } }

    private fun writeShape(j: JsonWrite, s: ShapeItem, id: Int?) {
        // A shape older readers cannot draw goes down as the polygon they can, its real geometry after.
        val standIn = s.legacyOutline()
        val drawn = standIn?.let { Rect.bounding(it) }
        // Drawn text and a dropped colour's area have no shape an older reader could stand in, so each goes under a kind they skip.
        val ownKind = when (s.shape) {
            ShapeKind.GLYPHS -> ShapeItem.GLYPHS_KIND
            ShapeKind.FILL -> ShapeItem.FILL_KIND
            else -> null
        }
        val own = ownKind != null
        j.beginObject()
        j.name("kind").value(ownKind ?: ShapeItem.KIND)
        id?.let { j.name("id").value(it) }
        if (s.uid.isNotEmpty()) j.name("uid").value(s.uid)
        j.name("shape").value(s.legacyId())
        j.name("start").beginArray().value(drawn?.left ?: s.start.x).value(drawn?.top ?: s.start.y).endArray()
        j.name("end").beginArray().value(drawn?.right ?: s.end.x).value(drawn?.bottom ?: s.end.y).endArray()
        j.name("stroke_rgba")
        writeRgba(j, s.strokeRgba)
        j.name("stroke_width").value(s.strokeWidth)
        j.name("fill_rgba")
        s.fillRgba?.let { writeRgba(j, it) } ?: j.nullValue()
        // Polygon/polyline carry their vertices (absolute content px); other kinds omit them.
        (standIn ?: s.vertices()?.takeUnless { own })?.let { verts ->
            j.name("points").beginArray()
            for (p in verts) j.beginArray().value(p.x).value(p.y).endArray()
            j.endArray()
        }
        if (standIn != null || own) {
            // A mirrored shape names its kind under a key readers before flips skip, so they keep the stand-in.
            if (!s.isFree || s.shape == ShapeKind.FUNCTION || s.shape == ShapeKind.SPLINE) j.name(if (s.flip == Flip.NONE) "geom" else "flip_geom").value(s.shape.id)
            if (s.flip != Flip.NONE) j.name("flip").value(s.flip.id)
            val f = s.box
            j.name("rect").beginArray().value(f.x).value(f.y).value(f.w).value(f.h).endArray()
            if (s.rotation != 0.0) j.name("angle").value(s.rotation)
            // A spline's points are not the line its stand-in draws, so they are always written.
            s.path?.takeIf { s.isFree && (own || s.shape == ShapeKind.SPLINE || !FreePath.isVertexList(it)) }?.let { j.name("path").value(FreePath.toSvg(it)) }
        }
        if (s.n != s.shape.defaultN) j.name("n").value(s.n)
        if (s.headStart != s.shape.defaultHeadStart) j.name("head_start").value(s.headStart.id)
        if (s.headEnd != s.shape.defaultHeadEnd) j.name("head_end").value(s.headEnd.id)
        if (!s.adj.contentEquals(s.shape.defaultAdj)) {
            j.name("adj").beginArray()
            for (v in s.adj) j.value(v)
            j.endArray()
        }
        // Glow is additive: a plain shape serializes exactly as before.
        if (s.neon) {
            j.name("neon").value(true)
            j.name("neon_strength").value(s.neonStrength)
        }
        // Dash is additive too: written only on dashed shapes.
        if (s.dashed) {
            j.name("dashed").value(true)
            j.name("dash_length").value(s.dashLength)
            j.name("dash_gap").value(s.dashGap)
        }
        // A label is additive too: written only on a labelled shape.
        s.label?.takeIf { it.text.isNotEmpty() }?.let { l ->
            j.name("label").beginObject()
            j.name("text").value(l.text)
            j.name("rgba")
            writeRgba(j, l.style.rgba)
            j.name("point_size").value(l.style.pointSize)
            if (l.style.face != TextItem.DEFAULT_FACE) j.name("font_face").value(l.style.face.id)
            if (s.labelAt != 0.5) j.name("at").value(s.labelAt)
            j.endObject()
        }
        s.function?.let {
            j.name("function").value(it.expr)
            j.name("function_from").value(it.from)
            j.name("function_to").value(it.to)
            if (it.yMin != null && it.yMax != null) {
                j.name("function_ymin").value(it.yMin)
                j.name("function_ymax").value(it.yMax)
            }
        }
        s.sync?.let { writeSync(j, it) }
        if (s.locked) j.name("locked").value(true)
        s.link?.let { j.name("link").value(it) }
        s.group?.let { j.name("group").value(it) }
        if (s.layer != 0) j.name("layer").value(s.layer)
        if (s.omittedBy != 0) j.name("omitted_by").value(s.omittedBy)
        j.endObject()
    }

    private fun writeTable(j: JsonWrite, t: TableItem) {
        j.beginObject()
        j.name("kind").value(TableItem.KIND)
        j.name("rect").beginArray().value(t.rect.x).value(t.rect.y).value(t.rect.w).value(t.rect.h).endArray()
        j.name("cols").beginArray(); t.colFractions.forEach { j.value(it) }; j.endArray()
        j.name("rows").beginArray(); t.rowFractions.forEach { j.value(it) }; j.endArray()
        j.name("stroke_rgba")
        writeRgba(j, t.strokeRgba)
        j.name("stroke_width").value(t.strokeWidth)
        t.box.fill?.let { j.name("box_fill"); writeRgba(j, it) }
        t.box.border?.let { j.name("box_border"); writeRgba(j, it) }
        if (t.box.borderWidth != 0.0) j.name("box_border_width").value(t.box.borderWidth)
        if (t.box.corner != 0.0) j.name("box_corner").value(t.box.corner)
        if (t.lines.neon) {
            j.name("neon").value(true)
            j.name("neon_strength").value(t.lines.neonStrength)
        }
        if (t.lines.dashed) {
            j.name("dashed").value(true)
            j.name("dash_length").value(t.lines.dashLength)
            j.name("dash_gap").value(t.lines.dashGap)
        }
        if (t.headerRow) j.name("table_header").value(true)
        if (t.bandedRows) j.name("table_banded").value(true)
        if (t.cellPadding != TableItem.DEFAULT_CELL_PADDING) j.name("table_padding").value(t.cellPadding)
        if (t.locked) j.name("locked").value(true)
        if (t.uid.isNotEmpty()) j.name("uid").value(t.uid)
        t.link?.let { j.name("link").value(it) }
        t.group?.let { j.name("group").value(it) }
        if (t.layer != 0) j.name("layer").value(t.layer)
        if (t.omittedBy != 0) j.name("omitted_by").value(t.omittedBy)
        if (t.cellStyles.isNotEmpty()) {
            j.name("cell_styles").beginArray()
            t.cellStyles.forEach { (at, c) ->
                j.beginObject()
                j.name("row").value(at.first)
                j.name("col").value(at.second)
                c.fill?.let { j.name("fill"); writeRgba(j, it) }
                c.border?.let { j.name("border"); writeRgba(j, it) }
                if (c.borderWidth != 0.0) j.name("border_width").value(c.borderWidth)
                j.endObject()
            }
            j.endArray()
        }
        if (t.cellTextColors.isNotEmpty()) {
            j.name("cell_text_colors").beginArray()
            t.cellTextColors.forEach { (at, color) ->
                j.beginObject()
                j.name("row").value(at.first)
                j.name("col").value(at.second)
                j.name("rgba"); writeRgba(j, color)
                j.endObject()
            }
            j.endArray()
        }
        if (t.hasCells()) {
            j.name("cells").beginArray()
            for (r in 0 until t.rows) {
                j.beginArray()
                for (c in 0 until t.cols) j.value(t.cell(c, r))
                j.endArray()
            }
            j.endArray()
        }
        j.endObject()
    }

    /** A note link: its button box, label, target (uri + name), pages and color. All additive. */
    private fun writeNoteLink(j: JsonWrite, item: NoteLinkItem, id: Int?) {
        j.beginObject()
        j.name("kind").value(NoteLinkItem.KIND)
        id?.let { j.name("id").value(it) }
        j.name("rect").beginArray().value(item.rect.x).value(item.rect.y).value(item.rect.w).value(item.rect.h).endArray()
        if (item.displayName.isNotEmpty()) j.name("display_name").value(item.displayName)
        if (item.targetId.isNotEmpty()) j.name("target_id").value(item.targetId)
        if (item.targetUri.isNotEmpty()) j.name("target_uri").value(item.targetUri)
        if (item.targetName.isNotEmpty()) j.name("target_name").value(item.targetName)
        if (item.pages.isNotEmpty()) {
            j.name("pages").beginArray()
            for (p in item.pages) j.value(p)
            j.endArray()
        }
        j.name("color")
        writeRgba(j, item.color)
        item.targetSpot()?.let { j.name("target_point").value(com.xnotes.core.links.DocLink.point(it.page, it.x, it.y)) }
        item.targetCanvasSpot()?.let {
            j.name("target_canvas_point").beginArray().value(it.x).value(it.y).endArray()
        }
        if (item.locked) j.name("locked").value(true)
        item.link?.let { j.name("link").value(it) }
        item.group?.let { j.name("group").value(it) }
        if (item.layer != 0) j.name("layer").value(item.layer)
        if (item.omittedBy != 0) j.name("omitted_by").value(item.omittedBy)
        j.endObject()
    }

    /** A sticky note: paper box, paper color, collapsed flag, text and note-local ink. */
    private fun writeSticky(j: JsonWrite, item: StickyNoteItem, id: Int?) {
        j.beginObject()
        j.name("kind").value(StickyNoteItem.KIND)
        id?.let { j.name("id").value(it) }
        j.name("rect").beginArray().value(item.rect.x).value(item.rect.y).value(item.rect.w).value(item.rect.h).endArray()
        j.name("color")
        writeRgba(j, item.color)
        if (item.collapsed) j.name("collapsed").value(true)
        if (item.text.isNotEmpty()) j.name("text").value(item.text)
        if (item.ink.isNotEmpty()) {
            j.name("ink").beginArray()
            for (s in item.ink) writeStickyStroke(j, s)
            j.endArray()
        }
        if (item.locked) j.name("locked").value(true)
        item.link?.let { j.name("link").value(it) }
        item.group?.let { j.name("group").value(it) }
        if (item.layer != 0) j.name("layer").value(item.layer)
        item.sync?.let { writeSync(j, it) }
        if (item.omittedBy != 0) j.name("omitted_by").value(item.omittedBy)
        j.endObject()
    }

    private fun writeLeanAnchor(j: JsonWrite, item: com.xnotes.core.model.LeanAnchorItem, id: Int?) {
        j.beginObject()
        j.name("kind").value(com.xnotes.core.model.LeanAnchorItem.KIND)
        id?.let { j.name("id").value(it) }
        j.name("rect").beginArray().value(item.rect.x).value(item.rect.y).value(item.rect.w).value(item.rect.h).endArray()
        j.name("lean_project").value(item.projectId)
        j.name("lean_title").value(item.title)
        j.name("lean_status").value(item.status)
        if (item.color != com.xnotes.core.model.LeanAnchorItem.DEFAULT_COLOR) {
            j.name("color")
            writeRgba(j, item.color)
        }
        if (item.uid.isNotEmpty()) j.name("uid").value(item.uid)
        item.sync?.let { writeSync(j, it) }
        if (item.locked) j.name("locked").value(true)
        item.link?.let { j.name("link").value(it) }
        item.group?.let { j.name("group").value(it) }
        if (item.layer != 0) j.name("layer").value(item.layer)
        if (item.omittedBy != 0) j.name("omitted_by").value(item.omittedBy)
        j.endObject()
    }

    private fun writeMathInstance(j: JsonWrite, item: com.xnotes.core.model.MathStudioInstanceItem, id: Int?) {
        j.beginObject()
        j.name("kind").value(com.xnotes.core.model.MathStudioInstanceItem.KIND)
        id?.let { j.name("id").value(it) }
        j.name("rect").beginArray().value(item.rect.x).value(item.rect.y).value(item.rect.w).value(item.rect.h).endArray()
        j.name("color")
        writeRgba(j, item.color)
        if (item.name.isNotEmpty() && item.name != com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_NAME) j.name("math_name").value(item.name)
        if (item.studioJson.isNotEmpty()) j.name("math_json").value(item.studioJson)
        if (item.locked) j.name("locked").value(true)
        item.link?.let { j.name("link").value(it) }
        item.group?.let { j.name("group").value(it) }
        if (item.layer != 0) j.name("layer").value(item.layer)
        item.sync?.let { writeSync(j, it) }
        if (item.omittedBy != 0) j.name("omitted_by").value(item.omittedBy)
        j.endObject()
    }

    private fun writeBrowserAnchor(j: JsonWrite, item: com.xnotes.core.model.BrowserAnchorItem, id: Int?) {
        j.beginObject()
        j.name("kind").value(com.xnotes.core.model.BrowserAnchorItem.KIND)
        id?.let { j.name("id").value(it) }
        j.name("rect").beginArray().value(item.rect.x).value(item.rect.y).value(item.rect.w).value(item.rect.h).endArray()
        j.name("color")
        writeRgba(j, item.color)
        if (item.title.isNotEmpty()) j.name("browser_title").value(item.title)
        if (item.url.isNotEmpty()) j.name("browser_url").value(item.url)
        if (item.html.isNotEmpty()) j.name("browser_html").value(item.html)
        item.htmlColor?.let { j.name("browser_html_color"); writeRgba(j, it) }
        if (item.allowNetwork) j.name("browser_allow_network").value(true)
        if (item.allowStorage) j.name("browser_allow_storage").value(true)
        if (item.sessionJson.isNotEmpty()) j.name("browser_session").value(item.sessionJson.take(com.xnotes.core.model.BrowserAnchorItem.MAX_SESSION_CHARS))
        if (item.uid.isNotEmpty()) j.name("uid").value(item.uid)
        if (item.locked) j.name("locked").value(true)
        item.link?.let { j.name("link").value(it) }
        item.group?.let { j.name("group").value(it) }
        if (item.layer != 0) j.name("layer").value(item.layer)
        item.sync?.let { writeSync(j, it) }
        if (item.omittedBy != 0) j.name("omitted_by").value(item.omittedBy)
        j.endObject()
    }

    /** A stroke inside a sticky note: same fields as a top-level stroke, note-local. */
    private fun writeStickyStroke(j: JsonWrite, s: Stroke) {
        val withTime = s.config.speedStrength != 0.0
        j.beginObject()
        j.name("tool").value(s.tool.id)
        j.name("config").beginObject()
        j.name("base_width").value(s.config.baseWidth)
        j.name("pressure_enabled").value(s.config.pressureEnabled)
        j.name("pressure_min_factor").value(s.config.pressureMinFactor)
        j.name("direction_strength").value(s.config.directionStrength)
        j.name("rgba")
        writeRgba(j, s.config.rgba)
        if (s.config.speedStrength != 0.0) j.name("speed_strength").value(s.config.speedStrength)
        if (s.config.taperEnabled) {
            j.name("taper_enabled").value(true)
            j.name("taper_min_factor").value(s.config.taperMinFactor)
        }
        if (s.config.neon) {
            j.name("neon").value(true)
            j.name("neon_strength").value(s.config.neonStrength)
        }
        if (s.tool == Tool.DASHED) {
            j.name("dash_length").value(s.config.dashLength)
            j.name("dash_gap").value(s.config.dashGap)
        }
        if (s.tool == Tool.HIGHLIGHTER) {
            j.name("highlighter_alpha").value(s.config.highlighterAlpha)
            if (s.config.highlighterInverse) j.name("highlighter_inverse").value(true)
            if (s.config.highlighterSquareTip) j.name("highlighter_square_tip").value(true)
            if (s.config.highlighterBehind) j.name("highlighter_behind").value(true)
        }
        if (s.config.opacityEnabled) j.name("opacity").value(s.config.opacity)
        j.endObject()
        j.name("samples").beginArray()
        s.forEachSample { x, y, p, t, _ ->
            j.samplePoint(x, y, p, if (withTime) t else null)
        }
        j.endArray()
        if (withTime) j.name("speed_scale").value(s.speedScale)
        if (s.smoothScale != 1.0) j.name("smooth_scale").value(s.smoothScale)
        if (s.straight) j.name("straight").value(true)
        j.endObject()
    }

    /**
     * A connector goes down as the plain polyline it draws, which older readers show as it is, and
     * then as itself: its routing, its two ends (glued ones naming their item's id and point) and its
     * route. Its style and label are a shape's.
     */
    /** A tape: its mode, the points it runs along and its width, colour and pattern. Peeling is never saved. */
    private fun writeTape(j: JsonWrite, t: TapeItem) {
        val s = t.shape
        j.beginObject()
        j.name("kind").value(TapeItem.KIND)
        j.name("mode").value(s.mode.id)
        j.name("points").beginArray()
        for (p in s.points) j.beginArray().value(p.x).value(p.y).endArray()
        j.endArray()
        j.name("width").value(s.width)
        j.name("rgba")
        writeRgba(j, t.rgba)
        if (t.pattern != TapePattern.SOLID) j.name("pattern").value(t.pattern.id)
        if (t.locked) j.name("locked").value(true)
        t.group?.let { j.name("group").value(it) }
        if (t.layer != 0) j.name("layer").value(t.layer)
        if (t.omittedBy != 0) j.name("omitted_by").value(t.omittedBy)
        j.endObject()
    }

    private fun writeConnector(j: JsonWrite, c: ConnectorItem, ids: Map<CanvasItem, Int>) {
        val line = PathFlattener.flatten(c.body(), STAND_IN_FLATTEN)
        val drawn = Rect.bounding(line)
        j.beginObject()
        j.name("kind").value(ShapeItem.KIND)
        ids[c]?.let { j.name("id").value(it) }
        j.name("shape").value(ShapeKind.POLYLINE.id)
        j.name("start").beginArray().value(drawn.left).value(drawn.top).endArray()
        j.name("end").beginArray().value(drawn.right).value(drawn.bottom).endArray()
        j.name("stroke_rgba")
        writeRgba(j, c.strokeRgba)
        j.name("stroke_width").value(c.strokeWidth)
        j.name("fill_rgba").nullValue()
        j.name("points").beginArray()
        for (p in line) j.beginArray().value(p.x).value(p.y).endArray()
        j.endArray()
        if (c.headStart != Head.NONE) j.name("head_start").value(c.headStart.id)
        if (c.headEnd != Head.NONE) j.name("head_end").value(c.headEnd.id)
        if (c.omittedBy != 0) j.name("omitted_by").value(c.omittedBy)
        if (c.neon) {
            j.name("neon").value(true)
            j.name("neon_strength").value(c.neonStrength)
        }
        if (c.dashed) {
            j.name("dashed").value(true)
            j.name("dash_length").value(c.dashLength)
            j.name("dash_gap").value(c.dashGap)
        }
        j.name("connector").beginObject()
        j.name("routing").value(c.routing.id)
        j.name("from")
        writeEnd(j, c.start, ids)
        j.name("to")
        writeEnd(j, c.end, ids)
        if (c.routing.orthogonal) {
            j.name("axis").value(if (c.elbow.first == Axis.H) "h" else "v")
            j.name("coords").beginArray()
            for (v in c.elbow.coords) j.value(v)
            j.endArray()
        } else if (c.waypoints.isNotEmpty()) {
            j.name("waypoints").beginArray()
            for (p in c.waypoints) j.beginArray().value(p.x).value(p.y).endArray()
            j.endArray()
        }
        j.endObject()
        c.label?.takeIf { it.text.isNotEmpty() }?.let { l ->
            j.name("label").beginObject()
            j.name("text").value(l.text)
            j.name("rgba")
            writeRgba(j, l.style.rgba)
            j.name("point_size").value(l.style.pointSize)
            if (l.style.face != TextItem.DEFAULT_FACE) j.name("font_face").value(l.style.face.id)
            if (c.labelAt != 0.5) j.name("at").value(c.labelAt)
            j.endObject()
        }
        c.sync?.let { writeSync(j, it) }
        if (c.locked) j.name("locked").value(true)
        c.link?.let { j.name("link").value(it) }
        c.group?.let { j.name("group").value(it) }
        if (c.layer != 0) j.name("layer").value(c.layer)
        j.endObject()
    }

    /** Where a connector end sits, and what it is glued to when that is on the page too. */
    private fun writeEnd(j: JsonWrite, e: ConnectorEnd, ids: Map<CanvasItem, Int>) {
        j.beginObject()
        j.name("at").beginArray().value(e.at.x).value(e.at.y).endArray()
        e.target?.let { ids[it] }?.let { id ->
            j.name("item").value(id)
            j.name("point").value(e.point)
        }
        j.endObject()
    }

    private fun writeRgba(j: JsonWrite, c: Rgba) {
        j.beginArray().value(c.r).value(c.g).value(c.b).value(c.a).endArray()
    }

    /** A page/document style, written only when something is overridden (forgiving: fields are optional). */
    private fun writeStyle(j: JsonWrite, s: PageStyle) {
        if (s.isEmpty) return
        j.name("style").beginObject()
        s.pageColor?.let {
            j.name("page_color")
            writeRgba(j, it)
        }
        s.template?.let { t ->
            // Built-in rulings keep the old "pattern" name, so older builds still draw them.
            if (t == PageTemplates.NONE || PageTemplates.isBuiltIn(t)) j.name("pattern").value(t) else j.name("template").value(t)
        }
        s.patternColor?.let {
            j.name("pattern_color")
            writeRgba(j, it)
        }
        s.spacing?.let { j.name("spacing").value(it) }
        s.accentColor?.let {
            j.name("accent_color")
            writeRgba(j, it)
        }
        s.params?.takeIf { it.isNotEmpty() }?.let { params ->
            j.name("params").beginObject()
            for ((k, v) in params.toSortedMap()) j.name(k).value(v)
            j.endObject()
        }
        s.colors?.takeIf { it.isNotEmpty() }?.let { colors ->
            j.name("colors").beginObject()
            for ((k, v) in colors.toSortedMap()) {
                j.name(k)
                writeRgba(j, v)
            }
            j.endObject()
        }
        // Additive like every other override, so older readers (which skip unknown keys) stay compatible.
        s.invertColors?.let { j.name("invert_colors").value(it) }
        s.invertImages?.let { j.name("invert_images").value(it) }
        j.endObject()
    }

    /** A page/document margin override, written only when an edge is set (fractions 0..1). */
    private fun writeMargins(j: JsonWrite, m: PageMargins) {
        if (m.isEmpty) return
        j.name("margins").beginObject()
        m.left?.let { j.name("left").value(it) }
        m.top?.let { j.name("top").value(it) }
        m.right?.let { j.name("right").value(it) }
        m.bottom?.let { j.name("bottom").value(it) }
        j.endObject()
    }

    /** How many shapes the last [read] took from the fork's own kinds onto upstream's. */
    var forkShapesRead = 0
        private set

    /** The size of pages added to the note, written only when it sets one (else they copy the page before). */
    private fun writeNewPageSize(j: JsonWrite, c: PageSizeChoice) {
        j.name("new_page_size").beginObject()
        j.name("size").value(c.size.name.lowercase())
        j.name("orientation").value(c.orientation.toName())
        j.name("custom_width_mm").value(c.customWidthMm)
        j.name("custom_height_mm").value(c.customHeightMm)
        j.endObject()
    }

    /**
     * Read a `.pnote` from [input]. When [pdfDir] is non-null an embedded source PDF, and when
     * [imageDir] is non-null the inserted images, are streamed out to fresh temp files in those dirs
     * (so neither is ever held in RAM) and the caller owns those files' lifetime. When a dir is null
     * that asset is skipped, which is what validation-only reads want.
     */
    fun read(
        input: InputStream,
        pdfDir: File? = null,
        imageDir: File? = null,
        timing: ReadTiming? = null,
    ): Document {
        forkShapesRead = 0
        var manifest: ParsedManifest? = null
        var flowBytes: ByteArray? = null
        var markupBytes: ByteArray? = null
        val templates = HashMap<String, String>()
        val packages = HashMap<String, File>()
        val imageFiles = HashMap<String, File>()
        val audioFiles = HashMap<String, File>()
        val htmlDirs = HashMap<String, File>()
        val htmlSnapshots = HashMap<String, File>()
        val modelFiles = HashMap<String, File>()
        var pdfFile: File? = null
        val bounded = BoundedZip.Reader(BoundedZip.NOTE)
        // ZipInputStream reads its headers through a tiny internal buffer; a raw SAF/pipe stream
        // then costs one syscall per chunk. A large read-ahead buffer makes the sequential fallback
        // (cloud pipes, encrypted folders) far cheaper too.
        ZipInputStream(java.io.BufferedInputStream(input, 128 * 1024)).use { zis ->
            var entry: ZipEntry? = bounded.nextEntry(zis)
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name
                    if (name == "manifest.json") {
                        // Parsed straight off the zip stream: a dense note's manifest is never
                        // materialized as bytes, a String, or an org.json DOM (which held a boxed
                        // wrapper per number and made big notes cost minutes and ~3x their heap).
                        if (manifest == null) {
                            val probe = InflateProbe(bounded.stream(zis))
                            val started = System.nanoTime()
                            manifest = try {
                                parseManifest(JsonPull(InputStreamReader(probe, Charsets.UTF_8)))
                            } catch (_: JsonPullException) {
                                throw XNoteFormatException(NOT_XNOTE)
                            }
                            timing?.inflateMs = probe.nanos / 1_000_000L
                            timing?.parseMs = (System.nanoTime() - started - probe.nanos) / 1_000_000L
                        }
                    } else if (name == "assets/source.pdf") {
                        // Never slurp the PDF into memory: stream it to disk (or skip it).
                        if (pdfDir != null) {
                            val started = System.nanoTime()
                            val f = File.createTempFile("src", ".pdf", pdfDir)
                            FileOutputStream(f).use { bounded.copyTo(zis, it) }
                            pdfFile = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else if (name.startsWith("assets/image-")) {
                        // Stream images to disk too (or skip): a note full of large images must never
                        // load all their encoded bytes into the heap at once.
                        if (imageDir != null) {
                            val started = System.nanoTime()
                            val ext = imageAssetSuffix(name)
                            val f = File.createTempFile("img", ext, imageDir)
                            FileOutputStream(f).use { bounded.copyTo(zis, it) }
                            imageFiles[name] = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else if (name.startsWith(AUDIO_ASSET)) {
                        // A recording streams to disk beside the images; it is played from the file.
                        if (imageDir != null) {
                            val started = System.nanoTime()
                            val f = File.createTempFile("aud", null, imageDir)
                            FileOutputStream(f).use { bounded.copyTo(zis, it) }
                            audioFiles[name] = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else if (name.startsWith(TEMPLATE_ASSET) && name.endsWith(TEMPLATE_EXT)) {
                        // A packaged template goes to disk like an image, so its pictures never sit in the heap.
                        val key = name.substring(TEMPLATE_ASSET.length, name.length - TEMPLATE_EXT.length)
                        if (imageDir != null && TEMPLATE_KEY.matches(key)) {
                            val f = File.createTempFile("tpl", TEMPLATE_EXT, imageDir)
                            FileOutputStream(f).use { bounded.copyTo(zis, it) }
                            packages[key] = f
                        }
                    } else if (HtmlPageAssets.isSnapshotEntry(name)) {
                        if (imageDir != null) {
                            val started = System.nanoTime()
                            val f = File.createTempFile("htmlsnap", ".png", imageDir)
                            FileOutputStream(f).use { bounded.copyTo(zis, it) }
                            htmlSnapshots[name] = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else if (HtmlPageAssets.assetRootOf(name) != null) {
                        if (imageDir != null) {
                            val root = HtmlPageAssets.assetRootOf(name)!!
                            val rel = HtmlPageAssets.safeRelative(name.substring(root.length + 1))
                            if (rel != null) {
                                val started = System.nanoTime()
                                val dir = htmlDirs.getOrPut(root) {
                                    File(imageDir, "html-${java.util.UUID.randomUUID()}").apply { mkdirs() }
                                }
                                val outFile = HtmlPageAssets.resolve(dir, rel)
                                if (outFile != null) {
                                    outFile.parentFile?.mkdirs()
                                    FileOutputStream(outFile).use { bounded.copyTo(zis, it) }
                                }
                                timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                            }
                        }
                    } else if (name.startsWith(Model3D.ASSET_PREFIX)) {
                        if (imageDir != null && Model3D.isAssetName(name)) {
                            val started = System.nanoTime()
                            val f = File.createTempFile("model", null, imageDir)
                            FileOutputStream(f).use { bounded.copyTo(zis, it) }
                            modelFiles[name] = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else if (name == FlowXml.ENTRY_NAME) {
                        flowBytes = bounded.readBytes(zis, 32L shl 20)
                    } else if (name == MarkupsXfdf.ENTRY_NAME) {
                        markupBytes = bounded.readBytes(zis, MarkupsXfdf.MAX_BYTES.toLong())
                    } else if (name.startsWith(TEMPLATE_DIR) && name.endsWith(TEMPLATE_EXT)) {
                        val key = name.substring(TEMPLATE_DIR.length, name.length - TEMPLATE_EXT.length)
                        val bytes = bounded.readBytes(zis, TemplateReader.MAX_BYTES.toLong())
                        if (TEMPLATE_KEY.matches(key)) templates[key] = String(bytes, Charsets.UTF_8)
                    }
                    // Anything else is an asset from a newer version: skipped, never buffered.
                }
                bounded.drain(zis)
                zis.closeEntry()
                entry = bounded.nextEntry(zis)
            }
        }
        return buildDocument(manifest, flowBytes, markupBytes, templates, packages, imageFiles, audioFiles, pdfFile, htmlDirs, htmlSnapshots, modelFiles, timing)
    }

    /**
     * Random-access read of a `.pnote` on a seekable channel. The manifest is parsed first straight
     * from the central directory, then stored assets are transferred straight into temp files
     * (zero-copy where the filesystem supports it) without scanning or inflating the whole ZIP.
     * Returns null when [ch] is not a plain ZIP the central directory can describe, so callers can
     * fall back to the stream reader (cloud pipes, wrapped/embedded notes).
     */
    fun read(
        ch: java.nio.channels.FileChannel,
        pdfDir: File? = null,
        imageDir: File? = null,
        timing: ReadTiming? = null,
    ): Document? {
        val entries = BundleZip.directory(ch) ?: return null
        forkShapesRead = 0
        var manifest: ParsedManifest? = null
        var flowBytes: ByteArray? = null
        var markupBytes: ByteArray? = null
        val templates = HashMap<String, String>()
        val packages = HashMap<String, File>()
        val imageFiles = HashMap<String, File>()
        val audioFiles = HashMap<String, File>()
        val htmlDirs = HashMap<String, File>()
        val htmlSnapshots = HashMap<String, File>()
        val modelFiles = HashMap<String, File>()
        var pdfFile: File? = null
        val bounded = BoundedZip.Reader(BoundedZip.NOTE)
        for (e in entries) {
            if (e.name.endsWith("/")) continue
            bounded.beginKnown(e.name, e.size, e.compressedSize, e.method)
            val name = e.name
            when {
                name == "manifest.json" -> {
                    if (manifest == null) {
                        val started = System.nanoTime()
                        val parsed = BundleZip.readEntry(ch, e) { raw ->
                            val probe = InflateProbe(bounded.wrap(raw))
                            val t = System.nanoTime()
                            val result = try {
                                parseManifest(JsonPull(InputStreamReader(probe, Charsets.UTF_8)))
                            } catch (_: JsonPullException) {
                                throw XNoteFormatException(NOT_XNOTE)
                            }
                            timing?.inflateMs = probe.nanos / 1_000_000L
                            timing?.parseMs = (System.nanoTime() - t - probe.nanos) / 1_000_000L
                            result
                        } ?: throw XNoteFormatException(NOT_XNOTE)
                        manifest = parsed
                        if (timing != null && timing.parseMs == 0L && timing.inflateMs == 0L) {
                            timing.parseMs = (System.nanoTime() - started) / 1_000_000L
                        }
                    }
                }
                name == "assets/source.pdf" -> {
                    if (pdfDir != null) {
                        val started = System.nanoTime()
                        val f = File.createTempFile("src", ".pdf", pdfDir)
                        val written = BundleZip.extractTo(ch, e, f, bounded)
                        if (written == null) f.delete() else {
                            pdfFile = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else {
                        bounded.reserve(e.size)
                    }
                }
                name.startsWith("assets/image-") -> {
                    if (imageDir != null) {
                        val started = System.nanoTime()
                        val ext = imageAssetSuffix(name)
                        val f = File.createTempFile("img", ext, imageDir)
                        val written = BundleZip.extractTo(ch, e, f, bounded)
                        if (written == null) f.delete() else {
                            imageFiles[name] = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else {
                        bounded.reserve(e.size)
                    }
                }
                name.startsWith(AUDIO_ASSET) -> {
                    if (imageDir != null) {
                        val started = System.nanoTime()
                        val f = File.createTempFile("aud", null, imageDir)
                        val written = BundleZip.extractTo(ch, e, f, bounded)
                        if (written == null) f.delete() else {
                            audioFiles[name] = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else {
                        bounded.reserve(e.size)
                    }
                }
                name.startsWith(TEMPLATE_ASSET) && name.endsWith(TEMPLATE_EXT) -> {
                    val key = name.substring(TEMPLATE_ASSET.length, name.length - TEMPLATE_EXT.length)
                    if (imageDir != null && TEMPLATE_KEY.matches(key)) {
                        val f = File.createTempFile("tpl", TEMPLATE_EXT, imageDir)
                        val written = BundleZip.extractTo(ch, e, f, bounded)
                        if (written == null) f.delete() else packages[key] = f
                    } else {
                        bounded.reserve(e.size)
                    }
                }
                HtmlPageAssets.isSnapshotEntry(name) -> {
                    if (imageDir != null) {
                        val started = System.nanoTime()
                        val f = File.createTempFile("htmlsnap", ".png", imageDir)
                        val written = BundleZip.extractTo(ch, e, f, bounded)
                        if (written == null) f.delete() else {
                            htmlSnapshots[name] = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else {
                        bounded.reserve(e.size)
                    }
                }
                HtmlPageAssets.assetRootOf(name) != null -> {
                    val root = HtmlPageAssets.assetRootOf(name)!!
                    val rel = HtmlPageAssets.safeRelative(name.substring(root.length + 1))
                    if (imageDir != null && rel != null) {
                        val started = System.nanoTime()
                        val dir = htmlDirs.getOrPut(root) {
                            File(imageDir, "html-${java.util.UUID.randomUUID()}").apply { mkdirs() }
                        }
                        val outFile = HtmlPageAssets.resolve(dir, rel)
                        if (outFile != null) {
                            outFile.parentFile?.mkdirs()
                            val written = BundleZip.extractTo(ch, e, outFile, bounded)
                            if (written == null) outFile.delete()
                        }
                        timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                    } else {
                        bounded.reserve(e.size)
                    }
                }
                name.startsWith(Model3D.ASSET_PREFIX) -> {
                    if (imageDir != null && Model3D.isAssetName(name)) {
                        val started = System.nanoTime()
                        val f = File.createTempFile("model", null, imageDir)
                        val written = BundleZip.extractTo(ch, e, f, bounded)
                        if (written == null) f.delete() else {
                            modelFiles[name] = f
                            timing?.assetsMs += (System.nanoTime() - started) / 1_000_000L
                        }
                    } else {
                        bounded.reserve(e.size)
                    }
                }
                name == FlowXml.ENTRY_NAME -> {
                    flowBytes = BundleZip.readEntry(ch, e) { raw ->
                        bounded.readBytes(bounded.wrap(raw), 32L shl 20)
                    }
                }
                name == MarkupsXfdf.ENTRY_NAME -> {
                    markupBytes = BundleZip.readEntry(ch, e) { raw ->
                        bounded.readBytes(bounded.wrap(raw), MarkupsXfdf.MAX_BYTES.toLong())
                    }
                }
                name.startsWith(TEMPLATE_DIR) && name.endsWith(TEMPLATE_EXT) -> {
                    val key = name.substring(TEMPLATE_DIR.length, name.length - TEMPLATE_EXT.length)
                    val bytes = BundleZip.readEntry(ch, e) { raw ->
                        bounded.readBytes(bounded.wrap(raw), TemplateReader.MAX_BYTES.toLong())
                    }
                    if (bytes != null && TEMPLATE_KEY.matches(key)) templates[key] = String(bytes, Charsets.UTF_8)
                }
                else -> {
                    // Unknown future assets are skipped, but still count against the caps.
                    if (e.size > 0) bounded.reserve(e.size)
                }
            }
        }
        return buildDocument(manifest, flowBytes, markupBytes, templates, packages, imageFiles, audioFiles, pdfFile, htmlDirs, htmlSnapshots, modelFiles, timing)
    }

    private fun buildDocument(
        manifest: ParsedManifest?,
        flowBytes: ByteArray?,
        markupBytes: ByteArray?,
        templates: HashMap<String, String>,
        packages: HashMap<String, File>,
        imageFiles: HashMap<String, File>,
        audioFiles: HashMap<String, File>,
        pdfFile: File?,
        htmlDirs: HashMap<String, File>,
        htmlSnapshots: HashMap<String, File>,
        modelFiles: HashMap<String, File>,
        timing: ReadTiming?,
    ): Document {
        val m = manifest ?: throw XNoteFormatException(NOT_XNOTE)
        if (!m.formatOk) throw XNoteFormatException(NOT_XNOTE)
        BundleMigrations.requireNoteVersion(m.version)

        val doc = Document(dpi = m.dpi)
        doc.fileId = m.fileId
        doc.created = m.created
        doc.templates = templates
        doc.templatePackages = packages
        doc.style = m.style
        doc.margins = m.margins
        doc.newPageSize = m.newPageSize
        doc.mathStudioJson = m.mathStudio
        doc.leanProjects.addAll(m.leanProjects.deepCopyLean())
        doc.layers.restore(LayerStack(m.layers).also { stack -> m.activeLayer?.let { stack.active = it } })

        if (m.hasPdf) {
            doc.pdfFile = pdfFile
        } else {
            pdfFile?.delete() // a stray PDF with no manifest flag: don't leak the temp file
        }

        doc.bookmarks.addAll(m.bookmarks)
        flowBytes?.let { FlowXml.readInto(doc.flow, it) }

        if (m.pages.isEmpty()) {
            doc.pages.add(Page.blank(PageSize.A4, Orientation.PORTRAIT, m.dpi))
            BundleMigrations.migrateNote(doc, m.version, m.writer) { ms -> timing?.compactMs = ms }
            return doc
        }
        doc.pages.addAll(m.pages)
        // Reattach the extracted self-contained site and latest snapshot to each HTML page; any
        // entries a manifest did not claim are removed so a crafted bundle cannot leave junk behind.
        val usedHtmlDirs = HashSet<File>()
        val usedHtmlSnaps = HashSet<File>()
        for (pending in m.pageHtml) {
            pending.assetRoot?.let { htmlDirs[it] }?.let { dir ->
                pending.html.directory = dir
                usedHtmlDirs.add(dir)
            }
            pending.snapshot?.let { htmlSnapshots[it] }?.let { file ->
                pending.html.snapshotFile = file
                usedHtmlSnaps.add(file)
            }
        }
        for ((_, dir) in htmlDirs) if (dir !in usedHtmlDirs) dir.deleteRecursively()
        for ((_, file) in htmlSnapshots) if (file !in usedHtmlSnaps) file.delete()
        // Version migrations run before markups are materialised, matching the old per-writer
        // template inheritance and ink compaction order.
        BundleMigrations.migrateNote(doc, m.version, m.writer) { ms -> timing?.compactMs = ms }
        markupBytes?.let { MarkupsXfdf.readInto(doc.pages, it) }

        // Image entries stream out of the zip after the manifest, so image items materialize only
        // now that their files exist; the recorded index restores each one's z-order slot.
        for ((page, specs, glue) in m.pageImages) {
            var dropped = 0
            for (spec in specs) {
                val item = when (spec) {
                    is PendingImage -> materializeImage(spec, imageFiles, modelFiles)
                    is PendingPaint -> materializePaint(spec, imageFiles)
                    is PendingAudio -> materializeAudio(spec, audioFiles, m.dpi)
                }
                if (item == null) {
                    dropped++
                } else {
                    page.items.add(spec.index - dropped, item)
                    val glueId = (spec as? PendingImage)?.id ?: (spec as? PendingPaint)?.id
                    if (glueId != null) glue.named(item, glueId)
                }
            }
            // Notes from before the paper flag: an image imported as the page sits under any colour, filling it exactly.
            (page.items.firstOrNull { (it as? ShapeItem)?.isFill != true } as? ImageItem)?.let {
                if (it.angle == 0.0 && it.orientation == 0 && it.part == null &&
                    it.rect.x == 0.0 && it.rect.y == 0.0 && it.rect.w == page.width && it.rect.h == page.height
                ) it.paper = true
            }
        }
        // A recording whose item did not survive leaves its file behind; nothing else will delete it.
        val used = m.pageImages.flatMap { it.second }.filterIsInstance<PendingAudio>().map { it.asset }.toSet()
        for ((name, f) in audioFiles) if (name !in used) f.delete()
        val usedModels = m.pageImages.flatMap { it.second }.filterIsInstance<PendingImage>().mapNotNull { it.model?.asset }.toSet()
        for ((name, f) in modelFiles) if (name !in usedModels) f.delete()
        // Every page's items are in, so connectors can glue to whatever their ends name.
        for (glue in m.pageGlue) glue.resolve()

        for (page in doc.pages) {
            doc.layers.adopt(page.items)
            if (!doc.layers.inOrder(page.items)) {
                val sorted = doc.layers.sorted(page.items)
                page.items.clear()
                page.items.addAll(sorted)
            }
        }
        return doc
    }

    // --- streaming json -> model ---

    private class ParsedManifest {
        var formatOk = false
        val leanProjects = ArrayList<LeanProject>()
        var version = 1
        var layers: List<Layer> = emptyList()
        var activeLayer: Int? = null
        var writer = 0
        var fileId = ""
        var created: Long? = null
        var dpi = PageSize.DEFAULT_DPI
        var hasPdf = false
        var style = PageStyle()
        var margins = PageMargins()
        var newPageSize: PageSizeChoice? = null
        var mathStudio: String? = null
        val bookmarks = ArrayList<Bookmark>()
        val pages = ArrayList<Page>()
        val pageImages = ArrayList<Triple<Page, List<Pending>, GlueRead>>()
        val pageGlue = ArrayList<GlueRead>()
        val pageHtml = ArrayList<ParsedHtml>()
    }

    private class ParsedHtml(val html: HtmlPage, val assetRoot: String?, val snapshot: String?)

    private class ParsedHtmlSpec(
        val title: String,
        val entry: String,
        val sourceUrl: String?,
        val allowNetwork: Boolean,
        val assetRoot: String?,
        val snapshot: String?,
    )

    /** An item parsed before its asset entry has streamed out of the zip, and the slot it goes back to. */
    private sealed class Pending(val index: Int, val asset: String) {
        var layer = 0
    }

    private class PendingImage(
        index: Int,
        asset: String,
        val rect: Rect?,
        val srcW: Int,
        val srcH: Int,
        val orientation: Int,
        val angle: Double,
        val flip: Flip,
        val locked: Boolean,
        val id: Int?,
        val link: String?,
        val sync: SyncMark?,
        val group: Int? = null,
        val part: Rect? = null,
        val uid: String? = null,
        val omittedBy: Int = 0,
        val paper: Boolean = false,
        val model: Model3DSpec? = null,
    ) : Pending(index, asset)

    private class Model3DSpec(val asset: String, val format: String, val title: String)

    private class PendingPaint(
        index: Int,
        asset: String,
        val rect: Rect?,
        val width: Int,
        val height: Int,
        val angle: Double,
        val layers: List<PaintLayerSpec>,
        val locked: Boolean,
        val id: Int?,
        val link: String?,
        val sync: SyncMark?,
        val group: Int?,
        val uid: String?,
        val omittedBy: Int,
        val reference: String? = null,
        val referenceVisible: Boolean = true,
        val dpi: Int = PaintPapers.DPI,
        val colorProfile: String = PaintProfiles.DEFAULT_ID,
        val preview: PaintPreviewSpec? = null,
    ) : Pending(index, asset)

    private class PendingAudio(
        index: Int,
        asset: String,
        val rect: Rect?,
        val rid: Int,
        val name: String,
        val durationMs: Int,
        val peaks: ByteArray,
        val locked: Boolean,
        val group: Int? = null,
        val uid: String? = null,
        val omittedBy: Int = 0,
        val transcript: String? = null,
    ) : Pending(index, asset)

    /**
     * A note's page count, PDF flag and created time, read from [ch] through the zip's central directory
     * straight to the manifest, so neither the embedded PDF nor any image is read. Null when [ch] is not a
     * note it can read that way (a pipe from a cloud provider, say), for [peek] from a stream instead.
     */
    fun peek(ch: java.nio.channels.FileChannel): NotePeek? =
        runCatching { ZipTail.readEntry(ch, "manifest.json") { peekManifest(it) } }.getOrNull()

    /** [peek] for a note that only comes as a stream: reads through to the manifest, skipping what comes before it. */
    fun peek(input: InputStream): NotePeek? = runCatching {
        val bounded = BoundedZip.Reader(BoundedZip.NOTE)
        ZipInputStream(input).use { zis ->
            var entry = bounded.nextEntry(zis)
            while (entry != null) {
                if (entry.name == "manifest.json") return@runCatching peekManifest(bounded.stream(zis))
                bounded.drain(zis)
                entry = bounded.nextEntry(zis)
            }
            null
        }
    }.getOrNull()

    /** The header fields and the page count of manifest [json], skipping every page's contents; null when it isn't a note's. */
    fun peekManifest(json: InputStream): NotePeek? {
        val p = JsonPull(InputStreamReader(json, Charsets.UTF_8))
        var isNote = false
        var hasPdf = false
        var created: Long? = null
        var pages = 0
        var writer = 0
        var fileId: String? = null
        var htmlPages = 0
        var leanProjects = 0
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "format" -> isNote = stringOr(p, "") in NOTE_FORMATS
                "writer" -> writer = intOr(p, 0)
                "file_id" -> fileId = stringOrNull(p)?.takeIf { it.isNotBlank() }
                "created" -> created = stringOrNull(p)?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                "has_pdf" -> hasPdf = boolOr(p, false)
                "html_pages" -> htmlPages = intOr(p, 0).coerceAtLeast(0)
                "lean_count" -> leanProjects = intOr(p, 0).coerceAtLeast(0)
                "pages" -> {
                    if (p.peek() != JsonPull.Token.BEGIN_ARRAY) { p.skipValue(); continue }
                    p.beginArray()
                    while (p.hasNext()) { p.skipValue(); pages++ }
                    p.endArray()
                    // The writer puts every field the peek wants ahead of the pages, so the rest can go unread.
                    if (isNote) break
                }
                else -> p.skipValue()
            }
        }
        return if (isNote) NotePeek(pages, hasPdf, created, writer, fileId, htmlPages, leanProjects) else null
    }

    private fun parseManifest(p: JsonPull): ParsedManifest {
        val m = ParsedManifest()
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "format" -> {
                    if (stringOr(p, "") !in NOTE_FORMATS) throw XNoteFormatException(NOT_XNOTE)
                    m.formatOk = true
                }
                "version" -> m.version = intOr(p, 1)
                "writer" -> m.writer = intOr(p, 0)
                "file_id" -> m.fileId = stringOr(p, "")
                "created" -> m.created = stringOrNull(p)?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                "dpi" -> m.dpi = intOr(p, PageSize.DEFAULT_DPI)
                "has_pdf" -> m.hasPdf = boolOr(p, false)
                "style" -> m.style = parseStyle(p)
                "margins" -> m.margins = parseMargins(p)
                "new_page_size" -> m.newPageSize = parseNewPageSize(p)
                "math_studio" -> m.mathStudio = stringOrNull(p)
                "bookmarks" -> parseBookmarks(p, m.bookmarks)
                "layers" -> m.layers = LayerJson.read(p)
                "active_layer" -> m.activeLayer = LayerJson.activeOrNull(p)
                "pages" -> parsePages(p, m)
                "lean_projects" -> parseLeanProjects(p, m.leanProjects)
                else -> p.skipValue()
            }
        }
        p.endObject()
        return m
    }

    private fun parseBookmarks(p: JsonPull, out: MutableList<Bookmark>) {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) return p.skipValue()
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
                p.skipValue()
                continue
            }
            var page = 0
            var label = ""
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "page" -> page = intOr(p, 0)
                    "label" -> label = stringOr(p, "")
                    else -> p.skipValue()
                }
            }
            p.endObject()
            out.add(Bookmark(page, label))
        }
        p.endArray()
    }

    private fun parsePages(p: JsonPull, m: ParsedManifest) {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) return p.skipValue()
        val (fallbackW, fallbackH) = PageSize.A4.pixels(Orientation.PORTRAIT, m.dpi)
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
                p.skipValue()
                continue
            }
            var width = fallbackW
            var height = fallbackH
            var pdfPage: Int? = null
            var pdfTurn = 0
            var cover = false
            var style = PageStyle()
            var margins = PageMargins()
            var linkBorder: Rgba? = null
            var rooms = emptyList<Room>()
            var htmlSpec: ParsedHtmlSpec? = null
            val items = mutableListOf<CanvasItem>()
            val pending = ArrayList<Pending>()
            val glue = GlueRead()
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "width" -> width = doubleOr(p, fallbackW)
                    "height" -> height = doubleOr(p, fallbackH)
                    "pdf_page" -> pdfPage = intOrNull(p)
                    "pdf_turn" -> pdfTurn = intOrNull(p) ?: 0
                    "cover" -> cover = boolOr(p, false)
                    "style" -> style = parseStyle(p)
                    "margins" -> margins = parseMargins(p)
                    "link_border" -> linkBorder = rgbaOrNull(p)
                    "rooms" -> rooms = parseRooms(p)
                    "html_page" -> htmlSpec = parseHtmlPage(p)
                    "items" -> parseItems(p, items, pending, glue)
                    else -> p.skipValue()
                }
            }
            p.endObject()
            if (!(width > 0.0 && width.isFinite() && height > 0.0 && height.isFinite())) {
                // a page with no area (a broken PDF page from an older import) takes its neighbour's size
                val prev = m.pages.lastOrNull()
                width = prev?.width ?: fallbackW
                height = prev?.height ?: fallbackH
                pdfPage = null
            }
            val html = htmlSpec?.let {
                HtmlPage(
                    title = it.title.ifBlank { "Interactive page" },
                    directory = null,
                    entry = it.entry,
                    sourceUrl = it.sourceUrl,
                    allowNetwork = it.allowNetwork,
                )
            }
            val page = Page(
                width = width, height = height, items = items, pdfPage = pdfPage, style = style, margins = margins,
                pdfTurn = if (pdfPage == null) 0 else PageTurn.normalize(pdfTurn),
                rooms = roomsWithin(rooms, width, height),
                htmlPage = html,
            )
            if (html != null && htmlSpec != null) m.pageHtml.add(ParsedHtml(html, htmlSpec.assetRoot, htmlSpec.snapshot))
            page.linkBorder = linkBorder
            // Only the first page can be the cover; a flag anywhere else is dropped.
            page.cover = cover && m.pages.isEmpty()
            m.pages.add(page)
            m.pageGlue.add(glue)
            if (pending.isNotEmpty()) m.pageImages.add(Triple(page, pending, glue))
        }
        p.endArray()
    }

    private fun parseHtmlPage(p: JsonPull): ParsedHtmlSpec? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return null
        }
        var title = "Interactive page"
        var entry = "index.html"
        var sourceUrl: String? = null
        var allowNetwork = false
        var assetRoot: String? = null
        var snapshot: String? = null
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "title" -> title = stringOr(p, title).take(120)
                "entry" -> entry = HtmlPageAssets.safeRelative(stringOr(p, "index.html")) ?: "index.html"
                "source_url" -> sourceUrl = stringOrNull(p)?.takeIf { it.isNotBlank() && it.length <= 2048 }
                "allow_network" -> allowNetwork = boolOr(p, false)
                "asset_root" -> assetRoot = stringOrNull(p)?.takeIf { HtmlPageAssets.isBundleRoot(it) }
                "snapshot" -> snapshot = stringOrNull(p)?.takeIf { HtmlPageAssets.isSnapshotEntry(it) }
                else -> p.skipValue()
            }
        }
        p.endObject()
        return ParsedHtmlSpec(title, entry, sourceUrl, allowNetwork, assetRoot, snapshot)
    }

    private fun parseItems(p: JsonPull, items: MutableList<CanvasItem>, pending: MutableList<Pending>, glue: GlueRead) {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) return p.skipValue()
        p.beginArray()
        while (p.hasNext()) parseItem(p, items, pending, glue)
        p.endArray()
    }

    /** Union of every kind's fields, so an item parses in one pass whatever its key order. */
    private class ItemScratch {
        var locked = false
        var layer = 0
        var paper = false
        var link: String? = null
        var group: Int? = null
        var uid: String? = null
        var kind: String? = null
        var id: Int? = null
        var connector: ConnectorScratch? = null
        var tool: String? = null
        var config: ConfigScratch? = null
        var samples: RawSamples? = null
        var speedScale = 1.0
        var smoothScale = 1.0
        var straight = false
        var asset: String? = null
        var rect: Rect? = null
        var srcW = 0
        var srcH = 0
        var orientation = 0
        var angle = 0.0
        var pos: Pt? = null
        var width = TextItem.DEFAULT_WIDTH
        var height = 0.0
        var text = ""
        var rgba: Rgba? = null
        var pointSize = TextItem.DEFAULT_POINT_SIZE
        var fontFace = ""
        var autoColor = false
        var autoWidth = false
        var flowXml: String? = null
        var textBold = false
        var textItalic = false
        var textMath = false
        var textUnderline = false
        var textStrike = false
        var textAlign = "left"
        var boxFill: Rgba? = null
        var boxBorder: Rgba? = null
        var boxBorderWidth = 0.0
        var boxCorner = 0.0
        var shape: String? = null
        var geom: String? = null
        var flipGeom: String? = null
        var flip: String? = null
        var path: String? = null
        var adj: DoubleArray? = null
        var n = 0
        var headStart: String? = null
        var headEnd: String? = null
        var label: LabelScratch? = null
        var start: Pt? = null
        var end: Pt? = null
        var strokeRgba: Rgba? = null
        var strokeWidth = 3.0
        var fillRgba: Rgba? = null
        var points: List<Pt>? = null
        var neon = false
        var neonStrength = 0.6
        var dashed = false
        var dashLength = 10.0
        var dashGap = 8.0
        var function: String? = null
        var functionFrom = 0.0
        var functionTo = 0.0
        var functionYMin: Double? = null
        var functionYMax: Double? = null
        var tableCols: List<Double>? = null
        var tableRows: List<Double>? = null
        var tableCells: List<List<String>>? = null
        var tableCellStyles: Map<Pair<Int, Int>, com.xnotes.core.model.CellStyle>? = null
        var tableCellTextColors: Map<Pair<Int, Int>, Rgba>? = null
        var tableHeaderRow: Boolean? = null
        var tableBandedRows: Boolean? = null
        var tableCellPadding: Double? = null
        var targetUri = ""
        var targetId = ""
        var targetName = ""
        var displayName = ""
        var notePages: List<Int>? = null
        var linkColor: Rgba? = null
        var linkPoint: com.xnotes.core.links.LinkTarget.Point? = null
        var linkCanvasPoint: com.xnotes.core.geometry.Pt? = null
        var rid = 0
        var name = ""
        var durationMs = 0
        var peaks: ByteArray? = null
        var transcript: String? = null
        var rec: Int? = null
        var recMs = 0
        var mode: String? = null
        var pattern: String? = null
        var tapeWidth: Double? = null
        var collapsed = false
        var stickyInk: MutableList<Stroke>? = null
        var mathInstanceName: String? = null
        var mathInstanceJson: String? = null
        var browserTitle: String? = null
        var browserUrl: String? = null
        var browserHtml: String? = null
        var browserHtmlColor: Rgba? = null
        var browserAllowNetwork = false
        var browserAllowStorage = false
        var browserSession: String? = null
        var omittedBy = 0
        var cuts: List<CutEdge> = emptyList()
        var part: Rect? = null
        var paintW = 0
        var paintH = 0
        var paintReference: String? = null
        var paintReferenceVisible = true
        var paintDpi = PaintPapers.DPI
        var paintProfile = PaintProfiles.DEFAULT_ID
        var paintLayers: List<PaintLayerSpec> = emptyList()
        var paintPreview: PaintPreviewSpec? = null
        var model: Model3DSpec? = null
        var leanProject: String? = null
        var leanTitle: String? = null
        var leanStatus: String? = null
    }

    /** Stroke config fields as written; null = absent, so defaults resolve exactly as before. */
    private class ConfigScratch {
        var baseWidth: Double? = null
        var pressureEnabled: Boolean? = null
        var pressureMinFactor: Double? = null
        var directionStrength: Double? = null
        var rgba: Rgba? = null
        var speedStrength: Double? = null
        var speedSmoothing: Double? = null
        var speedTop: Double? = null
        var taperEnabled: Boolean? = null
        var taperLength: Double? = null
        var taperMinFactor: Double? = null
        var neon: Boolean? = null
        var neonStrength: Double? = null
        var dashLength: Double? = null
        var dashGap: Double? = null
        var highlighterAlpha: Double? = null
        var highlighterInverse: Boolean? = null
        var highlighterSquareTip: Boolean? = null
        var highlighterBehind: Boolean? = null
        var opacity: Double? = null
    }

    private fun parseItem(p: JsonPull, items: MutableList<CanvasItem>, pending: MutableList<Pending>, glue: GlueRead) {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) return p.skipValue()
        val s = ItemScratch()
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "kind" -> s.kind = stringOr(p, "")
                "id" -> s.id = intOrNull(p)
                "connector" -> s.connector = parseConnector(p)
                "tool" -> s.tool = stringOr(p, "")
                "config" -> s.config = parseConfig(p)
                "samples" -> s.samples = parseSamples(p)
                "speed_scale" -> s.speedScale = doubleOr(p, 1.0)
                "smooth_scale" -> s.smoothScale = doubleOr(p, 1.0)
                "straight" -> s.straight = boolOr(p, false)
                "asset" -> s.asset = stringOr(p, "")
                "rect" -> s.rect = rectOrNull(p)
                "src_w" -> s.srcW = intOr(p, 0)
                "src_h" -> s.srcH = intOr(p, 0)
                "orientation" -> s.orientation = intOr(p, 0)
                "angle" -> s.angle = doubleOr(p, 0.0)
                "pos" -> s.pos = ptOrNull(p)
                "width" -> s.width = doubleOr(p, TextItem.DEFAULT_WIDTH).also { s.tapeWidth = it }
                "height" -> s.height = doubleOr(p, 0.0)
                "text" -> s.text = stringOr(p, "")
                "rgba" -> s.rgba = rgbaOrNull(p)
                "point_size" -> s.pointSize = doubleOr(p, TextItem.DEFAULT_POINT_SIZE)
                "font_face" -> s.fontFace = stringOr(p, "")
                "auto_color" -> s.autoColor = boolOr(p, false)
                "auto_width" -> s.autoWidth = boolOr(p, false)
                "flow" -> s.flowXml = stringOrNull(p)
                "bold" -> s.textBold = boolOr(p, false)
                "italic" -> s.textItalic = boolOr(p, false)
                "math" -> s.textMath = boolOr(p, false)
                "underline" -> s.textUnderline = boolOr(p, false)
                "strike" -> s.textStrike = boolOr(p, false)
                "align" -> s.textAlign = stringOr(p, "left")
                "box_fill" -> s.boxFill = rgbaOrNull(p)
                "box_border" -> s.boxBorder = rgbaOrNull(p)
                "box_border_width" -> s.boxBorderWidth = doubleOr(p, 0.0)
                "box_corner" -> s.boxCorner = doubleOr(p, 0.0)
                "shape" -> s.shape = stringOr(p, "")
                "geom" -> s.geom = stringOrNull(p)
                "flip_geom" -> s.flipGeom = stringOrNull(p)
                "flip" -> s.flip = stringOrNull(p)
                "path" -> s.path = stringOrNull(p)
                "adj" -> s.adj = doublesOrNull(p)
                "n" -> s.n = intOr(p, 0)
                "head_start" -> s.headStart = stringOrNull(p)
                "head_end" -> s.headEnd = stringOrNull(p)
                "label" -> s.label = parseLabel(p)
                "start" -> s.start = ptOrNull(p)
                "end" -> s.end = ptOrNull(p)
                "stroke_rgba" -> s.strokeRgba = rgbaOrNull(p)
                "stroke_width" -> s.strokeWidth = doubleOr(p, 3.0)
                "fill_rgba" -> s.fillRgba = rgbaOrNull(p)
                "points" -> s.points = pointsOrNull(p)
                "neon" -> s.neon = boolOr(p, false)
                "neon_strength" -> s.neonStrength = doubleOr(p, 0.6)
                "dashed" -> s.dashed = boolOr(p, false)
                "dash_length" -> s.dashLength = doubleOr(p, 10.0)
                "dash_gap" -> s.dashGap = doubleOr(p, 8.0)
                "function" -> s.function = stringOr(p, "")
                "function_from" -> s.functionFrom = doubleOr(p, 0.0)
                "function_to" -> s.functionTo = doubleOr(p, 0.0)
                "function_ymin" -> s.functionYMin = doubleOr(p, 0.0)
                "function_ymax" -> s.functionYMax = doubleOr(p, 0.0)
                "cols" -> s.tableCols = doubleListOrNull(p)
                "rows" -> s.tableRows = doubleListOrNull(p)
                "cells" -> parseTableCells(p).let { (grid, styles) ->
                    if (grid != null) s.tableCells = grid
                    if (styles != null) s.tableCellStyles = styles
                }
                "cell_styles" -> s.tableCellStyles = cellStylesOrNull(p)
                "cell_text_colors" -> s.tableCellTextColors = cellTextColorsOrNull(p)
                "table_header" -> s.tableHeaderRow = boolOr(p, false)
                "table_banded" -> s.tableBandedRows = boolOr(p, false)
                "table_padding" -> s.tableCellPadding = doubleOr(p, TableItem.DEFAULT_CELL_PADDING)
                "target_id" -> s.targetId = stringOr(p, "")
                "target_uri" -> s.targetUri = stringOr(p, "")
                "target_name" -> s.targetName = stringOr(p, "")
                "display_name" -> s.displayName = stringOr(p, "")
                "pages" -> s.notePages = intListOrNull(p)
                "color" -> s.linkColor = rgbaOrNull(p)
                "target_point" -> s.linkPoint = com.xnotes.core.links.DocLink.pointOf(stringOr(p, ""))
                "target_canvas_point" -> s.linkCanvasPoint = ptOrNull(p)
                "locked" -> s.locked = boolOr(p, false)
                "layer" -> s.layer = intOr(p, 0)
                "link" -> s.link = stringOr(p, "").ifEmpty { null }
                "group" -> s.group = intOrNull(p)
                "uid" -> s.uid = stringOr(p, "").ifEmpty { null }
                "rid" -> s.rid = intOr(p, 0)
                "name" -> s.name = stringOr(p, "")
                "duration_ms" -> s.durationMs = intOr(p, 0)
                "peaks" -> s.peaks = stringOrNull(p)?.let { runCatching { java.util.Base64.getDecoder().decode(it) }.getOrNull() }
                "transcript" -> s.transcript = stringOrNull(p)
                "rec" -> s.rec = intOrNull(p)
                "rec_ms" -> s.recMs = intOr(p, 0)
                "mode" -> s.mode = stringOrNull(p)
                "pattern" -> s.pattern = stringOrNull(p)
                "collapsed" -> s.collapsed = boolOr(p, false)
                "ink" -> s.stickyInk = parseStickyInk(p)
                "math_json" -> s.mathInstanceJson = stringOr(p, "")
                "math_name" -> s.mathInstanceName = stringOr(p, "")
                "browser_title" -> s.browserTitle = stringOr(p, "")
                "browser_url" -> s.browserUrl = stringOr(p, "")
                "browser_html" -> s.browserHtml = stringOr(p, "")
                "browser_html_color" -> s.browserHtmlColor = rgbaOrNull(p)
                "browser_allow_network" -> s.browserAllowNetwork = boolOr(p, false)
                "browser_allow_storage" -> s.browserAllowStorage = boolOr(p, false)
                "browser_session" -> s.browserSession = stringOr(p, "")
                "cuts" -> s.cuts = parseCuts(p)
                "part" -> s.part = rectOrNull(p)?.let { partWithin(it) }
                "omitted_by" -> s.omittedBy = intOr(p, 0)
                "paper" -> s.paper = boolOr(p, false)
                "model" -> s.model = parseModelSpec(p)
                "lean_project" -> s.leanProject = stringOr(p, "")
                "lean_title" -> s.leanTitle = stringOr(p, "")
                "lean_status" -> s.leanStatus = stringOr(p, "unchecked")
                "paint_w" -> s.paintW = intOr(p, 0)
                "paint_h" -> s.paintH = intOr(p, 0)
                "reference" -> s.paintReference = stringOrNull(p)
                "reference_visible" -> s.paintReferenceVisible = boolOr(p, true)
                "paint_dpi" -> s.paintDpi = intOr(p, PaintPapers.DPI)
                "paint_profile" -> s.paintProfile = stringOr(p, PaintProfiles.DEFAULT_ID)
                "layers" -> s.paintLayers = PaintJson.readLayers(p)
                "preview" -> s.paintPreview = PaintJson.readPreview(p)
                else -> p.skipValue()
            }
        }
        p.endObject()
        val before = items.size
        val pendingBefore = pending.size
        val sync = s.rec?.let { SyncMark(it, s.recMs) }
        when (s.kind) {
            Stroke.KIND -> items.add(buildStroke(s))
            ImageItem.KIND -> {
                val asset = s.asset
                if (!asset.isNullOrEmpty()) {
                    pending.add(
                        PendingImage(
                            items.size + pending.size, asset, s.rect, s.srcW, s.srcH,
                            s.orientation, s.angle, Flip.fromId(s.flip), s.locked, s.id, s.link, sync, s.group, s.part, s.uid,
                            s.omittedBy, s.paper, s.model,
                        ),
                    )
                }
            }
            PaintItem.KIND -> {
                val layers = s.paintLayers
                if (layers.isNotEmpty() && s.paintW in 1..PaintItem.MAX_SIDE && s.paintH in 1..PaintItem.MAX_SIDE) {
                    pending.add(
                        PendingPaint(
                            items.size + pending.size, layers.first().asset, s.rect, s.paintW, s.paintH,
                            s.angle, layers, s.locked, s.id, s.link, sync, s.group, s.uid, s.omittedBy,
                            s.paintReference, s.paintReferenceVisible, s.paintDpi, s.paintProfile, s.paintPreview,
                        ),
                    )
                }
            }
            AudioItem.KIND -> {
                val asset = s.asset
                if (!asset.isNullOrEmpty()) {
                    pending.add(
                        PendingAudio(
                            items.size + pending.size, asset, s.rect, s.rid, s.name, s.durationMs,
                            s.peaks ?: ByteArray(0), s.locked, s.group, s.uid, s.omittedBy,
                            transcript = s.transcript,
                        ),
                    )
                }
            }
            TextItem.KIND -> items.add(
                buildText(s).also { t ->
                    t.uid = s.uid?.takeIf { it.isNotEmpty() } ?: legacyUid("text", t, items.size)
                },
            )
            ShapeItem.KIND, ShapeItem.GLYPHS_KIND, ShapeItem.FILL_KIND -> {
                val c = s.connector
                items.add(if (c != null && s.kind == ShapeItem.KIND) buildConnector(s, c, glue) else buildShape(s).also {
                    it.uid = s.uid?.takeIf { it.isNotEmpty() } ?: legacyUid("shape", it, items.size)
                })
            }
            TableItem.KIND -> buildTable(s)?.let { t ->
            t.uid = s.uid?.takeIf { it.isNotEmpty() } ?: legacyUid("table", t, items.size)
            if (s.link != null) t.link = s.link
            items.add(t)
        }
            TapeItem.KIND -> buildTape(s)?.let { items.add(it) }
            NoteLinkItem.KIND -> buildNoteLink(s)?.let { items.add(it) }
            StickyNoteItem.KIND -> buildSticky(s)?.let { items.add(it) }
            com.xnotes.core.model.MathStudioInstanceItem.KIND -> buildMathInstance(s)?.let { items.add(it) }
            com.xnotes.core.model.LeanAnchorItem.KIND -> buildLeanAnchor(s)?.let { items.add(it) }
            com.xnotes.core.model.BrowserAnchorItem.KIND -> buildBrowserAnchor(s)?.let { items.add(it) }
            else -> {} // unrecognized kind: skipped (forgiving)
        }
        if (items.size > before) glue.named(items[before], s.id)
        // Absent on every note written before locking existed, which reads back as unlocked.
        if (s.locked && items.size > before) items[before].locked = true
        // Links are additive too; images carry theirs on the PendingImage since they materialize later.
        if (s.link != null && items.size > before) items[before].link = s.link
        if (s.group != null && items.size > before) items[before].group = s.group
        if (sync != null && items.size > before) items[before].sync = sync
        if (items.size > before) items[before].omittedBy = s.omittedBy
        if (items.size > before) items[before].layer = s.layer
        if (pending.size > pendingBefore) pending.last().layer = s.layer
    }

    /**
     * Stable id for an item that predates per-item uids, so peers that read the
     * same bytes derive the same id and a remove-by-uid converges. Position and
     * content render identically on every host (locale-independent decimals).
     */
    internal fun legacyUid(kind: String, item: CanvasItem, index: Int): String {
        val b = item.bounds()
        val parts = ArrayList<String>()
        parts += kind
        parts += "x" + canonical2(b.left)
        parts += "y" + canonical2(b.top)
        parts += "w" + canonical2(b.w)
        parts += "h" + canonical2(b.h)
        parts += "i$index"
        when (item) {
            is TextItem -> {
                parts += "t" + item.text
                parts += "c" + item.rgba.r + "," + item.rgba.g + "," + item.rgba.b + "," + item.rgba.a
                parts += "s" + canonical2(item.pointSize)
                parts += "f" + item.face.id
            }
            is TableItem -> {
                parts += "n" + item.cols + "x" + item.rows
                for (r in 0 until item.rows) for (c in 0 until item.cols) parts += item.cell(c, r)
            }
            else -> {}
        }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(parts.joinToString("|").toByteArray(Charsets.UTF_8))
        return "legacy-" + digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    /** Two decimals, locale-independent (`-0.00` normalizes to `0.00`). */
    internal fun canonical2(v: Double): String {
        if (!v.isFinite()) return "0.00"
        val r = kotlin.math.round(v * 100.0) / 100.0
        val n = if (r == 0.0) 0.0 else r
        val neg = n < 0.0
        val a = kotlin.math.abs(n)
        val whole = a.toLong()
        val frac = ((a - whole) * 100.0 + 0.5).toLong().coerceIn(0, 99)
        return (if (neg) "-" else "") + "$whole." + (if (frac < 10) "0$frac" else "$frac")
    }

    /** A tape, or null without the points it runs along. A strip or a rectangle keeps its axis's two ends. */
    private fun buildTape(s: ItemScratch): TapeItem? {
        val mode = TapeMode.fromId(s.mode)
        val points = s.points ?: return null
        val width = s.tapeWidth?.takeIf { it.isFinite() && it > 0.0 } ?: TapeItem.DEFAULT_WIDTH
        return TapeItem(
            TapeShape(mode, if (mode == TapeMode.FREEHAND) points else points.take(2), width),
            s.rgba ?: InkPalette.LEGACY,
            TapePattern.fromId(s.pattern),
        )
    }

    private fun buildStroke(s: ItemScratch): Stroke {
        val tool = Tool.fromId(s.tool) ?: Tool.PEN
        val c = s.config
        val def = ToolConfig()
        val config = ToolConfig(
            baseWidth = c?.baseWidth ?: def.baseWidth,
            pressureEnabled = c?.pressureEnabled ?: def.pressureEnabled,
            pressureMinFactor = c?.pressureMinFactor ?: def.pressureMinFactor,
            directionStrength = c?.directionStrength ?: def.directionStrength,
            rgba = c?.rgba ?: InkPalette.LEGACY,
            speedStrength = c?.speedStrength ?: def.speedStrength,
            speedSmoothing = c?.speedSmoothing ?: def.speedSmoothing,
            speedTop = c?.speedTop ?: def.speedTop,
            taperEnabled = c?.let { it.taperEnabled ?: ((it.taperLength ?: 0.0) > 0.0) } ?: def.taperEnabled,
            // Absent on legacy taper strokes -> the legacy tip, so old tapers reload tapered.
            taperMinFactor = c?.taperMinFactor ?: ToolDefaults.LEGACY_TAPER_TIP,
            neon = c?.neon ?: def.neon,
            neonStrength = c?.neonStrength ?: def.neonStrength,
            dashLength = c?.dashLength ?: def.dashLength,
            dashGap = c?.dashGap ?: def.dashGap,
            // Absent on legacy highlighter strokes -> the historical 0.35, so they reload unchanged.
            highlighterAlpha = c?.highlighterAlpha ?: def.highlighterAlpha,
            highlighterInverse = c?.highlighterInverse ?: def.highlighterInverse,
            highlighterSquareTip = c?.highlighterSquareTip ?: def.highlighterSquareTip,
            highlighterBehind = c?.highlighterBehind ?: def.highlighterBehind,
            opacityEnabled = c?.opacity != null,
            opacity = (c?.opacity ?: def.opacity).coerceIn(ToolConfig.OPACITY_MIN, 1.0),
        )
        val stroke = Stroke(tool, config, emptyList(), s.speedScale, s.straight, s.smoothScale)
        s.samples?.let { stroke.setSamples(it.xs, it.ys, it.ps, it.ts, it.n, it.ws) }
        // Speed ink saved before its widths were kept works them out once, as it is drawn now.
        stroke.freezeSpeedWidths()
        stroke.cuts = s.cuts
        return stroke
    }

    private fun buildShape(s: ItemScratch): ShapeItem {
        val shape = buildDrawnShape(s)
        // The real geometry behind a stand-in polygon; or else an old file's baked turn.
        val frame = s.rect
        val geom = s.geom ?: s.flipGeom
        if (frame != null && (geom != null || s.angle != 0.0 || s.path != null)) {
            shape.restoreFrame(ShapeKind.fromIdOrNull(geom), frame, s.angle, FreePath.fromSvg(s.path))
        } else {
            shape.unbake()
        }
        if (!shape.isFree && !shape.shape.isEndpointShape) shape.flip = Flip.fromId(s.flip)
        if (s.n > 0) shape.n = s.n
        s.adj?.let { shape.adj = it }
        s.headStart?.let { shape.headStart = Head.fromId(it) }
        s.headEnd?.let { shape.headEnd = Head.fromId(it) }
        s.label?.takeIf { it.text.isNotEmpty() }?.let { l ->
            shape.label = ShapeLabel(l.text, TextStyle(l.rgba ?: shape.strokeRgba, l.pointSize, FontFace.fromId(l.fontFace)), textMeasurer)
            l.at?.takeIf { it.isFinite() }?.let { shape.labelAt = it.coerceIn(0.0, 1.0) }
        }
        return shape
    }

    private class LabelScratch {
        var text = ""
        var rgba: Rgba? = null
        var pointSize = TextItem.DEFAULT_POINT_SIZE
        var fontFace = ""
        var at: Double? = null
    }

    private fun parseLabel(p: JsonPull): LabelScratch? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return null
        }
        val l = LabelScratch()
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "text" -> l.text = stringOr(p, "")
                "rgba" -> l.rgba = rgbaOrNull(p)
                "point_size" -> l.pointSize = doubleOr(p, TextItem.DEFAULT_POINT_SIZE)
                "font_face" -> l.fontFace = stringOr(p, "")
                "at" -> l.at = doubleOrNull(p)
                else -> p.skipValue()
            }
        }
        p.endObject()
        return l
    }

    private class ConnectorScratch {
        var routing: String? = null
        var from: EndRead? = null
        var to: EndRead? = null
        var axis: String? = null
        var coords: DoubleArray? = null
        var waypoints: List<Pt>? = null
    }

    private fun parseConnector(p: JsonPull): ConnectorScratch? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return null
        }
        val c = ConnectorScratch()
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "routing" -> c.routing = stringOrNull(p)
                "from" -> c.from = parseEnd(p)
                "to" -> c.to = parseEnd(p)
                "axis" -> c.axis = stringOrNull(p)
                "coords" -> c.coords = doublesOrNull(p)
                "waypoints" -> c.waypoints = anyPoints(p)
                else -> p.skipValue()
            }
        }
        p.endObject()
        return c
    }

    /** Every point of an array, however few: a straight connector may bend just once. */
    private fun anyPoints(p: JsonPull): List<Pt>? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val out = ArrayList<Pt>()
        p.beginArray()
        while (p.hasNext()) ptOrNull(p)?.let { out.add(it) }
        p.endArray()
        return out
    }

    private fun parseEnd(p: JsonPull): EndRead? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return null
        }
        var at: Pt? = null
        var id: Int? = null
        var point = -1
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "at" -> at = ptOrNull(p)
                "item" -> id = intOrNull(p)
                "point" -> point = intOr(p, -1)
                else -> p.skipValue()
            }
        }
        p.endObject()
        return EndRead(at, id, point)
    }

    /**
     * A connector from its stand-in polyline's fields and its own. Its ends stay loose until the
     * page's items are all read and [glue] can find what they name; a routing this version does not
     * know draws as the line the stand-in runs along.
     */
    private fun buildConnector(s: ItemScratch, cs: ConnectorScratch, glue: GlueRead): ConnectorItem {
        val pts = s.points.orEmpty()
        val from = cs.from?.at ?: pts.firstOrNull() ?: s.start ?: Pt.ZERO
        val to = cs.to?.at ?: pts.lastOrNull() ?: s.end ?: Pt.ZERO
        val known = Routing.fromId(cs.routing)
        val c = ConnectorItem(
            known ?: Routing.STRAIGHT, ConnectorEnd(from), ConnectorEnd(to), s.strokeRgba ?: Rgba(0, 230, 118, 255), s.strokeWidth,
            Head.fromId(s.headStart), Head.fromId(s.headEnd), s.dashed, s.dashLength, s.dashGap, s.neon, s.neonStrength,
        )
        val coords = cs.coords?.takeIf { v -> v.all { it.isFinite() } }
        when {
            known == null -> c.waypoints = pts.drop(1).dropLast(1)
            known.orthogonal -> c.elbow = coords?.let { Elbow(if (cs.axis == "v") Axis.V else Axis.H, it) } ?: Elbow.of(pts.ifEmpty { listOf(from, to) })
            else -> c.waypoints = cs.waypoints.orEmpty()
        }
        s.label?.takeIf { it.text.isNotEmpty() }?.let { l ->
            c.label = ShapeLabel(l.text, TextStyle(l.rgba ?: c.strokeRgba, l.pointSize, FontFace.fromId(l.fontFace)), textMeasurer)
            l.at?.takeIf { it.isFinite() }?.let { c.labelAt = it.coerceIn(0.0, 1.0) }
        }
        glue.waiting(c, cs.from, cs.to)
        return c
    }

    private fun buildDrawnShape(s: ItemScratch): ShapeItem {
        val kind = ShapeKind.fromId(s.shape)
        val strokeRgba = s.strokeRgba ?: Rgba(0, 230, 118, 255)
        val spec = s.function?.let { FunctionSpec(it, s.functionFrom, s.functionTo, s.functionYMin, s.functionYMax) }
        ForkShapes.build(s.shape, s.start, s.end, s.points, s.angle, spec, s.rect, strokeRgba, s.strokeWidth)?.let { shape ->
            forkShapesRead++
            shape.fillRgba = s.fillRgba?.takeIf { shape.shape.isClosed }
            shape.neon = s.neon
            shape.neonStrength = s.neonStrength
            shape.dashed = s.dashed
            shape.dashLength = s.dashLength
            shape.dashGap = s.dashGap
            return shape
        }
        s.points?.let { verts ->
            return ShapeItem.poly(
                kind, verts, strokeRgba, s.strokeWidth, s.fillRgba, s.neon, s.neonStrength,
                s.dashed, s.dashLength, s.dashGap,
            ).also { shape -> shape.function = spec }
        }
        return ShapeItem(
            shape = kind,
            start = s.start ?: Pt.ZERO,
            end = s.end ?: Pt.ZERO,
            strokeRgba = strokeRgba,
            strokeWidth = s.strokeWidth,
            fillRgba = s.fillRgba,
            neon = s.neon,
            neonStrength = s.neonStrength,
            dashed = s.dashed,
            dashLength = s.dashLength,
            dashGap = s.dashGap,
        )
    }

    private fun buildTable(s: ItemScratch): TableItem? {
        val rect = s.rect ?: return null
        val cols = s.tableCols?.takeIf { it.isNotEmpty() } ?: return null
        val rows = s.tableRows?.takeIf { it.isNotEmpty() } ?: return null
        return TableItem(rect, cols, rows, s.strokeRgba ?: Rgba(0, 0, 0, 255), s.strokeWidth, s.tableCells.orEmpty()).also {
            it.box = BoxStyle(s.boxFill, s.boxBorder, s.boxBorderWidth.coerceIn(0.0, BoxStyle.MAX_BORDER), s.boxCorner.coerceIn(0.0, BoxStyle.MAX_CORNER))
            it.lines = com.xnotes.core.model.TableLines(s.dashed, s.dashLength, s.dashGap, s.neon, s.neonStrength)
            it.headerRow = s.tableHeaderRow ?: false
            it.bandedRows = s.tableBandedRows ?: false
            it.cellPadding = (s.tableCellPadding ?: TableItem.DEFAULT_CELL_PADDING).coerceIn(0.0, 24.0)
            s.tableCellStyles?.let { styles -> it.cellStyles.putAll(styles) }
            s.tableCellTextColors?.let { colors -> it.cellTextColors.putAll(colors) }
        }
    }

    private fun buildNoteLink(s: ItemScratch): NoteLinkItem? {
        val rect = s.rect ?: return null
        if (!(rect.w.isFinite() && rect.h.isFinite() && rect.w > 0.0 && rect.h > 0.0)) return null
        return NoteLinkItem(
            rect = rect,
            displayName = s.displayName,
            targetUri = s.targetUri,
            targetName = s.targetName,
            targetId = s.targetId,
            pages = s.notePages.orEmpty(),
            color = s.linkColor ?: NoteLinkItem.DEFAULT_COLOR,
            targetPoint = s.linkPoint,
            targetCanvasPoint = s.linkCanvasPoint,
        )
    }

    private fun buildSticky(s: ItemScratch): StickyNoteItem? {
        val rect = s.rect ?: return null
        if (!(rect.w.isFinite() && rect.h.isFinite() && rect.w > 0.0 && rect.h > 0.0)) return null
        return StickyNoteItem(
            rect = rect,
            color = s.linkColor ?: StickyNoteItem.DEFAULT_COLOR,
            collapsed = s.collapsed,
            text = s.text,
            ink = (s.stickyInk ?: mutableListOf()).mapTo(mutableListOf()) { Stroke(it) },
            measurer = textMeasurer,
        )
    }

    private fun buildLeanAnchor(s: ItemScratch): com.xnotes.core.model.LeanAnchorItem? {
        val pid = s.leanProject?.takeIf { it.isNotBlank() } ?: return null
        val raw = s.rect ?: com.xnotes.core.geometry.Rect(0.0, 0.0, com.xnotes.core.model.LeanAnchorItem.WIDTH, com.xnotes.core.model.LeanAnchorItem.HEIGHT)
        val w = com.xnotes.core.model.LeanAnchorItem.WIDTH
        val h = com.xnotes.core.model.LeanAnchorItem.HEIGHT
        // Older notes stored a wide 238x58 card; migrate it to the square icon around its centre.
        val rect = if (raw.w == w && raw.h == h) raw
            else com.xnotes.core.geometry.Rect(raw.centerX - w / 2.0, raw.centerY - h / 2.0, w, h)
        return com.xnotes.core.model.LeanAnchorItem(
            rect, pid, s.leanTitle?.takeIf { it.isNotBlank() } ?: com.xnotes.core.model.LeanAnchorItem.DEFAULT_TITLE,
            s.leanStatus?.takeIf { it.isNotBlank() } ?: "unchecked",
            s.linkColor ?: com.xnotes.core.model.LeanAnchorItem.DEFAULT_COLOR,
        ).also {
            it.locked = s.locked
            it.link = s.link
            it.sync = s.rec?.let { r -> SyncMark(r, s.recMs) }
            it.group = s.group
            it.uid = s.uid ?: ""
            it.omittedBy = s.omittedBy
            it.layer = s.layer
        }
    }

    private fun buildBrowserAnchor(s: ItemScratch): com.xnotes.core.model.BrowserAnchorItem? {
        val rect = s.rect ?: return null
        if (!(rect.w.isFinite() && rect.h.isFinite() && rect.w > 0.0 && rect.h > 0.0)) return null
        return com.xnotes.core.model.BrowserAnchorItem(
            rect = rect,
            title = s.browserTitle?.trim()?.take(48)?.ifBlank { null } ?: com.xnotes.core.model.BrowserAnchorItem.DEFAULT_TITLE,
            url = (s.browserUrl ?: "").trim().take(2048),
            html = (s.browserHtml ?: "").take(com.xnotes.core.model.BrowserAnchorItem.MAX_HTML_CHARS),
            color = s.linkColor ?: com.xnotes.core.model.BrowserAnchorItem.DEFAULT_COLOR,
            htmlColor = s.browserHtmlColor,
            allowNetwork = s.browserAllowNetwork,
            allowStorage = s.browserAllowStorage,
            sessionJson = (s.browserSession ?: "").take(com.xnotes.core.model.BrowserAnchorItem.MAX_SESSION_CHARS),
        ).also {
            it.locked = s.locked
            it.link = s.link
            it.sync = s.rec?.let { r -> SyncMark(r, s.recMs) }
            it.group = s.group
            it.uid = s.uid ?: ""
            it.omittedBy = s.omittedBy
            it.layer = s.layer
        }
    }

    private fun buildMathInstance(s: ItemScratch): com.xnotes.core.model.MathStudioInstanceItem? {
        val rect = s.rect ?: return null
        if (!(rect.w.isFinite() && rect.h.isFinite() && rect.w > 0.0 && rect.h > 0.0)) return null
        val name = s.mathInstanceName?.takeIf { it.isNotEmpty() } ?: s.name.takeIf { it.isNotEmpty() } ?: com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_NAME
        return com.xnotes.core.model.MathStudioInstanceItem(
            rect = rect,
            name = name,
            color = s.linkColor ?: com.xnotes.core.model.MathStudioInstanceItem.DEFAULT_COLOR,
            studioJson = s.mathInstanceJson ?: "",
        )
    }

    /** Note-local ink array of a sticky note; malformed entries are skipped. */
    private fun parseStickyInk(p: JsonPull): MutableList<Stroke>? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val out = mutableListOf<Stroke>()
        p.beginArray()
        while (p.hasNext()) parseStickyStroke(p)?.let { out.add(it) }
        p.endArray()
        return out
    }

    private fun parseStickyStroke(p: JsonPull): Stroke? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return null
        }
        var tool: String? = null
        var config: ConfigScratch? = null
        var samples: RawSamples? = null
        var speedScale = 1.0
        var smoothScale = 1.0
        var straight = false
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "tool" -> tool = stringOr(p, "")
                "config" -> config = parseConfig(p)
                "samples" -> samples = parseSamples(p)
                "speed_scale" -> speedScale = doubleOr(p, 1.0)
                "smooth_scale" -> smoothScale = doubleOr(p, 1.0)
                "straight" -> straight = boolOr(p, false)
                else -> p.skipValue()
            }
        }
        p.endObject()
        val t = Tool.fromId(tool) ?: return null
        val c = config
        val def = ToolConfig()
        val cfg = ToolConfig(
            baseWidth = c?.baseWidth ?: def.baseWidth,
            pressureEnabled = c?.pressureEnabled ?: def.pressureEnabled,
            pressureMinFactor = c?.pressureMinFactor ?: def.pressureMinFactor,
            directionStrength = c?.directionStrength ?: def.directionStrength,
            rgba = c?.rgba ?: def.rgba,
            speedStrength = c?.speedStrength ?: def.speedStrength,
            taperEnabled = c?.let { it.taperEnabled ?: ((it.taperLength ?: 0.0) > 0.0) } ?: def.taperEnabled,
            taperMinFactor = c?.taperMinFactor ?: ToolDefaults.LEGACY_TAPER_TIP,
            neon = c?.neon ?: def.neon,
            neonStrength = c?.neonStrength ?: def.neonStrength,
            dashLength = c?.dashLength ?: def.dashLength,
            dashGap = c?.dashGap ?: def.dashGap,
            highlighterAlpha = c?.highlighterAlpha ?: def.highlighterAlpha,
            highlighterInverse = c?.highlighterInverse ?: def.highlighterInverse,
            highlighterSquareTip = c?.highlighterSquareTip ?: def.highlighterSquareTip,
            highlighterBehind = c?.highlighterBehind ?: def.highlighterBehind,
            opacityEnabled = c?.opacity != null,
            opacity = (c?.opacity ?: def.opacity).coerceIn(ToolConfig.OPACITY_MIN, 1.0),
        )
        val stroke = Stroke(t, cfg, emptyList(), speedScale, straight, smoothScale)
        samples?.let { stroke.setSamples(it.xs, it.ys, it.ps, it.ts, it.n) }
        if (stroke.isEmpty) return null
        return stroke
    }

    private fun parseConfig(p: JsonPull): ConfigScratch? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return null
        }
        val c = ConfigScratch()
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "base_width" -> c.baseWidth = doubleOrNull(p)
                "pressure_enabled" -> c.pressureEnabled = boolOrNull(p)
                "pressure_min_factor" -> c.pressureMinFactor = doubleOrNull(p)
                "direction_strength" -> c.directionStrength = doubleOrNull(p)
                "rgba" -> c.rgba = rgbaOrNull(p)
                "speed_strength" -> c.speedStrength = doubleOrNull(p)
                "speed_smoothing" -> c.speedSmoothing = doubleOrNull(p)
                "speed_top" -> c.speedTop = doubleOrNull(p)
                "taper_enabled" -> c.taperEnabled = boolOrNull(p)
                "taper_length" -> c.taperLength = doubleOrNull(p)
                "taper_min_factor" -> c.taperMinFactor = doubleOrNull(p)
                "neon" -> c.neon = boolOrNull(p)
                "neon_strength" -> c.neonStrength = doubleOrNull(p)
                "dash_length" -> c.dashLength = doubleOrNull(p)
                "dash_gap" -> c.dashGap = doubleOrNull(p)
                "highlighter_alpha" -> c.highlighterAlpha = doubleOrNull(p)
                "highlighter_inverse" -> c.highlighterInverse = boolOrNull(p)
                "highlighter_square_tip" -> c.highlighterSquareTip = boolOrNull(p)
                "highlighter_behind" -> c.highlighterBehind = boolOrNull(p)
                "opacity" -> c.opacity = doubleOrNull(p)
                else -> p.skipValue()
            }
        }
        p.endObject()
        return c
    }

    private fun parseSamples(p: JsonPull): RawSamples? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val out = RawSamples()
        val tuple = DoubleArray(5)
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
                p.skipValue()
                continue
            }
            // NaN back from [JsonPull.nextSample] means the slot held nothing readable, which is
            // not the same as a zero: pressure then defaults to full, and the 4th and 5th elements
            // (relative ms and kept width, only speed-pen strokes carry them) to none.
            p.nextSample(tuple)
            out.add(
                if (tuple[0].isNaN()) 0.0 else tuple[0],
                if (tuple[1].isNaN()) 0.0 else tuple[1],
                if (tuple[2].isNaN()) 1.0 else tuple[2],
                if (tuple[3].isNaN()) 0.0 else tuple[3],
                if (tuple[4].isNaN()) 0.0 else tuple[4],
            )
        }
        p.endArray()
        return out
    }

    private fun parseStyle(p: JsonPull): PageStyle {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return PageStyle()
        }
        var pageColor: Rgba? = null
        var pattern: String? = null
        var template: String? = null
        var patternColor: Rgba? = null
        var spacing: Double? = null
        var accent: Rgba? = null
        var params: Map<String, Double>? = null
        var colors: Map<String, Rgba>? = null
        var invertColors: Boolean? = null
        var invertImages: Boolean? = null
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "page_color" -> pageColor = rgbaOrNull(p)
                "pattern" -> pattern = PagePattern.fromId(stringOrNull(p))?.id
                "template" -> template = stringOrNull(p)?.takeIf { TEMPLATE_KEY.matches(it) }
                "pattern_color" -> patternColor = rgbaOrNull(p)
                "spacing" -> spacing = doubleOrNull(p)
                "accent_color" -> accent = rgbaOrNull(p)
                "params" -> params = namedValues(p) { doubleOrNull(it) }
                "colors" -> colors = namedValues(p) { rgbaOrNull(it) }
                "invert_colors" -> invertColors = boolOrNull(p)
                "invert_images" -> invertImages = boolOrNull(p)
                else -> p.skipValue()
            }
        }
        p.endObject()
        return PageStyle(
            pageColor = pageColor,
            template = template ?: pattern,
            patternColor = patternColor,
            spacing = spacing,
            accentColor = accent,
            params = params,
            colors = colors,
            invertColors = invertColors,
            invertImages = invertImages,
        )
    }

    private fun <T> namedValues(p: JsonPull, value: (JsonPull) -> T?): Map<String, T>? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return null
        }
        val out = LinkedHashMap<String, T>()
        p.beginObject()
        while (p.hasNext()) {
            val k = p.nextName()
            value(p)?.let { out[k] = it }
        }
        p.endObject()
        return out.takeIf { it.isNotEmpty() }
    }

    private fun parseMargins(p: JsonPull): PageMargins {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return PageMargins()
        }
        var left: Double? = null
        var top: Double? = null
        var right: Double? = null
        var bottom: Double? = null
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "left" -> left = doubleOrNull(p)
                "top" -> top = doubleOrNull(p)
                "right" -> right = doubleOrNull(p)
                "bottom" -> bottom = doubleOrNull(p)
                else -> p.skipValue()
            }
        }
        p.endObject()
        // A file from a newer/looser writer can carry anything; clamp to the range the UI offers.
        fun clamp(v: Double?) = v?.coerceIn(0.0, PageMargins.MAX)
        return PageMargins(clamp(left), clamp(top), clamp(right), clamp(bottom))
    }

    /** The note's size for added pages; null (copy the page before) when absent or naming a size this build lacks. */
    private fun parseNewPageSize(p: JsonPull): PageSizeChoice? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return null
        }
        var size: PageSize? = null
        var orientation = Orientation.PORTRAIT
        var width = PageSize.A4.shortMm
        var height = PageSize.A4.longMm
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "size" -> size = stringOrNull(p)?.let { name -> PageSize.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } }
                "orientation" -> orientation = Orientation.fromName(stringOrNull(p))
                "custom_width_mm" -> width = doubleOrNull(p)?.takeIf { it.isFinite() } ?: width
                "custom_height_mm" -> height = doubleOrNull(p)?.takeIf { it.isFinite() } ?: height
                else -> p.skipValue()
            }
        }
        p.endObject()
        fun clamp(mm: Double) = mm.coerceIn(PageSize.CUSTOM_MIN_MM, PageSize.CUSTOM_MAX_MM)
        return size?.let { PageSizeChoice(it, orientation, clamp(width), clamp(height)) }
    }

    private fun materializeImage(spec: PendingImage, imageFiles: Map<String, File>, modelFiles: Map<String, File>): ImageItem? {
        val file = imageFiles[spec.asset] ?: return null
        var w = spec.srcW
        var h = spec.srcH
        if (w <= 0 || h <= 0) {
            // Legacy notes (and any without stored dims): read the native size without decoding pixels.
            val probed = imageCodec.probeFile(file.path) ?: return null
            w = probed.width
            h = probed.height
        }
        val rect = spec.rect ?: Rect(0.0, 0.0, w.toDouble(), h.toDouble())
        return ImageItem(ImageData(file, w, h), rect, spec.orientation, spec.angle, spec.flip, spec.part)
            .also {
                it.locked = spec.locked
                it.link = spec.link
                it.sync = spec.sync
                it.group = spec.group
                it.uid = spec.uid ?: legacyUid("image", it, spec.index)
                it.omittedBy = spec.omittedBy
                it.paper = spec.paper
                it.layer = spec.layer
                spec.model?.let { m ->
                    modelFiles[m.asset]?.let { file -> it.model = Model3D(file, m.format, m.title) }
                }
            }
    }

    /** Read a small additive `model` metadata object on an image item; invalid specs are ignored. */
    private fun parseModelSpec(p: JsonPull): Model3DSpec? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) { p.skipValue(); return null }
        var asset: String? = null
        var format: String? = null
        var title = ""
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "asset" -> asset = stringOrNull(p)?.takeIf { Model3D.isAssetName(it) }
                "format" -> format = stringOrNull(p)?.lowercase()?.takeIf { it in Model3D.FORMATS }
                "title" -> title = stringOr(p, "").take(120)
                else -> p.skipValue()
            }
        }
        p.endObject()
        val a = asset ?: return null
        val f = format ?: a.substringAfterLast('.', "").lowercase().takeIf { it in Model3D.FORMATS } ?: return null
        return Model3DSpec(a, f, title.ifBlank { "3D model" })
    }

    private fun materializePaint(spec: PendingPaint, imageFiles: Map<String, File>): PaintItem? {
        val layers = ArrayList<PaintLayer>(spec.layers.size)
        for (l in spec.layers) {
            val file = imageFiles[l.asset] ?: continue
            // Schema v2 records layer pixel sizes in the manifest; v1 files fall back to probing.
            var w = l.width
            var h = l.height
            if (w <= 0 || h <= 0) {
                val size = imageCodec.probeFile(file.path) ?: continue
                w = size.width
                h = size.height
            }
            if (w <= 0 || h <= 0) continue
            layers.add(PaintLayer(l.id, l.name, l.visible, l.opacity, l.blend, ImageData(file, w, h), l.alphaLock, l.clipped, l.reference))
        }
        if (layers.isEmpty()) return null
        val rect = spec.rect?.takeIf { it.w.isFinite() && it.h.isFinite() && it.w > 0.0 && it.h > 0.0 }
            ?: Rect(0.0, 0.0, spec.width.toDouble(), spec.height.toDouble())
        return PaintItem(
            rect, spec.width, spec.height, layers, spec.angle,
            PaintReferences.normalize(spec.reference), spec.referenceVisible,
            spec.dpi.coerceIn(PaintPapers.MIN_DPI, PaintPapers.MAX_DPI),
            PaintProfiles.normalizedId(spec.colorProfile),
        ).also {
            it.uid = spec.uid ?: legacyUid("paint", it, spec.index)
            it.locked = spec.locked
            it.link = spec.link
            it.sync = spec.sync
            it.group = spec.group
            it.omittedBy = spec.omittedBy
            it.layer = spec.layer
            spec.preview?.let { pv ->
                imageFiles[pv.asset]?.let { file ->
                    var pw = pv.width
                    var ph = pv.height
                    if (pw <= 0 || ph <= 0) {
                        val probed = imageCodec.probeFile(file.path)
                        pw = probed?.width ?: 0
                        ph = probed?.height ?: 0
                    }
                    if (pw > 0 && ph > 0) it.preview = ImageData(file, pw, ph)
                }
            }
        }
    }

    private fun materializeAudio(spec: PendingAudio, audioFiles: Map<String, File>, dpi: Int): AudioItem? {
        val file = audioFiles[spec.asset] ?: return null
        val rect = spec.rect?.takeIf { it.w > 0.0 && it.h > 0.0 } ?: AudioItem.boxAt(Pt.ZERO, dpi).let { it.translate(-it.x, -it.y) }
        val ext = audioExt(spec.asset.substringAfterLast('.', ""))
        return AudioItem(AudioData(file, ext, spec.durationMs, spec.peaks), rect, spec.name, spec.rid, textMeasurer)
            .also {
                it.locked = spec.locked
                it.group = spec.group
                it.layer = spec.layer
                it.uid = spec.uid ?: legacyUid("audio", it, spec.index)
                it.omittedBy = spec.omittedBy
                it.transcript = spec.transcript
            }
    }

    // --- streaming value helpers (mirroring org.json's forgiving opt* coercions) ---

    private fun doubleOr(p: JsonPull, def: Double): Double = doubleOrNull(p) ?: def

    private fun doubleOrNull(p: JsonPull): Double? = when (p.peek()) {
        JsonPull.Token.NUMBER -> p.nextDouble()
        JsonPull.Token.STRING -> p.nextString().toDoubleOrNull()
        else -> {
            p.skipValue()
            null
        }
    }

    private fun intOr(p: JsonPull, def: Int): Int = intOrNull(p) ?: def

    private fun intOrNull(p: JsonPull): Int? = when (p.peek()) {
        JsonPull.Token.NUMBER -> p.nextInt()
        JsonPull.Token.STRING -> p.nextString().let { it.toIntOrNull() ?: it.toDoubleOrNull()?.toInt() }
        else -> {
            p.skipValue()
            null
        }
    }

    /**
     * A box's own fields say its place, base style and frame; its rich text, when it has any, is
     * the flow beside them, read for its paragraphs alone. Without one, or with one that will not
     * parse, the plain words stand.
     */
    private fun buildText(s: ItemScratch): TextItem {
        val color = if (s.autoColor) null else s.rgba ?: TextItem.DEFAULT_COLOR
        val face = FontFace.fromId(s.fontFace)
        val rich = s.flowXml?.let { xml ->
            TextItem.boxFlow(color, s.pointSize, face).also { flow ->
                FlowXml.readInto(flow, xml.toByteArray(Charsets.UTF_8))
                TextItem.boxFlow(color, s.pointSize, face).let {
                    flow.margins = it.margins
                    flow.defaultColor = it.defaultColor
                    flow.defaultSizePt = it.defaultSizePt
                    flow.defaultFace = it.defaultFace
                }
            }.takeIf { it.paragraphs.isNotEmpty() }
        }
        val item = if (rich != null) {
            TextItem(s.pos ?: Pt.ZERO, s.width, s.autoWidth, rich, textMeasurer)
        } else {
            TextItem(s.pos ?: Pt.ZERO, s.width, s.text, color, s.pointSize, face, textMeasurer, s.autoWidth)
        }
        item.math = s.textMath
        if (rich == null) applyOldBoxStyle(item, s)
        if (s.boxFill != null || s.boxBorder != null || s.boxBorderWidth != 0.0 || s.boxCorner != 0.0) {
            item.box = BoxStyle(
                s.boxFill, s.boxBorder,
                s.boxBorderWidth.coerceIn(0.0, BoxStyle.MAX_BORDER), s.boxCorner.coerceIn(0.0, BoxStyle.MAX_CORNER),
            )
        }
        return item
    }

    /** Older fork notes styled a whole box with flags; carry them onto every run and paragraph of its flow. */
    private fun applyOldBoxStyle(item: TextItem, s: ItemScratch) {
        val align = when (s.textAlign) {
            "center" -> com.xnotes.core.text.ParaAlign.CENTER
            "right" -> com.xnotes.core.text.ParaAlign.RIGHT
            else -> null
        }
        if (!s.textBold && !s.textItalic && !s.textUnderline && !s.textStrike && align == null) return
        for (para in item.flow.paragraphs) {
            for (run in para.runs) {
                run.style = run.style.copy(
                    bold = run.style.bold || s.textBold,
                    italic = run.style.italic || s.textItalic,
                    underline = run.style.underline || s.textUnderline,
                    strike = run.style.strike || s.textStrike,
                )
            }
            if (align != null) para.align = align
            para.touch()
        }
        item.reflow()
    }

    private fun boolOr(p: JsonPull, def: Boolean): Boolean = boolOrNull(p) ?: def

    private fun boolOrNull(p: JsonPull): Boolean? = when (p.peek()) {
        JsonPull.Token.BOOLEAN -> p.nextBoolean()
        JsonPull.Token.STRING -> when (p.nextString().lowercase()) {
            "true" -> true
            "false" -> false
            else -> null
        }
        else -> {
            p.skipValue()
            null
        }
    }

    private fun stringOr(p: JsonPull, def: String): String = stringOrNull(p) ?: def

    private fun stringOrNull(p: JsonPull): String? = when (p.peek()) {
        JsonPull.Token.STRING -> p.nextString()
        else -> {
            p.skipValue()
            null
        }
    }

    private fun rgbaOrNull(p: JsonPull): Rgba? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val channels = ArrayList<Int>(4)
        p.beginArray()
        while (p.hasNext()) channels.add(intOr(p, 0))
        p.endArray()
        return Rgba.fromList(channels)
    }

    private fun ptOrNull(p: JsonPull): Pt? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        var count = 0
        var x = 0.0
        var y = 0.0
        p.beginArray()
        while (p.hasNext()) {
            when (count) {
                0 -> x = doubleOr(p, 0.0)
                1 -> y = doubleOr(p, 0.0)
                else -> p.skipValue()
            }
            count++
        }
        p.endArray()
        return if (count >= 2) Pt(x, y) else null
    }

    /** A page's room as written, the broken rooms left out and the rest within the page and apart. */
    private fun parseRooms(p: JsonPull): List<Room> {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return emptyList()
        }
        val out = ArrayList<Room>()
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
                p.skipValue()
                continue
            }
            var at: Double? = null
            var size: Double? = null
            var sideways = false
            var color: Rgba? = null
            var omitted = 0.0
            var omissionId = 0
            var revealed = false
            var spans: List<BlankSpan> = emptyList()
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "at" -> at = doubleOrNull(p)
                    "size" -> size = doubleOrNull(p)
                    "sideways" -> sideways = boolOr(p, false)
                    "color" -> color = rgbaOrNull(p)
                    "omitted" -> omitted = doubleOr(p, 0.0)
                    "omission_id" -> omissionId = intOr(p, 0)
                    "revealed" -> revealed = boolOr(p, false)
                    "blank_spans" -> spans = parseBlankSpans(p)
                    else -> p.skipValue()
                }
            }
            p.endObject()
            if (at != null && size != null && at.isFinite() && size.isFinite() && size > 0.0) {
                val hide = omitted.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                if (hide > 0.0 && (omissionId <= 0 || hide <= size)) continue
                val clean = if (hide <= 0.0) emptyList() else validBlankSpans(spans, hide)
                out += Room(
                    at, size, sideways, color = color, omitted = hide,
                    omissionId = if (hide > 0.0) omissionId else 0,
                    revealed = hide > 0.0 && revealed,
                    blankSpans = clean,
                )
            }
        }
        p.endArray()
        return out
    }

    /** Blank spans parsed from a room, kept within its hidden band, in order and apart. */
    private fun validBlankSpans(spans: List<BlankSpan>, omitted: Double): List<BlankSpan> {
        val out = ArrayList<BlankSpan>()
        var end = 0.0
        for (s in spans.sortedBy { it.at }) {
            val at = s.at
            val size = s.size
            if (!at.isFinite() || !size.isFinite() || size <= 0.0 || at < -1e-6) continue
            if (at + size > omitted + 1e-6) continue
            if (at < end - 1e-6) continue
            val a = maxOf(0.0, at)
            out += BlankSpan(a, minOf(size, omitted - a), s.color)
            end = a + size
        }
        return out
    }

    private fun parseBlankSpans(p: JsonPull): List<BlankSpan> {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return emptyList()
        }
        val out = ArrayList<BlankSpan>()
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
                p.skipValue()
                continue
            }
            var at: Double? = null
            var size: Double? = null
            var color: Rgba? = null
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "at" -> at = doubleOrNull(p)
                    "size" -> size = doubleOrNull(p)
                    "color" -> color = rgbaOrNull(p)
                    else -> p.skipValue()
                }
            }
            p.endObject()
            val a = at
            val s = size
            if (a != null && s != null && a.isFinite() && s.isFinite() && s > 0.0) {
                out += BlankSpan(a, s, color)
            }
        }
        p.endArray()
        return out
    }

    /** [rooms] a [width] by [height] page can hold: in order, apart, and leaving the page some size of its own. */
    private fun roomsWithin(rooms: List<Room>, width: Double, height: Double): List<Room> {
        if (rooms.isEmpty()) return rooms
        val out = ArrayList<Room>()
        for (sideways in listOf(false, true)) {
            var total = 0.0
            var end = Double.NEGATIVE_INFINITY
            val room = if (sideways) width else height
            for (r in rooms.filter { it.sideways == sideways }.sortedBy { it.at }) {
                if (r.at < end - 1e-6 || r.at < 0.0) continue
                if (!r.isOmission && total + r.size >= room) continue
                out += r
                total += r.delta
                end = r.end
            }
        }
        return out.sortedWith(compareBy<Room>({ it.sideways }, { it.at }))
    }

    /** The edges an item was cut along, the broken ones left out. */
    private fun parseCuts(p: JsonPull): List<CutEdge> {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return emptyList()
        }
        val out = ArrayList<CutEdge>()
        p.beginArray()
        while (p.hasNext()) {
            val v = doublesOrNull(p) ?: continue
            if (v.size < 4) continue
            val len = kotlin.math.hypot(v[2], v[3])
            if (len > 1e-9) out += CutEdge(v[0], v[1], v[2] / len, v[3] / len)
        }
        p.endArray()
        return out
    }

    /** A picture's part as written, kept to the picture; null when there is nothing of it left, or all of it. */
    private fun partWithin(r: Rect): Rect? {
        val l = r.left.coerceIn(0.0, 1.0)
        val t = r.top.coerceIn(0.0, 1.0)
        val rr = r.right.coerceIn(0.0, 1.0)
        val b = r.bottom.coerceIn(0.0, 1.0)
        if (rr - l <= 1e-9 || b - t <= 1e-9) return null
        val part = Rect.ltrb(l, t, rr, b)
        return if (ImageCrop.isWhole(part)) null else part
    }

    private fun rectOrNull(p: JsonPull): Rect? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val v = DoubleArray(4)
        var count = 0
        p.beginArray()
        while (p.hasNext()) {
            if (count < 4) v[count] = doubleOr(p, 0.0) else p.skipValue()
            count++
        }
        p.endArray()
        return if (count >= 4) Rect(v[0], v[1], v[2], v[3]) else null
    }

    private fun doublesOrNull(p: JsonPull): DoubleArray? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val out = ArrayList<Double>()
        p.beginArray()
        while (p.hasNext()) doubleOrNull(p)?.takeIf { it.isFinite() }?.let { out.add(it) }
        p.endArray()
        return out.toDoubleArray()
    }

    private fun pointsOrNull(p: JsonPull): List<Pt>? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val out = ArrayList<Pt>()
        p.beginArray()
        while (p.hasNext()) out.add(ptOrNull(p) ?: FunctionSpec.BREAK)
        p.endArray()
        while (out.isNotEmpty() && out.last().x.isNaN()) out.removeAt(out.size - 1)
        while (out.isNotEmpty() && out.first().x.isNaN()) out.removeAt(0)
        return if (out.count { !it.x.isNaN() } >= 2) out else null
    }

    /** Parse either the fork's text grid (array of arrays of strings) or Sponka's per-cell style list. */
    private fun parseTableCells(p: JsonPull): Pair<List<List<String>>?, Map<Pair<Int, Int>, com.xnotes.core.model.CellStyle>?> {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null to null
        }
        var grid: ArrayList<List<String>>? = null
        var styles: HashMap<Pair<Int, Int>, com.xnotes.core.model.CellStyle>? = null
        p.beginArray()
        while (p.hasNext()) {
            when (p.peek()) {
                JsonPull.Token.BEGIN_ARRAY -> {
                    val row = ArrayList<String>()
                    p.beginArray()
                    while (p.hasNext()) row.add(stringOr(p, ""))
                    p.endArray()
                    (grid ?: ArrayList<List<String>>().also { grid = it }).add(row)
                }
                JsonPull.Token.BEGIN_OBJECT -> {
                    val style = parseCellStyleObject(p) ?: continue
                    styles = (styles ?: HashMap()).also { it[style.first] = style.second }
                }
                else -> p.skipValue()
            }
        }
        p.endArray()
        return grid?.ifEmpty { null } to styles?.ifEmpty { null }
    }

    private fun cellStylesOrNull(p: JsonPull): Map<Pair<Int, Int>, com.xnotes.core.model.CellStyle>? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val out = HashMap<Pair<Int, Int>, com.xnotes.core.model.CellStyle>()
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) { p.skipValue(); continue }
            val style = parseCellStyleObject(p) ?: continue
            out[style.first] = style.second
        }
        p.endArray()
        return out.ifEmpty { null }
    }

    private fun cellTextColorsOrNull(p: JsonPull): Map<Pair<Int, Int>, Rgba>? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val out = HashMap<Pair<Int, Int>, Rgba>()
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) { p.skipValue(); continue }
            var row = -1
            var col = -1
            var color: Rgba? = null
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "row" -> row = intOr(p, -1)
                    "col" -> col = intOr(p, -1)
                    "rgba" -> color = rgbaOrNull(p)
                    "color" -> color = rgbaOrNull(p)
                    else -> p.skipValue()
                }
            }
            p.endObject()
            if (row >= 0 && col >= 0 && color != null) out[row to col] = color
        }
        p.endArray()
        return out.ifEmpty { null }
    }

    private fun parseCellStyleObject(p: JsonPull): Pair<Pair<Int, Int>, com.xnotes.core.model.CellStyle>? {
        var row = -1; var col = -1
        var fill: Rgba? = null; var border: Rgba? = null; var width = 0.0
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "row" -> row = intOr(p, -1)
                "col" -> col = intOr(p, -1)
                "fill" -> fill = rgbaOrNull(p)
                "border" -> border = rgbaOrNull(p)
                "border_width" -> width = doubleOr(p, 0.0).coerceIn(0.0, BoxStyle.MAX_BORDER)
                else -> p.skipValue()
            }
        }
        p.endObject()
        val style = com.xnotes.core.model.CellStyle(fill, border, width)
        return if (row >= 0 && col >= 0 && !style.isEmpty) (row to col) to style else null
    }

    private fun doubleListOrNull(p: JsonPull): List<Double>? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val out = ArrayList<Double>()
        p.beginArray()
        while (p.hasNext()) doubleOrNull(p)?.let { out.add(it) }
        p.endArray()
        return out.ifEmpty { null }
    }

    private fun intListOrNull(p: JsonPull): List<Int>? {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return null
        }
        val out = ArrayList<Int>()
        p.beginArray()
        while (p.hasNext()) intOrNull(p)?.let { out.add(it) }
        p.endArray()
        return out
    }

    companion object {
        private const val MAX_LEAN_PROJECTS = 64
        private const val MAX_LEAN_FILES = 32
        private const val MAX_LEAN_SOURCE_CHARS = 200_000
        private const val MAX_LEAN_GOAL_CHARS = 20_000
        const val FORMAT = "pnote"
        /** Manifest formats this build reads: what it writes, plus the legacy `.xnote` mark. */
        private val NOTE_FORMATS = setOf(FORMAT, "xnote")
        const val VERSION = BundleMigrations.NOTE_VERSION

        /** The com.xnotes versionCode stamped into manifests this build writes ("writer"), kept
         *  in step with the release that carries it. Old readers ignore the unknown key. */
        const val WRITER = 109

        private const val NOT_XNOTE = "Not an xnotes document"

        /** How closely a curved connector's stand-in polyline follows it, in content px. */
        private const val STAND_IN_FLATTEN = 0.25

        private const val TEMPLATE_DIR = "templates/"

        /** A recording is a STORED asset too, its format's extension after the number. */
        private const val AUDIO_ASSET = "assets/audio-"

        /** [ext] as an entry may carry it: short and plain, or the generic "m4a". */
        internal fun audioExt(ext: String): String = ext.lowercase().takeIf { Regex("[a-z0-9]{1,5}").matches(it) } ?: "m4a"

        /** A packaged template is a STORED asset, a name older readers skip rather than misread as text. */
        private const val TEMPLATE_ASSET = "assets/template-"
        private const val TEMPLATE_EXT = ".xtemplate"

        /** What a template key may look like: it becomes part of a zip entry name. */
        val TEMPLATE_KEY = Regex("[A-Za-z0-9._-]{1,64}")
    }
}

/** What the explorer shows about a note without loading it. */
class NotePeek(
    val pages: Int,
    val hasPdf: Boolean,
    val created: Long?,
    val writer: Int = 0,
    val fileId: String? = null,
    /** How many pages are interactive HTML pages (0 for older writers). */
    val htmlPages: Int = 0,
    /** How many Lean 4 projects are bundled in the note (0 for older writers). */
    val leanProjects: Int = 0,
)

/** Up to [limit] bytes of [input], or null when it holds more (the rest is left unread). */
private fun readAtMost(input: InputStream, limit: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > limit) return null
        out.write(buf, 0, n)
    }
}

private fun ZipOutputStream.putDeflated(name: String, data: ByteArray) {
    val entry = ZipEntry(name).apply { method = ZipEntry.DEFLATED }
    putNextEntry(entry)
    write(data)
    closeEntry()
}

/**
 * Stream [file] into a STORED (uncompressed) zip entry without ever holding it whole in memory.
 * STORED entries need size+CRC up front, so the checksum has to be known before the copy starts;
 * it comes from [AssetCrc], which remembers it rather than re-reading the file for it. [isCancelled]
 * is polled per buffer so a long copy can abort by throwing [DocumentCodec.WriteCancelled] (the
 * entry is left unfinished for the caller to discard).
 */
private fun ZipOutputStream.putStored(name: String, file: File, isCancelled: () -> Boolean) {
    val buf = ByteArray(64 * 1024)
    val size = file.length()
    val entry = ZipEntry(name).apply {
        method = ZipEntry.STORED
        this.size = size
        compressedSize = size
        this.crc = AssetCrc.of(file)
    }
    putNextEntry(entry)
    FileInputStream(file).use { input ->
        while (true) {
            if (isCancelled()) throw DocumentCodec.WriteCancelled()
            val n = input.read(buf)
            if (n < 0) break
            write(buf, 0, n)
        }
    }
    closeEntry()
}

/** Preserve the actual stored image format when extracting to a temp work file. */
private fun imageAssetSuffix(name: String): String = when {
    name.endsWith(".svg", ignoreCase = true) -> ".svg"
    name.endsWith(".jpg", ignoreCase = true) || name.endsWith(".jpeg", ignoreCase = true) -> ".jpg"
    name.endsWith(".webp", ignoreCase = true) -> ".webp"
    else -> ".png"
}
