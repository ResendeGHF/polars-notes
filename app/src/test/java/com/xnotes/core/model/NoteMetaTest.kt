package com.xnotes.core.model

import com.xnotes.core.search.NoteSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteMetaTest {
    @Test fun keywordsParseFromCommaSeparatedText() {
        assertEquals(listOf("maths", "physics", "machine learning"), NoteMeta.keywordsFromInput(" maths, physics; maths\nmachine learning "))
        assertEquals("maths, physics", NoteMeta.keywordsToInput(listOf("maths", "physics")))
    }

    @Test fun normalizationTrimsAndDeduplicates() {
        val meta = NoteMeta("  summary  ", listOf(" Maths ", "", "maths", "Physics")).normalized()
        assertEquals("summary", meta.abstractText)
        assertEquals(listOf("Maths", "Physics"), meta.keywords)
        assertTrue(NoteMeta.EMPTY.isEmpty)
        assertFalse(NoteMeta("x").isEmpty)
    }

    @Test fun searchMatchesNameOrKeywords() {
        val meta = NoteMeta(keywords = listOf("math", "physics", "year 2026"))
        assertTrue(NoteSearch.matches("Week 1", meta, "week"))
        assertTrue(NoteSearch.matches("Week 1", meta, "PHYSICS"))
        assertTrue(NoteSearch.matches("Week 1", meta, "math 2026"))
        assertFalse(NoteSearch.matches("Week 1", meta, "chemistry"))
        assertFalse(NoteSearch.matches("Week 1", meta, "  "))
    }
}
