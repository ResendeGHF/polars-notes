package com.xnotes.core.room

import com.xnotes.core.geometry.Affine
import com.xnotes.core.history.Command
import com.xnotes.core.history.CompositeCommand
import com.xnotes.core.history.ReplacePageItems
import com.xnotes.core.history.ReshapePages
import com.xnotes.core.model.BlankSpan
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.CutEdge
import com.xnotes.core.model.CutEdges
import com.xnotes.core.model.GlueFollow
import com.xnotes.core.model.Page
import com.xnotes.core.model.PageShape
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Room
import com.xnotes.core.model.Rooms
import com.xnotes.core.model.Stroke
import java.util.Collections
import java.util.IdentityHashMap

/**
 * The Omit tool's page edit: collapse a vertical range of the page behind a thin double-line
 * marker, moving what lies below it up while tagging everything in the range as hidden. The hidden
 * items stay in the page list (with [CanvasItem.omittedBy] set to the marker's id), so saves, undo,
 * page turns and scaling keep them; painting, hit-testing and export skip them. Restoring removes
 * the marker, moves what followed it back down and reveals the hidden items again. The range is the
 * inverse of [RoomCut]'s inserted room, and hides the same band of a PDF background through the
 * room/source mapping.
 */
object OmitCut {

    /** Past an edge by less than this, in content px, is not past it. */
    private const val EPS = 0.05

    /** Rejoin inserted rooms that touched across an omission before it was restored. */
    private fun mergeAdjacentInserted(rooms: List<Room>): List<Room> {
        val out = ArrayList<Room>(rooms.size)
        for (r in rooms.sortedWith(compareBy<Room>({ it.sideways }, { it.at }))) {
            val last = out.lastOrNull()
            if (last != null && !last.isOmission && !r.isOmission && last.sideways == r.sideways &&
                last.color == r.color && kotlin.math.abs(r.at - last.end) <= EPS
            ) {
                out[out.lastIndex] = last.copy(size = last.size + r.size)
            } else {
                out += r
            }
        }
        return out
    }

    /** The omission marker under [p] on [page], within [reach] of its band, or null. */
    fun omissionAt(page: Page, p: com.xnotes.core.geometry.Pt, reach: Double = 0.0): Room? =
        page.rooms.lastOrNull { r ->
            r.isOmission && if (r.sideways) {
                p.x >= r.at - reach && p.x <= r.end + reach
            } else {
                p.y >= r.at - reach && p.y <= r.end + reach
            }
        }

    /** Whether [omit] would change [page] for this range and marker: no sideways room or existing omission may cross it. */
    fun canOmit(
        page: Page,
        from: Double,
        to: Double,
        marker: Double,
    ): Boolean {
        val a = minOf(from, to).coerceIn(0.0, page.height)
        val b = maxOf(from, to).coerceIn(0.0, page.height)
        val hidden = b - a
        if (!(marker > Rooms.EPS) || hidden <= marker + EPS) return false
        return page.rooms.none { r ->
            r.sideways || (r.isOmission && r.end > a + EPS && r.at < b - EPS)
        }
    }

