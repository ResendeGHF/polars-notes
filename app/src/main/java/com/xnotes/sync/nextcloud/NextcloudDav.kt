package com.xnotes.sync.nextcloud

import com.xnotes.sync.SyncHttpException
import com.xnotes.sync.httpStatusMessage
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64

/** WebDAV and OCS calls against one Nextcloud/WebDAV account. Paths ("hrefs") are server-absolute and percent-encoded. */
class NextcloudDav(private val server: String, user: String, appPassword: String) {
    data class Entry(val href: String, val isFolder: Boolean, val size: Long, val lastModified: Long, val etag: String)

    private val origin = URL(server).let { "${it.protocol}://${it.authority}" }
    private val auth = "Basic " + Base64.getEncoder().encodeToString("$user:$appPassword".toByteArray(Charsets.UTF_8))

    fun rootHref(userId: String) = URL(server).path.trimEnd('/') + "/remote.php/dav/files/" + encode(userId) + "/"

    /** The account's user id, which names its WebDAV root and may differ from the login name. */
    fun userId(): String {
        val c = open("GET", "$server/ocs/v2.php/cloud/user?format=json")
        c.setRequestProperty("OCS-APIRequest", "true")
        return c.use { conn ->
            val text = readText(conn)
            val status = conn.responseCode
            if (status !in 200..299) throw SyncHttpException(status, httpStatusMessage("Nextcloud", status, text))
            JSONObject(text).getJSONObject("ocs").getJSONObject("data").getString("id")
        }
    }

    fun propfind(href: String, depth: Int): List<Entry> =
        request(href, "PROPFIND") { c ->
            c.setRequestProperty("Depth", "$depth")
            c.setRequestProperty("Content-Type", "application/xml; charset=utf-8")
            val bytes = PROPS.toByteArray(Charsets.UTF_8)
            c.doOutput = true
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
        }.use { c ->
            val text = readText(c)
            val status = c.responseCode
            if (status !in 200..299 && status != 207) throw SyncHttpException(status, httpStatusMessage("Nextcloud", status, text))
            parse(android.util.Xml.newPullParser(), ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
        }

    fun mkcol(href: String) = request(href, "MKCOL").use { c ->
        val status = c.responseCode
        val text = if (status < 400) "" else readText(c)
        if (status !in 200..299) throw SyncHttpException(status, httpStatusMessage("Nextcloud", status, text))
    }

    /** Nextcloud keeps the modification time we send, in whole seconds. With [ifMatch] or [ifNew] a changed target fails with 412. */
    fun put(href: String, file: File, lastModified: Long, ifMatch: String? = null, ifNew: Boolean = false) =
        request(href, "PUT") { c ->
            c.setRequestProperty("X-OC-Mtime", "${lastModified / 1000}")
            if (ifMatch != null) c.setRequestProperty("If-Match", ifMatch)
            else if (ifNew) c.setRequestProperty("If-None-Match", "*")
            c.setRequestProperty("Content-Type", "application/octet-stream")
            c.doOutput = true
            c.setFixedLengthStreamingMode(file.length())
            c.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
        }.use { c ->
            val status = c.responseCode
            val text = if (status < 400) "" else readText(c)
            if (status !in 200..299) throw SyncHttpException(status, httpStatusMessage("Nextcloud", status, text))
        }

    fun get(href: String, to: File) {
        request(href, "GET").use { c ->
            val status = c.responseCode
            if (status !in 200..299) {
                val text = readText(c)
                throw SyncHttpException(status, httpStatusMessage("Nextcloud", status, text))
            }
            c.inputStream.use { input -> to.outputStream().use { input.copyTo(it) } }
        }
    }

    /** With [etag], the server refuses (412) when the file changed since it was listed. Nextcloud moves it to its trash bin. */
    fun delete(href: String, etag: String?) = request(href, "DELETE") { c ->
        if (etag != null) c.setRequestProperty("If-Match", etag)
    }.use { c ->
        val status = c.responseCode
        val text = if (status < 400 && status != 404) "" else readText(c)
        if (status !in 200..299 && status != 404) throw SyncHttpException(status, httpStatusMessage("Nextcloud", status, text))
    }

    /** Moves or renames [from] to [to]; overwrite false keeps an existing destination (412). */
    fun move(from: String, to: String, overwrite: Boolean = false) = request(from, "MOVE") { c ->
        c.setRequestProperty("Destination", origin + to)
        c.setRequestProperty("Overwrite", if (overwrite) "T" else "F")
    }.use { resp ->
        val status = resp.responseCode
        val text = if (status < 400) "" else readText(resp)
        if (status !in 200..299) throw SyncHttpException(status, httpStatusMessage("Nextcloud", status, text))
    }

    private fun open(method: String, href: String): HttpURLConnection =
        (URL(if (href.startsWith("http://") || href.startsWith("https://")) href else origin + href).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 30_000
            readTimeout = 120_000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("Authorization", auth)
        }

    private fun request(href: String, method: String, prepare: (HttpURLConnection) -> Unit = {}): HttpURLConnection {
        val c = open(method, href)
        prepare(c)
        c.connect()
        return c
    }

    private fun readText(c: HttpURLConnection): String =
        runCatching { (if (c.responseCode >= 400) c.errorStream else c.inputStream)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: "" }.getOrDefault("")

    private inline fun <T> HttpURLConnection.use(block: (HttpURLConnection) -> T): T {
        try {
            return block(this)
        } finally {
            disconnect()
        }
    }

    companion object {
        private const val DAV = "DAV:"
        private const val PROPS = """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop>""" +
            "<d:resourcetype/><d:getcontentlength/><d:getlastmodified/><d:getetag/></d:prop></d:propfind>"

        fun encode(name: String): String = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        fun decode(href: String): String = URLDecoder.decode(href.replace("+", "%2B"), "UTF-8")

        /** Reads a PROPFIND multistatus. Empty values (the 404 propstat for props a folder lacks) are ignored. */
        fun parse(p: XmlPullParser, input: InputStream): List<Entry> {
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            p.setInput(input, null)
            val out = ArrayList<Entry>()
            var href = ""
            var folder = false
            var size = 0L
            var modified = 0L
            var etag = ""
            val text = StringBuilder()
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> {
                        text.setLength(0)
                        if (p.namespace == DAV && p.name == "response") {
                            href = ""; folder = false; size = 0; modified = 0; etag = ""
                        }
                        if (p.namespace == DAV && p.name == "collection") folder = true
                    }
                    XmlPullParser.TEXT -> text.append(p.text)
                    XmlPullParser.END_TAG -> {
                        val v = text.toString().trim()
                        text.setLength(0)
                        if (p.namespace != DAV) continue
                        when (p.name) {
                            "response" -> if (href.isNotEmpty()) out.add(Entry(href, folder, size, modified, etag))
                            else -> if (v.isNotEmpty()) when (p.name) {
                                "href" -> href = if ("://" in v) URL(v).path else v
                                "getcontentlength" -> size = v.toLongOrNull() ?: 0
                                "getlastmodified" -> modified = runCatching {
                                    ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
                                }.getOrDefault(0L)
                                "getetag" -> etag = v
                            }
                        }
                    }
                }
            }
            return out
        }
    }
}
