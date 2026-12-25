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
        assertTrue(TutorialStep.NOTE_MATH.ordinal < TutorialStep.MATH_STUDIO_TABS.ordinal)
        assertTrue(TutorialStep.MATH_STUDIO_TABS.ordinal < TutorialStep.MATH_CALCULATOR.ordinal)
        assertTrue(TutorialStep.MATH_CALCULATOR.ordinal < TutorialStep.MATH_GRAPH.ordinal)
        assertTrue(TutorialStep.MATH_GRAPH.ordinal < TutorialStep.CANVAS_BASICS.ordinal)
        assertTrue(TutorialStep.CANVAS_PEN_SETTINGS.ordinal > TutorialStep.CANVAS_DRAW.ordinal)
        assertTrue(TutorialStep.CANVAS_ZOOM.ordinal < TutorialStep.PREFS_SEARCH.ordinal)
        assertTrue(TutorialStep.PREFS_SEARCH.ordinal > TutorialStep.NOTE_LONG_PRESS.ordinal)
        assertTrue(TutorialStep.PREFS_CATEGORIES.ordinal > TutorialStep.PREFS_SEARCH.ordinal)
        assertTrue(TutorialStep.PREFS_APPEARANCE.ordinal < TutorialStep.PREFS_APP_ICON.ordinal)
        assertTrue(TutorialStep.PREFS_OCR.ordinal > TutorialStep.PREFS_SECURITY.ordinal)
        assertTrue(TutorialStep.PREFS_LLM_PROVIDER.ordinal > TutorialStep.PREFS_OCR.ordinal)
        assertTrue(TutorialStep.PREFS_LLM_OPTIONS.ordinal > TutorialStep.PREFS_LLM_PROVIDER.ordinal)
        assertTrue(TutorialStep.LLM_CHAT_MODEL.ordinal > TutorialStep.PREFS_DEVICE.ordinal)
        assertTrue(TutorialStep.LLM_CHAT_PROMPT.ordinal > TutorialStep.LLM_CHAT_MODEL.ordinal)
        assertTrue(TutorialStep.ABOUT_WIKI.ordinal > TutorialStep.LLM_CHAT_PROMPT.ordinal)
        assertTrue(TutorialStep.ABOUT_WIKI.ordinal < TutorialStep.DONE.ordinal)
    }

    @Test fun tutorialStepsHaveRealTargetsAndCategories() {
        for (step in TutorialStep.entries) {
            if (step != TutorialStep.WELCOME && step != TutorialStep.DONE) {
                assertTrue("No target anchor for $step", step.targetAnchors().isNotEmpty())
            }
        }
        assertEquals(PrefCategory.APPEARANCE, TutorialStep.PREFS_APPEARANCE.prefCategory())
        assertEquals(PrefSub.APP_ICONS, TutorialStep.PREFS_APP_ICON.prefSub())
        assertEquals(PrefCategory.OCR, TutorialStep.PREFS_LLM_PROVIDER.prefCategory())
        assertEquals(PrefCategory.OCR, TutorialStep.PREFS_LLM_OPTIONS.prefCategory())
        assertEquals(PrefCategory.SECURITY, TutorialStep.PREFS_SECURITY.prefCategory())
        assertEquals(PrefCategory.DEVICE, TutorialStep.PREFS_DEVICE.prefCategory())
    }

    @Test fun practiceStepsAreLiveAndDistinctFromTourSteps() {
        val practice = TutorialStep.entries.filter { it.isPractice }
        assertEquals(8, practice.size)
        assertEquals(TutorialStep.PRACTICE_DRAW, practice.first())
        assertEquals(TutorialStep.CANVAS_DRAW, practice.last())
        assertTrue(TutorialStep.CANVAS_DRAW.isCanvas)
        assertFalse(TutorialStep.WELCOME.isPractice)
        assertFalse(TutorialStep.PREFS_SEARCH.isPractice)
        assertTrue(TutorialStep.NOTE_BASICS.usesPracticeDoc)
        assertTrue(TutorialStep.PREFS_CATEGORIES.usesPracticeDoc)
        assertTrue(TutorialStep.LLM_CHAT_PROMPT.usesPracticeDoc)
        assertFalse(TutorialStep.ABOUT_WIKI.usesPracticeDoc)
        assertFalse(TutorialStep.DONE.usesPracticeDoc)
    }
}
