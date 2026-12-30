package com.xnotes.platform

import android.content.Context
import com.xnotes.format.BoundedZip
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/**
 * On-device Lean 4 runtime (hybrid tier): runs a packaged `liblean.so` (`lean --server`) with
 * bundled Core/Lean + Std `.olean` files and exposes its JSON-RPC over a loopback WebSocket bridge,
 * so the existing [LeanLspClient]/Infoview work with zero network and no companion server.
 *
 * The native binary and Core/Std oleans are optional build artifacts: when absent the hybrid UI
 * falls back to the companion server or a user-supplied loopback (Termux + proot) endpoint.
 *
 * Packaging:
 * - `liblean.so` in `app/src/main/jniLibs/arm64-v8a/` (Android's nativeLibraryDir is executable
 *   even on Android 10+ W^X builds).
 * - Core/Std `.olean` files either pre-populated under `filesDir/lean/` or as an optional
 *   `assets/lean/olean.zip` archive extracted once with bounded path/ratio checks.
 */
object LeanLocalRuntime {
    const val BINARY_NAME = "liblean.so"
    const val OLEAN_ASSET = "lean/olean.zip"
    private const val ZIP_LIMITS_ENTRIES = 8192
    private const val ZIP_MAX_ENTRY = 256L shl 20
    private const val ZIP_MAX_TOTAL = 1024L shl 20

    data class RuntimeStatus(
        val available: Boolean,
        val binary: File?,
        val oleanRoot: File?,
        val bundledArchive: Boolean,
        val reason: String?,
    )

