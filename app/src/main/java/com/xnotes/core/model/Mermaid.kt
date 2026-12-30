package com.xnotes.core.model

import java.io.File
import java.io.FileInputStream
import java.util.zip.CRC32
import kotlin.math.max
import kotlin.math.min

/** Source and presentation theme of an editable Mermaid diagram stored in its preview PNG. */
data class MermaidSpec(
    val source: String,
    val theme: String = MermaidPng.DEFAULT_THEME,
)

/**
 * A Mermaid diagram placed as a normal [ImageItem] whose PNG carries an iTXt chunk
 * (`xnotes-mermaid`) holding the diagram source and theme. Older readers see the ordinary image;
 * this app detects the chunk to draw an edit badge and reopen the diagram editor with the source.
 * No manifest/codec change is needed, and copies keep the source with the bitmap.
 */
object MermaidPng {
    const val KEYWORD = "xnotes-mermaid"
    const val DEFAULT_THEME = "default"
    const val MAX_SOURCE_CHARS = 16_000
    val THEMES = listOf("default", "neutral", "dark", "forest", "base")

    private const val PREFIX_CAP = 262_144

    fun normalizeTheme(theme: String?): String =
        theme?.trim()?.lowercase()?.takeIf { it in THEMES } ?: DEFAULT_THEME

    fun normalizeSource(source: String): String =
        source.replace("\u0000", "").trim().take(MAX_SOURCE_CHARS)

    /** Embeds [source] and [theme] into [png] right after IHDR; non-PNG bytes are unchanged. */
    fun embed(png: ByteArray, source: String, theme: String = DEFAULT_THEME): ByteArray {
        if (!isPng(png)) return png
        val text = ("v1\n" + normalizeTheme(theme) + "\n" + normalizeSource(source)).toByteArray(Charsets.UTF_8)
        val kw = KEYWORD.toByteArray(Charsets.US_ASCII)
        // iTXt payload: keyword NUL, compression flag 0, method 0, empty language NUL,
        // empty translated keyword NUL, then the UTF-8 payload.
        val data = ByteArray(kw.size + 1 + 4 + text.size)
        var o = 0
        kw.copyInto(data, o); o += kw.size
        data[o++] = 0
        data[o++] = 0
        data[o++] = 0
        data[o++] = 0
        data[o++] = 0
        text.copyInto(data, o)
        val chunk = ByteArray(4 + 4 + data.size + 4)
        putInt(chunk, 0, data.size)
        "iTXt".toByteArray(Charsets.US_ASCII).copyInto(chunk, 4)
        data.copyInto(chunk, 8)
        val crc = CRC32()
        crc.update(chunk, 4, 4 + data.size)
        putInt(chunk, 8 + data.size, crc.value.toInt())
        val pos = ihdrEnd(png) ?: return png
        val out = ByteArray(png.size + chunk.size)
        png.copyInto(out, 0, 0, pos)
        chunk.copyInto(out, pos)
        png.copyInto(out, pos + chunk.size, pos, png.size)
        return out
    }

    /** The embedded diagram source/theme, or null when [png] is not one of our diagrams. */
    fun readSpec(png: ByteArray): MermaidSpec? {
        if (!isPng(png)) return null
        var pos = 8
        val end = min(png.size, PREFIX_CAP)
        while (pos + 8 <= png.size && pos < end) {
            val len = getInt(png, pos)
            if (len < 0 || pos + 12 + len > png.size) return null
            val type = String(png, pos + 4, 4, Charsets.US_ASCII)
            if (type == "iTXt") {
                extract(png, pos + 8, len)?.let { text ->
                    val first = text.indexOf('\n')
                    val second = if (first >= 0) text.indexOf('\n', first + 1) else -1
                    if (first > 0 && second > first && text.substring(0, first) == "v1") {
                        val theme = normalizeTheme(text.substring(first + 1, second))
                        val source = normalizeSource(text.substring(second + 1))
                        if (source.isNotEmpty()) return MermaidSpec(source, theme)
                    }
                }
            }
            if (type == "IEND") return null
            pos += 12 + len
        }
        return null
    }

