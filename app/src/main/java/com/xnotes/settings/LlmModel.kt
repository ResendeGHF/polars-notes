package com.xnotes.settings

import org.json.JSONObject
import java.util.UUID

/**
 * One saved vision/LLM configuration. [apiKey] is deliberately not part of this model: keys stay
 * in the private [com.xnotes.platform.LatexAiKeys] store and never enter settings backups.
 */
data class LlmModel(
    val id: String,
    val name: String,
    val provider: String = "gemini",
    val model: String = "",
    val baseUrl: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("provider", provider)
        .put("model", model)
        .put("base_url", baseUrl)

    companion object {
        const val DEFAULT_ID = "default"
        /**
         * Current stable provider models. The Gemini default is a Flash-Lite model because it
         * keeps the much larger free-tier daily/minute request quotas (500 RPD / 15 RPM vs
         * 20 RPD / 5 RPM on 3.8 Flash), which avoids "quota exceeded" on ordinary note work.
         */
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_OPENAI_MODEL = "gpt-6-luna"
        const val DEFAULT_ANTHROPIC_MODEL = "claude-sonnet-5-5"
        val DEFAULT = LlmModel(id = DEFAULT_ID, name = "Default", provider = "gemini")
        val PROVIDERS = setOf("gemini", "openai", "anthropic", "custom")

        fun newId(): String = "llm-" + UUID.randomUUID().toString()

        fun defaultModel(provider: String): String = when (provider) {
            "gemini" -> DEFAULT_GEMINI_MODEL
            "openai" -> DEFAULT_OPENAI_MODEL
            "anthropic" -> DEFAULT_ANTHROPIC_MODEL
            else -> ""
        }

        /**
         * Upgrade retired or quota-restricted model IDs saved by older builds to the current free-tier
         * model for that provider. Unrecognised/custom model names are preserved exactly.
         */
        fun normalizeModel(provider: String, model: String): String {
            val m = model.trim()
            if (m.isEmpty()) return m
            val key = m.lowercase()
            return when (provider) {
                "gemini" -> when {
                    key.startsWith("gemini-1.") || key.startsWith("gemini-2.") ||
                        key == "gemini-pro" || key.startsWith("gemini-pro-") ||
                        key == "gemini-3.1-flash-lite-preview" -> DEFAULT_GEMINI_MODEL

                    // Deprecated models whose API IDs already auto-route to their successor.
                    key == "gemini-3.7-flash" -> "gemini-3.8-flash"
                    key == "gemini-3.5-flash" -> "gemini-3.6-flash"
                    else -> m
                }

                "openai" -> if (
                    key.startsWith("gpt-4") || key.startsWith("gpt-3.") ||
                    key.startsWith("o1") || key.startsWith("o3") || key.startsWith("o4") ||
                    key == "gpt-5" || key.startsWith("gpt-5-")
                ) DEFAULT_OPENAI_MODEL else m

                "anthropic" -> if (
                    key.startsWith("claude-2") || key.startsWith("claude-3") ||
                    key.startsWith("claude-sonnet-4-5") ||
                    key == "claude-sonnet-4" || key == "claude-sonnet-4-20250514" ||
                    key == "claude-opus-4-20250514" || key.startsWith("claude-opus-4-1")
                ) DEFAULT_ANTHROPIC_MODEL else m

                else -> m
            }
        }

        fun fromJson(o: JSONObject): LlmModel? {
            val id = o.optString("id").trim().ifEmpty { return null }
            val provider = o.optString("provider", "gemini").takeIf { it in PROVIDERS } ?: "gemini"
            return LlmModel(
                id = id,
                name = o.optString("name").trim().ifEmpty { "Model" },
                provider = provider,
                model = normalizeModel(provider, o.optString("model", "")),
                baseUrl = o.optString("base_url", "").trim(),
            )
        }
    }
}
