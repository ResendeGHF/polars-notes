package com.xnotes.core.infinite

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimapTest {
    private val panel = Minimap.panel(1200, 1800)

    @Test fun viewportMarkerAlwaysStaysInsideThePanel() {
        val bounds = Rect(100.0, 200.0, 600.0, 400.0)
        val views = listOf(
            Rect(100.0, 200.0, 400.0, 300.0),
            Rect(-5000.0, -3000.0, 400.0, 300.0),
            Rect(90000.0, 70000.0, 200.0, 150.0),
            Rect(0.0, 0.0, 20000.0, 20000.0),
            Rect(50.0, 50.0, 5.0, 5.0),
        )
        val boundsCases = listOf<Rect?>(null, bounds, Rect(100.0, 200.0, 0.0, 0.0), Rect(-10000.0, -10000.0, 50000.0, 50000.0))
        for (content in boundsCases) {
            for (view in views) {
                val extent = Minimap.mappedExtent(content, view)
                val mapped = Minimap.toPanel(view, extent, panel)
                assertTrue("left ${mapped.left} outside ${panel.left}", mapped.left >= panel.left + Minimap.PAD_PX - 1e-6)
                assertTrue("top ${mapped.top} outside ${panel.top}", mapped.top >= panel.top + Minimap.PAD_PX - 1e-6)
                assertTrue("right ${mapped.right} outside ${panel.right}", mapped.right <= panel.right - Minimap.PAD_PX + 1e-6)
                assertTrue("bottom ${mapped.bottom} outside ${panel.bottom}", mapped.bottom <= panel.bottom - Minimap.PAD_PX + 1e-6)
            }
        }
    }

    @Test fun mappedViewIsAlwaysInsideTheExtentUsedForDots() {
        val content = Rect(-200.0, 100.0, 800.0, 600.0)
        val views = listOf(
            Rect(0.0, 0.0, 300.0, 200.0),
            Rect(10000.0, -8000.0, 300.0, 200.0),
            Rect(-9000.0, 9000.0, 50.0, 50.0),
        )
        for (view in views) {
            val extent = Minimap.mappedExtent(content, view)
            assertTrue(extent.left <= view.left + 1e-6 && extent.right >= view.right - 1e-6)
            assertTrue(extent.top <= view.top + 1e-6 && extent.bottom >= view.bottom - 1e-6)
        }
    }

    @Test fun panelTapRoundTripsAViewportCentre() {
        val extent = Minimap.mappedExtent(Rect(-100.0, -50.0, 500.0, 300.0), Rect(0.0, 0.0, 200.0, 150.0))
        val content = Pt(123.5, 67.25)
        val mapped = Minimap.toPanel(content, extent, panel)
        val back = Minimap.toContent(mapped, extent, panel)
        assertEquals(content.x, back.x, 1e-6)
        assertEquals(content.y, back.y, 1e-6)
    }
}
