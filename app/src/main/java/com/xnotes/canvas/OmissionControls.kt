package com.xnotes.canvas

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Room
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer

/**
 * The Omit tool's marker controls: a show/hide button that expands a collapsed omission in place
 * (or collapses a revealed one again) and an × button that removes the omission and restores its
 * content, matching Insert space's room ×.
 */
internal class OmissionControls(private val state: CanvasState) {

    enum class Action { TOGGLE_REVEAL, RESTORE }

    class Button(val page: Int, val room: Room, val action: Action, val center: Pt)

    /** Every omission marker's buttons on the pages in view, none while a drag is under way. */
    fun buttons(): List<Button> {
        val d = state.devicePxPerDp
        val radius = BUTTON_RADIUS_DP * d
        val inset = BUTTON_INSET_DP * d
        val gap = BUTTON_GAP_DP * d
        val rowW = radius * 4.0 + gap
        val clear = Rect(state.insetLeft, state.insetTop, state.clearW, state.clearH)
        val visible = state.visibleContentRect()
        val out = ArrayList<Button>()
        for (i in state.drawablePageRange()) {
            val pr = state.pageRects.getOrNull(i) ?: continue
            if (!pr.intersects(visible)) continue
            val page = state.document.pages[i]
            if (page.rooms.isEmpty()) continue
            val cover = state.footprint(page)
            for (room in page.rooms) {
                if (!room.isOmission) continue
                val extent = room.extent
                val band = if (room.sideways) {
                    Rect(room.at, cover.top, extent, cover.h)
                } else {
                    Rect(cover.left, room.at, cover.w, extent)
                }
                val c = intersect(state.fromPageSpaceRect(i, band), pr) ?: continue
                val a = state.contentToViewport(c.topLeft)
                val b = state.contentToViewport(Pt(c.right, c.bottom))
                val shown = intersect(Rect.fromPoints(a, b), clear) ?: continue
                val left = if (shown.w >= rowW + 2.0 * inset) {
                    shown.right - inset - rowW
                } else {
                    shown.centerX - rowW / 2.0
                }.coerceIn(clear.left + inset, (clear.right - inset - rowW).coerceAtLeast(clear.left + inset))
                val y = if (shown.h >= 2.0 * (radius + inset)) shown.top + inset + radius else shown.centerY
                val toggleX = left + radius
                val removeX = left + radius * 3.0 + gap
                out += Button(i, room, Action.TOGGLE_REVEAL, Pt(toggleX, y))
                out += Button(i, room, Action.RESTORE, Pt(removeX, y))
            }
        }
        return out
    }

    /** The button a press at viewport [p] lands on, or null. */
    fun buttonAt(p: Pt): Button? {
        val reach = BUTTON_HIT_DP * state.devicePxPerDp
        return buttons().lastOrNull { it.center.distanceTo(p) <= reach }
    }

    /** Draw each marker's buttons: accent discs with a chevron (show/hide) and a cross (remove). */
    fun draw(r: Renderer) {
        val d = state.devicePxPerDp
        val pal = state.palette
        val radius = BUTTON_RADIUS_DP * d
        val arm = BUTTON_CROSS_DP * d
        val glyph = Pen(pal.onAccent, BUTTON_LINE_DP * d)
        for (b in buttons()) {
            val c = b.center
            r.fillCircle(c, radius + BUTTON_RING_DP * d, pal.paper)
            r.fillCircle(c, radius, pal.accent)
            when (b.action) {
                Action.RESTORE -> {
                    r.strokePolyline(listOf(Pt(c.x - arm, c.y - arm), Pt(c.x + arm, c.y + arm)), glyph)
                    r.strokePolyline(listOf(Pt(c.x - arm, c.y + arm), Pt(c.x + arm, c.y - arm)), glyph)
                }
                Action.TOGGLE_REVEAL -> {
                    val y = if (b.room.revealed) arm * 0.65 else -arm * 0.65
                    val tip = if (b.room.revealed) -arm * 0.65 else arm * 0.65
                    r.strokePolyline(
                        listOf(
                            Pt(c.x - arm, c.y + y),
                            Pt(c.x, c.y + tip),
                            Pt(c.x + arm, c.y + y),
                        ),
                        glyph,
                    )
                }
            }
        }
    }

    private fun intersect(a: Rect, b: Rect): Rect? {
        val l = maxOf(a.left, b.left)
        val t = maxOf(a.top, b.top)
        val r = minOf(a.right, b.right)
        val bo = minOf(a.bottom, b.bottom)
        return if (r > l && bo > t) Rect(l, t, r - l, bo - t) else null
    }

    companion object {
        const val BUTTON_RADIUS_DP = 12.0
        const val BUTTON_INSET_DP = 6.0
        const val BUTTON_CROSS_DP = 4.0
        const val BUTTON_LINE_DP = 2.0
        const val BUTTON_RING_DP = 1.5
        const val BUTTON_HIT_DP = 22.0
        const val BUTTON_GAP_DP = 6.0
    }
}
