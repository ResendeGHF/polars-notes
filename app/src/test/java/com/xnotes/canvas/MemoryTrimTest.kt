package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Memory trimming drops derived page caches and stroke geometry so the next visible frame rebuilds. */
class MemoryTrimTest {
    private fun ink(): Stroke = Stroke(
        Tool.PEN,
        ToolDefaults.configFor(Tool.PEN),
        listOf(Sample(20.0, 20.0, 1.0), Sample(40.0, 40.0, 1.0), Sample(60.0, 20.0, 1.0)),
    )

    @Test fun releaseCachedMemoryRecyclesSurfacesAndGeometry() {
        val factory = FakeSurfaceFactory()
        val page = Page(200.0, 200.0, mutableListOf(ink()))
        val st = CanvasState(Document(mutableListOf(page)), factory, Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }
        st.cacheFor(page)
        assertTrue((page.items.single() as Stroke).hasGeometry)
        assertEquals(1, st.cacheSnapshot().inkPages)

        st.releaseCachedMemory()

        assertEquals(0, st.cacheSnapshot().inkPages)
        assertFalse((page.items.single() as Stroke).hasGeometry)
        assertTrue("all raster surfaces should be recycled", factory.created.all { it.recycled })
    }
}
