package com.xnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathKeyboardTest {
    private fun allKeys() = MATH_NUMBER_KEYS + MATH_FUNCTION_KEYS + LETTER_KEYS

    @Test fun everyKeyHasImmediatePlainLabelAndInsertion() {
        val keys = allKeys()
        assertTrue(keys.size >= 100)
        for (key in keys) {
            assertTrue("empty label for ${key.insert}", key.label.isNotBlank())
            assertTrue("empty insertion for ${key.label}", key.insert.isNotBlank())
            assertFalse("label still needs LaTeX layout: ${key.label}", key.label.contains("\\"))
        }
    }

    @Test fun keyLabelsCoverDigitsOperatorsAndGreek() {
        val labels = allKeys().map { it.label }.toSet()
        for (label in listOf("7", "÷", "·", "□/□", "□²", "√□", "∫ dx", "π", "α", "Ω", "∂", "∇")) {
            assertTrue("missing key label $label", label in labels)
        }
    }

    @Test fun typingLettersACommandSpacesThemApart() {
        val (text, cursor) = latexInsertion("\\pi", "", "e")
        assertEquals(" e", text)
        assertEquals(text.length, cursor)
    }

    @Test fun typingAtSelectionWrapsAndPlacesCaretAtMarker() {
        val (text, cursor) = latexInsertion("a+b", "x", "\\frac{#}{}")
        assertEquals("\\frac{x}{}", text)
        assertEquals("\\frac{x".length, cursor)
    }
}
