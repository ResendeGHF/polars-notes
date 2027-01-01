package com.xnotes.platform

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.util.Base64
import java.util.Random
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class LeanDiagnostic(
    val line: Int,
    val character: Int,
    val severity: Int,
    val message: String,
)

data class LeanDefinitionLocation(
    val uri: String,
    val line: Int,
    val character: Int,
)

data class LeanLspState(
    val status: String,
    val diagnostics: List<LeanDiagnostic> = emptyList(),
    val goal: String = "",
    val message: String? = null,
    /** True once the server published diagnostics for the current document version. */
    val checked: Boolean = false,
)

/** Common surface of the in-process WebSocket LSP client and the isolated on-device worker. */
interface LeanSession {
    fun start(documentUri: String, text: String, line: Int, character: Int)
    fun updateDocument(text: String, line: Int, character: Int)
    fun requestDefinition(line: Int, character: Int)
    fun close()
}

/**
 * Minimal Lean 4 LSP client over a WebSocket bridge (the lean4web / self-hosted LSP-bridge
 * pattern). It speaks JSON-RPC 2.0 over RFC 6455 text frames: initialize, didOpen/didChange,
 * `$/lean/plainGoal` at the cursor and `textDocument/publishDiagnostics`.
 *
 * Security: only `wss://` endpoints are accepted, plus `ws://localhost` / `ws://127.0.0.1`
 * for local port-forwarded toolchains; TLS hostname verification is enforced. The socket is
 * closed as soon as the floating studio is minimized or closed.
 */