    class Session internal constructor(
        val endpoint: String,
        private val bridge: LeanLocalWebSocketBridge,
        private val process: Process,
        private val workDir: File,
    ) : java.io.Closeable {
        @Volatile private var closed = false

        override fun close() {
            if (closed) return
            closed = true
            runCatching { bridge.stop() }
            runCatching { process.destroy() }
            thread(isDaemon = true, name = "lean-local-stop") {
                try {
                    if (!process.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        process.destroyForcibly()
                        process.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS)
                    }
                } catch (_: Throwable) {
                    runCatching { process.destroyForcibly() }
                } finally {
                    runCatching { workDir.deleteRecursively() }
                }
            }
        }
    }

    /** Cheap status check for the Backend dialog; never extracts archives or starts a process. */
    fun status(context: Context): RuntimeStatus {
        val binary = runtimeBinary(context)
        val root = File(context.filesDir, "lean")
        val olean = findLeanLibRoot(root)
        val archive = hasOleans(root) || hasBundledArchive(context)
        return when {
            binary == null -> RuntimeStatus(false, null, olean, archive, "liblean.so not packaged")
            !archive -> RuntimeStatus(false, binary, olean, false, "Core/Std .olean files missing")
            else -> RuntimeStatus(true, binary, olean, archive, null)
        }
    }

    /** Start a local Lean LSP session; call off the main thread (extracts oleans once if needed). */
    fun start(context: Context): Session? {
        val ctx = context.applicationContext
        val binary = runtimeBinary(ctx) ?: return null
        val root = File(ctx.filesDir, "lean")
        if (findLeanLibRoot(root) == null) extractBundledOleans(ctx, root)
        val oleanRoot = findLeanLibRoot(root) ?: return null
        val workDir = File(root, "work/${UUID.randomUUID()}").apply { mkdirs() }
        val process = try {
            val pb = ProcessBuilder(binary.absolutePath, "--server")
                .directory(workDir)
            pb.environment()["LEAN_PATH"] = oleanRoot.absolutePath
            pb.environment()["LEAN_HOME"] = root.absolutePath
            pb.environment()["HOME"] = workDir.absolutePath
            pb.environment()["TMPDIR"] = workDir.absolutePath
            binary.parentFile?.absolutePath?.let { dir ->
                val existing = pb.environment()["LD_LIBRARY_PATH"]
                pb.environment()["LD_LIBRARY_PATH"] = if (existing.isNullOrBlank()) dir else "$dir:$existing"
            }
            pb.redirectErrorStream(false)
            pb.start()
        } catch (_: Throwable) {
            runCatching { workDir.deleteRecursively() }
            return null
        }
        // Drain stderr so `lean --server` can never block on a full pipe.
        thread(isDaemon = true, name = "lean-local-err") {
            runCatching {
                process.errorStream.bufferedReader().use { reader ->
                    var lines = 0
                    while (lines++ < 200) {
                        if (reader.readLine() == null) break
                    }
                }
            }
        }
        val token = randomToken()
        val bridge = LeanLocalWebSocketBridge(process, token)
        val endpoint = try {
            bridge.start()
        } catch (_: Throwable) {
            runCatching { bridge.stop() }
            runCatching { process.destroyForcibly() }
            runCatching { workDir.deleteRecursively() }
            null
        } ?: return null
        // If lean exits early, close the bridge so the LSP client sees EOF instead of hanging.
        thread(isDaemon = true, name = "lean-local-wait") {
            try { process.waitFor() } catch (_: Throwable) {}
            runCatching { bridge.stop() }
        }
        return Session(endpoint, bridge, process, workDir)
    }

    private fun runtimeBinary(context: Context): File? {
        val dir = runCatching { File(context.applicationInfo.nativeLibraryDir) }.getOrNull() ?: return null
        val file = File(dir, BINARY_NAME)
        if (file.isFile && file.length() > 0L) return file
        // Some packagers strip the `lib` prefix / `.so` suffix only for System.loadLibrary; keep
        // this strict name for ProcessBuilder exec in nativeLibraryDir.
        return null
    }

    private fun hasBundledArchive(context: Context): Boolean =
        runCatching { context.assets.open(OLEAN_ASSET).use { true } }.getOrDefault(false)

    /** Locate the directory containing Init/Std .olean files under the runtime root. */
    internal fun findLeanLibRoot(root: File): File? {
        if (!root.isDirectory) return null
        val direct = listOf(
            File(root, "lib/lean"),
            File(root, "lib"),
            root,
            File(root, "lean/lib/lean"),
            File(root, "lean"),
        )
        for (d in direct) if (isLeanLibDir(d)) return d
        // Bounded depth-first search for an extracted archive with an extra wrapper directory.
        var visited = 0
        fun walk(dir: File, depth: Int): File? {
            if (depth > 4 || visited++ > 400 || !dir.isDirectory) return null
            val children = dir.listFiles()?.sortedBy { it.name } ?: return null
            for (c in children) {
                if (c.isFile && c.name == "Init.olean") return dir
            }
            for (c in children) {
                if (c.isDirectory) walk(c, depth + 1)?.let { return it }
            }
            return null
        }
        return walk(root, 0)
    }

    private fun isLeanLibDir(dir: File): Boolean {
        if (!dir.isDirectory) return false
        return File(dir, "Init.olean").isFile ||
            File(dir, "Init").isDirectory ||
            File(dir, "Std.olean").isFile ||
            File(dir, "Std").isDirectory
    }

    private fun hasOleans(root: File): Boolean = findLeanLibRoot(root) != null

    /** Extract `assets/lean/olean.zip` into [root] with bounded, traversal-safe entries. */
    private fun extractBundledOleans(context: Context, root: File): Boolean {
        if (!root.exists() && !root.mkdirs()) return false
        val input = runCatching { context.assets.open(OLEAN_ASSET) }.getOrNull() ?: return false
        val limits = BoundedZip.Limits(
            maxEntries = ZIP_LIMITS_ENTRIES,
            maxEntryBytes = ZIP_MAX_ENTRY,
            maxTotalBytes = ZIP_MAX_TOTAL,
            maxRatio = 200.0,
        )
        val bounded = BoundedZip.Reader(limits)
        val tmp = File(root, "extract-${UUID.randomUUID()}").apply { mkdirs() }
        return try {
            ZipInputStream(BufferedInputStream(input, 128 * 1024)).use { zis ->
                var entry = bounded.nextEntry(zis)
                while (entry != null) {
                    val rel = safeEntry(entry.name) ?: throw IOException("unsafe entry")
                    if (!entry.isDirectory) {
                        val out = File(tmp, rel)
                        if (!out.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) throw IOException("unsafe path")
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { bounded.copyTo(zis, it) }
                    }
                    bounded.drain(zis)
                    zis.closeEntry()
                    entry = bounded.nextEntry(zis)
                }
            }
            if (findLeanLibRoot(tmp) == null) {
                tmp.deleteRecursively()
                return false
            }
            // Merge extracted files into root (first run is normally empty; preserve existing work dirs).
            copyTree(tmp, root)
            tmp.deleteRecursively()
            findLeanLibRoot(root) != null
        } catch (_: Throwable) {
            runCatching { tmp.deleteRecursively() }
            false
        } finally {
            runCatching { input.close() }
        }
    }

    private fun safeEntry(raw: String): String? {
        var s = raw.replace('\\', '/')
        while (s.startsWith("./")) s = s.substring(2)
        if (s.isEmpty() || s.startsWith('/') || s.contains(':')) return null
        val parts = s.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.any { it == "." || it == ".." || it.length > 160 }) return null
        return parts.joinToString("/")
    }

    private fun copyTree(from: File, to: File) {
        val children = from.listFiles() ?: return
        for (c in children) {
            val dst = File(to, c.name)
            if (c.isDirectory) {
                dst.mkdirs()
                copyTree(c, dst)
            } else if (c.isFile) {
                dst.parentFile?.mkdirs()
                c.inputStream().use { input -> FileOutputStream(dst).use { out -> input.copyTo(out) } }
            }
        }
    }

    private fun randomToken(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}

