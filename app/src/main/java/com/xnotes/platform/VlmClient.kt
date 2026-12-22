package com.xnotes.platform

import android.content.Context
import com.xnotes.core.text.VlmLatex
import com.xnotes.core.text.VlmMarkdown
import java.io.ByteArrayOutputStream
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
    /** Add a cache breakpoint to Anthropic's static text prompt block when supported. */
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

/**
 * Sends page renders to the user's vision-model provider and returns cleaned LaTeX.
 * Blocks on HTTP; call off the main thread. Throws with the provider's own message
 * when the call fails, so the export dialog can report it.
 */
object VlmClient {

    /** The document format a page is converted to; the transport is identical, only the prompt and cleanup differ. */
    enum class VlmFormat { LATEX, MARKDOWN }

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
     * return its raw text. The trace auto-tuner uses this with a JSON
     * contract; parsing stays with the caller. Blocks on HTTP; call off the
     * main thread. Throws with the provider's own message on failure.
     */
    fun askRaw(png: ByteArray, prompt: String, config: LatexAiConfig, maxTokens: Int = 1024): String {
        if (config.apiKey.isBlank() && LatexAiConfig.needsApiKey(config.provider)) throw IllegalStateException("missing API key")
        return callProvider(listOf(png), null, prompt, config, maxTokens = config.effectiveOutputTokens(maxTokens))
    }

    /**
     * Multi-turn chatbot request: [prompt] plus zero or more page images, or a single PDF made from
     * the selected pages. Blocks on HTTP; call off the main thread.
     */
    fun chat(
        prompt: String,
        images: List<ByteArray>,
        pdf: ByteArray?,
        config: LatexAiConfig,
        maxTokens: Int = config.maxOutputTokens,
    ): String {
        if (config.apiKey.isBlank() && LatexAiConfig.needsApiKey(config.provider)) throw IllegalStateException("missing API key")
        if (prompt.isBlank() && images.isEmpty() && pdf == null) throw IllegalStateException("empty request")
        return callProvider(images, pdf, prompt, config, maxTokens = config.effectiveOutputTokens(maxTokens))
    }

    /** Shared transport: prompt + image(s) or one PDF to whichever provider [config] names. */
    private fun callProvider(
        images: List<ByteArray>,
        pdf: ByteArray?,
        prompt: String,
        config: LatexAiConfig,
        maxTokens: Int,
    ): String = when (config.provider) {
        LatexAiProvider.GEMINI -> callGemini(images, pdf, prompt, config, maxTokens)
        LatexAiProvider.ANTHROPIC -> callAnthropic(images, pdf, prompt, config, maxTokens)
        // Custom endpoints speak the OpenAI chat-completions format by contract.
        LatexAiProvider.OPENAI, LatexAiProvider.CUSTOM -> callOpenAi(images, pdf, prompt, config, maxTokens)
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

    private fun callGemini(images: List<ByteArray>, pdf: ByteArray?, prompt: String, config: LatexAiConfig, maxTokens: Int): String {
        val model = config.model.ifBlank { LatexAiConfig.defaultModel(LatexAiProvider.GEMINI) }
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.GEMINI) }.trimEnd('/')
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
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject()
                .put("maxOutputTokens", maxTokens)
                .put("temperature", 0.1))
        val res = post("$base/models/$model:generateContent?key=${config.apiKey}", emptyMap(), body)
        val outParts = res.optJSONArray("candidates")
            ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IllegalStateException("empty Gemini response")
        return buildString {
            for (i in 0 until outParts.length()) append(outParts.optJSONObject(i)?.optString("text").orEmpty())
        }
    }

    private fun callOpenAi(images: List<ByteArray>, pdf: ByteArray?, prompt: String, config: LatexAiConfig, maxTokens: Int): String {
        val model = config.model.ifBlank { LatexAiConfig.defaultModel(LatexAiProvider.OPENAI) }
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.OPENAI) }.trimEnd('/')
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
        val body = JSONObject()
            .put("model", model)
            .put("temperature", 0.1)
            .put("max_tokens", maxTokens)
            .put("messages", JSONArray().put(JSONObject()
                .put("role", "user")
                .put("content", content)))
        val headers = if (config.apiKey.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer ${config.apiKey}")
        val res = post("$base/chat/completions", headers, body)
        val message = res.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw IllegalStateException("empty model response")
        when (val contentValue = message.opt("content")) {
            is String -> return contentValue
            is JSONArray -> return buildString {
                for (i in 0 until contentValue.length()) {
                    val p = contentValue.optJSONObject(i)
                    if (p?.optString("type") == "text") append(p.optString("text"))
                }
            }
        }
        throw IllegalStateException("empty model response")
    }

    private fun callAnthropic(images: List<ByteArray>, pdf: ByteArray?, prompt: String, config: LatexAiConfig, maxTokens: Int): String {
        val model = config.model.ifBlank { LatexAiConfig.defaultModel(LatexAiProvider.ANTHROPIC) }
        val base = config.baseUrl.ifBlank { LatexAiConfig.defaultBaseUrl(LatexAiProvider.ANTHROPIC) }.trimEnd('/')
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
        if (config.promptCache) textBlock.put("cache_control", JSONObject().put("type", "ephemeral"))
        content.put(textBlock)
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", maxTokens)
            .put("messages", JSONArray().put(JSONObject()
                .put("role", "user")
                .put("content", content)))
        val res = post(
            "$base/v1/messages",
            mapOf("x-api-key" to config.apiKey, "anthropic-version" to "2023-06-01"),
            body,
        )
        val outContent = res.optJSONArray("content") ?: throw IllegalStateException("empty Claude response")
        return buildString {
            for (i in 0 until outContent.length()) {
                val block = outContent.optJSONObject(i)
                if (block?.optString("type") == "text") append(block.optString("text"))
            }
        }
    }
}
