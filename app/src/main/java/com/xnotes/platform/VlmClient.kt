package com.xnotes.platform

import android.content.Context
import com.xnotes.core.text.VlmLatex
import com.xnotes.core.text.VlmMarkdown
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/**
 * API keys for saved vision/LLM profiles, keyed by [LlmModel.id][com.xnotes.settings.LlmModel.id].
 * Kept in a private SharedPreferences file rather than [com.xnotes.settings.Preferences] so
 * settings backups never carry them anywhere. The pre-multi-model single key is migrated to
 * the default profile on first access.
 */
object LatexAiKeys {
    private const val FILE = "latex_ai"
    private const val LEGACY_KEY = "api_key"
    private const val PREFIX = "model_key_"
    private const val DEFAULT_MODEL_ID = "default"

    fun get(context: Context, modelId: String): String {
        if (modelId.isBlank()) return ""
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        migrateLegacy(prefs)
        return prefs.getString(PREFIX + modelId, "").orEmpty()
    }

    fun put(context: Context, modelId: String, value: String) {
        if (modelId.isBlank()) return
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        migrateLegacy(prefs)
        prefs.edit().putString(PREFIX + modelId, value.trim()).apply()
    }

    fun remove(context: Context, modelId: String) {
        if (modelId.isBlank()) return
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        migrateLegacy(prefs)
        prefs.edit().remove(PREFIX + modelId).apply()
    }

    private fun migrateLegacy(prefs: android.content.SharedPreferences) {
        if (!prefs.contains(LEGACY_KEY)) return
        val old = prefs.getString(LEGACY_KEY, "").orEmpty()
        val edit = prefs.edit()
        val target = PREFIX + DEFAULT_MODEL_ID
        if (!prefs.contains(target)) edit.putString(target, old)
        edit.remove(LEGACY_KEY).apply()
    }
}

/** Which vision-model API converts note pages to LaTeX. */
enum class LatexAiProvider(val id: String) {
    GEMINI("gemini"),
    OPENAI("openai"),
    ANTHROPIC("anthropic"),
    /** A user-supplied endpoint speaking the OpenAI chat-completions format (self-hosted models and other services). */
    CUSTOM("custom"),
    ;