/**
 * Tiny RFC 6455 loopback server translating between the studio's WebSocket JSON-RPC text frames
 * and `lean --server`'s stdio Content-Length frames. Binds 127.0.0.1 only and requires the random
 * per-session token in the path, so other apps on the device cannot connect to it.
 */
internal class LeanLocalWebSocketBridge(
    private val process: Process,
    private val token: String,
) {
    @Volatile private var closed = false
    private var serverSocket: ServerSocket? = null
    @Volatile private var client: Socket? = null
    @Volatile private var clientOut: java.io.OutputStream? = null
    private val writeLock = Any()
    private val stdinLock = Any()
    private val expectedPath = "/lean/$token"

    fun start(): String? {
        val ss = try { ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")) } catch (_: Throwable) { return null }
        serverSocket = ss
        thread(isDaemon = true, name = "lean-local-ws") {
            try {
                val sock = ss.accept()
                if (closed) { runCatching { sock.close() }; return@thread }
                client = sock
                if (!handshake(sock)) {
                    runCatching { sock.close() }
                    return@thread
                }
                clientOut = sock.getOutputStream()
                thread(isDaemon = true, name = "lean-local-stdout") {
                    try { pumpProcessOutput() } finally {
                        runCatching { sendClose() }
                        runCatching { sock.close() }
                    }
                }
                pumpClientFrames(sock.getInputStream())
            } catch (_: Throwable) {
                // client/server closed
            }
        }
        return "ws://127.0.0.1:${ss.localPort}$expectedPath"
    }

    fun stop() {
        if (closed) return
        closed = true
        runCatching { sendClose() }
        runCatching { client?.close() }
        runCatching { serverSocket?.close() }
        client = null
        clientOut = null
        serverSocket = null
    }

    private fun handshake(sock: Socket): Boolean {
        sock.soTimeout = 10_000
        val input = sock.getInputStream()
        val head = readHttpHeader(input) ?: return false
        val lines = head.split("\r\n")
        val request = lines.firstOrNull()?.split(' ') ?: return false
        if (request.size < 2 || request[0] != "GET" || request[1] != expectedPath) {
            runCatching {
                sock.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            }
            return false
        }
        val key = lines.drop(1).firstOrNull { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val accept = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII)),
        )
        val response = "HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: $accept\r\n\r\n"
        sock.getOutputStream().apply { write(response.toByteArray(Charsets.US_ASCII)); flush() }
        runCatching { sock.soTimeout = 0 }
        return true
    }

    private fun readHttpHeader(input: java.io.InputStream): String? {
        val out = java.io.ByteArrayOutputStream()
        var matched = 0
        val end = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (out.size() < 16_384) {
            val b = input.read()
            if (b < 0) break
            out.write(b)
            if (b.toByte() == end[matched]) {
                matched++
                if (matched == 4) break
            } else {
                matched = if (b.toByte() == end[0]) 1 else 0
            }
        }
        return if (matched == 4) out.toString(Charsets.US_ASCII.name()) else null
    }

    private fun pumpClientFrames(input: java.io.InputStream) {
        val message = java.io.ByteArrayOutputStream()
        var messageOpcode = 0
        while (!closed) {
            val b0 = input.read()
            if (b0 < 0) break
            val b1 = input.read()
            if (b1 < 0) break
            val fin = (b0 and 0x80) != 0
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var length = (b1 and 0x7F).toLong()
            if (length == 126L) {
                length = ((input.read() and 0xFF) shl 8 or (input.read() and 0xFF)).toLong()
            } else if (length == 127L) {
                length = 0L
                repeat(8) { length = (length shl 8) or (input.read() and 0xFF).toLong() }
            }
            if (length < 0 || length > LeanStdioFraming.MAX_MESSAGE_BYTES) break
            if (masked) {
                val mask = ByteArray(4) { input.read().toByte() }
                val payload = ByteArray(length.toInt())
                var off = 0
                while (off < payload.size) {
                    val n = input.read(payload, off, payload.size - off)
                    if (n < 0) return
                    off += n
                }
                for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
                handleClientFrame(fin, opcode, payload, message, messageOpcode)?.let { messageOpcode = it }
            } else {
                // Clients must mask; accept unmasked test frames defensively.
                val payload = ByteArray(length.toInt())
                var off = 0
                while (off < payload.size) {
                    val n = input.read(payload, off, payload.size - off)
                    if (n < 0) return
                    off += n
                }
                handleClientFrame(fin, opcode, payload, message, messageOpcode)?.let { messageOpcode = it }
            }
        }
    }

    private fun handleClientFrame(
        fin: Boolean,
        opcode: Int,
        payload: ByteArray,
        message: java.io.ByteArrayOutputStream,
        messageOpcode: Int,
    ): Int? {
        when (opcode) {
            0x8 -> { stop(); return null }
            0x9 -> { runCatching { sendFrame(0xA, payload) }; return messageOpcode }
            0xA -> return messageOpcode
            0x1, 0x2 -> {
                message.reset()
                message.write(payload)
                if (fin) forwardToProcess(message.toByteArray())
                return opcode
            }
            0x0 -> {
                if (messageOpcode != 0) {
                    message.write(payload)
                    if (fin) {
                        forwardToProcess(message.toByteArray())
                        message.reset()
                        return 0
                    }
                }
                return messageOpcode
            }
        }
        return messageOpcode
    }

    private fun forwardToProcess(json: ByteArray) {
        if (json.size > LeanStdioFraming.MAX_MESSAGE_BYTES) return
        runCatching {
            synchronized(stdinLock) {
                val framed = LeanStdioFraming.encode(json)
                process.outputStream.write(framed)
                process.outputStream.flush()
            }
        }
    }

    private fun pumpProcessOutput() {
        val input = process.inputStream
        while (!closed) {
            val message = LeanStdioFraming.readMessage(input) ?: break
            if (!sendFrame(0x1, message)) break
        }
    }

    private fun sendClose() {
        runCatching { sendFrame(0x8, ByteArray(0)) }
    }

    private fun sendFrame(opcode: Int, payload: ByteArray): Boolean {
        val out = clientOut ?: return false
        if (payload.size > LeanStdioFraming.MAX_MESSAGE_BYTES) return false
        return runCatching {
            val header = java.io.ByteArrayOutputStream(10)
            header.write(0x80 or (opcode and 0x0F))
            val len = payload.size
            when {
                len < 126 -> header.write(len)
                len <= 0xFFFF -> {
                    header.write(126)
                    header.write((len ushr 8) and 0xFF)
                    header.write(len and 0xFF)
                }
                else -> {
                    header.write(127)
                    for (shift in 56 downTo 0 step 8) header.write(((len.toLong() ushr shift) and 0xFF).toInt())
                }
            }
            synchronized(writeLock) {
                out.write(header.toByteArray())
                out.write(payload)
                out.flush()
            }
            true
        }.getOrDefault(false)
    }
}
