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
        val DEFAULT = LlmModel(id = DEFAULT_ID, name = "Default", provider = "gemini")
        val PROVIDERS = setOf("gemini", "openai", "anthropic", "custom")

        fun newId(): String = "llm-" + UUID.randomUUID().toString()

        fun fromJson(o: JSONObject): LlmModel? {
            val id = o.optString("id").trim().ifEmpty { return null }
            val provider = o.optString("provider", "gemini").takeIf { it in PROVIDERS } ?: "gemini"
            return LlmModel(
                id = id,
                name = o.optString("name").trim().ifEmpty { "Model" },
                provider = provider,
                model = o.optString("model", "").trim(),
                baseUrl = o.optString("base_url", "").trim(),
            )
        }
    }
}
