package com.xnotes.platform

import android.content.Context
import com.xnotes.format.BoundedZip
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/**
 * On-device Lean 4 runtime (native tier): runs a packaged `liblean.so` (`lean --server`) with
 * bundled Core/Lean + Std `.olean` files and speaks LSP directly over the child process's stdio
 * (Content-Length framing) — no server URL, no socket, no Termux, no WebSocket.
 *
 * The native binary and Core/Std oleans are optional build artifacts: when absent the UI falls
 * back to Offline or a user-configured companion/loopback endpoint.
 *
 * Packaging:
 * - `liblean.so` and sibling `.so` libraries in `app/src/main/jniLibs/arm64-v8a/`
 * - `assets/lean/olean.zip` with Core/Std `.olean` files, extracted once with bounded checks.
 */
object LeanLocalRuntime {
    const val BINARY_NAME = "liblean.so"
    const val OLEAN_ASSET = "lean/olean.zip"
    const val MANIFEST_ASSET = "lean/manifest.json"
    const val EXPECTED_LEAN_VERSION = "4.37.1"
    private const val ZIP_LIMITS_ENTRIES = 16384
    private const val ZIP_MAX_ENTRY = 512L shl 20
    private const val ZIP_MAX_TOTAL = 2048L shl 20

    data class RuntimeStatus(
        val available: Boolean,
        val binary: File?,
        val oleanRoot: File?,
        val bundledArchive: Boolean,
        val reason: String?,
    )

