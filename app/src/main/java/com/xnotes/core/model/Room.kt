package com.xnotes.core.model

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.pal.RasterSurface
import com.xnotes.core.pal.Renderer

/**
 * Room the Insert space tool opened on a page: a band [size] content px tall from [at] px below the
 * page's top edge, across its whole width. On a page turned a quarter since, the band stands
 * [sideways]: [size] wide from [at] px right of its left edge, down its whole height. Its paper is
 * [color], or the page's own colour when null.
 *
 * An omission (the Omit tool) is the same kind of band with [omitted] > 0: it is a marker of
 * display thickness [size] hiding [omitted] content px of the page behind it, identified by
 * [omissionId]. Its hidden items stay in the page list tagged with that id, so they persist,
 * transform and restore with the page while painting, searching and hit-testing skip them. When
 * [revealed] its content shows in place (expanded back to [omitted] px) while the marker remains
 * available to collapse it again; hidden items are untagged in that state.
 */
data class Room(
    val at: Double,
    val size: Double,
    val sideways: Boolean = false,
    val color: Rgba? = null,
    val omitted: Double = 0.0,
    val omissionId: Int = 0,
    val revealed: Boolean = false,
) {
    /** Display extent along the axis: marker thickness collapsed, hidden content size revealed. */
    val extent: Double get() = if (revealed && isOmission) omitted else size
    val end: Double get() = at + extent
    /** True when this band collapses hidden content rather than inserting blank room. */
    val isOmission: Boolean get() = omitted > 0.0
    /** How much this band changes the page's displayed length along its axis. */
    val delta: Double get() = if (revealed) 0.0 else size - omitted
}

/**
 * The arithmetic of a page's rooms ([Page.rooms]). Display space is the page as it stands, room
 * and all; source space is the page as it was before any room opened, which is where its PDF page
 * and the marks on its text lie. Rooms on one axis never touch: a cut inside a room or on its edge
 * grows that room.
 */
object Rooms {

    /** Shorter than this, in content px, a room or a band is nothing. */
    const val EPS = 1e-6

    /** The rooms on one axis, in order. */
    fun on(rooms: List<Room>, sideways: Boolean): List<Room> = rooms.filter { it.sideways == sideways }

    /** All the room on one axis: inserted room plus the net collapse of omissions. */
    fun total(rooms: List<Room>, sideways: Boolean): Double = rooms.sumOf { if (it.sideways == sideways) it.delta else 0.0 }

    /** The inserted room a position [along] its axis lies in, counting [slop] past either edge, or null. Omission markers are not closable room. */
    fun at(rooms: List<Room>, along: Double, sideways: Boolean, slop: Double = 0.0): Room? =
        rooms.firstOrNull { !it.isOmission && it.sideways == sideways && along >= it.at - slop && along <= it.end + slop }

    /** [rooms] with [size] more room at [at], a new room in [color]: a cut inside a room or on its edge grows that room, and every room after moves on. */
    fun opened(rooms: List<Room>, at: Double, size: Double, sideways: Boolean = false, color: Rgba? = null): List<Room> {
        if (size <= EPS) return rooms
        val grown = at(rooms, at, sideways)
        val out = ArrayList<Room>(rooms.size + 1)
        for (r in rooms) {
            out += when {
                r.sideways != sideways -> r
                r === grown -> r.copy(size = r.size + size)
                !r.isOmission && r.at > at -> r.copy(at = r.at + size)
                r.isOmission && r.at >= at -> r.copy(at = r.at + size)
                else -> r
            }
        }
        if (grown == null) out += Room(at, size, sideways, color)
        return sorted(out)
    }

    /** [rooms] with the strip [from] to [to] of [room] closed, clamped to it; a room closed to nothing is gone, and every room after moves back. */
    fun closed(rooms: List<Room>, room: Room, from: Double, to: Double): List<Room> {
        if (room.isOmission) return rooms
        val a = maxOf(from, room.at)
        val b = minOf(to, room.end)
        val shut = b - a
        if (shut <= EPS) return rooms
        val out = ArrayList<Room>(rooms.size)
        for (r in rooms) {
            when {
                r == room -> if (r.size - shut > EPS) out += r.copy(size = r.size - shut)
                r.sideways == room.sideways && r.at > room.at -> out += r.copy(at = r.at - shut)
                else -> out += r
            }
        }
        return out
    }

