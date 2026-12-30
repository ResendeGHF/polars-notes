package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Test

/** Verifies the row-indexed fast paths for visible-page culls, hit tests and current-page lookup. */
class PageScanTest {

    private fun state(pages: Int): CanvasState =
        CanvasState(Document.blank(pages), FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 1000
            viewportH = 1400
            relayout()
        }

    private fun CanvasState.bruteVisible(visible: Rect): List<Int> =
        pageRects.indices.filter { pageRects[it].intersects(visible) }

    private fun CanvasState.bruteCurrent(): Int {
        val centerY = viewportToContent(Pt(viewportW / 2.0, viewportH / 2.0)).y
        for (i in pageRects.indices) if (pageRects[i].bottom + pageGap / 2.0 > centerY) return i
        return pageRects.size - 1
    }

    @Test fun visiblePagesCurrentPageAndHitTestMatchLinearScansAcrossALongDocument() {
        val st = state(500)
        st.zoom = 1.0
        val maxY = st.contentH * st.zoom - st.viewportH
        for (k in 0..20) {
            st.scrollY = maxY * k / 20.0
            val visible = st.visibleContentRect()
            assertEquals("visible pages at step $k", st.bruteVisible(visible), st.visiblePages(visible))
            val expectedCurrent = st.bruteCurrent()
            assertEquals("current page at step $k", expectedCurrent, st.currentPageIndex())
            val center = st.viewportToContent(Pt(st.viewportW / 2.0, st.viewportH / 2.0))
            val expectedHit = st.pageRects.indices.firstOrNull { st.pageRects[it].contains(center) }
            assertEquals("hit at step $k", expectedHit, st.pageIndexAtContent(center))
        }
        // A point in the gap between two pages must miss, and a point inside each page must hit.
        assertEquals(null, st.pageIndexAtContent(Pt(st.pageRects[0].centerX, st.pageRects[0].bottom + st.pageGap / 2.0)))
        assertEquals(250, st.pageIndexAtContent(st.pageRects[250].center))
    }
}