    companion object {
        fun ofId(id: String): LatexAiProvider = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

/**
 * Provider, model, endpoint and bounded request options for one conversion. Keys stay out of
 * this value class (see [LatexAiKeys]); every numeric option is clamped before reaching a request.
 */
data class LatexAiConfig(
    val provider: LatexAiProvider,
    val apiKey: String,
    val model: String,
    val baseUrl: String,
    /** Hard ceiling on generated tokens per request. */
    val maxOutputTokens: Int = 4096,
    /** Longest edge, in pixels, for page images rendered for the model. */
    val maxImageDimPx: Int = VlmLatex.MAX_IMAGE_DIM_PX,
    /** Ask OpenAI-compatible providers for low-detail image tiles. */
    val imageLowDetail: Boolean = false,
    /** Add a cache breakpoint to Anthropic's static system prompt / tools prefix when supported. */
    val promptCache: Boolean = true,
) {
    /** Clamp a call's requested budget to this configuration's validated ceiling. */
    fun effectiveOutputTokens(requested: Int): Int =
        requested.coerceAtLeast(64).coerceAtMost(maxOutputTokens.coerceIn(64, 8192))

    companion object {
        fun defaultModel(provider: LatexAiProvider): String = when (provider) {
            LatexAiProvider.GEMINI -> "gemini-2.0-flash"
            LatexAiProvider.OPENAI -> "gpt-4o-mini"
            LatexAiProvider.ANTHROPIC -> "claude-sonnet-4-5"
            // The model name always comes from Settings for custom endpoints.
            LatexAiProvider.CUSTOM -> ""
        }

        fun defaultBaseUrl(provider: LatexAiProvider): String = when (provider) {
            LatexAiProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
            LatexAiProvider.OPENAI -> "https://api.openai.com/v1"
            LatexAiProvider.ANTHROPIC -> "https://api.anthropic.com/v1"
            // Custom endpoints always come from Settings; there is no default to guess.
            LatexAiProvider.CUSTOM -> ""
        }

        /** Providers that refuse unauthenticated calls. OpenAI-compatible and custom servers may run without a key. */
        fun needsApiKey(provider: LatexAiProvider): Boolean =
            provider == LatexAiProvider.GEMINI || provider == LatexAiProvider.ANTHROPIC
    }
}

/** One callable tool offered to the chat model; [parameters] is a JSON Schema object. */
data class VlmTool(val name: String, val description: String, val parameters: JSONObject)

/**
 * Sends page renders and chat requests to the user's model provider. Blocks on HTTP; call off the
 * main thread. Throws with the provider's own message when the call fails.
 */
object VlmClient {

    /** The document format a page is converted to; the transport is identical, only the prompt and cleanup differ. */
    enum class VlmFormat { LATEX, MARKDOWN }

    private const val MAX_TOOL_ROUNDS = 4

    private data class ToolCall(val id: String, val name: String, val args: JSONObject)

    private data class Reply(
        val text: String,
        val calls: List<ToolCall>,
        val rawMessage: JSONObject? = null,
        val rawParts: JSONArray? = null,
        val rawContent: JSONArray? = null,
    )

    /** The lazy note-loading tool: metadata lists what exists; content is fetched only on demand. */
    fun readNoteTool(): VlmTool = VlmTool(
        name = "read_note",
        description = "Read the plain text of one note by its note_id. Call only when the metadata catalogue " +
            "does not contain enough information to answer the user's question.",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject().put(
                    "note_id",
                    JSONObject().put("type", "string").put("description", "The id shown in the available notes list."),
                ),
            )
            .put("required", JSONArray().put("note_id")),
    )

    /** Convert one rendered page ([png] bytes) to its body text, or "" when the model returned nothing usable. */
    fun convertPage(png: ByteArray, pageIndex: Int, pageCount: Int, config: LatexAiConfig, format: VlmFormat = VlmFormat.LATEX): String {
        if (config.apiKey.isBlank() && LatexAiConfig.needsApiKey(config.provider)) throw IllegalStateException("missing API key")
        val prompt = when (format) {
            VlmFormat.LATEX -> VlmLatex.promptFor(pageIndex, pageCount)
            VlmFormat.MARKDOWN -> VlmMarkdown.promptFor(pageIndex, pageCount)
        }
        val raw = callProvider(listOf(png), null, prompt, config, maxTokens = config.effectiveOutputTokens(4096))
        return when (format) {
            VlmFormat.LATEX -> VlmLatex.sanitize(raw)
            VlmFormat.MARKDOWN -> VlmMarkdown.sanitize(raw)
        }
    }

    /**
     * Ask the model anything ([prompt]) about one image ([png] bytes) and
     * return its raw text. The trace auto-tuner and image text extraction use this with a
     * prompt contract; parsing stays with the caller. Blocks on HTTP; call off the main thread.
     * Throws with the provider's own message on failure.
     */
    fun askRaw(png: ByteArray, prompt: String, config: LatexAiConfig, maxTokens: Int = 1024): String {
        if (config.apiKey.isBlank() && LatexAiConfig.needsApiKey(config.provider)) throw IllegalStateException("missing API key")
        return callProvider(listOf(png), null, prompt, config, maxTokens = config.effectiveOutputTokens(maxTokens))
    }

    /**
     * Multi-turn chatbot request: [prompt] plus zero or more page images or a single PDF. A static
     * [systemPrompt] is kept at the very beginning for provider prompt caching, and optional
     * [tools] are executed through [toolHandler] until the model answers.
     */
    fun chat(
        prompt: String,
        images: List<ByteArray>,
        pdf: ByteArray?,
        config: LatexAiConfig,
        maxTokens: Int = config.maxOutputTokens,
        systemPrompt: String? = null,
        tools: List<VlmTool> = emptyList(),
        toolHandler: ((String, JSONObject) -> String)? = null,
    ): String {
        if (config.apiKey.isBlank() && LatexAiConfig.needsApiKey(config.provider)) throw IllegalStateException("missing API key")
        if (prompt.isBlank() && images.isEmpty() && pdf == null) throw IllegalStateException("empty request")
        val budget = config.effectiveOutputTokens(maxTokens)
        if (tools.isEmpty() || toolHandler == null) {
            return callProvider(images, pdf, prompt, config, budget, systemPrompt)
        }
        return when (config.provider) {
            LatexAiProvider.GEMINI -> geminiToolChat(images, pdf, prompt, config, budget, systemPrompt, tools, toolHandler)
            LatexAiProvider.ANTHROPIC -> anthropicToolChat(images, pdf, prompt, config, budget, systemPrompt, tools, toolHandler)
            LatexAiProvider.OPENAI, LatexAiProvider.CUSTOM ->
                openAiToolChat(images, pdf, prompt, config, budget, systemPrompt, tools, toolHandler)
        }
    }

    /** Shared transport: prompt + image(s) or one PDF to whichever provider [config] names. */
    private fun callProvider(
        images: List<ByteArray>,
        pdf: ByteArray?,
        prompt: String,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String? = null,
    ): String = when (config.provider) {
        LatexAiProvider.GEMINI -> callGemini(images, pdf, prompt, config, maxTokens, systemPrompt)
        LatexAiProvider.ANTHROPIC -> callAnthropic(images, pdf, prompt, config, maxTokens, systemPrompt)
        // Custom endpoints speak the OpenAI chat-completions format by contract.
        LatexAiProvider.OPENAI, LatexAiProvider.CUSTOM -> callOpenAi(images, pdf, prompt, config, maxTokens, systemPrompt)
    }

    private fun base64(png: ByteArray): String =
        android.util.Base64.encodeToString(png, android.util.Base64.NO_WRAP)

    private fun post(url: String, headers: Map<String, String>, body: JSONObject, readTimeoutMs: Int = 180_000): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            for ((k, v) in headers) setRequestProperty(k, v)
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBytes() }?.toString(Charsets.UTF_8).orEmpty()
            if (code !in 200..299) throw IllegalStateException(errorMessage(text, code))
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun errorMessage(body: String, code: Int): String {
        val msg = runCatching {
            val root = JSONObject(body)
            // Gemini shape first, then the OpenAI/Anthropic shape.
            root.optJSONObject("error")?.let {
                it.optString("message").takeIf { m -> m.isNotEmpty() }
                    ?: it.optString("type").takeIf { t -> t.isNotEmpty() }
            } ?: root.optString("message").takeIf { it.isNotEmpty() }
        }.getOrNull()
        return if (!msg.isNullOrEmpty()) "$msg (HTTP $code)" else "request failed (HTTP $code)"
    }

