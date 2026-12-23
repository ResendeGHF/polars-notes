package com.xnotes.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VlmAbstractTest {
    @Test fun promptNamesPageAndAsksForStrictJson() {
        val p = VlmAbstract.promptFor(1, 3)
        assertTrue(p.contains("page 2 of 3"))
        assertTrue(p.contains("\"abstract\""))
        assertTrue(p.contains("\"keywords\""))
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

    @Test fun batchPromptListsPagesAndOutputBudgetScales() {
        val p = VlmAbstract.promptForBatch(listOf(0, 2, 3), 10)
        assertTrue(p.contains("pages 1, 3, 4 of 10"))
        assertTrue(p.contains("\"pages\""))
        assertTrue(p.contains("\"page\""))
        assertTrue(p.contains("one entry per image"))
        assertEquals(VlmAbstract.MAX_OUTPUT_TOKENS, VlmAbstract.outputTokensFor(1))
        assertEquals(VlmAbstract.MAX_OUTPUT_TOKENS * 4, VlmAbstract.outputTokensFor(4))
        assertEquals(VlmAbstract.MAX_OUTPUT_TOKENS * 4, VlmAbstract.outputTokensFor(20))
    }

    @Test fun batchParserMatchesPageNumbersAndReportsMissingSlots() {
        val raw = """Here is the result:
            ```json
            {"pages":[
              {"page":3,"abstract":"Third page","keywords":["gamma","Gamma"]},
              {"page":1,"abstract":"First page","keywords":["alpha"]}
            ]}
            ```""".trimIndent()
        val parsed = VlmAbstract.parseBatch(raw, listOf(0, 2, 4))
        assertEquals("First page", parsed[0]?.abstractText)
        assertEquals(listOf("alpha"), parsed[0]?.keywords)
        assertEquals("Third page", parsed[1]?.abstractText)
        assertEquals(listOf("gamma"), parsed[1]?.keywords)
        assertNull(parsed[2])

        val arrayForm = VlmAbstract.parseBatch("""[{"page":2,"abstract":"Second","keywords":"one, one, two"}]""", listOf(1, 2))
        assertEquals("Second", arrayForm[0]?.abstractText)
        assertEquals(listOf("one", "two"), arrayForm[0]?.keywords)
        assertNull(arrayForm[1])
    }

    @Test fun batchParserDistinguishesBlankEntryFromMissingAndRejectsGarbage() {
        val parsed = VlmAbstract.parseBatch("""{"pages":[{"page":1,"abstract":"","keywords":[]}]}""", listOf(0, 1))
        assertTrue(parsed[0] != null)
        assertEquals("", parsed[0]?.abstractText)
        assertTrue(parsed[0]?.keywords?.isEmpty() == true)
        assertNull(parsed[1])
        assertTrue(VlmAbstract.parseBatch("not json", listOf(0, 1)).all { it == null })
        assertTrue(VlmAbstract.parseBatch("", listOf(0)).all { it == null })
    }
}
