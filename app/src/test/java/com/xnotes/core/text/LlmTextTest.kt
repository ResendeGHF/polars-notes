package com.xnotes.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmTextTest {
    @Test fun trimsHtmlAndMarkdownBloat() {
        val out = LlmText.trimFormatting("<p>Hello <b>world</b></p>\n\n# Heading\n\n**bold** [link](https://example.com)")
        assertEquals("Hello world\n\nHeading\n\nbold link", out)
    }

    @Test fun chunksRespectSizeAndBounds() {
        val text = (1..50).joinToString("\n\n") { "Paragraph $it " + "word ".repeat(10) }
        val chunks = LlmText.chunk(text, maxChars = 200)
        assertTrue(chunks.isNotEmpty())
        assertTrue(chunks.all { it.length <= 200 })
        assertTrue(chunks.joinToString(" ").contains("Paragraph 50"))
    }

    @Test fun retrievalRanksOverlap() {
        val chunks = listOf("cats and dogs", "algebra and physics notes", "a recipe with flour")
        assertEquals("algebra and physics notes", LlmText.retrieve("physics exam", chunks, topK = 2).first())
        assertEquals(chunks.take(2), LlmText.retrieve("", chunks, topK = 2))
    }
}