    // --- Gemini ---

    private fun geminiInitialContents(images: List<ByteArray>, pdf: ByteArray?, prompt: String): JSONArray {
        val parts = JSONArray()
        parts.put(JSONObject().put("text", prompt))
        for (png in images) parts.put(JSONObject().put("inline_data", JSONObject()
            .put("mime_type", "image/png")
            .put("data", base64(png))))
        pdf?.let {
            parts.put(JSONObject().put("inline_data", JSONObject()
                .put("mime_type", "application/pdf")
                .put("data", base64(it))))
        }
        return JSONArray().put(JSONObject().put("role", "user").put("parts", parts))
    }

    private fun geminiJson(value: Any?): Any? = when (value) {
        is JSONObject -> JSONObject().also { out ->
            val keys = value.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val raw = value.opt(key)
                out.put(key, if (key == "type" && raw is String) raw.uppercase() else geminiJson(raw))
            }
        }
        is JSONArray -> JSONArray().also { arr ->
            for (i in 0 until value.length()) arr.put(geminiJson(value.opt(i)))
        }
        else -> value
    }

    private fun geminiBody(
        contents: JSONArray,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
        tools: List<VlmTool>,
    ): JSONObject {
        val body = JSONObject()
            .put("contents", contents)
            .put("generationConfig", JSONObject()
                .put("maxOutputTokens", maxTokens)
                .put("temperature", 0.1))
        if (!systemPrompt.isNullOrBlank()) {
            body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
        }
        if (tools.isNotEmpty()) {
            val declarations = JSONArray()
            for (tool in tools) {
                declarations.put(JSONObject()
                    .put("name", tool.name)
                    .put("description", tool.description)
                    .put("parameters", geminiJson(tool.parameters)))
            }
            body.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", declarations)))
        }
        return body
    }

    private fun parseGemini(res: JSONObject): Reply {
        val content = res.optJSONArray("candidates")
            ?.optJSONObject(0)?.optJSONObject("content")
            ?: throw IllegalStateException("empty Gemini response")
        val parts = content.optJSONArray("parts") ?: JSONArray()
        val text = buildString {
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i)
                if (p?.has("functionCall") != true) append(p?.optString("text").orEmpty())
            }
        }
        val calls = ArrayList<ToolCall>()
        for (i in 0 until parts.length()) {
            val fc = parts.optJSONObject(i)?.optJSONObject("functionCall") ?: continue
            val name = fc.optString("name").takeIf { it.isNotBlank() } ?: continue
            calls += ToolCall(id = "gemini-$i", name = name, args = fc.optJSONObject("args") ?: JSONObject())
        }
        return Reply(text = text, calls = calls, rawParts = parts)
    }

    private fun callGemini(
        images: List<ByteArray>,
        pdf: ByteArray?,
        prompt: String,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
    ): String {
        val model = config.model.ifBlank { LatexAiConfig.defaultModel(LatexAiProvider.GEMINI) }
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.GEMINI) }.trimEnd('/')
        val contents = geminiInitialContents(images, pdf, prompt)
        val body = geminiBody(contents, config, maxTokens, systemPrompt, emptyList())
        val res = post("$base/models/$model:generateContent?key=${config.apiKey}", emptyMap(), body)
        return parseGemini(res).text
    }

    private fun geminiToolChat(
        images: List<ByteArray>,
        pdf: ByteArray?,
        prompt: String,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
        tools: List<VlmTool>,
        toolHandler: (String, JSONObject) -> String,
    ): String {
        val model = config.model.ifBlank { LatexAiConfig.defaultModel(LatexAiProvider.GEMINI) }
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.GEMINI) }.trimEnd('/')
        val contents = geminiInitialContents(images, pdf, prompt)
        var lastText = ""
        repeat(MAX_TOOL_ROUNDS) {
            val body = geminiBody(contents, config, maxTokens, systemPrompt, tools)
            val res = post("$base/models/$model:generateContent?key=${config.apiKey}", emptyMap(), body)
            val reply = parseGemini(res)
            if (reply.text.isNotBlank()) lastText = reply.text
            if (reply.calls.isEmpty()) return reply.text
            contents.put(JSONObject().put("role", "model").put("parts", JSONArray((reply.rawParts ?: JSONArray()).toString())))
            val responseParts = JSONArray()
            for (call in reply.calls) {
                val result = runCatching { toolHandler(call.name, call.args) }
                    .getOrElse { "Tool error: ${it.message.orEmpty()}" }
                responseParts.put(JSONObject().put("functionResponse", JSONObject()
                    .put("name", call.name)
                    .put("response", JSONObject().put("content", result))))
            }
            contents.put(JSONObject().put("role", "user").put("parts", responseParts))
        }
        return lastText
    }

    // --- OpenAI / custom ---

    private fun openAiBody(
        messages: JSONArray,
        config: LatexAiConfig,
        maxTokens: Int,
        tools: List<VlmTool>,
    ): JSONObject {
        val body = JSONObject()
            .put("model", config.model.ifBlank { LatexAiConfig.defaultModel(LatexAiProvider.OPENAI) })
            .put("temperature", 0.1)
            .put("max_tokens", maxTokens)
            .put("messages", messages)
        if (tools.isNotEmpty()) {
            val arr = JSONArray()
            for (tool in tools) {
                arr.put(JSONObject()
                    .put("type", "function")
                    .put("function", JSONObject()
                        .put("name", tool.name)
                        .put("description", tool.description)
                        .put("parameters", tool.parameters)))
            }
            body.put("tools", arr)
            body.put("tool_choice", "auto")
        }
        return body
    }

    private fun openAiMessages(images: List<ByteArray>, pdf: ByteArray?, prompt: String, systemPrompt: String?, config: LatexAiConfig): JSONArray {
        val messages = JSONArray()
        if (!systemPrompt.isNullOrBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        val content = JSONArray().put(JSONObject().put("type", "text").put("text", prompt))
        for (png in images) {
            content.put(JSONObject()
                .put("type", "image_url")
                .put("image_url", JSONObject()
                    .put("url", "data:image/png;base64,${base64(png)}")
                    .apply { if (config.imageLowDetail) put("detail", "low") }))
        }
        pdf?.let { bytes ->
            content.put(JSONObject()
                .put("type", "file")
                .put("file", JSONObject()
                    .put("filename", "pages.pdf")
                    .put("file_data", "data:application/pdf;base64,${base64(bytes)}")))
        }
        messages.put(JSONObject().put("role", "user").put("content", content))
        return messages
    }

    private fun parseOpenAi(res: JSONObject): Reply {
        val message = res.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw IllegalStateException("empty model response")
        val text = when (val contentValue = message.opt("content")) {
            is String -> contentValue
            is JSONArray -> buildString {
                for (i in 0 until contentValue.length()) {
                    val p = contentValue.optJSONObject(i)
                    if (p?.optString("type") == "text") append(p.optString("text"))
                }
            }
            else -> ""
        }
        val calls = ArrayList<ToolCall>()
        val rawCalls = message.optJSONArray("tool_calls")
        if (rawCalls != null) {
            for (i in 0 until rawCalls.length()) {
                val tc = rawCalls.optJSONObject(i) ?: continue
                val fn = tc.optJSONObject("function") ?: continue
                val name = fn.optString("name").takeIf { it.isNotBlank() } ?: continue
                val rawArgs = fn.opt("arguments")
                val args = when (rawArgs) {
                    is JSONObject -> rawArgs
                    is String -> runCatching { JSONObject(rawArgs) }.getOrDefault(JSONObject())
                    else -> JSONObject()
                }
                calls += ToolCall(
                    id = tc.optString("id").ifBlank { "call-$i" },
                    name = name,
                    args = args,
                )
            }
        }
        return Reply(text = text, calls = calls, rawMessage = message)
    }

    private fun callOpenAi(
        images: List<ByteArray>,
        pdf: ByteArray?,
        prompt: String,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
    ): String {
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.OPENAI) }.trimEnd('/')
        val messages = openAiMessages(images, pdf, prompt, systemPrompt, config)
        val body = openAiBody(messages, config, maxTokens, emptyList())
        val headers = if (config.apiKey.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer ${config.apiKey}")
        val res = post("$base/chat/completions", headers, body)
        return parseOpenAi(res).text
    }

    private fun openAiToolChat(
        images: List<ByteArray>,
        pdf: ByteArray?,
        prompt: String,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
        tools: List<VlmTool>,
        toolHandler: (String, JSONObject) -> String,
    ): String {
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.OPENAI) }.trimEnd('/')
        val headers = if (config.apiKey.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer ${config.apiKey}")
        val messages = openAiMessages(images, pdf, prompt, systemPrompt, config)
        var lastText = ""
        repeat(MAX_TOOL_ROUNDS) {
            val body = openAiBody(messages, config, maxTokens, tools)
            val res = post("$base/chat/completions", headers, body)
            val reply = parseOpenAi(res)
            if (reply.text.isNotBlank()) lastText = reply.text
            if (reply.calls.isEmpty()) return reply.text
            val rawMessage = reply.rawMessage ?: JSONObject()
            val assistant = JSONObject().put("role", "assistant")
            assistant.put("content", rawMessage.opt("content") ?: JSONObject.NULL)
            rawMessage.optJSONArray("tool_calls")?.let { calls ->
                assistant.put("tool_calls", JSONArray(calls.toString()))
            }
            messages.put(assistant)
            for (call in reply.calls) {
                val result = runCatching { toolHandler(call.name, call.args) }
                    .getOrElse { "Tool error: ${it.message.orEmpty()}" }
                messages.put(JSONObject()
                    .put("role", "tool")
                    .put("tool_call_id", call.id)
                    .put("content", result))
            }
        }
        return lastText
    }

    // --- Anthropic ---

    private fun anthropicInitialContent(images: List<ByteArray>, pdf: ByteArray?, prompt: String, config: LatexAiConfig, systemPrompt: String?): JSONArray {
        val content = JSONArray()
        for (png in images) {
            content.put(JSONObject().put("type", "image").put("source", JSONObject()
                .put("type", "base64")
                .put("media_type", "image/png")
                .put("data", base64(png))))
        }
        pdf?.let { bytes ->
            content.put(JSONObject().put("type", "document").put("source", JSONObject()
                .put("type", "base64")
                .put("media_type", "application/pdf")
                .put("data", base64(bytes))))
        }
        val textBlock = JSONObject().put("type", "text").put("text", prompt)
        // Older single-prompt calls (no static system block) cache the prompt itself; chatbot calls
        // cache the static system block at the top instead.
        if (systemPrompt.isNullOrBlank() && config.promptCache) {
            textBlock.put("cache_control", JSONObject().put("type", "ephemeral"))
        }
        content.put(textBlock)
        return content
    }

    private fun anthropicBody(
        messages: JSONArray,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
        tools: List<VlmTool>,
    ): JSONObject {
        val body = JSONObject()
            .put("model", config.model.ifBlank { LatexAiConfig.defaultModel(LatexAiProvider.ANTHROPIC) })
            .put("max_tokens", maxTokens)
            .put("messages", messages)
        if (!systemPrompt.isNullOrBlank()) {
            val block = JSONObject().put("type", "text").put("text", systemPrompt)
            if (config.promptCache) block.put("cache_control", JSONObject().put("type", "ephemeral"))
            body.put("system", JSONArray().put(block))
        }
        if (tools.isNotEmpty()) {
            val arr = JSONArray()
            for (tool in tools) {
                arr.put(JSONObject()
                    .put("name", tool.name)
                    .put("description", tool.description)
                    .put("input_schema", tool.parameters))
            }
            body.put("tools", arr)
        }
        return body
    }

    private fun parseAnthropic(res: JSONObject): Reply {
        val content = res.optJSONArray("content") ?: throw IllegalStateException("empty Claude response")
        val text = buildString {
            for (i in 0 until content.length()) {
                val block = content.optJSONObject(i)
                if (block?.optString("type") == "text") append(block.optString("text"))
            }
        }
        val calls = ArrayList<ToolCall>()
        for (i in 0 until content.length()) {
            val block = content.optJSONObject(i) ?: continue
            if (block.optString("type") != "tool_use") continue
            val name = block.optString("name").takeIf { it.isNotBlank() } ?: continue
            calls += ToolCall(
                id = block.optString("id").ifBlank { "tool-$i" },
                name = name,
                args = block.optJSONObject("input") ?: JSONObject(),
            )
        }
        return Reply(text = text, calls = calls, rawContent = content)
    }

    private fun callAnthropic(
        images: List<ByteArray>,
        pdf: ByteArray?,
        prompt: String,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
    ): String {
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.ANTHROPIC) }.trimEnd('/')
        val content = anthropicInitialContent(images, pdf, prompt, config, systemPrompt)
        val messages = JSONArray().put(JSONObject().put("role", "user").put("content", content))
        val body = anthropicBody(messages, config, maxTokens, systemPrompt, emptyList())
        val res = post(
            "$base/v1/messages",
            mapOf("x-api-key" to config.apiKey, "anthropic-version" to "2023-06-01"),
            body,
        )
        return parseAnthropic(res).text
    }

    private fun anthropicToolChat(
        images: List<ByteArray>,
        pdf: ByteArray?,
        prompt: String,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
        tools: List<VlmTool>,
        toolHandler: (String, JSONObject) -> String,
    ): String {
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.ANTHROPIC) }.trimEnd('/')
        val headers = mapOf("x-api-key" to config.apiKey, "anthropic-version" to "2023-06-01")
        val messages = JSONArray().put(JSONObject()
            .put("role", "user")
            .put("content", anthropicInitialContent(images, pdf, prompt, config, systemPrompt)))
        var lastText = ""
        repeat(MAX_TOOL_ROUNDS) {
            val body = anthropicBody(messages, config, maxTokens, systemPrompt, tools)
            val res = post("$base/v1/messages", headers, body)
            val reply = parseAnthropic(res)
            if (reply.text.isNotBlank()) lastText = reply.text
            if (reply.calls.isEmpty()) return reply.text
            val assistantContent = JSONArray()
            val rawContent = reply.rawContent ?: JSONArray()
            for (i in 0 until rawContent.length()) {
                val block = rawContent.optJSONObject(i) ?: continue
                when (block.optString("type")) {
                    "text" -> assistantContent.put(JSONObject()
                        .put("type", "text")
                        .put("text", block.optString("text")))
                    "tool_use" -> assistantContent.put(JSONObject()
                        .put("type", "tool_use")
                        .put("id", block.optString("id"))
                        .put("name", block.optString("name"))
                        .put("input", block.optJSONObject("input") ?: JSONObject()))
                }
            }
            messages.put(JSONObject().put("role", "assistant").put("content", assistantContent))
            val resultBlocks = JSONArray()
            for (call in reply.calls) {
                val result = runCatching { toolHandler(call.name, call.args) }
                    .getOrElse { "Tool error: ${it.message.orEmpty()}" }
                resultBlocks.put(JSONObject()
                    .put("type", "tool_result")
                    .put("tool_use_id", call.id)
                    .put("content", result))
            }
            messages.put(JSONObject().put("role", "user").put("content", resultBlocks))
        }
        return lastText
    }
}
