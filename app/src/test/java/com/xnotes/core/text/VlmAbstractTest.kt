package com.xnotes.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VlmAbstractTest {
    @Test fun promptNamesSampledPagesLanguageAndAsksForStrictJson() {
        val p = VlmAbstract.promptFor(listOf(0, 2), 3, "English (en-US)")
        assertTrue(p.contains("2 sampled pages"))
        assertTrue(p.contains("with 3 pages: 1, 3"))
        assertTrue(p.contains("Do not assume the rest of the document was seen"))
        assertTrue(p.contains("\"abstract\""))
        assertTrue(p.contains("\"keywords\""))
        assertTrue(p.contains("professor"))
        assertTrue(p.contains("instructor"))
        assertTrue(p.contains("topics"))
        assertTrue(p.contains("must appear in both the abstract and the keywords"))
        assertTrue(p.contains("English (en-US)"))
        assertTrue(p.contains("regardless of the language the note is written in"))
        assertTrue(p.contains("JSON only"))
    }

    @Test fun samplePagesCoversShortNotesAndBoundsWholeBooks() {
        assertEquals(emptyList<Int>(), VlmAbstract.samplePages(0))
        assertEquals(listOf(0), VlmAbstract.samplePages(1))
        assertEquals(listOf(0, 1, 2), VlmAbstract.samplePages(3))
        assertEquals(listOf(0, 1, 2, 3), VlmAbstract.samplePages(4))
        assertEquals(listOf(0, 1, 5, 9), VlmAbstract.samplePages(10))
        assertEquals(listOf(0, 1, 50, 99), VlmAbstract.samplePages(100))
        assertEquals(listOf(0, 99), VlmAbstract.samplePages(100, maxPages = 2))
        assertEquals(listOf(0), VlmAbstract.samplePages(100, maxPages = 1))
    }

    @Test fun parsesFencedJsonAndNormalizesFields() {
        val raw = """
            ```json
            {"abstract":"  # Summary **text**\n\nsecond line ","keywords":["#Maths","maths","  Physics  ", "a very long keyword that should be shortened to fit the limit"]}
            ```
        """.trimIndent()
        val s = VlmAbstract.parsePage(raw)!!
        assertEquals("Summary text second line", s.abstractText)
        assertEquals(listOf("Maths", "Physics"), s.keywords.take(2))
        assertTrue(s.keywords.last().length <= VlmAbstract.MAX_KEYWORD_CHARS)
    }

    @Test fun acceptsStringKeywordsAndRejectsGarbage() {
        val s = VlmAbstract.parsePage("""{"summary":"A short note","keywords":"one, two; one"}""")!!
        assertEquals("A short note", s.abstractText)
        assertEquals(listOf("one", "two"), s.keywords)
        assertNull(VlmAbstract.parsePage("not json"))
        assertNull(VlmAbstract.parsePage("{}"))
        assertNull(VlmAbstract.parsePage("""{"abstract":"","keywords":[]}"""))
        assertFalse(VlmAbstract.parsePage("{}") != null)
    }

    @Test fun mergeDeduplicatesAndCaps() {
        val parts = listOf(
            VlmAbstract.PageSummary("First page.", List(4) { "k$it" }),
            VlmAbstract.PageSummary("First page.", List(4) { "K${it}" }),
            VlmAbstract.PageSummary("Second page.", listOf("new", "new", "other")),
        )
        val merged = VlmAbstract.merge(parts)!!
        assertEquals("First page. Second page.", merged.abstractText)
        assertTrue(merged.keywords.size <= VlmAbstract.MAX_KEYWORDS)
        assertEquals("k0", merged.keywords.first())
        assertTrue(merged.keywords.contains("new"))
        val full = VlmAbstract.merge(listOf(VlmAbstract.PageSummary("Many.", List(20) { "tag$it" })))!!
        assertEquals(VlmAbstract.MAX_KEYWORDS, full.keywords.size)
        assertNull(VlmAbstract.merge(emptyList()))
    }

    @Test fun noteMetaIsBounded() {
        val meta = VlmAbstract.PageSummary("x".repeat(5000), List(100) { "keyword-$it" }).toNoteMeta()
        assertTrue(meta.abstractText.length <= VlmAbstract.MAX_ABSTRACT_CHARS)
        assertTrue(meta.keywords.size <= VlmAbstract.MAX_KEYWORDS)
        assertEquals(meta, meta.normalized())
    }

}