class LeanLspClient(
    private val endpoint: String,
    private val stdio: LeanLocalRuntime.Session? = null,
    private val onDefinition: (LeanDefinitionLocation?) -> Unit = {},
    private val onState: (LeanLspState) -> Unit,
) : LeanSession {
    @Volatile private var closed = false
    @Volatile private var socket: Socket? = null
    @Volatile private var out: OutputStream? = null
    private val writeLock = Any()
    private val stateLock = Any()
    private var nextId = 1
    private var initId = -1
    private var goalId = -1
    private var definitionId = -1
    private var documentVersion = 1
    private var documentUri = "file:///lean/Main.lean"
    private var initialized = false
    private var latestGoal = ""
    private var diagnostics: List<LeanDiagnostic> = emptyList()
    private var checked = false
    private var lastLine = 0
    private var lastChar = 0
    private var pendingText = ""
    private var thread: Thread? = null

    override fun start(documentUri: String, text: String, line: Int, character: Int) {
        this.documentUri = documentUri
        this.pendingText = text
        this.lastLine = line
        this.lastChar = character
        emit(LeanLspState("connecting"))
        thread = Thread({ runConnection() }, "xnotes-lean-lsp").apply {
            isDaemon = true
            start()
        }
    }

    override fun updateDocument(text: String, line: Int, character: Int) {
        if (closed) return
        synchronized(stateLock) {
            val oldLine = lastLine
            val oldChar = lastChar
            val textChanged = text != pendingText
            pendingText = text
            lastLine = line
            lastChar = character
            if (initialized) {
                if (textChanged) {
                    documentVersion++
                    checked = false
                    val params = JSONObject()
                        .put("textDocument", JSONObject().put("uri", documentUri).put("version", documentVersion))
                        .put("contentChanges", JSONArray().put(JSONObject().put("text", text)))
                    send(JSONObject().put("jsonrpc", "2.0").put("method", "textDocument/didChange").put("params", params))
                    requestGoalLocked(line, character)
                    emit(LeanLspState("connected", diagnostics, latestGoal, checked = false))
                } else if (line != oldLine || character != oldChar) {
                    requestGoalLocked(line, character)
                }
            }
        }
    }

    fun updateCursor(line: Int, character: Int) {
        if (closed) return
        synchronized(stateLock) {
            if (line == lastLine && character == lastChar) return
            lastLine = line
            lastChar = character
            if (initialized) requestGoalLocked(line, character)
        }
    }

    override fun requestDefinition(line: Int, character: Int) {
        if (closed) return
        synchronized(stateLock) {
            if (!initialized) {
                onDefinition(null)
                return
            }
            definitionId = nextId++
            val params = JSONObject()
                .put("textDocument", JSONObject().put("uri", documentUri))
                .put("position", JSONObject().put("line", line.coerceAtLeast(0)).put("character", character.coerceAtLeast(0)))
            send(JSONObject().put("jsonrpc", "2.0").put("id", definitionId).put("method", "textDocument/definition").put("params", params))
        }
    }

    override fun close() {
        if (closed) return
        synchronized(stateLock) {
            if (closed) return
            if (initialized) {
                runCatching {
                    send(
                        JSONObject().put("jsonrpc", "2.0").put("method", "textDocument/didClose")
                            .put("params", JSONObject().put("textDocument", JSONObject().put("uri", documentUri))),
                    )
                }
            }
            runCatching { send(JSONObject().put("jsonrpc", "2.0").put("method", "exit")) }
            closed = true
        }
        runCatching { socket?.close() }
        socket = null
        out = null
        emit(LeanLspState("disconnected"))
    }

    private fun emit(state: LeanLspState) {
        if (!closed) runCatching { onState(state) }
    }

    private fun runConnection() {
        try {
            if (stdio != null) {
                val local = stdio
                out = local.output
                emit(LeanLspState("connecting"))
                sendInitialize()
                readStdio(local.input)
                if (!closed) emit(LeanLspState("disconnected"))
                return
            }
            val uri = parseEndpoint(endpoint)
            emit(LeanLspState("connecting"))
            val sock = openSocket(uri)
            socket = sock
            out = sock.getOutputStream()
            // Upgrade to WebSocket.
            val keyBytes = ByteArray(16).also { Random().nextBytes(it) }
            val key = Base64.getEncoder().encodeToString(keyBytes)
            val path = buildString {
                append(uri.rawPath?.ifBlank { "/" } ?: "/")
                uri.rawQuery?.let { append('?').append(it) }
            }
            val hostHeader = if ((uri.scheme.lowercase() == "wss" && uri.port == 443) || (uri.scheme.lowercase() == "ws" && uri.port == 80) || uri.port <= 0) {
                uri.host
            } else {
                "${uri.host}:${uri.port}"
            }
            val request = "GET $path HTTP/1.1\r\n" +
                "Host: $hostHeader\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $key\r\n" +
                "Sec-WebSocket-Version: 13\r\n\r\n"
            sock.getOutputStream().apply { write(request.toByteArray(Charsets.US_ASCII)); flush() }
            val input = sock.getInputStream()
            val head = readHttpHeader(input)
            val lines = head.split("\r\n")
            if (lines.isEmpty() || !lines[0].contains(" 101 ")) {
                throw IllegalStateException("Lean LSP server did not accept WebSocket upgrade (${lines.firstOrNull() ?: "no response"})")
            }
            val accept = lines.drop(1).firstOrNull { it.startsWith("Sec-WebSocket-Accept:", ignoreCase = true) }
                ?.substringAfter(':')?.trim().orEmpty()
            val expected = Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-1").digest((key + WS_GUID).toByteArray(Charsets.US_ASCII)),
            )
            if (accept != expected) throw IllegalStateException("Invalid WebSocket accept key from Lean server")
            runCatching { sock.soTimeout = 0 }
            sendInitialize()
            readFrames(input)
            if (!closed) emit(LeanLspState("disconnected"))
        } catch (e: Throwable) {
            runCatching { android.util.Log.w("LeanLsp", "connection error", e) }
            if (!closed) emit(LeanLspState("error", message = e.message ?: e.javaClass.simpleName))
        } finally {
            runCatching { socket?.close() }
            socket = null
            out = null
        }
    }

    private fun sendInitialize() {
        synchronized(stateLock) {
            initId = nextId++
            val params = JSONObject()
                .put("processId", JSONObject.NULL)
                .put("rootUri", documentUri.substringBeforeLast('/', ""))
                .put("capabilities", JSONObject()
                    .put("workspace", JSONObject().put("configuration", true))
                    .put("textDocument", JSONObject()
                        .put("synchronization", JSONObject().put("didSave", true))
                        .put("publishDiagnostics", JSONObject())))
            send(JSONObject().put("jsonrpc", "2.0").put("id", initId).put("method", "initialize").put("params", params))
        }
    }

    private fun readStdio(input: InputStream) {
        while (!closed) {
            val message = LeanStdioFraming.readMessage(input) ?: break
            handleMessage(String(message, Charsets.UTF_8))
        }
    }

    private fun openSocket(uri: URI): Socket {
        val host = uri.host ?: throw IllegalArgumentException("Lean server URL has no host")
        val secure = uri.scheme.equals("wss", ignoreCase = true)
        val port = if (uri.port > 0) uri.port else if (secure) 443 else 80
        val timeout = 10_000
        if (secure) {
            val ssl = SSLSocketFactory.getDefault().createSocket() as SSLSocket
            ssl.soTimeout = timeout
            ssl.connect(InetSocketAddress(host, port), timeout)
            ssl.sslParameters = ssl.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            ssl.startHandshake()
            return ssl
        }
        return Socket().apply {
            soTimeout = timeout
            connect(InetSocketAddress(host, port), timeout)
        }
    }

    private fun readHttpHeader(input: InputStream): String {
        val out = ByteArrayOutputStream()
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
        return out.toString(Charsets.US_ASCII.name())
    }

    private fun readFrames(input: InputStream) {
        val message = ByteArrayOutputStream()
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
            if (length < 0 || length > MAX_FRAME_BYTES) throw IllegalStateException("Lean LSP message too large")
            val mask = if (masked) ByteArray(4) { input.read().toByte() } else null
            val payload = ByteArray(length.toInt())
            var off = 0
            while (off < payload.size) {
                val n = input.read(payload, off, payload.size - off)
                if (n < 0) return
                off += n
            }
            if (mask != null) for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
            when (opcode) {
                0x8 -> { runCatching { sendFrame(0x8, ByteArray(0)) }; return }
                0x9 -> sendFrame(0xA, payload)
                0xA -> Unit
                0x1, 0x2 -> {
                    message.reset()
                    message.write(payload)
                    messageOpcode = opcode
                    if (fin) handleMessage(message.toString(Charsets.UTF_8.name()))
                }
                0x0 -> {
                    if (messageOpcode != 0) {
                        message.write(payload)
                        if (fin) {
                            val text = message.toString(Charsets.UTF_8.name())
                            messageOpcode = 0
                            handleMessage(text)
                        }
                    }
                }
            }
        }
    }

    private fun handleMessage(text: String) {
        if (closed) return
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
        val incomingMethod = obj.optString("method", "")
        // Server-to-client requests (workspace/configuration, registerCapability, ...) need a
        // JSON-RPC response or Lean's LSP bridge stalls waiting for one.
        if (incomingMethod.isNotEmpty() && obj.has("id") && !obj.isNull("id")) {
            respondToServerRequest(obj.opt("id"), incomingMethod, obj.optJSONObject("params"))
            return
        }
        val id = if (obj.has("id") && !obj.isNull("id")) obj.optInt("id", -1) else -1
        if (id >= 0) {
            synchronized(stateLock) {
                if (id == initId) {
                    if (obj.has("error")) {
                        emit(LeanLspState("error", message = obj.optJSONObject("error")?.optString("message")))
                        return
                    }
                    initialized = true
                    send(JSONObject().put("jsonrpc", "2.0").put("method", "initialized").put("params", JSONObject()))
                    val textDoc = JSONObject()
                        .put("uri", documentUri)
                        .put("languageId", "lean4")
                        .put("version", documentVersion)
                        .put("text", pendingText)
                    send(JSONObject().put("jsonrpc", "2.0").put("method", "textDocument/didOpen")
                        .put("params", JSONObject().put("textDocument", textDoc)))
                    emit(LeanLspState("connected", diagnostics, latestGoal, checked = checked))
                    requestGoalLocked(lastLine, lastChar)
                } else if (id == goalId) {
                    if (obj.has("result")) {
                        latestGoal = formatGoalResult(obj.opt("result"))
                        emit(LeanLspState("connected", diagnostics, latestGoal, checked = checked))
                    } else {
                        val err = obj.optJSONObject("error")?.optString("message") ?: "Lean server rejected goal request"
                        emit(LeanLspState("connected", diagnostics, latestGoal, err, checked = checked))
                    }
                } else if (id == definitionId) {
                    val location = if (obj.has("error")) null else parseDefinition(obj.opt("result"))
                    runCatching { onDefinition(location) }
                }
            }
            return
        }
        val method = incomingMethod
        when (method) {
            "textDocument/publishDiagnostics" -> {
                val params = obj.optJSONObject("params")
                val arr = params?.optJSONArray("diagnostics")
                val parsed = parseDiagnostics(arr)
                val version = if (params?.has("version") == true) params.optInt("version", -1) else -1
                synchronized(stateLock) {
                    if (version < 0 || version == documentVersion) {
                        diagnostics = parsed
                        checked = initialized
                    }
                    emit(LeanLspState(if (initialized) "connected" else "connecting", diagnostics, latestGoal, checked = checked))
                }
            }
            "window/showMessage" -> {
                val msg = obj.optJSONObject("params")?.optString("message")
                synchronized(stateLock) {
                    emit(LeanLspState(if (initialized) "connected" else "connecting", diagnostics, latestGoal, msg, checked = checked))
                }
            }
        }
    }

    private fun respondToServerRequest(id: Any?, method: String, params: JSONObject?) {
        if (closed) return
        val result: Any = when (method) {
            "workspace/configuration" -> {
                val arr = JSONArray()
                val count = params?.optJSONArray("items")?.length() ?: 0
                repeat(count.coerceAtMost(128)) { arr.put(JSONObject()) }
                arr
            }
            "workspace/applyEdit" -> JSONObject().put("applied", false)
            "window/showDocument" -> JSONObject().put("success", false)
            else -> JSONObject.NULL
        }
        runCatching {
            send(JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL).put("result", result))
        }
    }

    private fun requestGoalLocked(line: Int, character: Int) {
        if (closed || !initialized) return
        goalId = nextId++
        val params = JSONObject()
            .put("textDocument", JSONObject().put("uri", documentUri))
            .put("position", JSONObject().put("line", line.coerceAtLeast(0)).put("character", character.coerceAtLeast(0)))
        send(JSONObject().put("jsonrpc", "2.0").put("id", goalId).put("method", "\$/lean/plainGoal").put("params", params))
    }

    private fun parseDefinition(result: Any?): LeanDefinitionLocation? {
        if (result == null || result == JSONObject.NULL) return null
        val candidate: Any? = when (result) {
            is JSONArray -> if (result.length() > 0) result.opt(0) else null
            else -> result
        }
        val obj = candidate as? JSONObject ?: return null
        val uri = obj.optString("uri", "").ifBlank { obj.optString("targetUri", "") }
        if (uri.isBlank()) return null
        val range = obj.optJSONObject("range")
            ?: obj.optJSONObject("targetSelectionRange")
            ?: obj.optJSONObject("targetRange")
        val start = range?.optJSONObject("start")
        return LeanDefinitionLocation(uri, start?.optInt("line", 0) ?: 0, start?.optInt("character", 0) ?: 0)
    }

    private fun formatGoalResult(result: Any?): String {
        if (result == null || result == JSONObject.NULL) return ""
        if (result is String) return result
        if (result is JSONObject) {
            for (key in listOf("text", "rendered", "goal", "plainGoal")) {
                if (result.has(key) && !result.isNull(key)) return result.optString(key, "")
            }
            return result.toString()
        }
        return result.toString()
    }

    private fun parseDiagnostics(arr: JSONArray?): List<LeanDiagnostic> {
        if (arr == null) return emptyList()
        val out = ArrayList<LeanDiagnostic>()
        for (i in 0 until minOf(arr.length(), 64)) {
            val d = arr.optJSONObject(i) ?: continue
            val start = d.optJSONObject("range")?.optJSONObject("start")
            val line = start?.optInt("line", 0) ?: 0
            val ch = start?.optInt("character", 0) ?: 0
            val msg = d.optString("message", "").take(2000)
            val sev = d.optInt("severity", 1)
            out.add(LeanDiagnostic(line, ch, sev, msg))
        }
        return out
    }

    private fun send(obj: JSONObject) {
        if (closed) return
        val payload = obj.toString().toByteArray(Charsets.UTF_8)
        if (payload.size > MAX_FRAME_BYTES) return
        val local = stdio
        if (local != null) {
            runCatching {
                val framed = LeanStdioFraming.encode(payload)
                synchronized(writeLock) {
                    local.output.write(framed)
                    local.output.flush()
                }
            }
            return
        }
        runCatching { sendFrame(0x1, payload) }
    }

    private fun sendFrame(opcode: Int, payload: ByteArray) {
        val stream = out ?: return
        val header = ByteArrayOutputStream()
        header.write(0x80 or (opcode and 0x0F))
        val len = payload.size
        when {
            len < 126 -> header.write(0x80 or len)
            len <= 0xFFFF -> {
                header.write(0x80 or 126)
                header.write((len ushr 8) and 0xFF)
                header.write(len and 0xFF)
            }
            else -> {
                header.write(0x80 or 127)
                for (shift in 56 downTo 0 step 8) header.write(((len.toLong() ushr shift) and 0xFF).toInt())
            }
        }
        val mask = ByteArray(4).also { Random().nextBytes(it) }
        header.write(mask)
        val masked = ByteArray(len)
        for (i in 0 until len) masked[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
        synchronized(writeLock) {
            stream.write(header.toByteArray())
            stream.write(masked)
            stream.flush()
        }
    }

    companion object {
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val MAX_FRAME_BYTES = 16 * 1024 * 1024

        /**
         * Validate a configured Lean LSP endpoint. Remote endpoints must use wss://; ws:// is
         * allowed only for localhost/127.0.0.1 (local port-forwarded toolchains).
         */
        fun parseEndpoint(raw: String): URI {
            val text = raw.trim()
            if (text.isEmpty()) throw IllegalArgumentException("Lean server URL is empty")
            val uri = URI(text)
            val scheme = uri.scheme?.lowercase() ?: throw IllegalArgumentException("Lean server URL needs a scheme")
            val host = uri.host?.lowercase() ?: throw IllegalArgumentException("Lean server URL has no host")
            if (scheme == "wss") return uri
            if (scheme == "ws" && (host == "localhost" || host == "127.0.0.1" || host == "::1")) return uri
            throw IllegalArgumentException("Use wss:// for remote Lean servers (ws:// only for localhost)")
        }

        fun documentUri(projectId: String, fileName: String): String {
            val safeProject = projectId.replace(Regex("[^A-Za-z0-9_.-]"), "_")
            val safeFile = fileName.replace('\\', '/').trimStart('/').ifBlank { "Main.lean" }
            return "file:///lean/$safeProject/$safeFile"
        }

        /** LSP client speaking directly to the built-in native process's stdio (no socket/WebSocket). */
        fun local(
            session: LeanLocalRuntime.Session,
            onState: (LeanLspState) -> Unit,
            onDefinition: (LeanDefinitionLocation?) -> Unit = {},
        ): LeanLspClient = LeanLspClient("", session, onDefinition, onState)
    }
}