    private data class Cached(val mtime: Long, val spec: MermaidSpec?)
    private val cache = object : LinkedHashMap<String, Cached>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>): Boolean = size > 128
    }

    @Synchronized
    fun readSpec(file: File): MermaidSpec? {
        val path = file.absolutePath
        val mtime = runCatching { file.lastModified() }.getOrDefault(0L)
        if (mtime == 0L) return null
        cache[path]?.takeIf { it.mtime == mtime }?.let { return it.spec }
        val spec = readPrefix(file)?.let { readSpec(it) }
        cache[path] = Cached(mtime, spec)
        return spec
    }

    fun hasMarker(path: String): Boolean = readSpec(File(path)) != null

    /** Write an already-marked diagram PNG into [dir] as a fresh temp work file. */
    fun writeImage(dir: File, png: ByteArray): File? {
        if (!dir.isDirectory && !dir.mkdirs()) return null
        val file = runCatching { File.createTempFile("mermaid", ".png", dir) }.getOrNull() ?: return null
        val ok = runCatching {
            file.writeBytes(png)
            true
        }.getOrDefault(false)
        if (!ok) {
            runCatching { file.delete() }
            return null
        }
        return file
    }

    private fun readPrefix(file: File): ByteArray? {
        if (!file.isFile) return null
        val cap = min(file.length(), PREFIX_CAP.toLong()).toInt()
        if (cap < 24) return null
        val out = ByteArray(cap)
        FileInputStream(file).use { input ->
            var got = 0
            while (got < cap) {
                val n = input.read(out, got, cap - got)
                if (n <= 0) break
                got += n
            }
            return if (got == cap) out else out.copyOf(got)
        }
    }

    private fun extract(png: ByteArray, at: Int, len: Int): String? {
        var p = at
        val stop = at + len
        while (p < stop && png[p] != 0.toByte()) p++
        if (p >= stop) return null
        if (String(png, at, p - at, Charsets.US_ASCII) != KEYWORD) return null
        p++ // keyword NUL
        if (p + 1 >= stop || png[p] != 0.toByte()) return null // uncompressed only
        p += 2
        while (p < stop && png[p] != 0.toByte()) p++ // language tag
        if (p >= stop) return null
        p++
        while (p < stop && png[p] != 0.toByte()) p++ // translated keyword
        if (p >= stop) return null
        p++
        if (p > stop) return null
        return String(png, p, stop - p, Charsets.UTF_8)
    }

    private fun ihdrEnd(png: ByteArray): Int? {
        if (png.size < 8 + 12 + 4) return null
        if (String(png, 12, 4, Charsets.US_ASCII) != "IHDR") return null
        val ihdrLen = getInt(png, 8)
        if (ihdrLen < 0) return null
        val pos = 8 + 4 + 4 + ihdrLen + 4
        return pos.takeIf { it in 8..png.size }
    }

    private fun isPng(png: ByteArray): Boolean {
        if (png.size < 8 + 12 + 4) return false
        val sig = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        if (!png.copyOf(8).contentEquals(sig)) return false
        return String(png, 12, 4, Charsets.US_ASCII) == "IHDR"
    }

    private fun getInt(b: ByteArray, at: Int): Int =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
            ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

    private fun putInt(b: ByteArray, at: Int, v: Int) {
        b[at] = (v ushr 24).toByte(); b[at + 1] = (v ushr 16).toByte()
        b[at + 2] = (v ushr 8).toByte(); b[at + 3] = v.toByte()
    }

    // --- badge bookkeeping (renderer + tap hit-test share this geometry) ---

    /** Badge centre and radius in destination content units, top-right corner. */
    fun badge(destW: Double, destH: Double, pxPerUnit: Double): Triple<Double, Double, Double> {
        val r = max(0.10 * min(destW, destH), 17.0 / pxPerUnit.coerceAtLeast(1e-9))
        return Triple(destW - r * 1.4, r * 1.4, r)
    }

    fun hitsBadge(destW: Double, destH: Double, pxPerUnit: Double, x: Double, y: Double): Boolean {
        val (bx, by, r) = badge(destW, destH, pxPerUnit)
        val dx = x - bx; val dy = y - by
        val touch = r + 6.0 / pxPerUnit.coerceAtLeast(1e-9)
        return dx * dx + dy * dy <= touch * touch
    }
}

/** Built-in starting points for the Mermaid editor (all parse offline with the bundled renderer). */
data class MermaidTemplate(val id: String, val source: String)

object MermaidTemplates {
    val all: List<MermaidTemplate> = listOf(
        MermaidTemplate(
            "flowchart",
            """
            flowchart TD
                A[Start] --> B{Ready?}
                B -->|Yes| C[Run]
                B -->|No| D[Wait]
                D --> B
                C --> E[Finish]
            """.trimIndent(),
        ),
        MermaidTemplate(
            "sequence",
            """
            sequenceDiagram
                participant U as User
                participant A as App
                U->>A: Open note
                A-->>U: Render diagram
                U->>A: Edit source
                A-->>U: Updated preview
            """.trimIndent(),
        ),
        MermaidTemplate(
            "class",
            """
            classDiagram
                class Note {
                    +String title
                    +open()
                }
                class Page {
                    +int width
                    +int height
                }
                Note "1" --> "*" Page : contains
            """.trimIndent(),
        ),
        MermaidTemplate(
            "state",
            """
            stateDiagram-v2
                [*] --> Idle
                Idle --> Editing: edit
                Editing --> Idle: save
                Editing --> [*]: close
            """.trimIndent(),
        ),
        MermaidTemplate(
            "er",
            """
            erDiagram
                NOTE ||--o{ PAGE : contains
                PAGE ||--o{ ITEM : holds
                ITEM ||--o{ STROKE : has
            """.trimIndent(),
        ),
        MermaidTemplate(
            "gantt",
            """
            gantt
                title Project plan
                dateFormat YYYY-MM-DD
                section Build
                Design :a1, 2026-01-01, 3d
                Implement :after a1, 5d
                Test :after a1, 3d
            """.trimIndent(),
        ),
        MermaidTemplate(
            "pie",
            """
            pie title Notes by type
                "Text" : 45
                "Ink" : 35
                "Diagrams" : 20
            """.trimIndent(),
        ),
        MermaidTemplate(
            "mindmap",
            """
            mindmap
                root((Notes))
                    Write
                    Sketch
                    Diagrams
            """.trimIndent(),
        ),
    )

    val default: MermaidTemplate get() = all.first()

    fun byId(id: String): MermaidTemplate? = all.firstOrNull { it.id == id }
}
