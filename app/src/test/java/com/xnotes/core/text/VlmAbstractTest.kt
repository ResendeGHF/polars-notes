package com.xnotes.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VlmAbstractTest {
    @Test fun promptNamesPageLanguageAndAsksForStrictJson() {
        val p = VlmAbstract.promptFor(1, 3, "English (en-US)")
        assertTrue(p.contains("page 2 of 3"))
        assertTrue(p.contains("\"abstract\""))
        assertTrue(p.contains("\"keywords\""))
        assertTrue(p.contains("English (en-US)"))
        assertTrue(p.contains("regardless of the language the note is written in"))
        assertTrue(p.contains("JSON only"))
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
            VlmAbstract.PageSummary("First page.", List(10) { "k$it" }),
            VlmAbstract.PageSummary("First page.", List(10) { "K${it}" }),
            VlmAbstract.PageSummary("Second page.", listOf("new", "new", "other")),
        )
        val merged = VlmAbstract.merge(parts)!!
        assertEquals("First page. Second page.", merged.abstractText)
        assertTrue(merged.keywords.size <= VlmAbstract.MAX_KEYWORDS)
        assertEquals("k0", merged.keywords.first())
        assertTrue(merged.keywords.contains("new"))
        assertNull(VlmAbstract.merge(emptyList()))
    }

    @Test fun noteMetaIsBounded() {
        val meta = VlmAbstract.PageSummary("x".repeat(5000), List(100) { "keyword-$it" }).toNoteMeta()
        assertTrue(meta.abstractText.length <= VlmAbstract.MAX_ABSTRACT_CHARS)
        assertTrue(meta.keywords.size <= VlmAbstract.MAX_KEYWORDS)
        assertEquals(meta, meta.normalized())
    }

}