    /** A display position along an axis as the source position it shows; a position in a room maps to where that room opened. */
    fun toSource(rooms: List<Room>, along: Double, sideways: Boolean): Double {
        var shift = 0.0
        for (r in rooms) {
            if (r.sideways != sideways || r.revealed) continue
            if (along >= r.end) shift += r.delta else if (along > r.at) return r.at - shift else break
        }
        return along - shift
    }

    /** A source position along an axis as the display position it shows at; a position exactly where a room opened stays above it. */
    fun toDisplay(rooms: List<Room>, along: Double, sideways: Boolean): Double {
        var shift = 0.0
        for (r in rooms) {
            if (r.sideways != sideways || r.revealed) continue
            val cut = r.at - shift
            if (along <= cut) break
            if (r.isOmission) {
                val hiddenEnd = cut + r.omitted
                if (along < hiddenEnd - EPS) return r.at
                shift += r.delta
            } else {
                shift += r.size
            }
        }
        return along + shift
    }

    /** One stretch of source between two cuts, shown [shift] further along. */
    class Band(val from: Double, val to: Double, val shift: Double)

    /** The source's [length] along an axis cut into the bands its rooms open between, empty ones left out. */
    fun bands(rooms: List<Room>, length: Double, sideways: Boolean): List<Band> {
        val out = ArrayList<Band>()
        var from = 0.0
        var shift = 0.0
        for (r in rooms) {
            if (r.sideways != sideways || r.revealed) continue
            val cut = r.at - shift
            if (cut >= length - EPS) {
                if (length - from > EPS) out += Band(maxOf(from, 0.0), length, shift)
                return out.filter { it.to - it.from > EPS }
            }
            if (r.isOmission) {
                val end = minOf(cut, length)
                if (end - from > EPS && end > 0.0) out += Band(maxOf(from, 0.0), end, shift)
                val hiddenEnd = cut + r.omitted
                from = maxOf(from, minOf(hiddenEnd, length))
                shift += r.delta
                if (from >= length - EPS) return out.filter { it.to - it.from > EPS }
            } else {
                if (cut - from > EPS && cut > 0.0) out += Band(maxOf(from, 0.0), minOf(cut, length), shift)
                from = maxOf(from, cut)
                shift += r.size
            }
        }
        if (length - from > EPS) out += Band(maxOf(from, 0.0), length, shift)
        return out.filter { it.to - it.from > EPS }
    }

    /** The stretch [from] to [to] of the source along an axis cut where its rooms open, each piece with the shift it shows at; the ends run on past the source. */
    fun pieces(rooms: List<Room>, from: Double, to: Double, sideways: Boolean): List<Band> {
        val out = ArrayList<Band>()
        var a = from
        var shift = 0.0
        for (r in rooms) {
            if (r.sideways != sideways || r.revealed) continue
            val cut = r.at - shift
            if (cut >= to) break
            if (r.isOmission) {
                val hiddenEnd = cut + r.omitted
                if (cut > a) out += Band(a, minOf(cut, to), shift)
                if (hiddenEnd > a) a = hiddenEnd
                shift += r.delta
                if (a >= to) break
            } else {
                if (cut > a) {
                    out += Band(a, cut, shift)
                    a = cut
                }
                shift += r.size
            }
        }
        if (to > a) out += Band(a, to, shift)
        return out
    }

    /** One rectangle of source, shown moved by [dx], [dy]. */
    class Tile(val source: Rect, val dx: Double, val dy: Double) {
        val display: Rect get() = source.translate(dx, dy)
    }

    /** A [sourceW] by [sourceH] source cut into the tiles its rooms open between. One tile without rooms. */
    fun tiles(rooms: List<Room>, sourceW: Double, sourceH: Double): List<Tile> {
        val xs = bands(rooms, sourceW, true)
        val ys = bands(rooms, sourceH, false)
        val out = ArrayList<Tile>(xs.size * ys.size)
        for (y in ys) for (x in xs) out += Tile(Rect(x.from, y.from, x.to - x.from, y.to - y.from), x.shift, y.shift)
        return out
    }

