package com.xnotes.platform

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.xnotes.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/** A newer Polars release advertised by the repository's GitHub Releases feed. */
data class AvailableUpdate(
    val version: String,
    val tag: String,
    val name: String,
    val notes: String,
    val apkUrl: String?,
    val pageUrl: String,
    val size: Long,
    val versionCode: Long? = null,
    val sha256: String? = null,
) {
    /** User-facing version label, including the build code when the release advertises one. */
    val displayVersion: String
        get() = versionCode?.let { "$version ($it)" } ?: version
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Downloading(val release: AvailableUpdate, val progress: Float) : UpdateState
    data class Ready(val release: AvailableUpdate, val apk: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Checks GitHub Releases for a newer Polars build, downloads its APK into the app cache, and asks
 * the user to install it. Automatic checks run at most once per process and only when enabled in
 * Preferences; the About screen can also run a manual check.
 */
object UpdateManager {
    private const val RELEASES_API = "https://api.github.com/repos/ResendeGHF/polars-notes/releases/latest"
    private const val UPDATES_DIR = "updates"
    private const val MAX_DOWNLOAD_BYTES = 300L * 1024L * 1024L
    private val TRUSTED_UPDATE_HOSTS = setOf(
        "api.github.com", "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com",
    )
    private val SHA256_LINE = Regex("""(?i)sha[-_ ]?256[^0-9a-f]{0,12}([0-9a-f]{64})""")

    /** Explicit build marker written by the release workflow into the release body. */
    private val VERSION_CODE_LINE = Regex("""(?im)^[ \t]*Version[ \t]+code[ \t]*:[ \t]*(\d+)[ \t]*\r?$""")

    /** Fallback for release titles written as `Polars 1.0.02 (108)` or `... (build 108)`. */
    private val VERSION_CODE_TITLE = Regex("""(?i)^[ \t]*Polars[ \t]+\S+[ \t]+\((?:build[ \t]+)?(\d+)\)[ \t]*$""")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = AtomicBoolean(false)
    private val autoChecked = AtomicBoolean(false)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _prompt = MutableStateFlow<AvailableUpdate?>(null)
    val prompt: StateFlow<AvailableUpdate?> = _prompt.asStateFlow()

    @Volatile
    private var pendingInstall: File? = null

    /** Run the launch-time update check if automatic updates are enabled, once per process. */
    fun maybeAutoCheck(context: Context) {
        if (autoChecked.compareAndSet(false, true)) checkForUpdates(context, manual = false)
    }

    /** Check the latest GitHub release. [manual] checks always ask when an update is downloaded. */
    fun checkForUpdates(context: Context, manual: Boolean = false) {
        val app = context.applicationContext
        if (!busy.compareAndSet(false, true)) return
        _state.value = UpdateState.Checking
        scope.launch {
            try {
                val current = currentVersion(app)
                val currentCode = currentVersionCode(app)
                val release = fetchLatestRelease(app)
                if (release == null || !isNewerVersion(release.version, current, release.versionCode, currentCode)) {
                    _state.value = UpdateState.UpToDate(current)
                    return@launch
                }
                val apkUrl = release.apkUrl ?: throw IOException(app.getString(R.string.update_no_apk))
                val dir = File(app.cacheDir, UPDATES_DIR).apply { mkdirs() }
                val safeVersion = release.version.replace(Regex("[^0-9A-Za-z._-]"), "_") +
                    (release.versionCode?.let { "-$it" } ?: "")
                val target = File(dir, "Polars-$safeVersion.apk")
                val reusable = target.isFile && target.length() > 0L &&
                    (release.size <= 0L || target.length() == release.size)
                if (!reusable) {
                    target.delete()
                    downloadApk(app, apkUrl, release, target)
                }
                release.sha256?.let { expected ->
                    if (!verifySha256(target, expected)) {
                        target.delete()
                        throw IOException("The update failed its SHA-256 verification.")
                    }
                }
                validateApk(app, target, release.versionCode)
                _state.value = UpdateState.Ready(release, target)
                _prompt.value = release
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                val reason = failure.message?.takeIf { it.isNotBlank() }
                    ?: app.getString(R.string.update_failed)
                _state.value = UpdateState.Failed(reason)
            } finally {
                busy.set(false)
            }
        }
    }

    /** Dismiss the install prompt for now; the downloaded update stays ready on the About screen. */
    fun dismissPrompt() {
        _prompt.value = null
    }

    /** Launch Android's package installer for the downloaded update, asking for install permission first. */
    fun install(context: Context, file: File? = null) {
        val app = context.applicationContext
        val apk = file ?: (state.value as? UpdateState.Ready)?.apk ?: return
        if (!apk.isFile) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
            pendingInstall = apk
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${app.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { app.startActivity(intent) }.onFailure { pendingInstall = null }
            return
        }
        startInstaller(app, apk)
    }

    /** Resume an install that was waiting for the user to allow installing unknown apps. */
    fun resumePendingInstall(context: Context) {
        val apk = pendingInstall ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) return
        pendingInstall = null
        runCatching { startInstaller(context.applicationContext, apk) }
    }

    private fun startInstaller(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newRawUri("Polars update", uri)
        }
        context.startActivity(intent)
    }

    private fun currentVersion(context: Context): String =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "0.0.0" }

    private fun currentVersionCode(context: Context): Long =
        runCatching {
            PackageInfoCompat.getLongVersionCode(
                context.packageManager.getPackageInfo(context.packageName, 0),
            )
        }.getOrDefault(0L)

    private fun fetchLatestRelease(context: Context): AvailableUpdate? {
        val conn = URL(RELEASES_API).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 15_000
        conn.readTimeout = 25_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        conn.setRequestProperty("User-Agent", "Polars-Android/${currentVersion(context)}")
        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val apiMessage = runCatching { JSONObject(body).optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                throw IOException(apiMessage ?: "GitHub returned HTTP $code.")
            }
            return parseRelease(JSONObject(body))
                ?: throw IOException("The latest release metadata is invalid.")
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadApk(context: Context, url: String, release: AvailableUpdate, target: File) {
        val temp = File(target.parentFile, "${target.name}.part")
        temp.delete()
        var total = release.size
        var conn: HttpURLConnection? = null
        try {
            var current = URL(url)
            for (attempt in 0 until 6) {
                requireTrustedUpdateUrl(current)
                val opened = current.openConnection() as HttpURLConnection
                opened.instanceFollowRedirects = false
                opened.connectTimeout = 15_000
                opened.readTimeout = 45_000
                opened.setRequestProperty("User-Agent", "Polars-Android/${currentVersion(context)}")
                opened.setRequestProperty("Accept", "application/octet-stream")
                val code = opened.responseCode
                if (code in 300..399) {
                    val location = opened.getHeaderField("Location")
                    opened.disconnect()
                    if (location.isNullOrBlank()) throw IOException("Download redirect is missing a location.")
                    current = URL(current, location)
                } else if (code in 200..299) {
                    conn = opened
                    val length = opened.contentLengthLong
                    if (length > 0L) total = length
                    break
                } else {
                    opened.disconnect()
                    throw IOException(context.getString(R.string.update_download_failed) + " (HTTP $code)")
                }
            }
            val open = conn ?: throw IOException("Could not open the update download.")
            if (total > MAX_DOWNLOAD_BYTES) throw IOException("The update package is unexpectedly large.")
            _state.value = UpdateState.Downloading(release, 0f)
            var done = 0L
            var lastReported = 0L
            open.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        done += count
                        if (done > MAX_DOWNLOAD_BYTES) throw IOException("The update package is too large.")
                        if (total > 0L && (done - lastReported >= 256 * 1024 || done == total)) {
                            _state.value = UpdateState.Downloading(
                                release,
                                (done.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                            )
                            lastReported = done
                        }
                    }
                }
            }
            if (done <= 0L) throw IOException("The downloaded update was empty.")
            if (total > 0L && done != total) throw IOException("The update download was incomplete.")
            if (target.exists() && !target.delete()) throw IOException("Could not replace the old update file.")
            if (!temp.renameTo(target)) throw IOException("Could not finish saving the update.")
            _state.value = UpdateState.Downloading(release, 1f)
        } finally {
            conn?.disconnect()
            temp.delete()
        }
    }

    private fun requireTrustedUpdateUrl(url: URL) {
        if (!url.protocol.equals("https", ignoreCase = true) ||
            url.host.lowercase() !in TRUSTED_UPDATE_HOSTS
        ) {
            throw IOException("Refusing update download from an untrusted host.")
        }
    }

    private fun verifySha256(file: File, expectedHex: String): Boolean = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        val got = digest.digest().joinToString("") { "%02x".format(it) }
        got.equals(expectedHex.trim(), ignoreCase = true)
    }.getOrDefault(false)

    private fun signerDigests(info: android.content.pm.PackageInfo, apiFlags: Int): Set<String> {
        val out = HashSet<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val sigs = info.signingInfo?.apkContentsSigners ?: info.signingInfo?.signingCertificateHistory
            sigs?.forEach { sig ->
                out += MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.forEach { sig ->
                out += MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }
        }
        return out
    }

    private fun validateApk(context: Context, apk: File, expectedVersionCode: Long? = null) {
        val message = context.getString(R.string.update_invalid_apk)
        val pm = context.packageManager
        val signerFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            android.content.pm.PackageManager.GET_SIGNATURES
        }
        val info = pm.getPackageArchiveInfo(apk.absolutePath, signerFlags) ?: run {
            apk.delete()
            throw IOException(message)
        }
        if (info.packageName != context.packageName) {
            apk.delete()
            throw IOException(message)
        }
        if (expectedVersionCode != null && PackageInfoCompat.getLongVersionCode(info) != expectedVersionCode) {
            apk.delete()
            throw IOException(message)
        }
        // Require signer continuity with the installed app (rejects package/signature swaps).
        val current = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, signerFlags)
        }.getOrNull()
        val currentSigners = current?.let { signerDigests(it, signerFlags) }.orEmpty()
        val apkSigners = signerDigests(info, signerFlags)
        if (currentSigners.isEmpty() || apkSigners.isEmpty() || currentSigners.intersect(apkSigners).isEmpty() || !currentSigners.containsAll(apkSigners)) {
            apk.delete()
            throw IOException(message)
        }
    }

    /**
     * Read a GitHub release object into [AvailableUpdate], preferring the first APK attachment.
     * Exposed for unit tests and shared by the release checker.
     */
    internal fun parseRelease(json: JSONObject): AvailableUpdate? {
        val tag = json.optString("tag_name").trim().ifEmpty { json.optString("name").trim() }
        if (tag.isEmpty()) return null
        val version = versionFromTag(tag)
        if (version.isEmpty()) return null
        val name = json.optString("name", tag)
        val rawBody = json.optString("body", "")
        val versionCode = VERSION_CODE_LINE.find(rawBody)?.groupValues?.get(1)?.toLongOrNull()
            ?: VERSION_CODE_TITLE.find(name.trim())?.groupValues?.get(1)?.toLongOrNull()
        val notes = VERSION_CODE_LINE.replace(rawBody, "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        var apkUrl: String? = null
        var size = 0L
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                size = asset.optLong("size", 0L)
                if (apkUrl != null) break
            }
        }
        val sha256 = SHA256_LINE.find(rawBody)?.groupValues?.get(1)?.lowercase()
        return AvailableUpdate(
            version = version,
            versionCode = versionCode,
            tag = tag,
            name = name,
            notes = notes,
            apkUrl = apkUrl,
            pageUrl = json.optString("html_url", ""),
            size = size,
            sha256 = sha256,
        )
    }

    /** Extract the dotted numeric version from a release tag such as `v1.0.00`. */
    internal fun versionFromTag(tag: String): String =
        Regex("\\d+(?:\\.\\d+)*").find(tag)?.value
            ?: tag.trim().removePrefix("v").removePrefix("V")

    /**
     * Whether [remote] is newer than [current]. Version names compare first; when they are equal
     * a strictly higher advertised [remoteCode] (usually build.gradle versionCode) makes a minor
     * release refresh newer even though versionName and the GitHub release tag did not change.
     */
    internal fun isNewerVersion(
        remote: String,
        current: String,
        remoteCode: Long? = null,
        currentCode: Long = 0L,
    ): Boolean {
        val remoteParts = versionParts(remote)
        if (remoteParts.isEmpty()) return false
        val currentParts = versionParts(current)
        val count = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until count) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return remoteCode != null && remoteCode > currentCode
    }

    private fun versionParts(version: String): List<Int> =
        Regex("\\d+").findAll(version).map { it.value.toIntOrNull() ?: 0 }.toList()
}
