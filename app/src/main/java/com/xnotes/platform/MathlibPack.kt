package com.xnotes.platform

import android.content.Context
import com.xnotes.format.BoundedZip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.UUID
import java.util.zip.ZipInputStream

/** One compressed Mathlib pack chunk hosted as a release asset. */
data class MathlibChunk(val name: String, val bytes: Long, val sha256: String)

/** Optional source archive (needed for go-to-definition into Mathlib). */
data class MathlibSourceAsset(val name: String, val bytes: Long, val sha256: String)

/** Small already-bundled metadata used for installation without parsing the full module manifest. */
data class MathlibMeta(
    val packId: String,
    val leanVersion: String,
    val leanGithash: String,
    val mathlibTag: String,
    val mathlibCommit: String,
    val baseUrl: String,
    val totalCompressedBytes: Long,
    val totalExtractedBytes: Long,
    val chunks: List<MathlibChunk>,
    val sources: MathlibSourceAsset? = null,
)

data class MathlibModule(
    val name: String,
    val deps: List<String>,
    val bytes: Long,
    val chunk: Int,
    val offset: Long,
    val length: Long,
    /** Prefix inside the unpacked `.ltar`, e.g. `.lake/build/lib/lean` or `.lake/packages/aesop/.lake/build/lib/lean`. */
    val root: String,
    /** Files relative to [root] that are kept after extraction. */
    val files: List<String>,
)

data class MathlibManifest(
    val meta: MathlibMeta,
    val modules: Map<String, MathlibModule>,
    val alias: Map<String, String> = emptyMap(),
)

/** Result of resolving transitive imports that live in the Mathlib pack. */
data class MathlibClosure(
    val modules: Set<String>,
    val bytes: Long,
    val roots: List<String>,
)

enum class MathlibInstallPhase { NOT_INSTALLED, DOWNLOADING, VERIFYING, INSTALLED, FAILED }

data class MathlibInstallState(
    val phase: MathlibInstallPhase = MathlibInstallPhase.NOT_INSTALLED,
    val packId: String = "",
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val chunkIndex: Int = 0,
    val chunkCount: Int = 0,
    val message: String? = null,
)

enum class MathlibSourcePhase { NOT_INSTALLED, DOWNLOADING, VERIFYING, EXTRACTING, INSTALLED, FAILED }

data class MathlibSourceState(
    val phase: MathlibSourcePhase = MathlibSourcePhase.NOT_INSTALLED,
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val message: String? = null,
)

/**
 * Optional Mathlib pack storage and lazy materialization.
 *
 * The pack keeps Mathlib's compressed `.ltar` files in a few chunks, so an unused or even an
 * installed-but-unimported pack costs no memory beyond a marker check. Only the transitive
 * imports of the current file are unpacked into `lib/lean`; `.c`, trace and hash files are
 * discarded during extraction (`.ir`/`.ir.sig` are retained because Lean 4.37 initializers need
 * them).
 */
object MathlibPack {
    const val META_ASSET = "lean/mathlib-meta.json"
    const val MANIFEST_ASSET = "lean/mathlib-manifest.json"
    private const val PREFS = "lean_mathlib_pack"
    private const val PREF_BASE_URL = "base_url"
    private const val NATIVE_EXTRACTOR = "libleantar.so"
    private const val INSTALL_MARKER = "installed.json"
    private const val HTTP_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5
    private const val EXTRACT_BATCH = 24
    private const val COPY_BUFFER = 128 * 1024

    @Volatile private var cachedMeta: MathlibMeta? = null
    @Volatile private var cachedManifest: MathlibManifest? = null
    @Volatile private var cachedManifestPackId: String? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()
    private var installJob: Job? = null
    private var sourceJob: Job? = null
    private val _installState = MutableStateFlow(MathlibInstallState())
    val installState: StateFlow<MathlibInstallState> = _installState.asStateFlow()
    private val _sourceState = MutableStateFlow(MathlibSourceState())
    val sourceState: StateFlow<MathlibSourceState> = _sourceState.asStateFlow()

    // ------------------------------------------------------------------ JSON parsing (pure/testable)

