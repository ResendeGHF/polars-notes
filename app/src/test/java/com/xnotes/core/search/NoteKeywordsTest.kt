package com.xnotes.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteKeywordsTest {

    @Test fun queryTokensNormalizeAndDeduplicate() {
        assertEquals(listOf("math", "physics"), NoteKeywords.tokens("  MATH   physics\tmath "))
        assertTrue(NoteKeywords.tokens("   ").isEmpty())
    }

    @Test fun termsIncludeStrippedNameAndKeywordsOnce() {
        val terms = NoteKeywords.termsFor(
            "Week 1.pnote",
            listOf("Maths", "  maths  ", "Machine Learning", ""),
        )
        assertEquals(listOf("week 1", "maths", "machine learning"), terms.toList())
        assertTrue(NoteKeywords.termsFor("a.pnote", emptyList()) == setOf("a"))
    }

    @Test fun trigramsAreUnicodeCodePointAwareAndDistinct() {
        assertEquals(listOf("abc", "bcd", "cdc"), NoteKeywords.grams("abcdc"))
        assertEquals(emptyList<String>(), NoteKeywords.grams("ab"))
        val emoji = NoteKeywords.grams("a😀b")
        assertEquals(1, emoji.size)
        assertTrue(emoji.single().codePointCount(0, emoji.single().length) == 3)
        assertTrue(NoteKeywords.grams("😀😀😀").isNotEmpty())
    }

    @Test fun keywordStorageRoundTripsAndMatchesTokenSemantics() {
        val keywords = listOf("Math", "physics", "year 2026", "machine learning")
        val encoded = NoteKeywords.encodeKeywords(keywords)
        assertEquals(keywords, NoteKeywords.decodeKeywords(encoded))
        assertTrue(NoteKeywords.decodeKeywords("").isEmpty())

        val terms = NoteKeywords.termsFor("Week 1.pnote", keywords)
        fun matches(query: String): Boolean =
            NoteKeywords.tokens(query).all { token -> terms.any { it.contains(token) } }
        assertTrue(matches("week"))
        assertTrue(matches("PHYSICS"))
        assertTrue(matches("math 2026"))
        assertFalse(matches("chemistry"))
        assertFalse(NoteKeywords.tokens("  ").isNotEmpty())
    }
}
