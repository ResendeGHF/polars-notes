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
        assertTrue(TutorialStep.HOME_SIDEBAR.ordinal < TutorialStep.PREFS_SEARCH.ordinal)
        assertTrue(TutorialStep.PREFS_DEVICE.ordinal < TutorialStep.HOME_ENCRYPTED_FOLDER.ordinal)
        assertTrue(TutorialStep.HOME_ENCRYPTED_FOLDER.ordinal < TutorialStep.HOME_ENCRYPTED_FOLDER_DIALOG.ordinal)
        assertTrue(TutorialStep.HOME_ENCRYPTED_FOLDER_DIALOG.ordinal < TutorialStep.HOME_ENCRYPTED_SHARE.ordinal)
        assertTrue(TutorialStep.HOME_ENCRYPTED_SHARE.ordinal < TutorialStep.NOTE_BASICS.ordinal)
        assertTrue(TutorialStep.NOTE_BASICS.ordinal < TutorialStep.NOTE_PEN_SETTINGS.ordinal)
        assertTrue(TutorialStep.NOTE_LONG_PRESS.ordinal > TutorialStep.PRACTICE_TEXT.ordinal)
        assertTrue(TutorialStep.NOTE_HIGHLIGHTER_SETTINGS.ordinal < TutorialStep.PRACTICE_HIGHLIGHT.ordinal)
        assertTrue(TutorialStep.NOTE_ERASER.ordinal < TutorialStep.PRACTICE_ERASE.ordinal)
        assertTrue(TutorialStep.PRACTICE_ERASE.ordinal < TutorialStep.NOTE_SHAPE.ordinal)
        assertTrue(TutorialStep.NOTE_SHAPE.ordinal < TutorialStep.PRACTICE_SHAPE.ordinal)
        assertTrue(TutorialStep.PRACTICE_SHAPE.ordinal < TutorialStep.NOTE_TABLE.ordinal)
        assertTrue(TutorialStep.NOTE_TABLE.ordinal < TutorialStep.PRACTICE_TABLE.ordinal)
        assertTrue(TutorialStep.PRACTICE_TABLE.ordinal < TutorialStep.NOTE_MATH.ordinal)
        assertTrue(TutorialStep.NOTE_MATH.ordinal < TutorialStep.NOTE_MATH_INSTANCE.ordinal)
        assertTrue(TutorialStep.NOTE_MATH_INSTANCE.ordinal < TutorialStep.MATH_STUDIO_TABS.ordinal)
        assertTrue(TutorialStep.MATH_STUDIO_TABS.ordinal < TutorialStep.MATH_CALCULATOR.ordinal)
        assertTrue(TutorialStep.MATH_CALCULATOR.ordinal < TutorialStep.MATH_GRAPH.ordinal)
        assertTrue(TutorialStep.MATH_GRAPH.ordinal < TutorialStep.MATH_MATRIX.ordinal)
        assertTrue(TutorialStep.MATH_MATRIX.ordinal < TutorialStep.MATH_PYTHON.ordinal)
        assertTrue(TutorialStep.MATH_PYTHON.ordinal < TutorialStep.MATH_INSTANCE.ordinal)
        assertTrue(TutorialStep.MATH_INSTANCE.ordinal < TutorialStep.MATH_VLM.ordinal)
        assertTrue(TutorialStep.MATH_VLM.ordinal < TutorialStep.CANVAS_BASICS.ordinal)
        assertTrue(TutorialStep.CANVAS_PEN_SETTINGS.ordinal > TutorialStep.CANVAS_DRAW.ordinal)
        assertTrue(TutorialStep.CANVAS_ZOOM.ordinal < TutorialStep.LLM_CHAT_MODEL.ordinal)
        assertTrue(TutorialStep.PREFS_CATEGORIES.ordinal > TutorialStep.PREFS_SEARCH.ordinal)
        assertTrue(TutorialStep.PREFS_APPEARANCE.ordinal < TutorialStep.PREFS_TOOLBAR.ordinal)
        assertTrue(TutorialStep.PREFS_SECURITY.ordinal < TutorialStep.PREFS_OCR.ordinal)
        assertTrue(TutorialStep.PREFS_OCR.ordinal < TutorialStep.PREFS_LLM_PROVIDER.ordinal)
        assertTrue(TutorialStep.PREFS_LLM_PROVIDER.ordinal < TutorialStep.PREFS_LLM_OPTIONS.ordinal)
        assertTrue(TutorialStep.PREFS_LLM_OPTIONS.ordinal < TutorialStep.PREFS_VLM_POLICIES.ordinal)
        assertTrue(TutorialStep.PREFS_VLM_POLICIES.ordinal < TutorialStep.PREFS_DEVICE.ordinal)
        assertTrue(TutorialStep.LLM_CHAT_MODEL.ordinal < TutorialStep.LLM_CHAT_HISTORY.ordinal)
        assertTrue(TutorialStep.LLM_CHAT_HISTORY.ordinal < TutorialStep.LLM_CHAT_PROMPT.ordinal)
        assertTrue(TutorialStep.LLM_CHAT_PROMPT.ordinal < TutorialStep.LLM_CHAT_CONTEXT.ordinal)
        assertTrue(TutorialStep.LLM_CHAT_CONTEXT.ordinal < TutorialStep.LLM_CHAT_TOOLS.ordinal)
        assertTrue(TutorialStep.LLM_CHAT_TOOLS.ordinal < TutorialStep.ABOUT_WIKI.ordinal)
        assertTrue(TutorialStep.ABOUT_WIKI.ordinal < TutorialStep.DONE.ordinal)
    }

    @Test fun tutorialStepsHaveRealTargetsAndCategories() {
        for (step in TutorialStep.entries) {
            if (step != TutorialStep.WELCOME && step != TutorialStep.DONE) {
                assertTrue("No target anchor for $step", step.targetAnchors().isNotEmpty())
            }
        }
        assertEquals(PrefCategory.APPEARANCE, TutorialStep.PREFS_APPEARANCE.prefCategory())
        assertEquals(PrefCategory.TOOLBAR, TutorialStep.PREFS_TOOLBAR.prefCategory())
        assertEquals(PrefCategory.OCR, TutorialStep.PREFS_LLM_PROVIDER.prefCategory())
        assertEquals(PrefCategory.OCR, TutorialStep.PREFS_LLM_OPTIONS.prefCategory())
        assertEquals(PrefCategory.VLM_POLICIES, TutorialStep.PREFS_VLM_POLICIES.prefCategory())
        assertEquals(PrefCategory.SECURITY, TutorialStep.PREFS_SECURITY.prefCategory())
        assertEquals(PrefCategory.DEVICE, TutorialStep.PREFS_DEVICE.prefCategory())
        assertTrue(TutorialStep.HOME_NOTES.allowsTargetTap)
        assertTrue(TutorialStep.HOME_NOTES.targetAnchors().contains(TutorialAnchor.HOME_CREATE))
    }

    @Test fun practiceStepsAreLiveAndDistinctFromTourSteps() {
        val practice = TutorialStep.entries.filter { it.isPractice }
        assertEquals(11, practice.size)
        assertEquals(TutorialStep.PRACTICE_DRAW, practice.first())
        assertEquals(TutorialStep.CANVAS_DRAW, practice.last())
        assertTrue(TutorialStep.PRACTICE_ERASE in practice)
        assertTrue(TutorialStep.PRACTICE_SHAPE in practice)
        assertTrue(TutorialStep.PRACTICE_TABLE in practice)
        assertTrue(TutorialStep.CANVAS_DRAW.isCanvas)
        assertFalse(TutorialStep.WELCOME.isPractice)
        assertFalse(TutorialStep.PREFS_SEARCH.isPractice)
        assertTrue(TutorialStep.NOTE_BASICS.usesPracticeDoc)
        assertTrue(TutorialStep.NOTE_ERASER.usesPracticeDoc)
        assertTrue(TutorialStep.PRACTICE_ERASE.usesPracticeDoc)
        assertTrue(TutorialStep.PRACTICE_SHAPE.usesPracticeDoc)
        assertTrue(TutorialStep.PRACTICE_TABLE.usesPracticeDoc)
        assertTrue(TutorialStep.MATH_MATRIX.isMath)
        assertTrue(TutorialStep.MATH_PYTHON.isMath)
        assertTrue(TutorialStep.MATH_PYTHON.targetAnchors().contains(TutorialAnchor.MATH_PYTHON_ENGINE))
        assertFalse(TutorialStep.PREFS_CATEGORIES.usesPracticeDoc)
        assertTrue(TutorialStep.LLM_CHAT_PROMPT.usesPracticeDoc)
        assertTrue(TutorialStep.LLM_CHAT_TOOLS.usesPracticeDoc)
        assertFalse(TutorialStep.ABOUT_WIKI.usesPracticeDoc)
        assertFalse(TutorialStep.DONE.usesPracticeDoc)
    }
}
