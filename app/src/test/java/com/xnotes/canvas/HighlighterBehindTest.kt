package com.xnotes.canvas

import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlighterBehindTest {

    private fun highlighter(behind: Boolean) = Stroke(
        Tool.HIGHLIGHTER,
        ToolDefaults.configFor(Tool.HIGHLIGHTER).copy(highlighterBehind = behind),
        mutableListOf(Sample(0.0, 0.0, 1.0), Sample(10.0, 0.0, 1.0)),
    )

    @Test fun aKeptHighlighterLeavesTheLiveOverlayAndJoinsTheInkOrder() {
        val plain = highlighter(false)
        assertTrue(plain.isHighlighterInk())
        assertFalse(plain.isBehindHighlighter())

        val behind = highlighter(true)
        assertFalse(behind.isHighlighterInk())
        assertTrue(behind.isBehindHighlighter())
    }
}
