package com.xnotes.settings

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmModelTest {
    @Test fun defaultsHaveOneNamedProfileForBothRoles() {
        val p = Preferences()
        assertEquals(1, p.llmModels.size)
        assertEquals(LlmModel.DEFAULT_ID, p.llmModels.first().id)
        assertEquals(LlmModel.DEFAULT_ID, p.llmLightDefaultId)
        assertEquals(LlmModel.DEFAULT_ID, p.llmReasoningDefaultId)
        val loaded = Preferences.fromJson(JSONObject())
        assertEquals(p.llmModels, loaded.llmModels)
        assertEquals(p.llmLightDefaultId, loaded.llmLightDefaultId)
        assertEquals(p.llmReasoningDefaultId, loaded.llmReasoningDefaultId)
    }

    @Test fun multipleNamedModelsAndDefaultRolesRoundTrip() {
        val light = LlmModel("llm-light", "Fast local", "custom", "qwen2.5vl:3b", "http://localhost:11434/v1")
        val reasoning = LlmModel("llm-reasoning", "Math reasoner", "openai", "gpt-6.2-sol", "https://api.openai.com/v1")
        val p = Preferences(llmModels = listOf(light, reasoning), llmLightDefaultId = light.id, llmReasoningDefaultId = reasoning.id)
        val back = Preferences.fromJson(p.toJson())
        assertEquals(p, back)
        assertEquals(light, back.lightLlmModel())
        assertEquals(reasoning, back.reasoningLlmModel())
        assertFalse(p.toJson().toString().contains("api_key"))
    }

    @Test fun legacySingleModelSettingsMigrateToTheDefaultProfile() {
        val legacy = JSONObject()
            .put("latex_ai_provider", "custom")
            .put("latex_ai_model", "qwen2.5vl")
            .put("latex_ai_base_url", "http://192.168.1.10:11434/v1")
        val p = Preferences.fromJson(legacy)
        val model = p.llmModels.single()
        assertEquals(LlmModel.DEFAULT_ID, model.id)
        assertEquals("custom", model.provider)
        assertEquals("qwen2.5vl", model.model)
        assertEquals("http://192.168.1.10:11434/v1", model.baseUrl)
        assertEquals(model.id, p.llmLightDefaultId)
        assertEquals(model.id, p.llmReasoningDefaultId)
        assertEquals(p, Preferences.fromJson(p.toJson()))
    }

    @Test fun staleDefaultIdsFallBackToTheFirstSavedModel() {
        val json = JSONObject()
            .put("llm_models", org.json.JSONArray().put(JSONObject().put("id", "one").put("name", "One").put("provider", "gemini")))
            .put("llm_light_default", "missing")
            .put("llm_reasoning_default", "also-missing")
        val p = Preferences.fromJson(json)
        assertEquals("one", p.llmLightDefaultId)
        assertEquals("one", p.llmReasoningDefaultId)
        assertEquals("One", p.lightLlmModel()?.name)
    }

    @Test fun badModelEntriesAreIgnoredAndEmptyListIsPreserved() {
        val json = JSONObject()
            .put("llm_models", org.json.JSONArray()
                .put(JSONObject().put("id", "").put("name", "No id"))
                .put(JSONObject().put("id", "x").put("name", "  ").put("provider", "bogus")))
        val p = Preferences.fromJson(json)
        assertEquals(1, p.llmModels.size)
        val model = p.llmModels.single()
        assertEquals("x", model.id)
        assertEquals("Model", model.name)
        assertEquals("gemini", model.provider)
        assertEquals("x", p.llmLightDefaultId)
        assertEquals("x", p.llmReasoningDefaultId)
        assertTrue(model.toJson().has("base_url"))

        val empty = Preferences.fromJson(JSONObject().put("llm_models", org.json.JSONArray()))
        assertTrue(empty.llmModels.isEmpty())
        assertEquals("", empty.llmReasoningDefaultId)
        assertEquals("", empty.llmLightDefaultId)
    }

    @Test fun optimizationSettingsRoundTripAndClamp() {
        val p = Preferences(
            llmUseRag = false,
            llmRagChunkSize = 1200,
            llmRagTopK = 6,
            llmEmbedOnSave = false,
            llmLazyNoteTools = false,
            llmChatWindow = 8,
            llmRollingSummary = false,
            llmSendActiveSelection = false,
            llmExtractImagesOnce = false,
            llmStripHistoryImages = false,
            llmImageMaxDimPx = 768,
            llmImageLowDetail = true,
            llmPromptCaching = false,
            llmBackgroundModelRole = "reasoning",
            llmTrimFormatting = false,
            llmMaxOutputTokens = 2048,
            llmChatWidthFraction = 0.5f,
            llmChatHeightFraction = 0.6f,
            llmChatXFraction = 0.25f,
            llmChatYFraction = 0.75f,
            taskPaneWidthFraction = 0.52f,
            taskPaneHeightFraction = 0.58f,
            taskPaneXFraction = 0.4f,
            taskPaneYFraction = 0.3f,
        )
        val back = Preferences.fromJson(p.toJson())
        assertEquals(false, back.llmUseRag)
        assertEquals(1200, back.llmRagChunkSize)
        assertEquals(6, back.llmRagTopK)
        assertEquals(false, back.llmEmbedOnSave)
        assertEquals(false, back.llmLazyNoteTools)
        assertEquals(8, back.llmChatWindow)
        assertEquals(false, back.llmRollingSummary)
        assertEquals(false, back.llmSendActiveSelection)
        assertEquals(false, back.llmExtractImagesOnce)
        assertEquals(false, back.llmStripHistoryImages)
        assertEquals(768, back.llmImageMaxDimPx)
        assertEquals(true, back.llmImageLowDetail)
        assertEquals(false, back.llmPromptCaching)
        assertEquals("reasoning", back.llmBackgroundModelRole)
        assertEquals(false, back.llmTrimFormatting)
        assertEquals(2048, back.llmMaxOutputTokens)
        assertEquals(0.5f, back.llmChatWidthFraction)
        assertEquals(0.6f, back.llmChatHeightFraction)
        assertEquals(0.25f, back.llmChatXFraction)
        assertEquals(0.75f, back.llmChatYFraction)
        assertEquals(0.52f, back.taskPaneWidthFraction)
        assertEquals(0.58f, back.taskPaneHeightFraction)
        assertEquals(0.4f, back.taskPaneXFraction)
        assertEquals(0.3f, back.taskPaneYFraction)

        val wild = JSONObject()
            .put("llm_rag_chunk_size", 1)
            .put("llm_rag_top_k", 999)
            .put("llm_chat_window", 1)
            .put("llm_image_max_dim_px", 99999)
            .put("llm_max_output_tokens", 99999)
            .put("llm_background_model_role", "bogus")
            .put("llm_chat_width_fraction", 99.0)
            .put("llm_chat_height_fraction", -1.0)
            .put("llm_chat_x_fraction", 99.0)
            .put("llm_chat_y_fraction", -99.0)
            .put("task_pane_width_fraction", 99.0)
            .put("task_pane_height_fraction", -1.0)
            .put("task_pane_x_fraction", 99.0)
            .put("task_pane_y_fraction", -99.0)
        val clamped = Preferences.fromJson(wild)
        assertEquals(200, clamped.llmRagChunkSize)
        assertEquals(10, clamped.llmRagTopK)
        assertEquals(2, clamped.llmChatWindow)
        assertEquals(2048, clamped.llmImageMaxDimPx)
        assertEquals(8192, clamped.llmMaxOutputTokens)
        assertEquals("light", clamped.llmBackgroundModelRole)
        assertEquals(Preferences.LLM_CHAT_WIDTH_MAX, clamped.llmChatWidthFraction)
        assertEquals(Preferences.LLM_CHAT_HEIGHT_MIN, clamped.llmChatHeightFraction)
        assertEquals(1f, clamped.llmChatXFraction)
        assertEquals(0f, clamped.llmChatYFraction)
        assertEquals(Preferences.TASK_PANE_WIDTH_MAX, clamped.taskPaneWidthFraction)
        assertEquals(Preferences.TASK_PANE_HEIGHT_MIN, clamped.taskPaneHeightFraction)
        assertEquals(1f, clamped.taskPaneXFraction)
        assertEquals(0f, clamped.taskPaneYFraction)
    }

    @Test fun retiredModelDefaultsUpgradeToCurrentProviderModels() {
        assertEquals("gemini-3.5-flash-lite", LlmModel.DEFAULT_GEMINI_MODEL)
        assertEquals("gpt-6-luna", LlmModel.DEFAULT_OPENAI_MODEL)
        assertEquals("claude-sonnet-5-5", LlmModel.DEFAULT_ANTHROPIC_MODEL)
        assertEquals(LlmModel.DEFAULT_GEMINI_MODEL, LlmModel.defaultModel("gemini"))
        assertEquals(LlmModel.DEFAULT_OPENAI_MODEL, LlmModel.defaultModel("openai"))
        assertEquals(LlmModel.DEFAULT_ANTHROPIC_MODEL, LlmModel.defaultModel("anthropic"))
        assertEquals(LlmModel.DEFAULT_GEMINI_MODEL, LlmModel.normalizeModel("gemini", "gemini-2.0-flash"))
        assertEquals(LlmModel.DEFAULT_GEMINI_MODEL, LlmModel.normalizeModel("gemini", "gemini-2.5-pro"))
        assertEquals(LlmModel.DEFAULT_GEMINI_MODEL, LlmModel.normalizeModel("gemini", "gemini-3.1-flash-lite-preview"))
        assertEquals("gemini-3.8-flash", LlmModel.normalizeModel("gemini", "gemini-3.7-flash"))
        assertEquals("gemini-3.6-flash", LlmModel.normalizeModel("gemini", "gemini-3.5-flash"))
        assertEquals(LlmModel.DEFAULT_OPENAI_MODEL, LlmModel.normalizeModel("openai", "gpt-4o-mini"))
        assertEquals(LlmModel.DEFAULT_OPENAI_MODEL, LlmModel.normalizeModel("openai", "gpt-5-mini"))
        assertEquals(LlmModel.DEFAULT_OPENAI_MODEL, LlmModel.normalizeModel("openai", "o3"))
        assertEquals(LlmModel.DEFAULT_ANTHROPIC_MODEL, LlmModel.normalizeModel("anthropic", "claude-sonnet-4-5"))
        assertEquals(LlmModel.DEFAULT_ANTHROPIC_MODEL, LlmModel.normalizeModel("anthropic", "claude-sonnet-4-5-20250929"))
        assertEquals("gemini-3.8-flash", LlmModel.normalizeModel("gemini", "gemini-3.8-flash"))
        assertEquals("gpt-6.2-sol", LlmModel.normalizeModel("openai", "gpt-6.2-sol"))
        assertEquals("local-model", LlmModel.normalizeModel("custom", "local-model"))

        val saved = JSONObject()
            .put("id", "old")
            .put("name", "Old default")
            .put("provider", "gemini")
            .put("model", "gemini-2.0-flash")
        val loaded = LlmModel.fromJson(saved)!!
        assertEquals(LlmModel.DEFAULT_GEMINI_MODEL, loaded.model)

        val legacy = Preferences.fromJson(JSONObject().put("latex_ai_provider", "gemini").put("latex_ai_model", "gemini-2.0-flash"))
        assertEquals(LlmModel.DEFAULT_GEMINI_MODEL, legacy.llmModels.single().model)
    }
}
