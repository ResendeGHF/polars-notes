package com.xnotes.platform

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The optional on-device Whisper Tiny speech model. Weights are fetched from a pinned Hugging Face
 * revision only when the user presses Download, verified byte-for-byte (size + SHA-256), and then
 * run completely offline by [LocalWhisper] with the ONNX Runtime bundled in the APK. Audio from
 * dictation or recordings never leaves the device.
 */
object SpeechModel {
    sealed interface State {
        data object Missing : State
        data class Downloading(val done: Long, val total: Long) : State
        data object Installed : State
        data class Failed(val message: String) : State
    }

    private const val MAX_ATTEMPTS = 4

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var download: Job? = null
    private var cancelledDownload: Job? = null
    @Volatile private var downloading = false

    /** Root of downloaded speech add-ons; excluded from Android backup and settings backups. */
    fun dir(context: Context): File = File(context.filesDir, "addons/speech")
    fun modelDir(context: Context): File = File(dir(context), SpeechModelManifest.ID)

    private fun isInstalledDir(context: Context): Boolean = SpeechModelManifest.isCompleteDir(modelDir(context))

    fun installed(context: Context): Boolean = isInstalledDir(context)

    /** Sync [state] with what is on disk; an in-flight or failed download keeps its own status. */
    fun refresh(context: Context) {
        val current = _state.value
        if (downloading && current is State.Downloading) return
        if (current is State.Failed) return
        _state.value = if (isInstalledDir(context)) State.Installed else State.Missing
    }

    fun startDownload(context: Context) {
        if (download?.isActive == true) return
        val app = context.applicationContext
        if (isInstalledDir(app)) {
            _state.value = State.Installed
            return
        }
        val target = modelDir(app).apply { mkdirs() }
        val total = SpeechModelManifest.downloadBytes
        val missing = SpeechModelManifest.FILES.sumOf { f ->
            val part = File(target, f.name + ".part").length()
            val done = File(target, f.name).let { if (it.length() == f.size) f.size else minOf(part, f.size) }
            (f.size - done).coerceAtLeast(0)
        }
        val free = runCatching { target.freeSpace }.getOrDefault(Long.MAX_VALUE)
        if (missing > 0 && free < missing + 32L * 1024 * 1024) {
            _state.value = State.Failed("not enough storage (needs ${missing / 1_000_000} MB free)")
            return
        }
        downloading = true
        val previous = cancelledDownload
        cancelledDownload = null
        var done = SpeechModelManifest.FILES.sumOf { f ->
            val out = File(target, f.name)
            if (out.length() == f.size) f.size else minOf(File(target, f.name + ".part").length(), f.size)
        }
        _state.value = State.Downloading(done.coerceAtMost(total), total)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            previous?.join()
            try {
                for (f in SpeechModelManifest.FILES) {
                    val out = File(target, f.name)
                    if (out.length() == f.size && shaMatches(out, f.sha256)) continue
                    if (out.length() == f.size) {
                        done -= f.size
                        out.delete()
                    } else {
                        out.delete()
                    }
                    downloadFile(f, File(target, f.name + ".part"), { isActive }) { n ->
                        done += n
                        _state.value = State.Downloading(done.coerceIn(0, total), total)
                    }
                    if (!isActive) return@launch
                    val part = File(target, f.name + ".part")
                    if (part.length() != f.size || !shaMatches(part, f.sha256)) {
                        part.delete()
                        error("${f.name} is corrupt, try again")
                    }
                    part.renameTo(out)
                }
                File(target, SpeechModelManifest.VERSION_FILE).writeText(SpeechModelManifest.VERSION)
                _state.value = State.Installed
            } catch (e: Exception) {
                if (!isActive) {
                    _state.value = if (isInstalledDir(app)) State.Installed else State.Missing
                } else {
                    _state.value = State.Failed(e.message ?: e.javaClass.simpleName)
                }
            } finally {
                if (download === coroutineContext[Job]) {
                    download = null
                    downloading = false
                }
            }
        }
        download = job
        job.start()
    }

    fun cancelDownload(context: Context) {
        cancelledDownload = download
        download?.cancel()
        download = null
        downloading = false
        // Keep .part files so the next attempt resumes instead of restarting.
        _state.value = if (isInstalledDir(context)) State.Installed else State.Missing
    }

    fun delete(context: Context) {
        if (downloading) cancelDownload(context)
        LocalWhisper.release()
        modelDir(context).deleteRecursively()
        _state.value = State.Missing
    }

    private suspend fun downloadFile(
        f: SpeechModelFile,
        part: File,
        active: () -> Boolean,
        onBytes: (Long) -> Unit,
    ) {
        var attempt = 0
        var last: Exception? = null
        while (attempt < MAX_ATTEMPTS) {
            if (!active()) return
            try {
                fetchOnce(f, part, active, onBytes)
                return
            } catch (e: Exception) {
                last = e
                if (e.message?.contains("416") == true) part.delete()
                attempt++
                if (attempt < MAX_ATTEMPTS && active()) delay(1_000L shl attempt)
            }
        }
        throw last ?: IllegalStateException("download failed")
    }

    private fun fetchOnce(
        f: SpeechModelFile,
        part: File,
        active: () -> Boolean,
        onBytes: (Long) -> Unit,
    ) {
        val have = part.length().coerceAtMost(f.size)
        if (have >= f.size) return
        if (!active()) return
        val conn = URL(f.url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20_000
        conn.readTimeout = 30_000
        if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
        try {
            conn.connect()
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                throw IllegalStateException("HTTP $code")
            }
            val append = have > 0 && code == HttpURLConnection.HTTP_PARTIAL
            if (have > 0 && !append) part.delete()
            var written = if (append) have else 0L
            conn.inputStream.use { input ->
                java.io.FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (!active()) return
                        val n = input.read(buf)
                        if (n < 0) break
                        if (written + n > f.size) throw IllegalStateException("file larger than expected")
                        out.write(buf, 0, n)
                        written += n
                        onBytes(n.toLong())
                    }
                }
            }
            if (written != f.size) throw IllegalStateException("download incomplete")
        } finally {
            conn.disconnect()
        }
    }

    private fun shaMatches(file: File, expected: String): Boolean = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
    }.getOrDefault(false)
}