    /**
     * The paper of [cover] a [sourceW] by [sourceH] source does not show on once its rooms open:
     * the margins round it and the rooms through it. Just the margins without rooms.
     */
    fun paper(cover: Rect, rooms: List<Room>, sourceW: Double, sourceH: Double): List<Rect> {
        val xs = shown(bands(rooms, sourceW, true))
        val ys = shown(bands(rooms, sourceH, false))
        val out = ArrayList<Rect>()
        for ((a, b) in gaps(cover.top, cover.bottom, ys)) out += Rect(cover.left, a, cover.w, b - a)
        for ((a, b) in gaps(cover.left, cover.right, xs)) {
            for ((t, u) in ys) {
                val top = maxOf(t, cover.top)
                val bottom = minOf(u, cover.bottom)
                if (bottom - top > EPS) out += Rect(a, top, b - a, bottom - top)
            }
        }
        return out
    }

    /** Where [bands] show, display intervals in order. */
    private fun shown(bands: List<Band>): List<Pair<Double, Double>> = bands.map { it.from + it.shift to it.to + it.shift }

    /** The stretches of [from] to [to] that [taken], intervals in order, leave. */
    private fun gaps(from: Double, to: Double, taken: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val out = ArrayList<Pair<Double, Double>>()
        var at = from
        for ((a, b) in taken) {
            if (a - at > EPS) out += at to minOf(a, to)
            at = maxOf(at, b)
        }
        if (to - at > EPS) out += at to to
        return out.filter { it.second - it.first > EPS }
    }

    /** The source the tiles of a [sourceW] by [sourceH] source show within [region] come from, or null when none shows there. */
    fun sourceOf(region: Rect, rooms: List<Room>, sourceW: Double, sourceH: Double): Rect? {
        var out: Rect? = null
        for (t in tiles(rooms, sourceW, sourceH)) {
            val d = t.display
            val l = maxOf(d.left, region.left)
            val top = maxOf(d.top, region.top)
            val r = minOf(d.right, region.right)
            val b = minOf(d.bottom, region.bottom)
            if (r <= l || b <= top) continue
            val s = Rect(l - t.dx, top - t.dy, r - l, b - top)
            out = out?.union(s) ?: s
        }
        return out
    }

    /**
     * Draw [raster], a render of the source over [at] (source space), through [rooms]: each tile
     * where it shows, the room between them left bare. One render serves every tile, so the bands
     * match the page unbanded to the pixel.
     */
    fun drawBanded(r: Renderer, raster: RasterSurface, at: Rect, rooms: List<Room>, sourceW: Double, sourceH: Double) {
        for (t in tiles(rooms, sourceW, sourceH)) {
            if (!t.source.intersects(at)) continue
            r.save()
            r.clipRect(t.display)
            r.translate(t.dx, t.dy)
            r.drawRaster(raster, at)
            r.restore()
        }
    }

    /** [rooms] of a [w] by [h] page turned [turns] quarter turns clockwise with it. */
    fun turned(rooms: List<Room>, w: Double, h: Double, turns: Int): List<Room> {
        val q = PageTurn.normalize(turns)
        if (q == 0 || rooms.isEmpty()) return rooms
        return sorted(
            rooms.map { r ->
                when (q) {
                    1 -> if (r.sideways) r.copy(sideways = false) else r.copy(at = h - r.end, sideways = true)
                    2 -> if (r.sideways) r.copy(at = w - r.end) else r.copy(at = h - r.end)
                    else -> if (r.sideways) r.copy(at = w - r.end, sideways = false) else r.copy(sideways = true)
                }
            },
        )
    }

    /** [rooms] scaled by [k] with their page. */
    fun scaled(rooms: List<Room>, k: Double): List<Room> =
        if (k == 1.0) rooms else rooms.map { it.copy(at = it.at * k, size = it.size * k, omitted = it.omitted * k) }