    class Session internal constructor(
        private val process: Process,
        private val workDir: File,
        private val errorTail: StringBuilder? = null,
    ) : java.io.Closeable {
        val input: InputStream = BufferedInputStream(process.inputStream, 64 * 1024)
        val output: OutputStream = BufferedOutputStream(process.outputStream, 64 * 1024)
        @Volatile private var closed = false

        /** PID of the Lean watchdog; LSP workers are its descendants. */
        val pid: Long get() = runCatching {
            (process.javaClass.getMethod("pid").invoke(process) as Number).toLong()
        }.recoverCatching {
            val field = process.javaClass.getDeclaredField("pid")
            field.isAccessible = true
            (field.get(process) as Number).toLong()
        }.getOrDefault(-1L)

        fun lastError(): String? {
            val tail = errorTail ?: return null
            return synchronized(tail) { tail.toString().trim().takeIf { it.isNotEmpty() } }
        }

        override fun close() {
            if (closed) return
            closed = true
            runCatching { output.close() }
            runCatching { input.close() }
            runCatching { process.destroy() }
            thread(isDaemon = true, name = "lean-local-stop") {
                try {
                    if (!process.waitFor(700, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        process.destroyForcibly()
                        process.waitFor(700, java.util.concurrent.TimeUnit.MILLISECONDS)
                    }
                } catch (_: Throwable) {
                    runCatching { process.destroyForcibly() }
                } finally {
                    runCatching { workDir.deleteRecursively() }
                }
            }
        }
    }

    /** Cheap status check for the UI; never extracts archives or starts a process. */
    fun status(context: Context): RuntimeStatus {
        val binary = runtimeBinary(context)
        val root = File(context.filesDir, "lean")
        val olean = findLeanLibRoot(root)
        val archive = hasOleans(root) || hasBundledArchive(context)
        val mismatch = bundledVersionMismatch(context)
        return when {
            binary == null -> RuntimeStatus(false, null, olean, archive, "liblean.so not packaged")
            !archive -> RuntimeStatus(false, binary, olean, false, "Core/Std .olean files missing")
            mismatch != null -> RuntimeStatus(false, binary, olean, archive, mismatch)
            else -> RuntimeStatus(true, binary, olean, archive, null)
        }
    }

    /** If a bundled manifest exists and names another Lean version, refuse the mismatched pack. */
    private fun bundledVersionMismatch(context: Context): String? = runCatching {
        val text = context.assets.open(MANIFEST_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val version = org.json.JSONObject(text).optString("lean_version", "")
        if (version.isNotBlank() && version != EXPECTED_LEAN_VERSION) {
            "Lean runtime manifest is $version, expected $EXPECTED_LEAN_VERSION"
        } else null
    }.getOrNull()

    /** Start a local Lean LSP session; call off the main thread (extracts oleans once if needed). */
    fun start(
        context: Context,
        extraLeanPath: File? = null,
        sourceLeanPath: File? = null,
        memoryLimitMb: Int? = null,
        maxHeartbeats: Int? = null,
    ): Session? {
        val ctx = context.applicationContext
        val binary = runtimeBinary(ctx) ?: return null
        val root = File(ctx.filesDir, "lean")
        if (findLeanLibRoot(root) == null) extractBundledOleans(ctx, root)
        val oleanRoot = findLeanLibRoot(root) ?: return null
        val workDir = File(root, "work/${UUID.randomUUID()}").apply { mkdirs() }
        val utcFile = ensureUtcZoneInfo(ctx, root)
        val process = try {
            val args = ArrayList<String>()
            args.add(binary.absolutePath)
            if (maxHeartbeats != null) args.add("-DmaxHeartbeats=$maxHeartbeats")
            if (memoryLimitMb != null) {
                args.add("-M")
                args.add(memoryLimitMb.coerceAtLeast(64).toString())
            }
            args.add("--server")
            val pb = ProcessBuilder(args)
                .directory(workDir)
            val leanPaths = ArrayList<String>()
            leanPaths.add(oleanRoot.absolutePath)
            extraLeanPath?.let { if (it.isDirectory) leanPaths.add(it.absolutePath) }
            sourceLeanPath?.let { if (it.isDirectory) leanPaths.add(it.absolutePath) }
            pb.environment()["LEAN_PATH"] = leanPaths.joinToString(File.pathSeparator)
            // Lean's server resolves go-to-definition targets through LEAN_SRC_PATH (separate
            // from the .olean search path).
            sourceLeanPath?.let { if (it.isDirectory) pb.environment()["LEAN_SRC_PATH"] = it.absolutePath }
            pb.environment()["LEAN_HOME"] = root.absolutePath
            pb.environment()["HOME"] = workDir.absolutePath
            pb.environment()["TMPDIR"] = workDir.absolutePath
            // Lean's LSP watchdog resolves the local timezone; Android has no /etc/localtime.
            if (utcFile != null) pb.environment()["TZ"] = ":${utcFile.absolutePath}"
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
        val errorTail = StringBuilder()
        thread(isDaemon = true, name = "lean-local-err") {
            runCatching {
                process.errorStream.bufferedReader().use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        runCatching { android.util.Log.w("LeanLocalRuntime", line.take(1000)) }
                        synchronized(errorTail) {
                            if (errorTail.length > 4096) errorTail.delete(0, errorTail.length - 2048)
                            if (errorTail.isNotEmpty()) errorTail.append('\n')
                            errorTail.append(line.take(512))
                        }
                    }
                }
            }
        }
        thread(isDaemon = true, name = "lean-local-wait") {
            try { process.waitFor() } catch (_: Throwable) {}
        }
        return Session(process, workDir, errorTail)
    }

    /** Extract the tiny UTC TZif asset so Lean's timezone lookup never fails on Android. */
    private fun ensureUtcZoneInfo(context: Context, root: File): File? {
        val out = File(root, "zoneinfo/UTC")
        if (out.isFile && out.length() > 0L) return out
        return runCatching {
            out.parentFile?.mkdirs()
            context.assets.open("lean/UTC").use { input ->
                java.io.FileOutputStream(out).use { output -> input.copyTo(output) }
            }
            out.takeIf { it.isFile && it.length() > 0L }
        }.getOrNull()
    }

    private fun runtimeBinary(context: Context): File? {
        val dir = runCatching { File(context.applicationInfo.nativeLibraryDir) }.getOrNull() ?: return null
        val file = File(dir, BINARY_NAME)
        if (file.isFile && file.length() > 0L) return file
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
            maxRatio = 300.0,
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
}
