package com.xnotes.ui

import com.xnotes.canvas.CanvasState
import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.model.Document
import com.xnotes.core.model.HtmlPage
import com.xnotes.core.model.Page
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the canvas-drawn HTML header geometry and per-page runtime reset rules. */
class HtmlPageChromeTest {
    private fun state(zoom: Double): Pair<CanvasState, Page> {
        val html = HtmlPage(title = "Demo", directory = null)
        val page = Page(1240.0, 1754.0, htmlPage = html)
        val doc = Document.blank(1).apply { pages[0] = page }
        val st = CanvasState(doc, FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 1600
            viewportH = 1200
            relayout()
            this.zoom = zoom
        }
        return st to page
    }

    @Test fun headerLayoutStaysFixedRelativeToPageAcrossZoom() {
        val (st1, p1) = state(0.75)
        val g1 = htmlHeaderGeometry(st1, 0, p1, running = false)
        val (st2, p2) = state(1.5)
        val g2 = htmlHeaderGeometry(st2, 0, p2, running = false)
        assertNotNull(g1)
        assertNotNull(g2)
        g1!!; g2!!
        assertEquals(g1.bar.h * 2.0, g2.bar.h, 1e-6)
        assertEquals(g1.bar.w * 2.0, g2.bar.w, 1e-6)
        assertEquals(g1.buttons.size, g2.buttons.size)
        for (i in g1.buttons.indices) {
            val b1 = g1.buttons[i]
            val b2 = g2.buttons[i]
            assertEquals(b1.action, b2.action)
            assertEquals(b1.rect.w * 2.0, b2.rect.w, 1e-6)
            assertEquals(b1.rect.h * 2.0, b2.rect.h, 1e-6)
            assertTrue(b2.rect.left >= g2.bar.left - 1e-6 && b2.rect.right <= g2.bar.right + 1e-6)
        }
        assertEquals(
            listOf(
                HtmlHeaderAction.PLAY, HtmlHeaderAction.RESET, HtmlHeaderAction.ANNOTATE,
                HtmlHeaderAction.EDIT_SOURCE, HtmlHeaderAction.FORMAT, HtmlHeaderAction.PREV, HtmlHeaderAction.NEXT,
            ),
            g1.buttons.map { it.action },
        )
        val running = htmlHeaderGeometry(st1, 0, p1, running = true)!!
        assertEquals(
            listOf(
                HtmlHeaderAction.STOP, HtmlHeaderAction.RELOAD, HtmlHeaderAction.ANNOTATE,
                HtmlHeaderAction.EDIT_SOURCE, HtmlHeaderAction.FORMAT, HtmlHeaderAction.PREV, HtmlHeaderAction.NEXT,
            ),
            running.buttons.map { it.action },
        )
        assertTrue(g1.titleRect.right <= g1.buttons.first().rect.left + 1e-6)
        assertFalse(g1.titleRect.w < 0.0)
    }

    @Test fun bodyVisibilityPausesOnlyWhenCompletelyOutsideViewport() {
        val html = HtmlPage(title = "Demo", directory = null)
        val p0 = Page(1240.0, 1754.0, htmlPage = html)
        val p1 = Page(1240.0, 1754.0)
        val doc = Document.blank(2).apply {
            pages[0] = p0
            pages[1] = p1
        }
        val st = CanvasState(doc, FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 1600
            viewportH = 1200
            relayout()
            zoom = 1.0
        }
        assertTrue(htmlPageBodyVisible(st, 0, p0))
        // Pan so only the far edge of page 0 remains visible: still live.
        st.scrollY = st.pageRects[0].bottom * st.zoom - st.viewportH + st.pageRects[1].top * st.zoom - 2.0
        st.clampScroll()
        // Scrolling to page 1 makes page 0's body completely outside the viewport.
        st.scrollY = st.pageRects[1].top * st.zoom
        st.clampScroll()
        assertFalse(htmlPageBodyVisible(st, 0, p0))
    }

    @Test fun runtimeResetsWhenPageOrHtmlChanges() {
        val rt = HtmlPageRuntime()
        val h1 = HtmlPage("One", null)
        val p1 = Page(1000.0, 1400.0, htmlPage = h1)
        rt.bind(p1, h1)
        rt.running = true
        rt.annotating = true
        rt.reloadGen = 4
        rt.sourceEditorOpen = true
        rt.formatDialogOpen = true
        rt.bind(p1, h1)
        assertTrue(rt.running && rt.annotating && rt.reloadGen == 4 && rt.sourceEditorOpen && rt.formatDialogOpen)
        val h2 = HtmlPage("Two", null)
        val p2 = Page(1000.0, 1400.0, htmlPage = h2)
        rt.bind(p2, h2)
        assertFalse(rt.running)
        assertFalse(rt.annotating)
        assertEquals(0, rt.reloadGen)
        assertFalse(rt.sourceEditorOpen)
        assertFalse(rt.formatDialogOpen)
    }
}
