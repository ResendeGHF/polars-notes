package com.xnotes.platform

import android.content.Context
import com.xnotes.core.text.VlmLatex
import com.xnotes.core.text.VlmMarkdown
import com.xnotes.settings.LlmModel
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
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
    private const val SECURE_PREFS = "latex_ai_secure"
    private const val SECURE_ALIAS = "polars_latex_ai_keys_key"

    private fun blob(context: Context, modelId: String): com.xnotes.sync.SecureBlob =
        com.xnotes.sync.SecureBlob(context, SECURE_PREFS, SECURE_ALIAS, PREFIX + modelId)

    fun get(context: Context, modelId: String): String {
        if (modelId.isBlank()) return ""
        val secure = runCatching { blob(context, modelId).load() }.getOrNull()
        if (!secure.isNullOrEmpty()) return secure
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        migrateLegacy(context, prefs)
        val legacy = prefs.getString(PREFIX + modelId, "").orEmpty()
        if (legacy.isNotEmpty()) {
            // Migrate once to AndroidKeyStore-backed encrypted storage and wipe plaintext.
            runCatching { blob(context, modelId).save(legacy) }
            prefs.edit().remove(PREFIX + modelId).apply()
            return legacy
        }
        return ""
    }

    fun put(context: Context, modelId: String, value: String) {
        if (modelId.isBlank()) return
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        migrateLegacy(context, prefs)
        val trimmed = value.trim()
        if (trimmed.isEmpty()) blob(context, modelId).clear() else blob(context, modelId).save(trimmed)
        prefs.edit().remove(PREFIX + modelId).apply()
    }

    fun remove(context: Context, modelId: String) {
        if (modelId.isBlank()) return
        runCatching { blob(context, modelId).clear() }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(PREFIX + modelId).apply()
    }

    private fun migrateLegacy(context: Context, prefs: android.content.SharedPreferences) {
        if (!prefs.contains(LEGACY_KEY)) return
        val old = prefs.getString(LEGACY_KEY, "").orEmpty()
        val target = PREFIX + DEFAULT_MODEL_ID
        if (old.isNotEmpty() && !prefs.contains(target)) {
            runCatching { blob(context, DEFAULT_MODEL_ID).save(old) }
        }
        prefs.edit().remove(LEGACY_KEY).apply()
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
            LatexAiProvider.GEMINI -> LlmModel.DEFAULT_GEMINI_MODEL
            LatexAiProvider.OPENAI -> LlmModel.DEFAULT_OPENAI_MODEL
            LatexAiProvider.ANTHROPIC -> LlmModel.DEFAULT_ANTHROPIC_MODEL
            // The model name always comes from Settings for custom endpoints.
            LatexAiProvider.CUSTOM -> ""
        }

        fun defaultBaseUrl(provider: LatexAiProvider): String = when (provider) {
            LatexAiProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
            LatexAiProvider.OPENAI -> "https://api.openai.com/v1"
            LatexAiProvider.ANTHROPIC -> "https://api.anthropic.com"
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

    internal data class ToolCall(val id: String, val name: String, val args: JSONObject)

    internal data class Reply(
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
        Base64.getEncoder().encodeToString(png)

    internal fun geminiBase(config: LatexAiConfig): String {
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.GEMINI) }.trimEnd('/')
        return if (base.endsWith("/v1beta") || base.endsWith("/v1")) base else "$base/v1beta"
    }

    internal fun geminiGenerateContentUrl(config: LatexAiConfig, model: String = config.model.ifBlank {
        LatexAiConfig.defaultModel(LatexAiProvider.GEMINI)
    }): String = "${geminiBase(config)}/models/$model:generateContent"

    internal fun openAiBase(config: LatexAiConfig): String {
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.OPENAI) }.trimEnd('/')
        return if (config.provider == LatexAiProvider.OPENAI && !base.endsWith("/v1")) "$base/v1" else base
    }

    internal fun openAiChatUrl(config: LatexAiConfig): String = "${openAiBase(config)}/chat/completions"

    internal fun anthropicMessagesUrl(config: LatexAiConfig): String {
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.ANTHROPIC) }.trimEnd('/')
        val root = if (base.endsWith("/v1")) base else "$base/v1"
        return "$root/messages"
    }

    /**
     * Gemini 3+ models think by default; 3.8/3.6 Flash default to medium and can spend a small
     * output budget on thoughts before writing any text. Use low effort for Flash/Pro models,
     * while Flash-Lite already defaults to minimal thinking.
     */
    internal fun geminiThinkingLevel(model: String): String? {
        val m = model.trim().lowercase()
        if (m.startsWith("gemini-3.5-flash-lite") || m.startsWith("gemini-3.1-flash-lite")) return null
        return if (m.startsWith("gemini-3.") || m.startsWith("gemini-4-") || m.startsWith("gemini-helium")) "low" else null
    }

    /** OpenAI Chat Completions reasoning effort that avoids empty replies and tool-call rejections. */
    internal fun openAiReasoningEffort(model: String, hasTools: Boolean, maxTokens: Int): String? {
        val m = model.trim().lowercase()
        val supportsNone = m == "gpt-6-luna" || m == "gpt-6-sol" ||
            m.startsWith("gpt-6.1-terra") || m.startsWith("gpt-5.6")
        if (hasTools) {
            // GPT-6 Luna/Sol only allow Chat Completions function calling with reasoning off.
            return if (supportsNone) "none" else "low"
        }
        // Small one-shot tasks (naming, summaries, abstracts, OCR) need no reasoning budget.
        if (maxTokens <= 1024 && supportsNone) return "none"
        return "low"
    }

    /** Disable upfront thinking on models where it is on by default, using each model's accepted flag. */
    internal fun anthropicThinking(model: String): JSONObject? {
        val m = model.trim().lowercase()
        return when {
            m.startsWith("claude-sonnet-5-5") -> JSONObject().put("type", "between_tools")
            m == "claude-sonnet-5" || m == "claude-opus-5" || m.startsWith("claude-haiku-5-5") ->
                JSONObject().put("type", "disabled")
            else -> null
        }
    }

    /** Low effort keeps Claude 5.x responses fast and preserves budget for visible text. */
    internal fun anthropicOutputConfig(model: String): JSONObject? {
        val m = model.trim().lowercase()
        val household = m.startsWith("claude-sonnet-5") || m.startsWith("claude-opus-5") ||
            m.startsWith("claude-haiku-5") || m.startsWith("claude-fable-5") ||
            m.startsWith("claude-mythos-5")
        return if (household) JSONObject().put("effort", "low") else null
    }

    private const val MAX_RESPONSE_BYTES = 16L shl 20

    private fun post(url: String, headers: Map<String, String>, body: JSONObject, readTimeoutMs: Int = 180_000): JSONObject {
        val parsed = URL(url)
        val host = parsed.host.lowercase()
        val loopback = host == "localhost" || host == "127.0.0.1" || host == "::1"
        if (parsed.protocol != "https" && !loopback) {
            throw IllegalStateException("HTTPS is required for model endpoints outside localhost.")
        }
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = readTimeoutMs
            doOutput = true
            // Credentials travel in headers: never auto-follow redirects to another origin.
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json")
            for ((k, v) in headers) setRequestProperty(k, v)
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code in 300..399) throw IllegalStateException("Model endpoint redirected (HTTP $code); redirects are not followed.")
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use {
                com.xnotes.format.BoundedInput.readAtMost(it, MAX_RESPONSE_BYTES)
            } ?: ByteArray(0)
            if (bytes.size.toLong() >= MAX_RESPONSE_BYTES) throw IllegalStateException("Model response is too large.")
            val text = String(bytes, Charsets.UTF_8)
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

    internal fun geminiBody(
        contents: JSONArray,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
        tools: List<VlmTool>,
        thinkingLevel: String? = null,
    ): JSONObject {
        val generation = JSONObject()
            .put("maxOutputTokens", maxTokens)
        if (thinkingLevel != null) {
            generation.put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
        }
        val body = JSONObject()
            .put("contents", contents)
            .put("generationConfig", generation)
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

    internal fun parseGemini(res: JSONObject): Reply {
        val candidate = res.optJSONArray("candidates")?.optJSONObject(0)
        val content = candidate?.optJSONObject("content")
        val blocked = res.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
        val finish = candidate?.optString("finishReason").orEmpty()
        if (content == null) {
            throw IllegalStateException(
                when {
                    blocked.isNotEmpty() -> "Gemini blocked the request ($blocked)"
                    finish.isNotEmpty() -> "Gemini returned no content ($finish)"
                    else -> "empty Gemini response"
                },
            )
        }
        val parts = content.optJSONArray("parts") ?: JSONArray()
        val text = buildString {
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i)
                if (p == null || p.has("functionCall") || p.optBoolean("thought", false)) continue
                append(p.optString("text").orEmpty())
            }
        }
        val calls = ArrayList<ToolCall>()
        for (i in 0 until parts.length()) {
            val fc = parts.optJSONObject(i)?.optJSONObject("functionCall") ?: continue
            val name = fc.optString("name").takeIf { it.isNotBlank() } ?: continue
            calls += ToolCall(id = "gemini-$i", name = name, args = fc.optJSONObject("args") ?: JSONObject())
        }
        if (text.isBlank() && calls.isEmpty()) {
            throw IllegalStateException(
                when {
                    blocked.isNotEmpty() -> "Gemini blocked the request ($blocked)"
                    finish == "MAX_TOKENS" -> "Gemini reached the output token limit before returning text (MAX_TOKENS)"
                    finish.isNotEmpty() -> "Gemini returned no text ($finish)"
                    else -> "empty Gemini response"
                },
            )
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
        val contents = geminiInitialContents(images, pdf, prompt)
        val think = geminiThinkingLevel(model)
        val body = geminiBody(contents, config, maxTokens, systemPrompt, emptyList(), think)
        val res = post(geminiGenerateContentUrl(config, model), mapOf("x-goog-api-key" to config.apiKey), body)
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
        val url = geminiGenerateContentUrl(config, model)
        val headers = mapOf("x-goog-api-key" to config.apiKey)
        val contents = geminiInitialContents(images, pdf, prompt)
        val think = geminiThinkingLevel(model)
        var lastText = ""
        repeat(MAX_TOOL_ROUNDS) {
            val body = geminiBody(contents, config, maxTokens, systemPrompt, tools, think)
            val res = post(url, headers, body)
            val reply = parseGemini(res)
            if (reply.text.isNotBlank()) lastText = reply.text
            if (reply.calls.isEmpty()) return reply.text
            contents.put(JSONObject().put("role", "model").put("parts", reply.rawParts ?: JSONArray()))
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

    internal fun openAiBody(
        messages: JSONArray,
        config: LatexAiConfig,
        maxTokens: Int,
        tools: List<VlmTool>,
    ): JSONObject {
        val model = config.model.ifBlank { LatexAiConfig.defaultModel(LatexAiProvider.OPENAI) }
        val body = JSONObject()
            .put("model", model)
            .put("messages", messages)
        if (config.provider == LatexAiProvider.OPENAI) {
            // Current OpenAI chat models take max_completion_tokens and may reject legacy sampling fields.
            body.put("max_completion_tokens", maxTokens)
            openAiReasoningEffort(model, tools.isNotEmpty(), maxTokens)?.let { body.put("reasoning_effort", it) }
        } else {
            // OpenAI-compatible self-hosted servers generally implement the older chat-completions fields.
            body.put("temperature", 0.1)
            body.put("max_tokens", maxTokens)
        }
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

    internal fun parseOpenAi(res: JSONObject): Reply {
        res.optJSONObject("error")?.let { err ->
            val message = err.optString("message").takeIf { it.isNotBlank() }
            if (message != null) throw IllegalStateException(message)
        }
        val choice = res.optJSONArray("choices")?.optJSONObject(0)
        val message = choice?.optJSONObject("message")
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
        if (text.isBlank() && calls.isEmpty()) {
            val finish = choice.optString("finish_reason").orEmpty()
            throw IllegalStateException(
                when (finish) {
                    "length" -> "OpenAI reached the output token limit before returning text (length)"
                    "content_filter" -> "OpenAI filtered the response (content_filter)"
                    else -> if (finish.isNotBlank()) "OpenAI returned no text ($finish)" else "empty OpenAI response"
                },
            )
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
        val messages = openAiMessages(images, pdf, prompt, systemPrompt, config)
        val body = openAiBody(messages, config, maxTokens, emptyList())
        val headers = if (config.apiKey.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer ${config.apiKey}")
        val res = post(openAiChatUrl(config), headers, body)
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
        val headers = if (config.apiKey.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer ${config.apiKey}")
        val messages = openAiMessages(images, pdf, prompt, systemPrompt, config)
        var lastText = ""
        repeat(MAX_TOOL_ROUNDS) {
            val body = openAiBody(messages, config, maxTokens, tools)
            val res = post(openAiChatUrl(config), headers, body)
            val reply = parseOpenAi(res)
            if (reply.text.isNotBlank()) lastText = reply.text
            if (reply.calls.isEmpty()) return reply.text
            val rawMessage = reply.rawMessage ?: JSONObject()
            val assistant = JSONObject().put("role", "assistant")
            assistant.put("content", rawMessage.opt("content") ?: JSONObject.NULL)
            rawMessage.optJSONArray("tool_calls")?.let { calls ->
                assistant.put("tool_calls", calls)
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

    internal fun anthropicBody(
        messages: JSONArray,
        config: LatexAiConfig,
        maxTokens: Int,
        systemPrompt: String?,
        tools: List<VlmTool>,
    ): JSONObject {
        val model = config.model.ifBlank { LatexAiConfig.defaultModel(LatexAiProvider.ANTHROPIC) }
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", maxTokens)
            .put("messages", messages)
        anthropicThinking(model)?.let { body.put("thinking", it) }
        anthropicOutputConfig(model)?.let { body.put("output_config", it) }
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

    internal fun parseAnthropic(res: JSONObject): Reply {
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
        if (text.isBlank() && calls.isEmpty()) {
            val stop = res.optString("stop_reason").orEmpty()
            throw IllegalStateException(
                when (stop) {
                    "max_tokens" -> "Claude reached the output token limit before returning text (max_tokens)"
                    "refusal" -> "Claude refused the request (refusal)"
                    else -> if (stop.isNotBlank()) "Claude returned no text ($stop)" else "empty Claude response"
                },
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
        val content = anthropicInitialContent(images, pdf, prompt, config, systemPrompt)
        val messages = JSONArray().put(JSONObject().put("role", "user").put("content", content))
        val body = anthropicBody(messages, config, maxTokens, systemPrompt, emptyList())
        val res = post(
            anthropicMessagesUrl(config),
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
        val headers = mapOf("x-api-key" to config.apiKey, "anthropic-version" to "2023-06-01")
        val messages = JSONArray().put(JSONObject()
            .put("role", "user")
            .put("content", anthropicInitialContent(images, pdf, prompt, config, systemPrompt)))
        var lastText = ""
        repeat(MAX_TOOL_ROUNDS) {
            val body = anthropicBody(messages, config, maxTokens, systemPrompt, tools)
            val res = post(anthropicMessagesUrl(config), headers, body)
            val reply = parseAnthropic(res)
            if (reply.text.isNotBlank()) lastText = reply.text
            if (reply.calls.isEmpty()) return reply.text
            // Preserve thinking blocks and their signatures verbatim; adaptive thinking models
            // reject tool-result follow-ups when those blocks are dropped or rewritten.
            messages.put(JSONObject().put("role", "assistant").put("content", reply.rawContent ?: JSONArray()))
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