    private fun sorted(rooms: List<Room>): List<Room> = rooms.sortedWith(compareBy<Room>({ it.sideways }, { it.at }))
}

/**
 * [p], a point of this page as it stands, on the page as it was before any room: where its PDF and
 * the marks on its text are measured. A point in room is on neither side of it, so it is null,
 * unless [clamp] takes it to where that room opened, as a drag across room wants.
 */
fun Page.sourcePoint(p: Pt, clamp: Boolean = false): Pt? {
    if (rooms.isEmpty()) return p
    if (!clamp && rooms.any { r -> !r.revealed && (if (r.sideways) p.x else p.y).let { v -> v > r.at && v < r.end } }) return null
    return Pt(Rooms.toSource(rooms, p.x, true), Rooms.toSource(rooms, p.y, false))
}

/** A point of the page as it was before any room, where this page shows it. */
fun Page.displayPoint(p: Pt): Pt = if (rooms.isEmpty()) p else Pt(Rooms.toDisplay(rooms, p.x, true), Rooms.toDisplay(rooms, p.y, false))

/** A rect of the page as it was before any room, where this page shows it: in pieces when room cuts across it. */
fun Page.displayRects(r: Rect): List<Rect> {
    if (rooms.isEmpty()) return listOf(r)
    val xs = Rooms.pieces(rooms, r.left, r.right, true)
    val ys = Rooms.pieces(rooms, r.top, r.bottom, false)
    val out = ArrayList<Rect>(xs.size * ys.size)
    for (y in ys) for (x in xs) out += Rect(x.from + x.shift, y.from + y.shift, x.to - x.from, y.to - y.from)
    return out
}

/**
 * [m], a mark on the page as it was before any room, as this page shows it: each line box where it
 * lands, in pieces when room cuts across it. [pxPerPt] is the page's px a point.
 */
fun Page.displayMarkup(m: TextMarkup, pxPerPt: Double): TextMarkup {
    if (rooms.isEmpty()) return m
    val quads = m.quads.flatMap { q ->
        displayRects(Rect.ltrb(q.left * pxPerPt, q.top * pxPerPt, q.right * pxPerPt, q.bottom * pxPerPt)).map { r ->
            com.xnotes.core.pdf.TextQuad((r.left / pxPerPt).toFloat(), (r.top / pxPerPt).toFloat(), (r.right / pxPerPt).toFloat(), (r.bottom / pxPerPt).toFloat(), q.quarter)
        }
    }
    return TextMarkup(m.id, m.type, m.color, m.intensity, quads, m.text, m.note, m.created, m.modified)
}

/** Run [paint], which draws in this page's source space, once for each tile its room cuts that into, each clipped to where it shows. */
inline fun Page.paintInBands(r: Renderer, paint: () -> Unit) {
    if (rooms.isEmpty()) return paint()
    for (t in Rooms.tiles(rooms, sourceWidth, sourceHeight)) {
        r.save()
        r.clipRect(t.display)
        r.translate(t.dx, t.dy)
        paint()
        r.restore()
    }
}

/** One vertical omission as the flow sees it: original flow rows [from] to [to] are hidden, and everything after moves by [delta]. */
class FlowOmission(val from: Double, val to: Double, val delta: Double)

/** The vertical omissions of this page in flow-text coordinates (flow ignores inserted room, so only omission deltas move it). */
fun Page.flowOmissions(): List<FlowOmission> {
    if (rooms.none { it.isOmission && !it.sideways }) return emptyList()
    val out = ArrayList<FlowOmission>()
    var shift = 0.0
    for (r in rooms) {
        if (r.sideways || r.revealed) continue
        if (r.isOmission) {
            val cut = r.at - shift
            out += FlowOmission(cut, cut + r.omitted, r.delta)
            shift += r.delta
        }
    }
    return out
}

/** The page's width without the room inserted into it: what its PDF page and margins measure against. */
val Page.sourceWidth: Double get() = width - Rooms.total(rooms, true)

/** The page's height without the room inserted into it. */
val Page.sourceHeight: Double get() = height - Rooms.total(rooms, false)