    fun parseMeta(text: String): MathlibMeta {
        val o = JSONObject(text)
        val chunks = ArrayList<MathlibChunk>()
        val arr = o.optJSONArray("chunks") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val name = c.optString("name", "")
            if (name.isBlank()) continue
            chunks.add(MathlibChunk(name, c.optLong("bytes", 0L), c.optString("sha256", "").lowercase()))
        }
        return MathlibMeta(
            packId = o.optString("pack_id", ""),
            leanVersion = o.optString("lean_version", ""),
            leanGithash = o.optString("lean_githash", ""),
            mathlibTag = o.optString("mathlib_tag", ""),
            mathlibCommit = o.optString("mathlib_commit", ""),
            baseUrl = o.optString("base_url", "").let { if (it.endsWith("/")) it else "$it/" },
            totalCompressedBytes = o.optLong("total_compressed_bytes", 0L),
            totalExtractedBytes = o.optLong("total_extracted_bytes", 0L),
            chunks = chunks,
            sources = parseSourceAsset(o.optJSONObject("sources")),
        )
    }

    private fun parseSourceAsset(o: JSONObject?): MathlibSourceAsset? {
        if (o == null) return null
        val name = o.optString("name", "")
        val bytes = o.optLong("bytes", 0L)
        val sha = o.optString("sha256", "").lowercase()
        if (name.isBlank() || bytes <= 0L || sha.isBlank()) return null
        if (name.contains('/') || name.contains("..")) return null
        return MathlibSourceAsset(name, bytes, sha)
    }

    fun parseManifest(text: String): MathlibManifest {
        val o = JSONObject(text)
        val chunks = ArrayList<MathlibChunk>()
        val chunkArr = o.optJSONArray("chunks") ?: JSONArray()
        for (i in 0 until chunkArr.length()) {
            val c = chunkArr.optJSONObject(i) ?: continue
            chunks.add(
                MathlibChunk(
                    c.optString("name", ""),
                    c.optLong("bytes", 0L),
                    c.optString("sha256", "").lowercase(),
                ),
            )
        }
        val meta = MathlibMeta(
            packId = o.optString("pack_id", ""),
            leanVersion = o.optString("lean_version", ""),
            leanGithash = o.optString("lean_githash", ""),
            mathlibTag = o.optString("mathlib_tag", ""),
            mathlibCommit = o.optString("mathlib_commit", ""),
            baseUrl = o.optString("base_url", "").let { if (it.endsWith("/")) it else "$it/" },
            totalCompressedBytes = o.optLong("total_compressed_bytes", 0L),
            totalExtractedBytes = o.optLong("total_extracted_bytes", 0L),
            chunks = chunks,
            sources = parseSourceAsset(o.optJSONObject("sources")),
        )
        val modulesObj = o.optJSONObject("modules") ?: JSONObject()
        val modules = HashMap<String, MathlibModule>(modulesObj.length())
        val keys = modulesObj.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val m = modulesObj.optJSONObject(name) ?: continue
            val deps = mutableListOf<String>()
            m.optJSONArray("deps")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val dep = arr.optString(i, "")
                    if (dep.isNotBlank()) deps.add(dep)
                }
            }
            val files = mutableListOf<String>()
            m.optJSONArray("files")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val path = arr.optString(i, "")
                    if (isSafeRelativePath(path)) files.add(path)
                }
            }
            val root = m.optString("root", "")
            if (!isSafeRelativePath(root.trimEnd('/'))) continue
            modules[name] = MathlibModule(
                name = name,
                deps = deps,
                bytes = m.optLong("bytes", 0L),
                chunk = m.optInt("chunk", -1),
                offset = m.optLong("offset", -1L),
                length = m.optLong("length", -1L),
                root = root.trimEnd('/'),
                files = files,
            )
        }
        return MathlibManifest(meta, modules)
    }

    private fun isSafeRelativePath(path: String): Boolean {
        if (path.isBlank() || path.startsWith("/") || path.contains('\\') || path.contains('\u0000')) return false
        if (path.length >= 2 && path[1] == ':' && path[0].isLetter()) return false
        return path.split('/').none { it.isEmpty() || it == "." || it == ".." }
    }

    /** Transitive closure of [imports] within the installed pack. Order-independent and linear in graph size. */
    fun closure(manifest: MathlibManifest, imports: List<String>): MathlibClosure {
        val seen = HashSet<String>()
        val queue = ArrayDeque<String>()
        val roots = LinkedHashSet<String>()
        for (imp in imports) {
            if (!imp.startsWith("Mathlib") && !manifest.modules.containsKey(imp)) continue
            roots.add(imp)
            queue.addLast(imp)
        }
        var bytes = 0L
        while (queue.isNotEmpty()) {
            val name = queue.removeFirst()
            if (!seen.add(name)) continue
            val module = manifest.modules[name] ?: continue
            bytes += module.bytes
            for (dep in module.deps) {
                if (!seen.contains(dep)) queue.addLast(dep)
            }
        }
        return MathlibClosure(seen.filter { manifest.modules.containsKey(it) }.toSet(), bytes, roots.toList())
    }

    // ------------------------------------------------------------------ Android asset/context helpers

    fun meta(context: Context): MathlibMeta {
        cachedMeta?.let { return it }
        val text = context.applicationContext.assets.open(META_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseMeta(text).also { cachedMeta = it }
    }

    fun manifest(context: Context): MathlibManifest {
        val meta = meta(context)
        if (cachedManifest != null && cachedManifestPackId == meta.packId) return cachedManifest!!
        val text = context.applicationContext.assets.open(MANIFEST_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseManifest(text).also {
            cachedManifest = it
            cachedManifestPackId = meta.packId
        }
    }

    fun packRoot(context: Context): File = File(context.applicationContext.filesDir, "lean/mathlib")

    fun installedDir(context: Context, meta: MathlibMeta = meta(context)): File = File(packRoot(context), meta.packId)

    private fun marker(context: Context, meta: MathlibMeta = meta(context)): File = File(installedDir(context, meta), INSTALL_MARKER)

    fun isInstalled(context: Context): Boolean = runCatching { marker(context).isFile }.getOrDefault(false)

    fun installedChunk(context: Context, chunk: MathlibChunk, meta: MathlibMeta = meta(context)): File =
        File(File(installedDir(context, meta), "chunks"), chunk.name)

    fun materializedLibRoot(context: Context, meta: MathlibMeta = meta(context)): File =
        File(installedDir(context, meta), "lib/lean")

    fun sourceDir(context: Context, meta: MathlibMeta = meta(context)): File =
        File(installedDir(context, meta), "sources")

    fun sourceRoot(context: Context, meta: MathlibMeta = meta(context)): File =
        File(sourceDir(context, meta), "root")

    private fun sourceMarker(context: Context, meta: MathlibMeta = meta(context)): File =
        File(sourceDir(context, meta), "installed.json")

    fun areSourcesInstalled(context: Context): Boolean = runCatching { sourceMarker(context).isFile }.getOrDefault(false)

    fun baseUrl(context: Context): String {
        val override = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(PREF_BASE_URL, null)?.trim().orEmpty()
        return (if (override.isNotEmpty()) override else meta(context).baseUrl).let { if (it.endsWith("/")) it else "$it/" }
    }

    /** Test/debug hook: use a local mirror; null/blank restores the manifest's GitHub release URL. */
    fun setBaseUrlOverride(context: Context, url: String?) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .apply {
                if (url.isNullOrBlank()) remove(PREF_BASE_URL) else putString(PREF_BASE_URL, url.trim())
            }.apply()
    }

    fun refresh(context: Context) {
        val meta = runCatching { meta(context) }.getOrNull() ?: return
        val srcPhase = _sourceState.value.phase
        val srcBusy = srcPhase == MathlibSourcePhase.DOWNLOADING || srcPhase == MathlibSourcePhase.VERIFYING || srcPhase == MathlibSourcePhase.EXTRACTING
        val srcReady = areSourcesInstalled(context)
        if (srcReady && !srcBusy) {
            _sourceState.value = MathlibSourceState(phase = MathlibSourcePhase.INSTALLED, bytesTotal = meta.sources?.bytes ?: 0L, bytesDone = meta.sources?.bytes ?: 0L)
        } else if ((srcPhase == MathlibSourcePhase.NOT_INSTALLED || srcPhase == MathlibSourcePhase.INSTALLED) && !srcReady && !srcBusy) {
            _sourceState.value = MathlibSourceState(phase = MathlibSourcePhase.NOT_INSTALLED, bytesTotal = meta.sources?.bytes ?: 0L)
        }
        if (isInstalled(context) && _installState.value.phase != MathlibInstallPhase.DOWNLOADING) {
            _installState.value = MathlibInstallState(
                phase = MathlibInstallPhase.INSTALLED,
                packId = meta.packId,
                bytesDone = meta.totalCompressedBytes,
                bytesTotal = meta.totalCompressedBytes,
                chunkCount = meta.chunks.size,
            )
        } else if (_installState.value.phase == MathlibInstallPhase.NOT_INSTALLED) {
            _installState.value = MathlibInstallState(
                phase = MathlibInstallPhase.NOT_INSTALLED,
                packId = meta.packId,
                bytesTotal = meta.totalCompressedBytes,
                chunkCount = meta.chunks.size,
            )
        }
    }

    // ------------------------------------------------------------------ download/install

    fun startInstall(context: Context) {
        val app = context.applicationContext
        synchronized(stateLock) {
            if (installJob?.isActive == true) return
            val meta = runCatching { meta(app) }.getOrNull()
            if (meta == null) {
                _installState.value = MathlibInstallState(MathlibInstallPhase.FAILED, message = "Mathlib pack metadata is unavailable")
                return
            }
            _installState.value = MathlibInstallState(
                phase = MathlibInstallPhase.DOWNLOADING,
                packId = meta.packId,
                bytesTotal = meta.totalCompressedBytes,
                chunkIndex = 0,
                chunkCount = meta.chunks.size,
            )
            installJob = scope.launch { runInstall(app, meta) }
        }
    }

    private suspend fun runInstall(context: Context, meta: MathlibMeta) {
        val root = packRoot(context)
        val staging = File(root, meta.packId + ".staging")
        val chunksDir = File(staging, "chunks").apply { mkdirs() }
        val partsDir = File(staging, "parts").apply { mkdirs() }
        try {
            var doneBytes = 0L
            for ((index, chunk) in meta.chunks.withIndex()) {
                if (chunk.bytes <= 0 || chunk.name.contains('/') || chunk.name.contains("..")) {
                    throw IOException("Invalid chunk metadata")
                }
                val target = File(chunksDir, chunk.name)
                val already = target.isFile && target.length() == chunk.bytes && sha256(target) == chunk.sha256
                if (!already) {
                    val part = File(partsDir, chunk.name + ".part")
                    val baseDone = doneBytes
                    downloadChunk(
                        url = baseUrl(context) + chunk.name,
                        part = part,
                        expectedBytes = chunk.bytes,
                        expectedSha = chunk.sha256,
                        onProgress = { written ->
                            _installState.value = _installState.value.copy(
                                phase = MathlibInstallPhase.DOWNLOADING,
                                bytesDone = baseDone + written,
                                chunkIndex = index,
                            )
                        },
                    )
                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) {
                        part.copyTo(target, overwrite = true)
                        part.delete()
                    }
                }
                doneBytes += chunk.bytes
                _installState.value = _installState.value.copy(bytesDone = doneBytes, chunkIndex = index + 1)
            }
            _installState.value = _installState.value.copy(phase = MathlibInstallPhase.VERIFYING)
            // A quick final check catches truncated files from an interrupted previous installation.
            for (chunk in meta.chunks) {
                val file = File(chunksDir, chunk.name)
                if (!file.isFile || file.length() != chunk.bytes) throw IOException("Chunk ${chunk.name} is missing or the wrong size")
            }
            JSONObject()
                .put("pack_id", meta.packId)
                .put("compressed_bytes", meta.totalCompressedBytes)
                .put("extracted_bytes", meta.totalExtractedBytes)
                .toString()
                .let { File(staging, INSTALL_MARKER).writeText(it) }
            val target = installedDir(context, meta)
            if (target.exists()) target.deleteRecursively()
            // Drop any stale active materialization from an older pack revision before switching.
            if (!staging.renameTo(target)) {
                staging.copyRecursively(target, overwrite = true)
                staging.deleteRecursively()
            }
            // Older pack directories are dead weight once the new one is marked installed.
            root.listFiles()?.forEach { child ->
                if (child.name != meta.packId && child.isDirectory && !child.name.endsWith(".staging")) child.deleteRecursively()
            }
            _installState.value = MathlibInstallState(
                phase = MathlibInstallPhase.INSTALLED,
                packId = meta.packId,
                bytesDone = meta.totalCompressedBytes,
                bytesTotal = meta.totalCompressedBytes,
                chunkIndex = meta.chunks.size,
                chunkCount = meta.chunks.size,
            )
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            _installState.value = _installState.value.copy(
                phase = MathlibInstallPhase.FAILED,
                message = t.message ?: t.javaClass.simpleName,
            )
        }
    }

    fun remove(context: Context) {
        val app = context.applicationContext
        synchronized(stateLock) {
            installJob?.cancel()
            installJob = null
            sourceJob?.cancel()
            sourceJob = null
            scope.launch {
                runCatching { packRoot(app).deleteRecursively() }
                _sourceState.value = MathlibSourceState()
                val meta = runCatching { meta(app) }.getOrNull()
                _installState.value = MathlibInstallState(
                    phase = MathlibInstallPhase.NOT_INSTALLED,
                    packId = meta?.packId.orEmpty(),
                    bytesTotal = meta?.totalCompressedBytes ?: 0L,
                    chunkCount = meta?.chunks?.size ?: 0,
                )
            }
        }
    }

    // ------------------------------------------------------------------ optional Mathlib sources

    fun startSourceInstall(context: Context) {
        val app = context.applicationContext
        synchronized(stateLock) {
            if (sourceJob?.isActive == true) return
            val meta = runCatching { meta(app) }.getOrNull()
            val asset = meta?.sources
            if (meta == null || asset == null) {
                _sourceState.value = MathlibSourceState(MathlibSourcePhase.FAILED, message = "Mathlib source archive metadata is unavailable")
                return
            }
            if (!isInstalled(context)) {
                _sourceState.value = MathlibSourceState(MathlibSourcePhase.FAILED, message = "Install the Mathlib pack first")
                return
            }
            _sourceState.value = MathlibSourceState(MathlibSourcePhase.DOWNLOADING, bytesTotal = asset.bytes)
            sourceJob = scope.launch { runSourceInstall(app, meta, asset) }
        }
    }

    private suspend fun runSourceInstall(context: Context, meta: MathlibMeta, asset: MathlibSourceAsset) {
        val dir = sourceDir(context, meta)
        val parts = File(dir, "parts").apply { mkdirs() }
        val work = File(dir, "extract-${UUID.randomUUID()}").apply { mkdirs() }
        val archive = File(parts, asset.name)
        try {
            val part = File(parts, asset.name + ".part")
            downloadChunk(
                url = baseUrl(context) + asset.name,
                part = part,
                expectedBytes = asset.bytes,
                expectedSha = asset.sha256,
                onProgress = { written ->
                    _sourceState.value = _sourceState.value.copy(phase = MathlibSourcePhase.DOWNLOADING, bytesDone = written)
                },
            )
            if (archive.exists()) archive.delete()
            if (!part.renameTo(archive)) {
                part.copyTo(archive, overwrite = true)
                part.delete()
            }
            _sourceState.value = MathlibSourceState(MathlibSourcePhase.VERIFYING, bytesTotal = asset.bytes, bytesDone = asset.bytes)
            _sourceState.value = MathlibSourceState(MathlibSourcePhase.EXTRACTING, bytesTotal = asset.bytes, bytesDone = asset.bytes)
            val limits = BoundedZip.Limits(maxEntries = 20_000, maxEntryBytes = 8L shl 20, maxTotalBytes = 512L shl 20, maxRatio = 300.0)
            val bounded = BoundedZip.Reader(limits)
            BufferedInputStream(archive.inputStream(), 128 * 1024).use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = bounded.nextEntry(zis)
                    while (entry != null) {
                        val rel = sourceSafeEntry(entry.name) ?: throw IOException("Unsafe path in source archive")
                        if (!entry.isDirectory) {
                            val out = File(work, rel)
                            if (!out.canonicalPath.startsWith(work.canonicalPath + File.separator)) throw IOException("Unsafe source path")
                            out.parentFile?.mkdirs()
                            FileOutputStream(out).use { bounded.copyTo(zis, it) }
                        }
                        bounded.drain(zis)
                        zis.closeEntry()
                        entry = bounded.nextEntry(zis)
                    }
                }
            }
            if (!File(work, "Mathlib").isDirectory) throw IOException("Source archive has no Mathlib directory")
            val root = sourceRoot(context, meta)
            if (root.exists()) root.deleteRecursively()
            if (!work.renameTo(root)) {
                work.copyRecursively(root, overwrite = true)
                work.deleteRecursively()
            }
            sourceMarker(context, meta).writeText(JSONObject().put("installed", true).toString())
            runCatching { archive.delete() }
            runCatching { parts.deleteRecursively() }
            _sourceState.value = MathlibSourceState(MathlibSourcePhase.INSTALLED, bytesTotal = asset.bytes, bytesDone = asset.bytes)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            _sourceState.value = MathlibSourceState(MathlibSourcePhase.FAILED, bytesTotal = asset.bytes, message = t.message ?: t.javaClass.simpleName)
        } finally {
            runCatching { work.deleteRecursively() }
        }
    }

    private fun sourceSafeEntry(raw: String): String? {
        if (raw.isBlank() || raw.length > 512) return null
        if (raw.startsWith("/") || raw.contains('\\') || raw.contains('\u0000')) return null
        if (raw.length >= 2 && raw[1] == ':' && raw[0].isLetter()) return null
        val parts = raw.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
        return parts.joinToString("/")
    }

    fun removeSources(context: Context) {
        val app = context.applicationContext
        synchronized(stateLock) {
            sourceJob?.cancel()
            sourceJob = null
            scope.launch {
                runCatching { sourceDir(app).deleteRecursively() }
                _sourceState.value = MathlibSourceState(bytesTotal = runCatching { meta(app).sources?.bytes }.getOrNull() ?: 0L)
            }
        }
    }

    data class DownloadProgress(val chunkIndex: Int = 0, val bytesDone: Long = 0L)

    /** Download one chunk with HTTP Range resume and verify size + SHA-256 before returning. */
    private fun downloadChunk(
        url: String,
        part: File,
        expectedBytes: Long,
        expectedSha: String,
        onProgress: (Long) -> Unit,
    ) {
        part.parentFile?.mkdirs()
        if (part.length() > expectedBytes) part.delete()
        var existing = if (part.isFile) part.length() else 0L
        if (existing == expectedBytes && sha256(part) == expectedSha) {
            onProgress(existing)
            return
        }
        if (existing == expectedBytes) {
            part.delete()
            existing = 0L
        }
        val lastError = downloadAttempt(url, part, existing, expectedBytes, onProgress)
        if (lastError != null) throw IOException(lastError)
        if (part.length() != expectedBytes) {
            val actualLength = part.length()
            part.delete()
            throw IOException("Downloaded size mismatch ($actualLength of $expectedBytes bytes)")
        }
        val actual = sha256(part)
        if (!actual.equals(expectedSha, ignoreCase = true)) {
            part.delete()
            throw IOException("SHA-256 verification failed")
        }
    }

    /** Returns an error message, or null when the body was received completely. */
    private fun downloadAttempt(
        url: String,
        part: File,
        existing: Long,
        expectedBytes: Long,
        onProgress: (Long) -> Unit,
    ): String? {
        var current = URL(url)
        var redirects = 0
        var conn: HttpURLConnection? = null
        try {
            while (true) {
                val c = current.openConnection() as HttpURLConnection
                c.connectTimeout = HTTP_TIMEOUT_MS
                c.readTimeout = HTTP_TIMEOUT_MS
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "PolarsNotes/1.0 MathlibPack")
                c.setRequestProperty("Accept", "application/octet-stream")
                c.setRequestProperty("Accept-Encoding", "identity")
                if (existing > 0L) c.setRequestProperty("Range", "bytes=$existing-")
                conn = c
                val code = c.responseCode
                if (code in 301..308) {
                    val location = c.getHeaderField("Location") ?: return "HTTP redirect without Location"
                    c.disconnect()
                    conn = null
                    if (++redirects > MAX_REDIRECTS) return "Too many redirects"
                    current = URL(current, location)
                    val protocol = current.protocol.lowercase()
                    val host = current.host.lowercase()
                    if (protocol != "https" && !(protocol == "http" && (host == "127.0.0.1" || host == "localhost"))) {
                        return "Refused insecure download URL"
                    }
                    continue
                }
                if (code == 416) {
                    // The server thinks our part already spans the requested range; checksum decides.
                    return null
                }
                if (code != 200 && code != 206) return "HTTP $code while downloading chunk"
                val append = code == 206 && existing > 0L
                var written = if (append) existing else 0L
                FileOutputStream(part, append).use { out ->
                    BufferedInputStream(c.inputStream, COPY_BUFFER).use { input ->
                        val buf = ByteArray(COPY_BUFFER)
                        var lastReport = written
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            written += n
                            if (written - lastReport >= 256 * 1024) {
                                onProgress(written)
                                lastReport = written
                            }
                        }
                    }
                }
                onProgress(written)
                return if (written == expectedBytes) null else "Download interrupted at $written of $expectedBytes bytes"
            }
        } catch (e: IOException) {
            return e.message ?: e.javaClass.simpleName
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    // ------------------------------------------------------------------ lazy materialization

    private data class OpenedChunk(val access: java.io.RandomAccessFile)

    /**
     * Ensure every module in [modules] (typically a closure from [closure]) is unpacked under
     * `lib/lean`. Safe to call from a background thread; only missing modules are extracted.
     */
    fun materialize(context: Context, modules: Set<String>, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }) {
        if (modules.isEmpty()) return
        val manifest = manifest(context)
        val libRoot = materializedLibRoot(context)
        val missing = modules.filter { name ->
            val m = manifest.modules[name] ?: return@filter false
            m.files.any { !File(libRoot, it).isFile }
        }.sorted()
        if (missing.isEmpty()) return
        if (!isInstalled(context)) throw IOException("Mathlib pack is not installed")
        val meta = manifest.meta
        val chunks = meta.chunks
        val native = File(context.applicationContext.applicationInfo.nativeLibraryDir, NATIVE_EXTRACTOR)
        if (!native.isFile) throw IOException("Mathlib extractor is unavailable ($NATIVE_EXTRACTOR)")

        val chunkGroups = missing.groupBy { name -> manifest.modules[name]?.chunk ?: -1 }
        var done = 0
        for ((chunkIndex, names) in chunkGroups) {
            if (chunkIndex < 0 || chunkIndex >= chunks.size) throw IOException("Invalid chunk index in Mathlib manifest")
            val chunk = installedChunk(context, chunks[chunkIndex], meta)
            if (!chunk.isFile || chunk.length() != chunks[chunkIndex].bytes) {
                throw IOException("Mathlib chunk ${chunks[chunkIndex].name} is missing; reinstall the pack")
            }
            java.io.RandomAccessFile(chunk, "r").use { raf ->
                for (batch in names.chunked(EXTRACT_BATCH)) {
                    extractBatch(context, manifest, raf, batch, native, libRoot)
                    done += batch.size
                    onProgress(done, missing.size)
                }
            }
        }
    }

    private fun extractBatch(
        context: Context,
        manifest: MathlibManifest,
        raf: java.io.RandomAccessFile,
        names: List<String>,
        native: File,
        libRoot: File,
    ) {
        val temp = File(packRoot(context), "tmp/${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val records = JSONArray()
            val bases = HashMap<String, File>()
            for ((i, name) in names.withIndex()) {
                val m = manifest.modules[name] ?: throw IOException("Unknown Mathlib module $name")
                if (m.offset < 0 || m.length <= 0 || m.offset + m.length > raf.length()) {
                    throw IOException("Invalid Mathlib slice for $name")
                }
                val ltar = File(temp, "m$i.ltar")
                raf.seek(m.offset)
                FileOutputStream(ltar).use { out ->
                    val buf = ByteArray(COPY_BUFFER)
                    var remaining = m.length
                    while (remaining > 0L) {
                        val n = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        remaining -= n
                    }
                }
                if (ltar.length() != m.length) throw IOException("Short Mathlib slice for $name")
                val base = File(temp, "b$i").apply { mkdirs() }
                bases[name] = base
                records.put(JSONObject().put("file", ltar.absolutePath).put("base", base.absolutePath))
            }
            val proc = ProcessBuilder(native.absolutePath, "-x", "--jobs", "2", "-j", "-")
                .directory(temp)
                .redirectErrorStream(true)
                .start()
            proc.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(records.toString()) }
            val output = proc.inputStream.bufferedReader().use { it.readText() }
            val exit = proc.waitFor()
            if (exit != 0) throw IOException("Mathlib extractor failed ($exit): ${output.takeLast(500)}")
            for (name in names) {
                val m = manifest.modules[name] ?: continue
                val base = bases[name] ?: throw IOException("Missing extraction base for $name")
                for (rel in m.files) {
                    val src = File(File(base, m.root), rel)
                    if (!src.isFile) throw IOException("Mathlib extraction did not produce $rel for $name")
                    val dst = File(libRoot, rel)
                    dst.parentFile?.mkdirs()
                    if (dst.exists()) dst.delete()
                    if (!src.renameTo(dst)) {
                        src.copyTo(dst, overwrite = true)
                        src.delete()
                    }
                }
            }
        } finally {
            runCatching { temp.deleteRecursively() }
        }
    }

    // ------------------------------------------------------------------ checksums

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(COPY_BUFFER)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
