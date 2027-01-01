package com.xnotes.ui

import com.xnotes.core.model.NoteLinkItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteLinkFormTest {
    @Test fun canvasSelfLinkRequiresCanvasPointAndNoPages() {
        val form = NoteLinkFormState()
        form.self = true
        assertNull(form.toForm(canvas = true))
        form.setCanvasPoint(321.5, -88.25)
        val out = form.toForm(canvas = true)
        assertNotNull(out)
        assertTrue(out!!.self)
        assertTrue(out.pages.isEmpty())
        val point = out.point!!
        assertTrue(point.canvas)
        assertEquals(321.5, point.x, 1e-9)
        assertEquals(-88.25, point.y, 1e-9)
        // A canvas-only point is not a valid paged page link.
        assertNull(form.toForm(canvas = false))
    }

    @Test fun canvasExternalLinkAllowsEmptyOptionalPages() {
        val form = NoteLinkFormState()
        form.self = false
        form.displayName = "Open canvas"
        val out = form.toForm(canvas = true)
        assertNotNull(out)
        assertFalse(out!!.self)
        assertTrue(out.pages.isEmpty())
        assertEquals("Open canvas", out.displayName)
        assertEquals(NoteLinkItem.DEFAULT_COLOR, out.color)
        // Paged links still require pages.
        assertNull(form.toForm(canvas = false))
        form.spec = "2"
        assertEquals(listOf(1), form.toForm(canvas = false)!!.pages)
    }
}
