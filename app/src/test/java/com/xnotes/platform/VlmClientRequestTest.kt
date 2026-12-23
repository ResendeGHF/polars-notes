package com.xnotes.platform

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VlmClientRequestTest {
    private fun cfg(
        provider: LatexAiProvider,
        model: String = "",
        baseUrl: String = "",
        key: String = "test-key",
    ) = LatexAiConfig(provider, key, model, baseUrl)

    @Test fun urlsAvoidDuplicatedVersionSegmentsAndDoNotExposeGeminiKeys() {
        val gemini = VlmClient.geminiGenerateContentUrl(cfg(LatexAiProvider.GEMINI))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent",
            gemini,
        )
        assertFalse(gemini.contains("key="))
        assertEquals(
            "https://proxy.example.com/v1beta/models/custom:generateContent",
            VlmClient.geminiGenerateContentUrl(
                cfg(LatexAiProvider.GEMINI, "custom", "https://proxy.example.com/"),
            ),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/x:generateContent",
            VlmClient.geminiGenerateContentUrl(
                cfg(LatexAiProvider.GEMINI, "x", "https://generativelanguage.googleapis.com/v1beta/"),
            ),
        )

        assertEquals("https://api.openai.com/v1/chat/completions", VlmClient.openAiChatUrl(cfg(LatexAiProvider.OPENAI)))
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            VlmClient.openAiChatUrl(cfg(LatexAiProvider.OPENAI, baseUrl = "https://api.openai.com")),
        )
        assertEquals(
            "http://localhost:11434/v1/chat/completions",
            VlmClient.openAiChatUrl(cfg(LatexAiProvider.CUSTOM, "qwen", "http://localhost:11434/v1/")),
        )

        assertEquals("https://api.anthropic.com/v1/messages", VlmClient.anthropicMessagesUrl(cfg(LatexAiProvider.ANTHROPIC)))
        assertEquals(
            "https://api.anthropic.com/v1/messages",
            VlmClient.anthropicMessagesUrl(cfg(LatexAiProvider.ANTHROPIC, baseUrl = "https://api.anthropic.com/v1/")),
        )
        assertEquals(
            "https://claude-proxy.example.com/v1/messages",
            VlmClient.anthropicMessagesUrl(
                cfg(LatexAiProvider.ANTHROPIC, baseUrl = "https://claude-proxy.example.com"),
            ),
        )
    }

    @Test fun geminiBodyUsesLowThinkingExceptFlashLiteAndUppercasesSchemaTypes() {
        val tool = VlmTool(
            "read_note",
            "Read a note",
            JSONObject()
                .put("type", "object")
                .put("properties", JSONObject().put("note_id", JSONObject().put("type", "string")))
                .put("required", JSONArray().put("note_id")),
        )
        val body = VlmClient.geminiBody(
            JSONArray(),
            cfg(LatexAiProvider.GEMINI, "gemini-3.8-flash"),
            700,
            "system instructions",
            listOf(tool),
            VlmClient.geminiThinkingLevel("gemini-3.8-flash"),
        )
        val generation = body.getJSONObject("generationConfig")
        assertEquals(700, generation.getInt("maxOutputTokens"))
        assertEquals("low", generation.getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertEquals(
            "system instructions",
            body.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text"),
        )
        val schema = body.getJSONArray("tools").getJSONObject(0)
            .getJSONArray("functionDeclarations").getJSONObject(0).getJSONObject("parameters")
        assertEquals("OBJECT", schema.getString("type"))
        assertEquals("STRING", schema.getJSONObject("properties").getJSONObject("note_id").getString("type"))

        assertNull(VlmClient.geminiThinkingLevel("gemini-3.5-flash-lite"))
        assertNull(VlmClient.geminiThinkingLevel("gemini-3.1-flash-lite"))
        assertEquals("low", VlmClient.geminiThinkingLevel("gemini-3.6-flash"))
        assertEquals("low", VlmClient.geminiThinkingLevel("gemini-4-hydrogen"))
        val liteBody = VlmClient.geminiBody(
            JSONArray(),
            cfg(LatexAiProvider.GEMINI),
            700,
            null,
            emptyList(),
            VlmClient.geminiThinkingLevel("gemini-3.5-flash-lite"),
        )
        assertNull(liteBody.getJSONObject("generationConfig").optJSONObject("thinkingConfig"))
    }

    @Test fun openAiBodyUsesModernFieldsAndReasoningControls() {
        val messages = JSONArray()
        val tools = listOf(VlmClient.readNoteTool())

        val toolsBody = VlmClient.openAiBody(messages, cfg(LatexAiProvider.OPENAI), 4096, tools)
        assertEquals("gpt-6-luna", toolsBody.getString("model"))
        assertEquals(4096, toolsBody.getInt("max_completion_tokens"))
        assertFalse(toolsBody.has("max_tokens"))
        assertFalse(toolsBody.has("temperature"))
        assertEquals("none", toolsBody.getString("reasoning_effort"))
        assertTrue(toolsBody.getJSONArray("tools").length() == 1)

        assertEquals("none", VlmClient.openAiBody(messages, cfg(LatexAiProvider.OPENAI), 768, emptyList()).getString("reasoning_effort"))
        assertEquals("low", VlmClient.openAiBody(messages, cfg(LatexAiProvider.OPENAI), 4096, emptyList()).getString("reasoning_effort"))
        assertEquals(
            "low",
            VlmClient.openAiBody(
                messages,
                cfg(LatexAiProvider.OPENAI, "gpt-6.2-sol"),
                4096,
                tools,
            ).getString("reasoning_effort"),
        )

        val custom = VlmClient.openAiBody(
            messages,
            cfg(LatexAiProvider.CUSTOM, "qwen2.5vl", "http://localhost:11434/v1"),
            1024,
            emptyList(),
        )
        assertEquals("qwen2.5vl", custom.getString("model"))
        assertEquals(1024, custom.getInt("max_tokens"))
        assertEquals(0.1, custom.getDouble("temperature"), 0.0001)
        assertFalse(custom.has("max_completion_tokens"))
        assertFalse(custom.has("reasoning_effort"))
    }

    @Test fun anthropicBodyDisablesUpfrontThinkingAndSetsLowEffort() {
        val messages = JSONArray().put(JSONObject().put("role", "user").put("content", "hi"))
        val body = VlmClient.anthropicBody(messages, cfg(LatexAiProvider.ANTHROPIC), 1024, "system", emptyList())
        assertEquals("claude-sonnet-5-5", body.getString("model"))
        assertEquals(1024, body.getInt("max_tokens"))
        assertEquals("between_tools", body.getJSONObject("thinking").getString("type"))
        assertEquals("low", body.getJSONObject("output_config").getString("effort"))
        assertFalse(body.has("temperature"))
        assertEquals(
            "ephemeral",
            body.getJSONArray("system").getJSONObject(0).getJSONObject("cache_control").getString("type"),
        )

        val old = VlmClient.anthropicBody(
            messages,
            cfg(LatexAiProvider.ANTHROPIC, "claude-sonnet-4-6"),
            1024,
            null,
            emptyList(),
        )
        assertFalse(old.has("thinking"))
        assertFalse(old.has("output_config"))

        assertEquals("disabled", VlmClient.anthropicThinking("claude-haiku-5-5")?.getString("type"))
        assertEquals("disabled", VlmClient.anthropicThinking("claude-sonnet-5")?.getString("type"))
        assertNull(VlmClient.anthropicThinking("claude-sonnet-5-6"))
        assertNull(VlmClient.anthropicThinking("claude-opus-5-5"))
        assertEquals("low", VlmClient.anthropicOutputConfig("claude-opus-5-5")?.getString("effort"))
        assertNull(VlmClient.anthropicOutputConfig("claude-sonnet-4-6"))
    }

    @Test fun parsersExtractTextToolsAndReportEmptyLengthResponses() {
        val gemini = VlmClient.parseGemini(
            JSONObject().put(
                "candidates",
                JSONArray().put(
                    JSONObject()
                        .put(
                            "content",
                            JSONObject().put(
                                "parts",
                                JSONArray()
                                    .put(JSONObject().put("thought", true).put("text", "hidden"))
                                    .put(JSONObject().put("text", "visible"))
                                    .put(
                                        JSONObject().put(
                                            "functionCall",
                                            JSONObject().put("name", "read_note")
                                                .put("args", JSONObject().put("note_id", "n1")),
                                        ),
                                    ),
                            ),
                        )
                        .put("finishReason", "STOP"),
                ),
            ),
        )
        assertEquals("visible", gemini.text)
        assertEquals(1, gemini.calls.size)
        assertEquals("read_note", gemini.calls[0].name)
        assertEquals("n1", gemini.calls[0].args.getString("note_id"))

        val geminiEmpty = JSONObject().put(
            "candidates",
            JSONArray().put(
                JSONObject()
                    .put(
                        "content",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("thought", true).put("text", "only thoughts")),
                        ),
                    )
                    .put("finishReason", "MAX_TOKENS"),
            ),
        )
        val geminiFailure = runCatching { VlmClient.parseGemini(geminiEmpty) }.exceptionOrNull()
        assertTrue(geminiFailure?.message.orEmpty().contains("MAX_TOKENS"))

        val openAi = VlmClient.parseOpenAi(
            JSONObject().put(
                "choices",
                JSONArray().put(
                    JSONObject()
                        .put(
                            "message",
                            JSONObject()
                                .put("role", "assistant")
                                .put("content", "hello")
                                .put(
                                    "tool_calls",
                                    JSONArray().put(
                                        JSONObject()
                                            .put("id", "call_1")
                                            .put(
                                                "function",
                                                JSONObject().put("name", "read_note")
                                                    .put("arguments", "{\"note_id\":\"n2\"}"),
                                            ),
                                    ),
                                ),
                        )
                        .put("finish_reason", "tool_calls"),
                ),
            ),
        )
        assertEquals("hello", openAi.text)
        assertEquals("n2", openAi.calls.single().args.getString("note_id"))

        val openAiEmpty = JSONObject().put(
            "choices",
            JSONArray().put(
                JSONObject()
                    .put("message", JSONObject().put("role", "assistant").put("content", ""))
                    .put("finish_reason", "length"),
            ),
        )
        val openAiFailure = runCatching { VlmClient.parseOpenAi(openAiEmpty) }.exceptionOrNull()
        assertTrue(openAiFailure?.message.orEmpty().contains("length"))

        val anthropic = VlmClient.parseAnthropic(
            JSONObject().put(
                "content",
                JSONArray()
                    .put(JSONObject().put("type", "thinking").put("thinking", "").put("signature", "sig"))
                    .put(JSONObject().put("type", "text").put("text", "answer"))
                    .put(
                        JSONObject().put("type", "tool_use").put("id", "toolu_1")
                            .put("name", "read_note").put("input", JSONObject().put("note_id", "n3")),
                    ),
            ).put("stop_reason", "tool_use"),
        )
        assertEquals("answer", anthropic.text)
        assertEquals("n3", anthropic.calls.single().args.getString("note_id"))
        assertEquals(3, anthropic.rawContent?.length())

        val anthropicEmpty = JSONObject()
            .put("content", JSONArray().put(JSONObject().put("type", "thinking").put("thinking", "")))
            .put("stop_reason", "max_tokens")
        val anthropicFailure = runCatching { VlmClient.parseAnthropic(anthropicEmpty) }.exceptionOrNull()
        assertTrue(anthropicFailure?.message.orEmpty().contains("max_tokens"))
    }
}
