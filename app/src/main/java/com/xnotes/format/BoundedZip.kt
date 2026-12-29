package com.xnotes.format

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

class BoundedZipException(message: String) : IOException(message)

/**
 * Shared limits and counting reader for untrusted ZIP streams. Enforces an
 * entry-count cap, per-entry inflated-byte cap, cumulative inflated-byte cap
 * and (when the entry header exposes compressed size) a compression-ratio
 * guard before any caller can buffer or write arbitrarily much data.
 */
object BoundedZip {
    data class Limits(
        val maxEntries: Int = 4096,
        val maxEntryBytes: Long = 256L shl 20,
        val maxTotalBytes: Long = 512L shl 20,
        val maxRatio: Double = 200.0,
    )

    val NOTE = Limits(maxEntries = 4096, maxEntryBytes = 512L shl 20, maxTotalBytes = 1L shl 30)
    val CANVAS = Limits(maxEntries = 4096, maxEntryBytes = 512L shl 20, maxTotalBytes = 1L shl 30)
    val BACKUP = Limits(maxEntries = 2048, maxEntryBytes = 64L shl 20, maxTotalBytes = 128L shl 20)
    val DOCUMENT = Limits(maxEntries = 4096, maxEntryBytes = 64L shl 20, maxTotalBytes = 256L shl 20)

    class Reader(val limits: Limits) {
        private var entries = 0
        private var total = 0L
        private var currentEntry = 0L
        private var current: ZipEntry? = null

        /** Begin a known entry (e.g. from ZipFile) and enforce header-level caps. */
        fun begin(entry: ZipEntry) {
            entries++
            if (entries > limits.maxEntries) throw BoundedZipException("archive has too many entries")
            current = entry
            currentEntry = 0L
            val size = entry.size
            if (size > limits.maxEntryBytes) throw BoundedZipException("archive entry is too large")
            if (size > 0 && entry.compressedSize > 0 && size > (1L shl 20)) {
                val ratio = size.toDouble() / entry.compressedSize.toDouble()
                if (ratio > limits.maxRatio) throw BoundedZipException("archive entry has suspicious compression ratio")
            }
        }

        /** Begin an entry whose central-directory metadata is already known (random-access path). */
        fun beginKnown(name: String, size: Long, compressedSize: Long, method: Int) {
            begin(ZipEntry(name).apply {
                this.size = size
                this.compressedSize = compressedSize
                this.method = method
            })
        }

        /** Account for bytes copied outside [read] (a zero-copy stored-entry transfer). */
        fun reserve(bytes: Long) {
            if (bytes < 0 || currentEntry + bytes > limits.maxEntryBytes) throw BoundedZipException("archive entry is too large")
            if (total + bytes > limits.maxTotalBytes) throw BoundedZipException("archive exceeds total size limit")
            currentEntry += bytes
            total += bytes
            checkLimits()
        }

        /** Advance to the next entry, enforcing the entry-count cap. */
        fun nextEntry(zip: ZipInputStream): ZipEntry? {
            val e = zip.nextEntry ?: return null
            begin(e)
            return e
        }

        /** Count a bounded read from the current entry; throws as soon as a cap is exceeded. */
        fun read(input: InputStream, buf: ByteArray, off: Int = 0, len: Int = buf.size): Int {
            val n = input.read(buf, off, len)
            if (n <= 0) return n
            currentEntry += n
            total += n
            checkLimits()
            return n
        }

        fun readBytes(input: InputStream, limit: Long = limits.maxEntryBytes): ByteArray {
            val cap = minOf(limit, limits.maxEntryBytes, limits.maxTotalBytes - total)
            if (cap < 0) throw BoundedZipException("archive exceeds total size limit")
            val out = ByteArrayOutputStream()
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = read(input, buf)
                if (n < 0) break
                if (out.size().toLong() + n > cap) throw BoundedZipException("archive entry is too large")
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        fun copyTo(input: InputStream, out: OutputStream, limit: Long = limits.maxEntryBytes): Long {
            val cap = minOf(limit, limits.maxEntryBytes, limits.maxTotalBytes - total)
            if (cap < 0) throw BoundedZipException("archive exceeds total size limit")
            val buf = ByteArray(128 * 1024)
            var written = 0L
            while (true) {
                val n = read(input, buf)
                if (n < 0) break
                if (written + n > cap) throw BoundedZipException("archive entry is too large")
                out.write(buf, 0, n)
                written += n
            }
            return written
        }

        /** Drain whatever is left of the entry under the same caps so skipped entries cannot explode. */
        fun drain(input: InputStream) {
            val buf = ByteArray(128 * 1024)
            while (true) {
                if (read(input, buf) < 0) return
            }
        }

        /** A counting view over the current ZipInputStream entry. Closing it does not close the zip. */
        fun stream(zip: ZipInputStream): InputStream = wrap(zip)

        /** A counting view over any entry stream (used by the random-access bundle reader too). */
        fun wrap(input: InputStream): InputStream = object : InputStream() {
            override fun read(): Int {
                val one = ByteArray(1)
                val n = read(input, one, 0, 1)
                return if (n <= 0) -1 else one[0].toInt() and 0xff
            }

            override fun read(b: ByteArray): Int = read(b, 0, b.size)
            override fun read(b: ByteArray, off: Int, len: Int): Int = this@Reader.read(input, b, off, len)
            override fun close() = Unit
        }

        private fun checkLimits() {
            if (currentEntry > limits.maxEntryBytes) throw BoundedZipException("archive entry is too large")
            if (total > limits.maxTotalBytes) throw BoundedZipException("archive exceeds total size limit")
            val e = current ?: return
            val compressed = e.compressedSize
            if (compressed > 0 && currentEntry > (1L shl 20)) {
                val ratio = currentEntry.toDouble() / compressed.toDouble()
                if (ratio > limits.maxRatio) throw BoundedZipException("archive entry has suspicious compression ratio")
            }
        }
    }
}

/** Bounded reads for plain streams/files (non-ZIP imports, headers, keys). */
object BoundedInput {
    fun readAtMost(input: InputStream, limit: Long): ByteArray? {
        if (limit < 0) return null
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) return out.toByteArray()
            if (out.size().toLong() + n > limit) return null
            out.write(buf, 0, n)
        }
    }

    fun copyAtMost(input: InputStream, out: OutputStream, limit: Long): Long? {
        val buf = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) return total
            total += n
            if (total > limit) return null
            out.write(buf, 0, n)
        }
    }

    fun readFileText(file: java.io.File, limit: Long): String? {
        if (!file.isFile || file.length() > limit) return null
        return runCatching { file.inputStream().use { readAtMost(it, limit) } }.getOrNull()
            ?.toString(Charsets.UTF_8)
    }
}
