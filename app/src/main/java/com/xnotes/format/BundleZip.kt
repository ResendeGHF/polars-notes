package com.xnotes.format

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipEntry

/**
 * Random-access entry access over a bundle already on a seekable [FileChannel]. The central
 * directory is read once (via [ZipTail]), and every entry is opened, inflated or copied straight
 * from its local header instead of walking the whole ZIP from byte 0. This is what lets opening a
 * file jump straight to its manifest and stream assets with [FileChannel.transferTo] (without an
 * intermediate Java buffer) while keeping the same [BoundedZip] caps as the stream reader.
 *
 * A pipe from a cloud provider cannot seek, so callers keep the [java.util.zip.ZipInputStream]
 * fallback for those; this helper only serves real files and seekable SAF descriptors.
 */
internal object BundleZip {
    private const val LOCAL_SIG = 0x04034b50
    private const val LOCAL_HEADER = 30
    private const val COPY_BUFFER = 128 * 1024

    fun directory(ch: FileChannel): List<ZipTail.Entry>? =
        runCatching { ZipTail.read(ch)?.entries }.getOrNull()

    fun entry(entries: List<ZipTail.Entry>, name: String): ZipTail.Entry? =
        entries.firstOrNull { it.name == name }

    /** Position just past the local header, where the entry's stored/deflated bytes begin. */
    fun dataStart(ch: FileChannel, entry: ZipTail.Entry): Long? {
        if (entry.localOffset < 0 || entry.localOffset + LOCAL_HEADER > ch.size()) return null
        val head = ByteBuffer.allocate(LOCAL_HEADER).order(ByteOrder.LITTLE_ENDIAN)
        var read = 0
        while (head.hasRemaining()) {
            val n = ch.read(head, entry.localOffset + read)
            if (n <= 0) return null
            read += n
        }
        head.flip()
        if (head.getInt(0) != LOCAL_SIG) return null
        val start = entry.localOffset + LOCAL_HEADER +
            (head.getShort(26).toInt() and 0xFFFF) + (head.getShort(28).toInt() and 0xFFFF)
        return start.takeIf { it >= 0 && it <= ch.size() }
    }

    /** Open [entry]'s uncompressed bytes as an independent positional stream (safe to read concurrently). */
    fun openEntry(ch: FileChannel, entry: ZipTail.Entry): InputStream? {
        val start = dataStart(ch, entry) ?: return null
        val rawLen = if (entry.method == ZipEntry.STORED) entry.size else entry.compressedSize
        if (rawLen < 0 || start + rawLen > ch.size()) return null
        val window = FileWindow(ch, start, rawLen)
        val raw = BufferedInputStream(Channels.newInputStream(window), COPY_BUFFER)
        if (entry.method != ZipEntry.DEFLATED) return raw
        val inflater = Inflater(true)
        return object : InflaterInputStream(raw, inflater, COPY_BUFFER) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    inflater.end()
                }
            }
        }
    }

    fun <T> readEntry(ch: FileChannel, entry: ZipTail.Entry, reader: (InputStream) -> T): T? {
        val input = openEntry(ch, entry) ?: return null
        return input.use(reader)
    }

    /**
     * Stream [entry] into [dest], using a zero-copy transfer for STORED entries. Counts against
     * [bounded] (metadata caps before writing, bytes as they are copied). Returns bytes written, or
     * null if the entry cannot be opened; throws on a cap violation or an I/O error.
     */
    fun extractTo(
        ch: FileChannel,
        entry: ZipTail.Entry,
        dest: File,
        bounded: BoundedZip.Reader,
        limit: Long = bounded.limits.maxEntryBytes,
    ): Long? {
        if (entry.size > limit || entry.size > bounded.limits.maxEntryBytes) {
            throw BoundedZipException("archive entry is too large")
        }
        if (entry.method == ZipEntry.STORED) {
            val start = dataStart(ch, entry) ?: return null
            if (start + entry.size > ch.size()) return null
            bounded.reserve(entry.size)
            var copied = 0L
            FileOutputStream(dest).use { fos ->
                val out = fos.channel
                // transferTo moves bytes directly from the source channel into the output file.
                while (copied < entry.size) {
                    val want = minOf(entry.size - copied, 4L shl 20)
                    val n = runCatching { ch.transferTo(start + copied, want, out) }.getOrDefault(0L)
                    if (n <= 0L) break
                    copied += n
                }
                if (copied < entry.size) {
                    // Some providers/filesystems do not support channel transfer; finish with a raw positional read.
                    val buf = ByteBuffer.allocate(COPY_BUFFER)
                    while (copied < entry.size) {
                        buf.clear()
                        buf.limit(minOf(COPY_BUFFER.toLong(), entry.size - copied).toInt())
                        val n = ch.read(buf, start + copied)
                        if (n <= 0) return null
                        buf.flip()
                        while (buf.hasRemaining()) out.write(buf)
                        copied += n
                    }
                }
            }
            return copied
        }
        val input = openEntry(ch, entry) ?: return null
        input.use { src ->
            val counted = bounded.wrap(src)
            BufferedOutputStream(FileOutputStream(dest), COPY_BUFFER).use { out ->
                return bounded.copyTo(counted, out, limit)
            }
        }
    }
}