    /**
     * Omit the vertical range [from] to [to] on [page], collapsing it into a marker [marker] px
     * tall in [color]. Ink and upright pictures crossed by either boundary are split there and
     * keep their showing parts when [split] is true; with it off, crossing items stay whole and
     * follow the side holding their middle. Blank bands made by Insert space inside the range
     * collapse with its content and are restored as blank spans on reveal. Returns the one-step
     * edit, already applied, or null when there is no usable range or it would cut across an
     * existing omission or a sideways room.
     */
    fun omit(
        page: Page,
        from: Double,
        to: Double,
        marker: Double,
        color: Rgba? = null,
        split: Boolean = true,
    ): Command? {
        val a = minOf(from, to).coerceIn(0.0, page.height)
        val b = maxOf(from, to).coerceIn(0.0, page.height)
        val hidden = b - a
        if (!canOmit(page, a, b, marker)) return null
        // Inserted blank room inside the band becomes blank spans of the new omission.
        val blankSpans = ArrayList<BlankSpan>()
        for (r in page.rooms) {
            if (r.isOmission || r.sideways) continue
            if (r.end <= a + EPS || r.at >= b - EPS) continue
            val hAt = maxOf(r.at, a)
            val hEnd = minOf(r.end, b)
            if (hEnd - hAt > Rooms.EPS) blankSpans += BlankSpan(hAt - a, hEnd - hAt, r.color)
        }
        blankSpans.sortBy { it.at }
        val delta = marker - hidden
        val beforeShape = PageShape.of(page)
        val beforeItems = page.items.toList()

        val visible = page.items.filter { it.omittedBy == 0 }
        val visibleSet = Collections.newSetFromMap(IdentityHashMap<CanvasItem, Boolean>()).also { it.addAll(visible) }
        val hiddenId = (page.rooms.maxOfOrNull { it.omissionId } ?: 0) + 1
        val movers = ArrayList<CanvasItem>()
        val addedMovers = ArrayList<CanvasItem>()
        val hiddenItems = ArrayList<CanvasItem>()
        val after = ArrayList<CanvasItem>(page.items.size + 2)

        for (item in page.items) {
            if (item.omittedBy != 0) {
                after += item
                continue
            }
            val (lo, hi) = RoomCut.reach(item, false)
            when {
                hi <= a + EPS -> after += item
                lo >= b - EPS -> {
                    after += item
                    movers += item
                }
                lo >= a - EPS && hi <= b + EPS -> {
                    after += item
                    hiddenItems += item
                }
                else -> {
                    val crossesTop = lo < a - EPS && hi > a + EPS
                    val crossesBottom = lo < b - EPS && hi > b + EPS
                    var handled = false
                    if (split && RoomCut.canSplit(item, false)) {
                        when {
                            crossesTop && crossesBottom -> {
                                if (item is Stroke) {
                                    // A stroke needs two cuts on one geometry: cutting the far piece a
                                    // second time would measure only its remaining samples, so make
                                    // the middle and below pieces from copies of the original ribbon.
                                    val originalCuts = item.cuts
                                    val nearAxis = item.bounds().centerX
                                    val topCut = CutEdge.along(a, false, keepAfter = false, near = nearAxis)
                                    val afterTop = CutEdge.along(a, false, keepAfter = true, near = nearAxis)
                                    val bottomCut = CutEdge.along(b, false, keepAfter = false, near = nearAxis)
                                    val afterBottom = CutEdge.along(b, false, keepAfter = true, near = nearAxis)
                                    val mid = Stroke(item).also {
                                        it.cuts = CutEdges.with(CutEdges.with(originalCuts, afterTop), bottomCut)
                                        it.locked = item.locked
                                        it.link = item.link
                                        it.sync = item.sync
                                    }
                                    val below = Stroke(item).also {
                                        it.cuts = CutEdges.with(CutEdges.with(originalCuts, afterTop), afterBottom)
                                        it.locked = item.locked
                                        it.link = item.link
                                        it.sync = item.sync
                                    }
                                    item.cuts = CutEdges.with(originalCuts, topCut)
                                    hiddenItems += mid
                                    addedMovers += below
                                    after += item
                                    after += mid
                                    after += below
                                    handled = true
                                } else RoomCut.split(item, false, a)?.let { (near, rest) ->
                                    val second = if (RoomCut.canSplit(rest, false)) RoomCut.split(rest, false, b) else null
                                    if (second != null) {
                                        val (mid, below) = second
                                        hiddenItems += mid
                                        addedMovers += below
                                        after += near
                                        after += mid
                                        after += below
                                    } else {
                                        val (rlo, rhi) = RoomCut.reach(rest, false)
                                        if ((rlo + rhi) / 2.0 > b) addedMovers += rest else hiddenItems += rest
                                        after += near
                                        after += rest
                                    }
                                    handled = true
                                }
                            }
                            crossesTop -> {
                                RoomCut.split(item, false, a)?.let { (near, far) ->
                                    hiddenItems += far
                                    after += near
                                    after += far
                                    handled = true
                                }
                            }
                            crossesBottom -> {
                                RoomCut.split(item, false, b)?.let { (near, far) ->
                                    hiddenItems += near
                                    addedMovers += far
                                    after += near
                                    after += far
                                    handled = true
                                }
                            }
                        }
                    }
                    if (!handled) {
                        val mid = (lo + hi) / 2.0
                        when {
                            mid in a..b -> {
                                after += item
                                hiddenItems += item
                            }
                            mid > b -> {
                                after += item
                                movers += item
                            }
                            else -> after += item
                        }
                    }
                }
            }
        }

        val glue = GlueFollow.of(movers, visible, { it in visibleSet }, rigid = false)
        for (item in hiddenItems) item.omittedBy = hiddenId
        for (item in movers) item.translate(0.0, delta)
        for (item in addedMovers) item.translate(0.0, delta)
        glue.follow(Affine.translateBy(0.0, delta))
        page.items.clear()
        page.items.addAll(after)

        // Existing omissions below the cut follow the collapsed content and keep their hidden items aligned.
        // Inserted room inside the cut is folded into blank spans; parts crossing a boundary are clipped
        // and kept outside the new omission marker.
        val shiftedHidden = HashMap<Int, Double>()
        val nextRooms = ArrayList<Room>(page.rooms.size + 1)
        for (r in page.rooms) {
            if (r.sideways) {
                nextRooms += r
                continue
            }
            if (r.isOmission) {
                if (r.at >= b - EPS) {
                    nextRooms += r.copy(at = r.at + delta)
                    shiftedHidden[r.omissionId] = delta
                } else {
                    nextRooms += r
                }
                continue
            }
            when {
                r.end <= a + EPS -> nextRooms += r
                r.at >= b - EPS -> nextRooms += r.copy(at = r.at + delta)
                else -> {
                    if (r.at < a - EPS) nextRooms += r.copy(size = a - r.at)
                    if (r.end > b + EPS) nextRooms += r.copy(at = b + delta, size = r.end - b)
                }
            }
        }
        nextRooms += Room(
            at = a, size = marker, color = color, omitted = hidden, omissionId = hiddenId,
            blankSpans = blankSpans,
        )
        nextRooms.sortWith(compareBy<Room>({ it.sideways }, { it.at }))
        if (shiftedHidden.isNotEmpty()) {
            for (item in page.items) {
                val dy = shiftedHidden[item.omittedBy] ?: continue
                item.translate(0.0, dy)
            }
        }
        page.rooms = nextRooms
        page.height += delta
        val afterShape = PageShape.of(page)
        val reshape = ReshapePages(listOf(page), listOf(beforeShape), listOf(afterShape))
        val afterItems = page.items.toList()
        return if (afterItems.size != beforeItems.size) {
            CompositeCommand(listOf(ReplacePageItems(page, beforeItems, afterItems), reshape))
        } else {
            reshape
        }
    }

