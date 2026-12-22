package com.xnotes.core.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class LlmRagTest {
    @Test fun embeddingIsDeterministicNormalisedAndRoundTrips() {
        val a = LlmRag.embed("algebra physics notes")
        val b = LlmRag.embed("algebra physics notes")
        assertTrue(a.contentEquals(b))
        var norm = 0.0
        for (v in a) norm += v * v
        assertEquals(1.0, sqrt(norm), 1e-4)
        val bytes = LlmRag.serializeVector(a)
        val back = LlmRag.deserializeVector(bytes)
        assertTrue(a.contentEquals(back))
        assertTrue(LlmRag.deserializeVector(ByteArray(0)).isEmpty())
    }

    @Test fun chunkingRespectsSizeAndEmbedsChunks() {
        val text = (1..20).joinToString("\n\n") { "Heading $it\n" + "word ".repeat(30) }
        val chunks = LlmRag.chunkNote("n1", "Big note", text, listOf("study", "math"), chunkSize = 220)
        assertTrue(chunks.isNotEmpty())
        assertTrue(chunks.all { it.text.length <= 220 })
        assertTrue(chunks.all { it.noteId == "n1" && it.title == "Big note" })
        assertTrue(chunks.all { it.embedding.size == LlmRag.EMBED_DIMS })
        assertTrue(chunks.all { it.keywords == listOf("study", "math") })
    }

    @Test fun retrievalRanksRelevantChunksAndDropsUnrelated() {
        val notes = listOf(
            LlmRag.chunkNote("math", "Algebra notes", "quadratic equations and physics mechanics", chunkSize = 400),
            LlmRag.chunkNote("food", "Recipe book", "flour sugar butter and a cake recipe", chunkSize = 400),
            LlmRag.chunkNote("cat", "Cat diary", "my cat sleeps all afternoon", chunkSize = 400),
        ).flatten()
        val top = LlmRag.retrieve("physics exam", notes, topK = 2)
        assertEquals("math", top.first().noteId)
        assertTrue(LlmRag.retrieve("zzzzunmatchedtoken", notes, topK = 3).isEmpty())
    }

    @Test fun metadataLinesAreCompactAndBounded() {
        val notes = (1..100).map {
            LlmRag.NotePointer("note:$it", "Title $it", listOf("tag$it", "study"), 1_700_000_000_000L + it, "abstract")
        }
        val lines = LlmRag.metadataLines(notes, maxNotes = 80, maxChars = 1000)
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.size <= 80)
        assertTrue(lines.sumOf { it.length + 1 } <= 1000)
        assertTrue(lines.first().contains("id=note:1"))
        assertTrue(lines.first().contains("title=Title 1"))
        assertTrue(lines.first().contains("tags=tag1,study"))
        assertTrue(lines.first().contains("date="))
    }
}
