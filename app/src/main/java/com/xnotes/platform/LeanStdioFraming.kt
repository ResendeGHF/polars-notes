package com.xnotes.platform

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * LSP stdio framing (Content-Length headers) used between the local `lean --server` process and
 * the loopback WebSocket bridge. Bounded so a malformed/hostile process cannot grow the heap.
 */
object LeanStdioFraming {
    const val MAX_MESSAGE_BYTES = 16 * 1024 * 1024
    private const val MAX_HEADER_BYTES = 16 * 1024

    fun encode(json: ByteArray): ByteArray {
        val header = "Content-Length: ${json.size}\r\n\r\n".toByteArray(Charsets.US_ASCII)
        val out = ByteArray(header.size + json.size)
        header.copyInto(out, 0)
        json.copyInto(out, header.size)
        return out
    }

    fun contentLength(headers: String): Int? {
        for (line in headers.split("\r\n")) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            if (!line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) continue
            val value = line.substring(colon + 1).trim().toIntOrNull() ?: return null
            return value
        }
        return null
    }

    /** Read one Content-Length framed JSON message, or null on EOF/malformed/over-limit input. */
    fun readMessage(input: InputStream, maxBytes: Int = MAX_MESSAGE_BYTES): ByteArray? {
        val header = ByteArrayOutputStream(64)
        var matched = 0
        val end = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (header.size() <= MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return null
            header.write(b)
            val byte = b.toByte()
            if (byte == end[matched]) {
                matched++
                if (matched == 4) break
            } else {
                matched = if (byte == end[0]) 1 else 0
            }
        }
        if (matched != 4) return null
        val length = contentLength(header.toString(Charsets.US_ASCII.name())) ?: return null
        if (length < 0 || length > maxBytes) return null
        if (length == 0) return ByteArray(0)
        val body = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = input.read(body, off, length - off)
            if (n <= 0) return null
            off += n
        }
        return body
    }
}
