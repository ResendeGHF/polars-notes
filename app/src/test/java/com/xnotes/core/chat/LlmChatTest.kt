package com.xnotes.core.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmChatTest {
    @Test fun pageSpecAcceptsRangesListsAndEmpty() {
        assertEquals(listOf(0, 1, 2), LlmChat.resolvePages("1-3", 10))
        assertEquals(listOf(0, 2, 4), LlmChat.resolvePages("1, 3, 5", 10))
        assertEquals(emptyList<Int>(), LlmChat.resolvePages("", 10))
        assertEquals(listOf(0, 1), LlmChat.resolvePages("1, 2, 99", 2))
        assertEquals("1-3, 5", LlmChat.describePages(listOf(0, 1, 2, 4)))
        assertEquals("7", LlmChat.defaultPageSpec(7))
        assertEquals("", LlmChat.defaultPageSpec(0))
        assertFalse(LlmChat.attachmentsAsPdf(5))
        assertTrue(LlmChat.attachmentsAsPdf(6))
    }

    @Test fun promptIncludesMarkdownInstructionAndBoundsHistory() {
        val history = listOf(
            LlmChatMessage(LlmChatRole.USER, "hello"),
            LlmChatMessage(LlmChatRole.ASSISTANT, "**hi**", "Model"),
            LlmChatMessage(LlmChatRole.USER, "old"),
        )
        val p = LlmChat.buildPrompt(history, "What is x?", window = 2, rollingSummary = false, trimFormatting = true)
        assertTrue(p.contains("Markdown"))
        assertTrue(p.contains("Conversation so far"))
        assertTrue(p.contains("What is x?"))
        assertFalse(p.contains("hello"))
        assertTrue(p.length < 10_000)
    }

    @Test fun rollingSummaryKeepsAnOlderContextParagraph() {
        val history = (1..8).map { LlmChatMessage(LlmChatRole.USER, "message $it") }
        val p = LlmChat.buildPrompt(history, "now", window = 2, rollingSummary = true, trimFormatting = true)
        assertTrue(p.contains("Earlier conversation summary"))
        assertTrue(p.contains("message 1"))
        assertTrue(p.contains("User: message 8"))
    }
}
