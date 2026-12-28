package com.xnotes.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Stroke
import com.xnotes.core.text.RecognizedLatex
import com.xnotes.settings.Preferences
import com.xnotes.sync.SecureBlob
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * Handwriting to LaTeX through a user-configured OpenAI-compatible chat-completions endpoint.
 * The rendered handwriting image and prompt leave the device only when this option is selected
 * and the user invokes Convert to math / Send to Math Studio. The API key is stored encrypted
 * with [SecureBlob] (AndroidKeyStore AES-256-GCM) and never enters settings backups.
 */
object MathLlm {

    const val DEFAULT_PROMPT = "Transcribe the handwritten math in this image to LaTeX. " +
        "Reply with only the LaTeX, without $ or \\[ \\] delimiters and without any explanation."

    private fun blob(context: Context) = SecureBlob(context, "math_llm_secure", "n_notes_math_llm_key", "key")

    fun key(context: Context): String = blob(context).load().orEmpty()

    fun setKey(context: Context, key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) blob(context).clear() else blob(context).save(trimmed)
    }

    fun ready(context: Context, prefs: Preferences): Boolean =
        prefs.mathLlmUrl.isNotBlank() && prefs.mathLlmModel.isNotBlank()

    /** Read [strokes] (inside [bounds]) as LaTeX. Blocks on the network; call off the main thread. */
    fun recognize(context: Context, strokes: List<Stroke>, bounds: Rect, prefs: Preferences): String {
        if (strokes.none { it.sampleCount > 0 }) return ""
        val bmp = MathOcr.inkBitmap(strokes, bounds, 24)
        val png = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bmp.recycle()
        return recognizePng(context, png, prefs)
    }

    /** Send one PNG and return the reading; throws with the server's message when it fails. */
    fun recognizePng(context: Context, png: ByteArray, prefs: Preferences): String {
        val image = Base64.getEncoder().encodeToString(png)
        val prompt = prefs.mathLlmPrompt.ifBlank { DEFAULT_PROMPT }
        val model = prefs.mathLlmModel.trim()
        val (code, text) = post(context, prefs.mathLlmUrl, request(model, prompt, image, tuned = true))
            // Reasoning models can refuse temperature and max_tokens; ask again without them.
            .takeIf { it.first != 400 } ?: post(context, prefs.mathLlmUrl, request(model, prompt, image, tuned = false))
        if (code !in 200..299) error(errorMessage(code, text))
        return reply(text)
    }

    private const val MAX_RESPONSE_BYTES = 8L shl 20

    private fun post(context: Context, url: String, body: JSONObject): Pair<Int, String> {
        val target = endpoint(url)
        if (insecure(target)) throw java.io.IOException("HTTPS is required for this math endpoint.")
        val conn = URL(target).openConnection() as HttpURLConnection
        try {
            // Authorization header must not follow redirects to another origin.
            conn.instanceFollowRedirects = false
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 90_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            key(context).trim().takeIf { it.isNotEmpty() }?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code in 300..399) return code to "request redirected; redirects are not followed"
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.use { com.xnotes.format.BoundedInput.readAtMost(it, MAX_RESPONSE_BYTES) }
                ?.let { String(it, Charsets.UTF_8) }.orEmpty()
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    /** `{base}/chat/completions`, whether or not the user typed the trailing slash or the whole path. */
    internal fun endpoint(base: String): String {
        val b = base.trim().trimEnd('/')
        return if (b.endsWith("/chat/completions")) b else "$b/chat/completions"
    }

    internal fun request(model: String, prompt: String, pngBase64: String, tuned: Boolean): JSONObject = JSONObject()
        .put("model", model)
        .apply {
            if (tuned) put("temperature", 0).put("max_tokens", 512)
        }
        .put(
            "messages",
            JSONArray().put(
                JSONObject().put("role", "user").put(
                    "content",
                    JSONArray()
                        .put(JSONObject().put("type", "text").put("text", prompt))
                        .put(
                            JSONObject().put("type", "image_url")
                                .put("image_url", JSONObject().put("url", "data:image/png;base64,$pngBase64")),
                        ),
                ),
            ),
        )

    /** The reply's LaTeX: first choice's content without fences or math delimiters. */
    internal fun reply(json: String): String {
        val root = JSONObject(json)
        val choices = root.getJSONArray("choices")
        if (choices.length() == 0) return ""
        val choice = choices.getJSONObject(0)
        val message = choice.optJSONObject("message")
        val content = when {
            message == null -> choice.optString("text", "")
            message.isNull("content") -> ""
            else -> when (val c = message.opt("content")) {
                is String -> c
                is JSONArray -> buildString {
                    for (i in 0 until c.length()) {
                        val part = c.optJSONObject(i) ?: continue
                        if (part.optString("type", "text") == "text") append(part.optString("text", ""))
                    }
                }
                else -> ""
            }
        }
        if (content.isBlank()) return ""
        val t = content.trim()
        val unfenced = if (!t.startsWith("```")) t else {
            val nl = t.indexOf('\n')
            if (nl < 0) t.removePrefix("```").removeSuffix("```").trim()
            else t.substring(nl + 1).removeSuffix("```").trim()
        }
        val stripped = when {
            unfenced.startsWith("$$") && unfenced.endsWith("$$") && unfenced.length > 4 -> unfenced.substring(2, unfenced.length - 2)
            unfenced.startsWith("\\[") && unfenced.endsWith("\\]") && unfenced.length > 4 -> unfenced.substring(2, unfenced.length - 2)
            unfenced.startsWith("\\(") && unfenced.endsWith("\\)") && unfenced.length > 4 -> unfenced.substring(2, unfenced.length - 2)
            unfenced.startsWith("$") && unfenced.endsWith("$") && unfenced.length > 2 -> unfenced.substring(1, unfenced.length - 1)
            else -> unfenced
        }
        return RecognizedLatex.clean(stripped.trim())
    }

    /** A plain-HTTP URL to a host outside the local network, where the key and handwriting travel unencrypted. */
    fun insecure(url: String): Boolean {
        val u = url.trim().lowercase()
        if (!u.startsWith("http://")) return false
        val authority = u.removePrefix("http://").substringBefore('/').substringBefore('?')
        val host = if (authority.startsWith("[")) authority.substringBefore("]").trim('[', ']') else authority.substringBefore(':')
        val ip = Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(host)
        val private = host == "localhost" || host == "::1" || host.endsWith(".local") ||
            ip && (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") ||
                Regex("""^172\.(1[6-9]|2\d|3[01])\.""").containsMatchIn(host))
        return !private
    }

    internal fun errorMessage(code: Int, body: String): String {
        val message = runCatching {
            val o = JSONObject(body)
            o.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: o.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
        return "HTTP $code" + (message?.let { ": $it" } ?: "")
    }

    /** A small generated formula image for the Settings test button; never leaves the device except on Test. */
    fun samplePng(): ByteArray {
        val bmp = Bitmap.createBitmap(420, 120, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 42f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.ITALIC)
        }
        canvas.drawText("x^2 + y^2 = 1", 34f, 76f, paint)
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().also { bmp.recycle() }
    }
}
