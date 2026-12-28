package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The view's highlighter plan is cached by [CanvasState.viewGeneration]. Committing or erasing a
 * highlighter updates the page in place without dropping the raster caches, so that generation
 * must still move or the newly committed highlighter stays missing until a zoom rebuilds the plan.
 */
class HighlighterPlanGenerationTest {

    private fun stroke(tool: Tool, x: Double, y: Double): Stroke {
        val s = Stroke(
            tool,
            ToolDefaults.configFor(tool),
            mutableListOf(Sample(x, y, 1.0), Sample(x + 20.0, y + 2.0, 0.8)),
        )
        s.finished = true
        return s
    }

    private fun state(page: Page): CanvasState {
        val doc = Document(mutableListOf(page))
        return CanvasState(doc, FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 1080
            viewportH = 2400
            relayout()
        }
    }

    @Test fun committingHighlighterAdvancesPlanGeneration() {
        val page = Page(1240.0, 1754.0, mutableListOf(stroke(Tool.PEN, 20.0, 20.0)))
        val st = state(page)
        st.cacheForOrSchedule(page)
        val before = st.viewGeneration
        val hl = stroke(Tool.HIGHLIGHTER, 40.0, 60.0)
        page.items.add(hl)
        st.appendToCache(page, hl)
        assertNotEquals(before, st.viewGeneration)
    }

    @Test fun erasingHighlighterAdvancesPlanGeneration() {
        val page = Page(1240.0, 1754.0, mutableListOf(stroke(Tool.PEN, 20.0, 20.0)))
        val st = state(page)
        st.cacheForOrSchedule(page)
        val hl = stroke(Tool.HIGHLIGHTER, 40.0, 60.0)
        page.items.add(hl)
        val before = st.viewGeneration
        page.items.remove(hl)
        st.repairRegion(page, Rect(0.0, 0.0, 200.0, 200.0))
        assertNotEquals(before, st.viewGeneration)
    }
}
