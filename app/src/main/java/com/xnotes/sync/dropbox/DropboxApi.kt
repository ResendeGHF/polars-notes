package com.xnotes.sync.dropbox

import com.xnotes.sync.SyncHttpException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Dropbox API v2 calls for one account. The short-lived access token is fetched from the refresh token when needed. */
class DropboxApi(private val refreshToken: String, @Volatile private var access: String? = null) {

    fun rpc(endpoint: String, args: JSONObject?): JSONObject {
        val body = (args?.toString() ?: "null").toByteArray(Charsets.UTF_8)
        return request("POST", "$API/2/$endpoint") { c, _ ->
            c.setRequestProperty("Content-Type", "application/json")
            c.doOutput = true
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
        }.use { c -> JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }) }
    }

    /** Returns the uploaded file's metadata. */
    fun upload(arg: JSONObject, file: File): JSONObject =
        request("POST", "$CONTENT/2/files/upload") { c, _ ->
            c.setRequestProperty("Dropbox-API-Arg", asciiJson(arg))
            c.setRequestProperty("Content-Type", "application/octet-stream")
            c.doOutput = true
            c.setFixedLengthStreamingMode(file.length())
            c.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
        }.use { c -> JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }) }

    fun download(path: String, to: File) {
        request("POST", "$CONTENT/2/files/download") { c, _ ->
            c.setRequestProperty("Dropbox-API-Arg", asciiJson(JSONObject().put("path", path)))
            c.doOutput = true
            c.setFixedLengthStreamingMode(0)
            c.outputStream.close()
        }.use { c -> c.inputStream.use { input -> to.outputStream().use { input.copyTo(it) } } }
    }

    /** Account storage (used, allocated) in bytes, or null when Dropbox does not answer it. */
    fun spaceUsage(): Pair<Long, Long>? = runCatching {
        val o = rpc("users/get_space_usage", null)
        val used = o.optLong("used", -1L)
        val allocated = o.optJSONObject("allocation")?.optLong("allocated", -1L) ?: -1L
        if (used < 0L && allocated < 0L) null else used to allocated
    }.getOrNull()

    @Synchronized
    private fun token(): String {
        access?.let { return it }
        val fresh = try {
            postForm("$API/oauth2/token", mapOf(
                "grant_type" to "refresh_token", "refresh_token" to refreshToken, "client_id" to APP_KEY,
            ))
        } catch (e: IOException) {
            throw SyncHttpException(401, "Dropbox sign-in expired, sign in again")
        }
        val token = fresh.optString("access_token").ifEmpty {
            throw SyncHttpException(401, "Dropbox sign-in expired, sign in again")
        }
        access = token
        return token
    }

    private fun request(method: String, url: String, prepare: (HttpURLConnection, String) -> Unit): HttpURLConnection {
        var attempt = 0
        while (true) {
            val bearer = token()
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 30_000
                readTimeout = 180_000
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Authorization", "Bearer $bearer")
            }
            try {
                prepare(c, bearer)
                val status = c.responseCode
                if (status in 200..299) return c
                val retryAfter = c.getHeaderField("Retry-After")?.toLongOrNull()
                val text = (c.errorStream ?: c.inputStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                c.disconnect()
                when {
                    status == 401 && attempt == 0 -> { access = null; attempt++ }
                    (status == 429 || status >= 500) && attempt < 3 -> {
                        val wait = (retryAfter ?: (1L shl attempt)).coerceAtMost(60)
                        Thread.sleep(wait * 1000L)
                        attempt++
                    }
                    else -> throw SyncHttpException(status, failure(status, text))
                }
            } catch (e: SyncHttpException) {
                throw e
            } catch (e: IOException) {
                c.disconnect()
                if (attempt >= 3) throw e
                attempt++
                Thread.sleep(1000L * attempt)
            }
        }
    }

    private inline fun <T> HttpURLConnection.use(block: (HttpURLConnection) -> T): T {
        try { return block(this) } finally { disconnect() }
    }

    companion object {
        // Public by design: a PKCE app has no secret, every installed copy carries the key.
        const val APP_KEY = "wxm9zzic71kq0yl"

        private const val API = "https://api.dropboxapi.com"
        private const val CONTENT = "https://content.dropboxapi.com"
        private const val BLOCK = 4 * 1024 * 1024

        fun newVerifier(): String {
            val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        /** Without a redirect URI Dropbox shows the code on its page and the user pastes it back. */
        fun authorizeUrl(verifier: String): String {
            val challenge = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
            return "https://www.dropbox.com/oauth2/authorize?client_id=$APP_KEY&response_type=code&token_access_type=offline" +
                "&code_challenge_method=S256&code_challenge=$challenge"
        }

        /** Trades the pasted code for a refresh token. */
        fun exchange(code: String, verifier: String): JSONObject =
            postForm("$API/oauth2/token", mapOf(
                "grant_type" to "authorization_code", "code" to code, "code_verifier" to verifier, "client_id" to APP_KEY,
            ))

        private fun postForm(url: String, params: Map<String, String>): JSONObject {
            val body = params.entries.joinToString("&") {
                URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
            }.toByteArray(Charsets.UTF_8)
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 30_000
                readTimeout = 60_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setFixedLengthStreamingMode(body.size)
            }
            try {
                c.outputStream.use { it.write(body) }
                val status = c.responseCode
                val text = (if (status >= 400) c.errorStream else c.inputStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                if (status !in 200..299) {
                    throw IOException(if (status == 400) "Dropbox sign-in expired or the code is wrong, sign in again" else "Dropbox answered HTTP $status")
                }
                return JSONObject(text)
            } finally {
                c.disconnect()
            }
        }

        private fun failure(code: Int, body: String) = when (code) {
            401 -> summary(body).let { if ("access_token" in it) "Dropbox sign-in expired, sign in again" else "Dropbox: $it" }
            409 -> summary(body).let {
                if ("conflict" in it || "parent_rev" in it) "Changed in the cloud meanwhile, it syncs again on the next run" else "Dropbox: $it"
            }
            else -> "Dropbox answered HTTP $code ${body.take(200)}"
        }

        private fun summary(body: String) = runCatching { JSONObject(body).getString("error_summary") }.getOrDefault(body)

        /** HTTP headers must be ASCII, so Dropbox wants non-ASCII characters in its JSON header escaped. */
        fun asciiJson(o: JSONObject): String = asciiEscape(o.toString())

        fun asciiEscape(json: String): String = buildString {
            json.forEach { if (it.code < 0x7f) append(it) else append("\\u%04x".format(it.code)) }
        }

        /** Dropbox's content_hash: SHA-256 over the SHA-256 of each 4 MiB block, as lowercase hex. */
        fun contentHash(input: InputStream): String {
            val overall = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(BLOCK)
            while (true) {
                var n = 0
                while (n < BLOCK) {
                    val read = input.read(buf, n, BLOCK - n)
                    if (read < 0) break
                    n += read
                }
                if (n == 0) break
                overall.update(MessageDigest.getInstance("SHA-256").apply { update(buf, 0, n) }.digest())
                if (n < BLOCK) break
            }
            return overall.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
