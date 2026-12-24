package com.xnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorialTourTest {
    @Test fun tourOpensAndEndsInOrder() {
        assertEquals(TutorialStep.WELCOME, TutorialStep.entries.first())
        assertEquals(TutorialStep.DONE, TutorialStep.entries.last())
        for (i in 0 until TutorialStep.entries.lastIndex) {
            val step = TutorialStep.entries[i]
            assertEquals(TutorialStep.entries[i + 1], step.next())
            assertEquals(step, TutorialStep.entries[i + 1].previous())
        }
        assertEquals(TutorialStep.entries.last(), TutorialStep.entries.last().next())
        assertEquals(TutorialStep.entries.first(), TutorialStep.entries.first().previous())
    }

    @Test fun tourCoversMenusPreferencesAndWiki() {
        assertTrue(TutorialStep.HOME_NOTE_MENU.ordinal < TutorialStep.NOTE_BASICS.ordinal)
        assertTrue(TutorialStep.NOTE_LONG_PRESS.ordinal > TutorialStep.PRACTICE_TEXT.ordinal)
        assertTrue(TutorialStep.PREFS_SEARCH.ordinal > TutorialStep.NOTE_LONG_PRESS.ordinal)
        assertTrue(TutorialStep.PREFS_CATEGORIES.ordinal > TutorialStep.PREFS_SEARCH.ordinal)
        assertTrue(TutorialStep.ABOUT_WIKI.ordinal > TutorialStep.PREFS_CATEGORIES.ordinal)
        assertTrue(TutorialStep.ABOUT_WIKI.ordinal < TutorialStep.DONE.ordinal)
    }

    @Test fun practiceStepsAreLiveAndDistinctFromTourSteps() {
        val practice = TutorialStep.entries.filter { it.isPractice }
        assertEquals(7, practice.size)
        assertEquals(TutorialStep.PRACTICE_DRAW, practice.first())
        assertEquals(TutorialStep.PRACTICE_TEXT, practice.last())
        assertFalse(TutorialStep.WELCOME.isPractice)
        assertFalse(TutorialStep.PREFS_SEARCH.isPractice)
        assertTrue(TutorialStep.NOTE_BASICS.usesPracticeNote)
        assertTrue(TutorialStep.PREFS_CATEGORIES.usesPracticeNote)
        assertFalse(TutorialStep.ABOUT_WIKI.usesPracticeNote)
        assertFalse(TutorialStep.DONE.usesPracticeNote)
    }
}