    /** Restore the omitted range behind [room] on [page], moving following content back down. */
    fun restore(page: Page, room: Room): Command? {
        val target = page.rooms.firstOrNull { it.isOmission && it.omissionId == room.omissionId } ?: return null
        if (target.revealed) {
            val before = PageShape.of(page)
            for (item in page.items) if (item.omittedBy == target.omissionId) item.omittedBy = 0
            val rooms = page.rooms.filterNot { it.isOmission && it.omissionId == target.omissionId }.toMutableList()
            // Blank inserted room hidden inside the revealed omission becomes ordinary inserted room again.
            for (span in target.blankSpans) {
                if (span.size <= Rooms.EPS) continue
                rooms += Room(at = target.at + span.at, size = span.size, sideways = target.sideways, color = span.color)
            }
            page.rooms = mergeAdjacentInserted(rooms)
            return ReshapePages(listOf(page), listOf(before), listOf(PageShape.of(page)))
        }
        val delta = target.omitted - target.size
        if (delta <= Rooms.EPS) return null
        val before = PageShape.of(page)
        val axis = target.sideways
        val start = target.end - EPS
        val dx = if (axis) delta else 0.0
        val dy = if (axis) 0.0 else delta

        val visible = page.items.filter { it.omittedBy == 0 }
        val visibleSet = Collections.newSetFromMap(IdentityHashMap<CanvasItem, Boolean>()).also { it.addAll(visible) }
        val movers = visible.filter { item ->
            val (lo, hi) = RoomCut.reach(item, axis)
            (lo + hi) / 2.0 >= start
        }
        val glue = GlueFollow.of(movers, visible, { it in visibleSet }, rigid = false)
        for (item in movers) item.translate(dx, dy)
        glue.follow(Affine.translateBy(dx, dy))

        val nextRooms = ArrayList<Room>(page.rooms.size)
        val shiftedHidden = HashMap<Int, Double>()
        for (r in page.rooms) {
            if (r.isOmission && r.omissionId == target.omissionId) continue
            if (r.sideways == axis && r.at >= start) {
                nextRooms += r.copy(at = r.at + delta)
                if (r.isOmission) shiftedHidden[r.omissionId] = if (axis) dx else dy
            } else {
                nextRooms += r
            }
        }
        for (item in page.items) {
            if (item.omittedBy == target.omissionId) {
                item.omittedBy = 0
            } else {
                val shift = shiftedHidden[item.omittedBy] ?: continue
                if (axis) item.translate(shift, 0.0) else item.translate(0.0, shift)
            }
        }
        for (span in target.blankSpans) {
            if (span.size <= Rooms.EPS) continue
            nextRooms += Room(at = target.at + span.at, size = span.size, sideways = axis, color = span.color)
        }
        page.rooms = mergeAdjacentInserted(nextRooms)
        if (axis) page.width += delta else page.height += delta
        return ReshapePages(listOf(page), listOf(before), listOf(PageShape.of(page)))
    }

