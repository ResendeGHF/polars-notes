package com.xnotes.platform

import com.xnotes.core.model.MermaidPng
import com.xnotes.core.model.Model3DMarker
import java.io.File
import java.io.FileInputStream

/**
 * Resolves which interactive badge a picture carries (Math Studio animation or 3D model) from the
 * PNG bytes, never from the work-file name: bundle extraction and image insertion create temp
 * files without an extension, and the badge must survive closing and reopening the note.
 *
 * The result is cached by path + mtime, and non-PNG files are rejected after reading only the
 * 24-byte header, so pan/zoom draws stay cheap.
 */
object PngBadges {
    const val NONE = 0
    const val MATH_ANIM = 1
    const val MODEL_3D = 2
    const val MERMAID = 3

    private const val PREFIX_CAP = 262_144

    private data class Entry(val mtime: Long, val kind: Int)
    private val cache = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean = size > 128
    }

    @Synchronized
    fun kind(path: String): Int {
        val file = File(path)
        val mtime = runCatching { file.lastModified() }.getOrDefault(0L)
        if (mtime == 0L) return NONE
        cache[path]?.takeIf { it.mtime == mtime }?.let { return it.kind }
        val kind = runCatching {
            val prefix = readPngPrefix(file) ?: return@runCatching NONE
            when {
                MathAnimPng.readSpec(prefix) != null -> MATH_ANIM
                Model3DMarker.hasMarker(prefix) -> MODEL_3D
                MermaidPng.readSpec(prefix) != null -> MERMAID
                else -> NONE
            }
        }.getOrDefault(NONE)
        cache[path] = Entry(mtime, kind)
        return kind
    }

    /** Read at most [PREFIX_CAP] bytes, but first prove the 24-byte PNG header before touching the rest. */
    private fun readPngPrefix(file: File): ByteArray? {
        val length = file.length()
        if (length < 24L) return null
        val head = ByteArray(24)
        var got = 0
        FileInputStream(file).use { input ->
            while (got < 24) {
                val n = input.read(head, got, 24 - got)
                if (n <= 0) break
                got += n
            }
        }
        if (got < 24 || !isPngHead(head)) return null
        val cap = minOf(length, PREFIX_CAP.toLong()).toInt()
        if (cap <= 24) return if (got == cap) head else head.copyOf(got)
        val out = ByteArray(cap)
        head.copyInto(out, 0, 0, 24)
        var total = 24
        FileInputStream(file).use { input ->
            var skipped = 0L
            while (skipped < 24) {
                val s = input.skip(24 - skipped)
                if (s <= 0L) break
                skipped += s
            }
            while (total < cap) {
                val n = input.read(out, total, cap - total)
                if (n <= 0) break
                total += n
            }
        }
        return if (total == cap) out else out.copyOf(total)
    }

    private fun isPngHead(b: ByteArray): Boolean {
        if (b.size < 24) return false
        if (b[0] != 137.toByte() || b[1] != 80.toByte() || b[2] != 78.toByte() || b[3] != 71.toByte() ||
            b[4] != 13.toByte() || b[5] != 10.toByte() || b[6] != 26.toByte() || b[7] != 10.toByte()
        ) return false
        return b[12] == 73.toByte() && b[13] == 72.toByte() && b[14].toInt() == 68 && b[15] == 82.toByte()
    }
}
