package com.xnotes.core.model

import com.xnotes.core.geometry.Pt
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer
import kotlin.math.max

/** Draws the double-line mark across each omitted range's collapsed marker band. */
object OmissionPaint {

    fun paint(r: Renderer, doc: Document, page: Page) {
        val marked = page.rooms.filter { it.isOmission }
        if (marked.isEmpty()) return
        val color = page.resolvedAccentColor(doc)
        for (room in marked) {
            val width = max(1.0, room.size * 0.12)
            val pen = Pen(color, width, cosmetic = false)
            val marks = if (room.revealed) {
                // Expanded: mark the top and bottom of the revealed band so it can be found and collapsed again.
                listOf(room.at, room.at + room.omitted)
            } else {
                listOf(room.at + room.size * 0.32, room.at + room.size * 0.68)
            }
            for (at in marks) {
                if (room.sideways) {
                    r.strokePolyline(listOf(Pt(at, 0.0), Pt(at, page.height)), pen)
                } else {
                    r.strokePolyline(listOf(Pt(0.0, at), Pt(page.width, at)), pen)
                }
            }
        }
    }
}
