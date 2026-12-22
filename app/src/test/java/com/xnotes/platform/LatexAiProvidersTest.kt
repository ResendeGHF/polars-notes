package com.xnotes.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexAiProvidersTest {

    @Test fun unknownProviderFallsBackToGemini() {
        assertEquals(LatexAiProvider.GEMINI, LatexAiProvider.ofId("gemini"))
        assertEquals(LatexAiProvider.OPENAI, LatexAiProvider.ofId("openai"))
        assertEquals(LatexAiProvider.ANTHROPIC, LatexAiProvider.ofId("anthropic"))
        assertEquals(LatexAiProvider.CUSTOM, LatexAiProvider.ofId("custom"))
        assertEquals(LatexAiProvider.GEMINI, LatexAiProvider.ofId("bogus"))
        assertEquals(LatexAiProvider.GEMINI, LatexAiProvider.ofId(""))
    }

    @Test fun builtInsHaveDefaultsCustomHasNone() {
        for (p in listOf(LatexAiProvider.GEMINI, LatexAiProvider.OPENAI, LatexAiProvider.ANTHROPIC)) {
            assertTrue(LatexAiConfig.defaultModel(p).isNotEmpty())
            assertTrue(LatexAiConfig.defaultBaseUrl(p).isNotEmpty())
        }
        assertEquals("", LatexAiConfig.defaultModel(LatexAiProvider.CUSTOM))
        assertEquals("", LatexAiConfig.defaultBaseUrl(LatexAiProvider.CUSTOM))
    }

    @Test fun onlyGeminiAndClaudeRequireAKey() {
        assertTrue(LatexAiConfig.needsApiKey(LatexAiProvider.GEMINI))
        assertTrue(LatexAiConfig.needsApiKey(LatexAiProvider.ANTHROPIC))
        assertFalse(LatexAiConfig.needsApiKey(LatexAiProvider.OPENAI))
        assertFalse(LatexAiConfig.needsApiKey(LatexAiProvider.CUSTOM))
    }

    @Test fun readNoteToolSchemaNamesTheNoteIdArgument() {
        val tool = VlmClient.readNoteTool()
        assertEquals("read_note", tool.name)
        assertTrue(tool.description.contains("note_id"))
        assertEquals("object", tool.parameters.optString("type"))
        assertTrue(tool.parameters.optJSONObject("properties")?.has("note_id") == true)
        assertEquals("note_id", tool.parameters.optJSONArray("required")?.optString(0))
    }

    @Test fun outputTokenBudgetIsClampedToConfigCeiling() {
        val cfg = LatexAiConfig(LatexAiProvider.GEMINI, "key", "model", "", maxOutputTokens = 500)
        assertEquals(500, cfg.effectiveOutputTokens(4096))
        assertEquals(64, cfg.effectiveOutputTokens(1))
        val high = LatexAiConfig(LatexAiProvider.GEMINI, "key", "model", "", maxOutputTokens = 99999)
        assertEquals(8192, high.effectiveOutputTokens(99999))
    }
}
