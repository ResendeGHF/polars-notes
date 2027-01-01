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

    @Test fun systemPromptCarriesStaticInstructionsAndConciseRule() {
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("Markdown"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("be concise"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("same language as the user's latest message"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("read_note"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("LaTeX"))
    }

    @Test fun splitCodeBlocksSeparatesProseAndCodeExactly() {
        val md = "Before\n\n```python\nprint('hi')\n# comment\n```\n\nAfter"
        val parts = LlmChat.splitCodeBlocks(md)
        assertEquals(3, parts.size)
        assertEquals("Before", (parts[0] as LlmChatSegment.Prose).markdown)
        val code = parts[1] as LlmChatSegment.Code
        assertEquals("python", code.language)
        assertEquals("print('hi')\n# comment", code.code)
        assertEquals("After", (parts[2] as LlmChatSegment.Prose).markdown)

        val tilde = LlmChat.splitCodeBlocks("~~~\nplain\n~~~")
        assertEquals(1, tilde.size)
        val tildeCode = tilde[0] as LlmChatSegment.Code
        assertEquals("", tildeCode.language)
        assertEquals("plain", tildeCode.code)

        val unclosed = LlmChat.splitCodeBlocks("Intro\n```js\nconst x = 1")
        assertEquals(2, unclosed.size)
        assertEquals("const x = 1", (unclosed[1] as LlmChatSegment.Code).code)
    }

    @Test fun systemPromptRequiresUserLanguageAndMathTools() {
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("same language as the user's latest message"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("math_python_run_cell"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("place_image=true"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("math_studio_create_instance"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("instance_id"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("NEW named Math Studio instance"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("never a generic name"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("math_lean_create_proof"))
        assertTrue(LlmChat.SYSTEM_PROMPT.contains("coloured Lean 4 Studio icon"))
    }

    @Test fun promptIncludesHistoryAndContextSections() {
        val history = listOf(
            LlmChatMessage(LlmChatRole.USER, "hello"),
            LlmChatMessage(LlmChatRole.ASSISTANT, "**hi**", "Model"),
            LlmChatMessage(LlmChatRole.USER, "old", attachmentLabel = "page 2 as image"),
        )
        val context = PromptContext(
            summary = "We discussed algebra.",
            activeSelection = "# Current paragraph",
            retrievedChunks = listOf("Algebra note: **x^2** equals nine"),
            noteMetadata = listOf("- id=note:1 | title=Algebra | tags=math | date=2026-01-01"),
            extractedPages = listOf("Page 2:\nText: y=2x"),
        )
        val p = LlmChat.buildPrompt(
            history, "What is x?", window = 2, rollingSummary = true, trimFormatting = true, context = context,
        )
        assertTrue(p.contains("Conversation summary"))
        assertTrue(p.contains("We discussed algebra."))
        assertTrue(p.contains("Available notes"))
        assertTrue(p.contains("note:1"))
        assertTrue(p.contains("Relevant note excerpts"))
        assertTrue(p.contains("x^2"))
        assertTrue(p.contains("Active selection"))
        assertTrue(p.contains("Current paragraph"))
        assertTrue(p.contains("extracted from attached page images"))
        assertTrue(p.contains("y=2x"))
        assertTrue(p.contains("earlier attachment omitted: page 2 as image"))
        assertTrue(p.contains("Conversation so far"))
        assertTrue(p.contains("What is x?"))
        assertFalse(p.contains("hello"))
        assertTrue(p.length < 12_000)
    }

    @Test fun rollingSummaryUsesLocalFallbackWhenContextSummaryMissing() {
        val history = (1..8).map { LlmChatMessage(LlmChatRole.USER, "message $it") }
        val p = LlmChat.buildPrompt(history, "now", window = 2, rollingSummary = true, trimFormatting = true)
        assertTrue(p.contains("Conversation summary"))
        assertTrue(p.contains("message 1"))
        assertTrue(p.contains("User: message 8"))
    }

    @Test fun summaryPromptFoldsPreviousSummaryAndDroppedMessages() {
        val dropped = listOf(
            LlmChatMessage(LlmChatRole.USER, "first question"),
            LlmChatMessage(LlmChatRole.ASSISTANT, "first answer"),
        )
        val prompt = LlmChat.summaryPrompt("Earlier fact.", dropped)
        assertTrue(prompt.contains("Earlier fact."))
        assertTrue(prompt.contains("User: first question"))
        assertTrue(prompt.contains("Assistant: first answer"))
        assertEquals("short", LlmChat.clampSummary("  short  "))
    }

    @Test fun attachmentLabelsDescribeImagesAndPdf() {
        assertEquals("", LlmChat.attachmentLabel(emptyList()))
        assertTrue(LlmChat.attachmentLabel(listOf(0, 1)).contains("image"))
        assertTrue(LlmChat.attachmentLabel(listOf(0, 1, 2, 3, 4, 5)).contains("PDF"))
    }

    @Test fun chatNamesAreCleanedBoundedAndUnique() {
        assertEquals("Algebra questions", LlmChat.cleanChatName("  **Algebra questions.**  "))
        assertEquals("Heat equation", LlmChat.cleanChatName("Title: \"Heat equation\"\nextra"))
        assertTrue(LlmChat.cleanChatName("x".repeat(200)).length <= LlmChat.MAX_CHAT_NAME_CHARS)
        assertEquals("Algebra questions (2)", LlmChat.uniqueChatName("Algebra questions", listOf("Algebra questions")))
        assertEquals("Algebra (3)", LlmChat.uniqueChatName("Algebra", listOf("algebra", "Algebra (2)")))
        assertTrue(LlmChat.titleFromPrompt("Explain the eigenstates of a quantum harmonic oscillator")!!.startsWith("Explain the eigenstates"))
        assertEquals("Fallback", LlmChat.parseGeneratedName("  ", "Fallback"))
        assertEquals("Schrödinger equation", LlmChat.parseGeneratedName("Title: Schrödinger equation.\n", "Fallback"))
    }

    @Test fun namePromptIsBoundedAndCarriesNoteAndConversationContext() {
        val messages = listOf(
            LlmChatMessage(LlmChatRole.USER, "How do I solve the heat equation?"),
            LlmChatMessage(LlmChatRole.ASSISTANT, "Use separation of variables."),
        )
        val prompt = LlmChat.namePrompt("Physics notes", "Chat 1", messages)
        assertTrue(prompt.contains("Physics notes"))
        assertTrue(prompt.contains("Current chat name: Chat 1"))
        assertTrue(prompt.contains("User: How do I solve the heat equation?"))
        assertTrue(prompt.contains("Assistant: Use separation of variables."))
        assertTrue(prompt.contains("Return only a short descriptive title"))
        assertTrue(LlmChat.namePrompt("Notes", "Chat", (1..100).map { LlmChatMessage(LlmChatRole.USER, "message $it " + "x".repeat(800)) }).length < 7_000)
        assertTrue(LlmChat.NAMER_SYSTEM_PROMPT.contains("only"))
    }

}
