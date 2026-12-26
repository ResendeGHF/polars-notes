package com.xnotes.python

import java.io.File
import java.util.Base64

/**
 * Maps files imported into a notebook's internal sandbox and mirrors files created by user
 * code back into the note bundle. All names are kept relative to the sandbox root; absolute
 * paths and parent traversal are rejected before anything touches disk.
 */
object SandboxStore {
    const val MAX_SCAN_FILES = 32
    const val MAX_SCAN_BYTES = 8 * 1024 * 1024L
    const val MAX_TOTAL_BYTES = 32 * 1024 * 1024L

    private val safeName = Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]")

    /** A display/document name reduced to a safe basename for importing. */
    fun sanitizeImportName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        var clean = safeName.replace(base, "_")
        clean = clean.trim('.', ' ')
        if (clean.isEmpty() || clean == "." || clean == "..") clean = "imported_file"
        if (clean.length > 120) {
            val ext = clean.substringAfterLast('.', "").takeIf { it.length in 1..12 }?.let { ".$it" } ?: ""
            clean = clean.take(120 - ext.length) + ext
        }
        return clean
    }

    /**
     * Validate a path that is relative to the sandbox root (nested paths are allowed for files
     * created by notebook code). Returns null for absolute paths, traversal or control chars.
     */
    fun safeRelativePath(raw: String): String? {
        if (raw.isBlank()) return null
        if (raw.startsWith("/") || raw.any { it.code < 0x20 }) return null
        if (raw.startsWith("\\") || Regex("^[A-Za-z]:").containsMatchIn(raw)) return null
        val parts = raw.replace('\\', '/').split('/')
        val clean = ArrayList<String>()
        for (part in parts) {
            if (part.isEmpty() || part == ".") continue
            if (part == "..") return null
            val safe = safeName.replace(part, "_").trim()
            if (safe.isEmpty() || safe == "." || safe == "..") return null
            clean.add(safe)
        }
        if (clean.isEmpty()) return null
        return clean.joinToString("/")
    }

    /** Resolve a relative path inside [root], returning null if it would escape. */
    fun resolveInside(root: File, raw: String): File? {
        val rel = safeRelativePath(raw) ?: return null
        val base = root.canonicalFile
        val target = File(base, rel).canonicalFile
        val prefix = base.path + File.separator
        if (target.path != base.path && !target.path.startsWith(prefix)) return null
        return target
    }

    fun writeRelative(root: File, relative: String, bytes: ByteArray): File? {
        val target = resolveInside(root, relative) ?: return null
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        return target
    }

    fun importFile(root: File, rawName: String, bytes: ByteArray, mime: String): SandboxFile? {
        val name = sanitizeImportName(rawName)
        val target = writeRelative(root, name, bytes) ?: return null
        return SandboxFile(
            name = name,
            size = target.length(),
            mime = mime.ifBlank { mimeFor(name) },
            dataBase64 = Base64.getEncoder().encodeToString(bytes),
        )
    }

    fun restoreFiles(root: File, files: List<SandboxFile>): Int {
        var restored = 0
        root.mkdirs()
        for (file in files) {
            val target = resolveInside(root, file.name) ?: continue
            if (target.isFile && target.length() == file.size) {
                restored++
                continue
            }
            val bytes = runCatching { Base64.getDecoder().decode(file.dataBase64) }.getOrNull() ?: continue
            target.parentFile?.mkdirs()
            runCatching {
                target.writeBytes(bytes)
                restored++
            }
        }
        return restored
    }

    data class FileStamp(val size: Long, val modifiedMs: Long)

    data class ScanResult(
        val files: List<SandboxFile>,
        val stamps: Map<String, FileStamp>,
        val changed: Boolean,
    )

    /** Record current on-disk stamps for already bundled files without re-reading content. */
    fun stampsFor(root: File, files: List<SandboxFile>): Map<String, FileStamp> {
        if (!root.exists() || files.isEmpty()) return emptyMap()
        val out = HashMap<String, FileStamp>()
        for (file in files) {
            val target = resolveInside(root, file.name) ?: continue
            if (target.isFile && target.length() == file.size) {
                out[file.name] = FileStamp(target.length(), target.lastModified())
            }
        }
        return out
    }

    /**
     * Metadata-first refresh: only files whose size or mtime changed are read and base64
     * encoded again. This keeps post-cell sandbox refreshes cheap even with several large
     * imported files in the note.
     */
    fun scanIncremental(
        root: File,
        previous: List<SandboxFile>,
        previousStamps: Map<String, FileStamp>,
    ): ScanResult {
        if (!root.exists()) return ScanResult(emptyList(), emptyMap(), previous.isNotEmpty())
        val base = root.canonicalFile
        val prevByName = previous.associateBy { it.name }
        val candidates = ArrayList<Pair<String, File>>()
        val queue = ArrayDeque<File>()
        queue.add(base)
        var totalBytes = 0L
        while (queue.isNotEmpty() && candidates.size < MAX_SCAN_FILES) {
            val dir = queue.removeFirst()
            val children = dir.listFiles()?.sortedBy { it.name } ?: continue
            for (child in children) {
                if (candidates.size >= MAX_SCAN_FILES) break
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    queue.add(child)
                    continue
                }
                if (!child.isFile) continue
                val rel = child.relativeTo(base).path.replace(File.separatorChar, '/')
                if (safeRelativePath(rel) == null) continue
                val size = child.length()
                if (size > MAX_SCAN_BYTES) continue
                if (totalBytes + size > MAX_TOTAL_BYTES) continue
                totalBytes += size
                candidates.add(rel to child)
            }
        }
        candidates.sortBy { it.first }
        val out = ArrayList<SandboxFile>(candidates.size)
        val stamps = HashMap<String, FileStamp>(candidates.size)
        var changed = candidates.size != previous.size
        for ((rel, file) in candidates) {
            val stamp = FileStamp(file.length(), file.lastModified())
            stamps[rel] = stamp
            val prev = prevByName[rel]
            val oldStamp = previousStamps[rel]
            if (prev != null && oldStamp == stamp && prev.size == stamp.size) {
                out.add(prev)
                continue
            }
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: continue
            val encoded = Base64.getEncoder().encodeToString(bytes)
            val candidate = SandboxFile(rel, bytes.size.toLong(), mimeFor(rel), encoded)
            if (prev != candidate) changed = true
            out.add(candidate)
        }
        if (out.size != candidates.size) changed = true
        if (!changed) return ScanResult(previous, stamps, false)
        return ScanResult(out, stamps, true)
    }

    /**
     * Read the sandbox back so files written by notebook code (like `df.write_csv("out.csv")`)
     * become part of the note package as well.
     */
    fun scan(root: File): List<SandboxFile> = scanIncremental(root, emptyList(), emptyMap()).files

    fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "csv" -> "text/csv"
        "txt", "py", "md" -> "text/plain"
        "json", "ndjson" -> "application/json"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "gif" -> "image/gif"
        else -> "application/octet-stream"
    }
}