    /**
     * Show the hidden range of [room] on [page] in place: expand the page by the difference between
     * the marker and its hidden range, move following content down (or across on a turned page), and
     * untag the hidden items so they paint, hit-test, search and export normally. The omission marker
     * stays, [Room.revealed] set, so [collapse] can hide the range again or [restore] can drop it.
     */
    fun reveal(page: Page, room: Room): Command? {
        val target = page.rooms.firstOrNull { it.isOmission && it.omissionId == room.omissionId } ?: return null
        if (target.revealed) return null
        val shift = target.omitted - target.size
        if (shift <= Rooms.EPS) return null
        val before = PageShape.of(page)
        val axis = target.sideways
        val start = target.end - EPS
        val dx = if (axis) shift else 0.0
        val dy = if (axis) 0.0 else shift

        val visible = page.items.filter { it.omittedBy == 0 }
        val visibleSet = Collections.newSetFromMap(IdentityHashMap<CanvasItem, Boolean>()).also { it.addAll(visible) }
        val movers = visible.filter { item ->
            val (lo, hi) = RoomCut.reach(item, axis)
            (lo + hi) / 2.0 >= start
        }
        val glue = GlueFollow.of(movers, visible, { it in visibleSet }, rigid = false)
        for (item in movers) item.translate(dx, dy)
        glue.follow(Affine.translateBy(dx, dy))

        val nextRooms = ArrayList<Room>(page.rooms.size)
        val shiftedHidden = HashMap<Int, Double>()
        for (r in page.rooms) {
            if (r.isOmission && r.omissionId == target.omissionId) {
                nextRooms += r.copy(revealed = true)
            } else if (r.sideways == axis && r.at >= start) {
                nextRooms += r.copy(at = r.at + shift)
                if (r.isOmission) shiftedHidden[r.omissionId] = if (axis) dx else dy
            } else {
                nextRooms += r
            }
        }
        for (item in page.items) {
            if (item.omittedBy == target.omissionId) {
                item.omittedBy = 0
            } else {
                val s = shiftedHidden[item.omittedBy] ?: continue
                if (axis) item.translate(s, 0.0) else item.translate(0.0, s)
            }
        }
        page.rooms = nextRooms.sortedWith(compareBy<Room>({ it.sideways }, { it.at }))
        if (axis) page.width += shift else page.height += shift
        return ReshapePages(listOf(page), listOf(before), listOf(PageShape.of(page)))
    }

    /**
     * Hide the revealed range of [room] on [page] again: tag what lies in its band with the marker's
     * id, pull following content up (or left), shrink the page and keep the marker collapsed. The
     * inverse of [reveal], and an undo step like it.
     */
    fun collapse(page: Page, room: Room): Command? {
        val target = page.rooms.firstOrNull { it.isOmission && it.omissionId == room.omissionId } ?: return null
        if (!target.revealed) return null
        val shift = target.omitted - target.size
        if (shift <= Rooms.EPS) return null
        val before = PageShape.of(page)
        val axis = target.sideways
        val a = target.at
        val b = target.at + target.omitted
        val delta = -shift
        val dx = if (axis) delta else 0.0
        val dy = if (axis) 0.0 else delta

        val visible = page.items.filter { it.omittedBy == 0 }
        val visibleSet = Collections.newSetFromMap(IdentityHashMap<CanvasItem, Boolean>()).also { it.addAll(visible) }
        val movers = ArrayList<CanvasItem>()
        val hiddenItems = ArrayList<CanvasItem>()
        for (item in visible) {
            val (lo, hi) = RoomCut.reach(item, axis)
            when {
                hi <= a + EPS -> Unit
                lo >= b - EPS -> movers += item
                lo >= a - EPS && hi <= b + EPS -> hiddenItems += item
                else -> {
                    val mid = (lo + hi) / 2.0
                    when {
                        mid in a..b -> hiddenItems += item
                        mid > b -> movers += item
                    }
                }
            }
        }
        val glue = GlueFollow.of(movers, visible, { it in visibleSet }, rigid = false)
        for (item in hiddenItems) item.omittedBy = target.omissionId
        for (item in movers) item.translate(dx, dy)
        glue.follow(Affine.translateBy(dx, dy))

        val nextRooms = ArrayList<Room>(page.rooms.size)
        val shiftedHidden = HashMap<Int, Double>()
        for (r in page.rooms) {
            if (r.isOmission && r.omissionId == target.omissionId) {
                nextRooms += r.copy(revealed = false)
            } else if (r.sideways == axis && r.at >= b - EPS) {
                nextRooms += r.copy(at = r.at + delta)
                if (r.isOmission && !r.revealed) shiftedHidden[r.omissionId] = if (axis) dx else dy
            } else {
                nextRooms += r
            }
        }
        for (item in page.items) {
            if (item.omittedBy == 0 || item.omittedBy == target.omissionId) continue
            val s = shiftedHidden[item.omittedBy] ?: continue
            if (axis) item.translate(s, 0.0) else item.translate(0.0, s)
        }
        page.rooms = nextRooms.sortedWith(compareBy<Room>({ it.sideways }, { it.at }))
        if (axis) page.width += delta else page.height += delta
        return ReshapePages(listOf(page), listOf(before), listOf(PageShape.of(page)))
    }
}
