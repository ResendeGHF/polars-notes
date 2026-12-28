package com.xnotes.cast

import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.BindException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A small HTTP server sending the cast to browsers as MJPEG: `/` is the [viewer] page, `/stream` the
 * frames and `/ping` how the page tells a lost cast from a still one. Nothing can be sent back.
 */
class CastServer(
    private val viewer: String,
    /** Random per-session token; every endpoint requires it as the `k` query parameter. */
    val token: String,
    private val onViewers: (Int) -> Unit,
) {
    constructor(viewer: String, onViewers: (Int) -> Unit) : this(viewer, newToken(), onViewers)

    private val lock = Object()
    private var frame: ByteArray? = null
    private var frameNo = 0

    @Volatile private var socket: ServerSocket? = null
    private val open = CopyOnWriteArrayList<Socket>()
    private val viewers = AtomicInteger()

    val port: Int get() = socket?.localPort ?: 0

    /** Listens on [host] alone, so the cast stays on that network; any free port when [PORT] is taken. */
    @Throws(IOException::class)
    fun start(host: InetAddress) {
        val server = try {
            ServerSocket(PORT, 0, host)
        } catch (_: BindException) {
            ServerSocket(0, 0, host)
        }
        socket = server
        thread(isDaemon = true, name = "cast") {
            while (true) {
                val client = try { server.accept() } catch (_: IOException) { break }
                if (open.size >= MAX_CONNECTIONS) {
                    runCatching { client.close() }
                    continue
                }
                open.add(client)
                thread(isDaemon = true, name = "cast-viewer") {
                    try { client.use(::serve) } catch (_: IOException) { } finally { open.remove(client) }
                }
            }
        }
    }

    fun stop() {
        runCatching { socket?.close() }
        socket = null
        open.forEach { runCatching { it.close() } }
        synchronized(lock) { lock.notifyAll() }
    }

    /** The newest frame. A viewer too slow for every one skips to it instead of holding the others up. */
    fun show(jpeg: ByteArray) = synchronized(lock) {
        frame = jpeg
        frameNo++
        lock.notifyAll()
    }

    /** Drop the last frame so a stopped/closed cast never keeps serving the previous note. */
    fun clear() = synchronized(lock) {
        frame = null
        frameNo++
        lock.notifyAll()
    }

    private fun serve(client: Socket) {
        client.soTimeout = REQUEST_TIMEOUT_MS
        client.tcpNoDelay = true
        val head = ByteArray(MAX_REQUEST)
        val input = client.getInputStream()
        val n = input.read(head).coerceAtLeast(0)
        val line = String(head, 0, n, Charsets.ISO_8859_1).substringBefore("\r\n")
        val parts = line.split(' ')
        val out = client.getOutputStream()
        if (parts.getOrNull(0) != "GET") {
            reply(out, "405 Method Not Allowed", ByteArray(0))
            return
        }
        val target = parts.getOrNull(1).orEmpty()
        val path = target.substringBefore('?')
        val supplied = target.substringAfter('?', "").split('&')
            .firstOrNull { it.startsWith("k=") }?.removePrefix("k=").orEmpty()
        if (!constantTimeEquals(supplied, token)) {
            reply(out, "401 Unauthorized", ByteArray(0))
            return
        }
        when (path) {
            "/" -> reply(out, "200 OK", viewer.toByteArray())
            "/ping" -> reply(out, "200 OK", ByteArray(0))
            "/stream" -> stream(BufferedOutputStream(out, STREAM_BUFFER_BYTES))
            else -> reply(out, "404 Not Found", ByteArray(0))
        }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        a.isNotEmpty() && b.isNotEmpty() &&
            MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun reply(out: OutputStream, status: String, body: ByteArray) {
        val contentType = if (status == "200 OK" && body.isNotEmpty()) "text/html; charset=utf-8" else "text/plain; charset=utf-8"
        out.write("HTTP/1.1 $status\r\nContent-Type: $contentType\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(body)
        out.flush()
    }

    private fun stream(out: OutputStream) {
        out.write("HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=$BOUNDARY\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n--$BOUNDARY\r\n".toByteArray())
        out.flush()
        onViewers(viewers.incrementAndGet())
        try {
            var sent = 0
            val startedAt = System.currentTimeMillis()
            while (socket != null && System.currentTimeMillis() - startedAt < MAX_STREAM_MS) {
                val jpeg = synchronized(lock) {
                    // A still note repeats its frame now and then, which is how a viewer that left is noticed.
                    if (frameNo == sent) lock.wait(REPEAT_MS)
                    sent = frameNo
                    frame
                } ?: continue
                // The boundary goes out right after its frame: browsers hold a frame back until they see it.
                out.write("Content-Type: image/jpeg\r\nContent-Length: ${jpeg.size}\r\n\r\n".toByteArray())
                out.write(jpeg)
                out.write("\r\n--$BOUNDARY\r\n".toByteArray())
                out.flush()
            }
        } finally {
            onViewers(viewers.decrementAndGet())
        }
    }

    companion object {
        const val PORT = 8000
        private const val BOUNDARY = "polarsframe"
        private const val MAX_CONNECTIONS = 64
        private const val MAX_REQUEST = 8192
        private const val STREAM_BUFFER_BYTES = 256 * 1024
        private const val REQUEST_TIMEOUT_MS = 5000
        private const val REPEAT_MS = 5000L
        private const val MAX_STREAM_MS = 30 * 60_000L

        fun newToken(): String {
            val raw = ByteArray(16)
            SecureRandom().nextBytes(raw)
            return raw.joinToString("") { "%02x".format(it) }
        }

        /** The page a browser opens: the stream fitted to the window, joined again by itself after a break. */
        fun viewerPage(ended: String, hint: String, token: String): String = """
            <!doctype html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Polars</title>
            <style>
              html,body{margin:0;height:100%;background:#000;overflow:hidden;color:#999;font-family:system-ui,sans-serif}
              img{position:absolute;inset:0;width:100%;height:100%;object-fit:contain}
              #ended{position:absolute;inset:0;display:none;align-items:center;justify-content:center;background:#000;font-size:1.2rem}
              #hint{position:fixed;left:0;right:0;bottom:0;padding:8px;text-align:center;font-size:.8rem;transition:opacity .4s;pointer-events:none}
            </style></head><body>
            <img id="v" src="/stream?k=$token" alt="">
            <div id="ended">$ended</div>
            <div id="hint">$hint</div>
            <script>
              var v=document.getElementById('v'),ended=document.getElementById('ended'),lost=false;
              setInterval(function(){
                fetch('/ping?k=$token',{cache:'no-store'}).then(function(){
                  if(!lost)return;
                  lost=false;v.src='/stream?k=$token&t='+Date.now();ended.style.display='none';
                },function(){lost=true;ended.style.display='flex';});
              },2000);
              v.onerror=function(){lost=true;};
              document.addEventListener('dblclick',function(){
                if(document.fullscreenElement)document.exitFullscreen();else document.documentElement.requestFullscreen();
              });
              setTimeout(function(){document.getElementById('hint').style.opacity='0';},4000);
            </script>
            </body></html>
        """.trimIndent()
    }
}
