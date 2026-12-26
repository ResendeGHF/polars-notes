package com.xnotes.core.room

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.BlankSpan
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.PageTurn
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Room
import com.xnotes.core.model.Rooms
import com.xnotes.core.model.flowOmissions
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.sourceHeight
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.format.DocumentCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files

/** Omit collapses a vertical page range behind a double-line marker and restores it losslessly. */
class OmitCutTest {

    private fun line(y: Double): Stroke =
        Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), listOf(Sample(50.0, y, 1.0), Sample(90.0, y, 1.0)))

    private fun vertical(y0: Double, y1: Double): Stroke =
        Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), listOf(Sample(100.0, y0, 1.0), Sample(100.0, y1, 1.0)))

    private fun page(): Page = Page(200.0, 400.0, mutableListOf(line(50.0), line(170.0), line(300.0)))

    @Test fun omitCollapsesMovesBelowAndKeepsHiddenContent() {
        val page = page()
        val above = page.items[0] as Stroke
        val hidden = page.items[1] as Stroke
        val below = page.items[2] as Stroke
        val cmd = OmitCut.omit(page, 120.0, 220.0, marker = 10.0)
        assertNotNull(cmd)
        assertEquals(310.0, page.height, 1e-6)
        assertEquals(400.0, page.sourceHeight, 1e-6)
        val room = page.rooms.single()
        assertTrue(room.isOmission)
        assertEquals(10.0, room.size, 1e-6)
        assertEquals(100.0, room.omitted, 1e-6)
        assertEquals(1, room.omissionId)
        assertEquals(0, above.omittedBy)
        assertEquals(1, hidden.omittedBy)
        assertEquals(0, below.omittedBy)
        assertEquals(50.0, above.yAt(0), 1e-6)
        assertEquals(170.0, hidden.yAt(0), 1e-6)
        assertEquals(210.0, below.yAt(0), 1e-6)

        val bands = Rooms.bands(page.rooms, page.sourceHeight, false)
        assertEquals(2, bands.size)
        assertEquals(0.0, bands[0].from, 1e-6)
        assertEquals(120.0, bands[0].to, 1e-6)
        assertEquals(130.0, bands[1].from + bands[1].shift, 1e-6)
        assertEquals(310.0, bands[1].to + bands[1].shift, 1e-6)

        cmd!!.undo()
        assertEquals(400.0, page.height, 1e-6)
        assertTrue(page.rooms.isEmpty())
        assertEquals(0, hidden.omittedBy)
        assertEquals(300.0, below.yAt(0), 1e-6)
        cmd.redo()
        assertEquals(310.0, page.height, 1e-6)
        assertEquals(1, hidden.omittedBy)
        assertEquals(210.0, below.yAt(0), 1e-6)
    }

    @Test fun restoreRevealsHiddenContentAndMovesFollowingContentBack() {
        val page = page()
        val hidden = page.items[1] as Stroke
        val below = page.items[2] as Stroke
        assertNotNull(OmitCut.omit(page, 120.0, 220.0, marker = 10.0))
        val room = page.rooms.single()
        val restore = OmitCut.restore(page, room)
        assertNotNull(restore)
        assertEquals(400.0, page.height, 1e-6)
        assertTrue(page.rooms.isEmpty())
        assertEquals(0, hidden.omittedBy)
        assertEquals(170.0, hidden.yAt(0), 1e-6)
        assertEquals(300.0, below.yAt(0), 1e-6)
        restore!!.undo()
        assertEquals(310.0, page.height, 1e-6)
        assertEquals(1, hidden.omittedBy)
        assertEquals(210.0, below.yAt(0), 1e-6)
    }

    @Test fun omissionAndHiddenItemsSurviveSaveAndReopen() {
        val doc = Document()
        val page = page()
        doc.pages += page
        assertNotNull(OmitCut.omit(page, 120.0, 220.0, marker = 10.0))
        val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())
        val bytes = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        val back = codec.read(ByteArrayInputStream(bytes), imageDir = Files.createTempDirectory("omit-img").toFile()).pages.single()
        assertEquals(page.height, back.height, 1e-6)
        assertEquals(page.rooms, back.rooms)
        assertEquals(listOf(0, 1, 0), back.items.map { it.omittedBy })
        assertEquals(210.0, (back.items[2] as Stroke).yAt(0), 1e-6)
        val restored = OmitCut.restore(back, back.rooms.single())
        assertNotNull(restored)
        assertTrue(back.rooms.isEmpty())
        assertEquals(400.0, back.height, 1e-6)
        assertEquals(170.0, (back.items[1] as Stroke).yAt(0), 1e-6)
        assertEquals(300.0, (back.items[2] as Stroke).yAt(0), 1e-6)
    }

    @Test fun insertionSpaceShiftsHiddenMarkerAndItsHiddenItemsTogether() {
        val page = page()
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        val hidden = page.items[1] as Stroke
        // Open room above the omission: the marker and its hidden content travel down.
        RoomCut.open(page, 40.0, 30.0)!!
        assertEquals(listOf(Room(40.0, 30.0), Room(150.0, 10.0, omitted = 100.0, omissionId = 1)), page.rooms)
        assertEquals(200.0, hidden.yAt(0), 1e-6)
        // Close it again: both return.
        RoomCut.close(page, page.rooms.first(), 40.0, 70.0)!!
        assertEquals(listOf(Room(120.0, 10.0, omitted = 100.0, omissionId = 1)), page.rooms)
        assertEquals(170.0, hidden.yAt(0), 1e-6)
    }

    @Test fun omissionMarkerHitTestAndInvalidRanges() {
        val page = page()
        assertNull(OmitCut.omit(page, 120.0, 125.0, marker = 10.0))
        assertNull(OmitCut.omit(page, 120.0, 220.0, marker = 0.0))
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        assertNotNull(OmitCut.omissionAt(page, Pt(20.0, 125.0)))
        assertNull(OmitCut.omissionAt(page, Pt(20.0, 250.0)))
    }

    @Test fun omissionSurvivesQuarterTurnAndRestoresToTheUncollapsedSheet() {
        val page = page()
        val above = page.items[0] as Stroke
        val hidden = page.items[1] as Stroke
        val below = page.items[2] as Stroke
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        PageTurn.turn(page, Document(), 1)
        assertEquals(310.0, page.width, 1e-6)
        assertEquals(200.0, page.height, 1e-6)
        assertEquals(listOf(Room(180.0, 10.0, sideways = true, omitted = 100.0, omissionId = 1)), page.rooms)
        // Hidden content turned with the uncollapsed 400px-tall sheet, not the 310px collapsed one.
        assertEquals(230.0, hidden.xAt(0), 1e-6)
        assertEquals(50.0, hidden.yAt(0), 1e-6)
        val restore = OmitCut.restore(page, page.rooms.single())
        assertNotNull(restore)
        assertEquals(400.0, page.width, 1e-6)
        assertEquals(200.0, page.height, 1e-6)
        assertTrue(page.rooms.isEmpty())
        assertEquals(0, hidden.omittedBy)
        assertEquals(230.0, hidden.xAt(0), 1e-6)
        assertEquals(350.0, above.xAt(0), 1e-6)
        assertEquals(100.0, below.xAt(0), 1e-6)
    }

    @Test fun flowOmissionsMapTheOmittedRange() {
        val page = page()
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        val band = page.flowOmissions().single()
        assertEquals(120.0, band.from, 1e-6)
        assertEquals(220.0, band.to, 1e-6)
        assertEquals(-90.0, band.delta, 1e-6)
    }

    @Test fun revealShowsHiddenRangeAndCollapseHidesItAgain() {
        val page = page()
        val hidden = page.items[1] as Stroke
        val below = page.items[2] as Stroke
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        val reveal = OmitCut.reveal(page, page.rooms.single())
        assertNotNull(reveal)
        assertEquals(400.0, page.height, 1e-6)
        assertTrue(page.rooms.single().revealed)
        assertEquals(0, hidden.omittedBy)
        assertEquals(170.0, hidden.yAt(0), 1e-6)
        assertEquals(300.0, below.yAt(0), 1e-6)
        assertTrue(page.flowOmissions().isEmpty())
        assertEquals(1, Rooms.bands(page.rooms, page.sourceHeight, false).size)
        assertEquals(170.0, Rooms.toSource(page.rooms, 170.0, false), 1e-6)
        assertEquals(170.0, Rooms.toDisplay(page.rooms, 170.0, false), 1e-6)
        assertEquals(Rect(0.0, 120.0, 200.0, 100.0), Rooms.sourceOf(Rect(0.0, 120.0, 200.0, 100.0), page.rooms, 200.0, 400.0))

        val collapse = OmitCut.collapse(page, page.rooms.single())
        assertNotNull(collapse)
        assertEquals(310.0, page.height, 1e-6)
        assertTrue(!page.rooms.single().revealed)
        assertEquals(1, hidden.omittedBy)
        assertEquals(170.0, hidden.yAt(0), 1e-6)
        assertEquals(210.0, below.yAt(0), 1e-6)

        collapse!!.undo()
        assertEquals(400.0, page.height, 1e-6)
        assertTrue(page.rooms.single().revealed)
        assertEquals(0, hidden.omittedBy)
        assertEquals(300.0, below.yAt(0), 1e-6)
        reveal!!.redo()
        assertTrue(page.rooms.single().revealed)
        reveal.undo()
        assertEquals(310.0, page.height, 1e-6)
        assertEquals(1, hidden.omittedBy)
    }

    @Test fun restoreRemovesRevealedOmissionWithoutMovingPage() {
        val page = page()
        val hidden = page.items[1] as Stroke
        val below = page.items[2] as Stroke
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        OmitCut.reveal(page, page.rooms.single())!!
        val restore = OmitCut.restore(page, page.rooms.single())
        assertNotNull(restore)
        assertEquals(400.0, page.height, 1e-6)
        assertTrue(page.rooms.isEmpty())
        assertEquals(0, hidden.omittedBy)
        assertEquals(170.0, hidden.yAt(0), 1e-6)
        assertEquals(300.0, below.yAt(0), 1e-6)
        restore!!.undo()
        assertEquals(400.0, page.height, 1e-6)
        assertTrue(page.rooms.single().revealed)
        assertEquals(0, hidden.omittedBy)
    }

    @Test fun revealedOmissionSurvivesSaveAndReopen() {
        val doc = Document()
        val page = page()
        doc.pages += page
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        OmitCut.reveal(page, page.rooms.single())!!
        val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())
        val bytes = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        val back = codec.read(ByteArrayInputStream(bytes), imageDir = Files.createTempDirectory("omit-img").toFile()).pages.single()
        assertEquals(page.height, back.height, 1e-6)
        assertEquals(page.rooms, back.rooms)
        assertTrue(back.rooms.single().revealed)
        assertEquals(listOf(0, 0, 0), back.items.map { it.omittedBy })
        assertEquals(170.0, (back.items[1] as Stroke).yAt(0), 1e-6)
        assertEquals(300.0, (back.items[2] as Stroke).yAt(0), 1e-6)
        assertNotNull(OmitCut.collapse(back, back.rooms.single()))
        assertEquals(310.0, back.height, 1e-6)
        assertEquals(listOf(0, 1, 0), back.items.map { it.omittedBy })
    }

    @Test fun revealedOmissionTurnsExpandedAndCollapsesSideways() {
        val page = page()
        val hidden = page.items[1] as Stroke
        val below = page.items[2] as Stroke
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        OmitCut.reveal(page, page.rooms.single())!!
        PageTurn.turn(page, Document(), 1)
        assertEquals(400.0, page.width, 1e-6)
        assertEquals(200.0, page.height, 1e-6)
        val turned = page.rooms.single()
        assertTrue(turned.revealed)
        assertTrue(turned.sideways)
        assertEquals(180.0, turned.at, 1e-6)
        assertEquals(350.0, (page.items[0] as Stroke).xAt(0), 1e-6)
        assertEquals(230.0, hidden.xAt(0), 1e-6)
        assertNotNull(OmitCut.collapse(page, turned))
        assertEquals(310.0, page.width, 1e-6)
        assertEquals(200.0, page.height, 1e-6)
        assertEquals(1, hidden.omittedBy)
        assertEquals(230.0, hidden.xAt(0), 1e-6)
        assertEquals(260.0, (page.items[0] as Stroke).xAt(0), 1e-6)
        assertEquals(100.0, below.xAt(0), 1e-6)
    }

    @Test fun revealAndCollapseKeepNextOmissionAligned() {
        val page = page()
        OmitCut.omit(page, 120.0, 220.0, marker = 10.0)!!
        OmitCut.omit(page, 240.0, 280.0, marker = 10.0)!!
        assertEquals(280.0, page.height, 1e-6)
        val first = page.rooms.first { it.omissionId == 1 }
        OmitCut.reveal(page, first)!!
        assertEquals(370.0, page.height, 1e-6)
        val secondAfter = page.rooms.first { it.omissionId == 2 }
        assertEquals(330.0, secondAfter.at, 1e-6)
        OmitCut.collapse(page, page.rooms.first { it.omissionId == 1 })!!
        assertEquals(280.0, page.height, 1e-6)
        assertEquals(240.0, page.rooms.first { it.omissionId == 2 }.at, 1e-6)
    }

    @Test fun omitSplitsItemsCrossingItsEdges() {
        val crossingBoth = vertical(80.0, 280.0)
        val crossingTop = vertical(70.0, 160.0)
        val crossingBottom = vertical(180.0, 260.0)
        val page = Page(200.0, 400.0, mutableListOf(crossingBoth, crossingTop, crossingBottom))
        val cmd = OmitCut.omit(page, 120.0, 220.0, marker = 10.0, split = true)
        assertNotNull(cmd)
        assertEquals(400.0 - 90.0, page.height, 1e-6)
        // Every cut item contributes its visible pieces and hidden inner pieces to the page.
        val hidden = page.items.filter { it.omittedBy == 1 }
        val visible = page.items.filter { it.omittedBy == 0 }
        assertEquals(3, hidden.size)
        assertEquals(4, visible.size)
        for (piece in hidden) {
            val (lo, hi) = RoomCut.reach(piece, false)
            assertTrue("hidden piece $lo..$hi should lie in the omitted range", lo >= 120.0 - 2.0 && hi <= 220.0 + 2.0)
        }
        for (piece in visible) {
            val (lo, hi) = RoomCut.reach(piece, false)
            assertTrue("visible piece $lo..$hi should not stay inside the omitted range", hi <= 120.0 + 2.0 || lo >= 120.0 - 2.0)
        }
        cmd!!.undo()
        assertEquals(400.0, page.height, 1e-6)
        assertEquals(3, page.items.size)
        assertTrue(page.items.all { it.omittedBy == 0 })
        assertEquals(280.0, (page.items[0] as Stroke).yAt(1), 1e-3)
        cmd.redo()
        assertEquals(400.0 - 90.0, page.height, 1e-6)
        assertEquals(7, page.items.size)
    }

    @Test fun omitWithoutSplitKeepsCrossingItemsWholeByTheirMiddle() {
        val crossing = vertical(70.0, 160.0)
        val below = vertical(200.0, 280.0)
        val crossingBefore = crossing.bounds()
        val belowBefore = below.bounds()
        val page = Page(200.0, 400.0, mutableListOf(crossing, below))
        val cmd = OmitCut.omit(page, 120.0, 220.0, marker = 10.0, split = false)
        assertNotNull(cmd)
        assertEquals(2, page.items.size)
        assertEquals(listOf(0, 0), page.items.map { it.omittedBy })
        // Its middle is above the range, so the crossing stroke stays whole and unmoved.
        assertEquals(crossingBefore, (page.items[0] as Stroke).bounds())
        // A whole stroke below moves up with the collapsed content.
        assertEquals(belowBefore.top - 90.0, (page.items[1] as Stroke).bounds().top, 1e-6)
        assertEquals(belowBefore.bottom - 90.0, (page.items[1] as Stroke).bounds().bottom, 1e-6)
        cmd!!.undo()
        assertEquals(400.0, page.height, 1e-6)
        assertEquals(crossingBefore, (page.items[0] as Stroke).bounds())
        assertEquals(belowBefore, (page.items[1] as Stroke).bounds())
    }

    @Test fun omitCollapsesInsertedRoomAndRevealRestoresIt() {
        val page = Page(200.0, 400.0, mutableListOf(line(50.0), line(170.0), line(300.0)))
        assertNotNull(RoomCut.open(page, 120.0, 60.0))
        val below = page.items[1] as Stroke
        val last = page.items[2] as Stroke
        assertEquals(460.0, page.height, 1e-6)
        assertEquals(230.0, below.yAt(0), 1e-6)
        assertEquals(360.0, last.yAt(0), 1e-6)

        val cmd = OmitCut.omit(page, 120.0, 180.0, marker = 10.0)
        assertNotNull(cmd)
        assertEquals(410.0, page.height, 1e-6)
        assertEquals(400.0, page.sourceHeight, 1e-6)
        val room = page.rooms.single()
        assertTrue(room.isOmission)
        assertEquals(10.0, room.size, 1e-6)
        assertEquals(60.0, room.omitted, 1e-6)
        assertEquals(0.0, room.sourceHidden, 1e-6)
        assertEquals(listOf(BlankSpan(0.0, 60.0)), room.blankSpans)
        assertEquals(180.0, below.yAt(0), 1e-6)
        assertEquals(310.0, last.yAt(0), 1e-6)

        cmd!!.undo()
        assertEquals(460.0, page.height, 1e-6)
        assertEquals(listOf(Room(120.0, 60.0)), page.rooms)
        assertEquals(230.0, below.yAt(0), 1e-6)
        assertEquals(360.0, last.yAt(0), 1e-6)
        cmd.redo()

        val reveal = OmitCut.reveal(page, page.rooms.single())
        assertNotNull(reveal)
        assertEquals(460.0, page.height, 1e-6)
        assertEquals(400.0, page.sourceHeight, 1e-6)
        assertTrue(page.rooms.single().revealed)
        assertEquals(listOf(BlankSpan(0.0, 60.0)), page.rooms.single().blankSpans)
        assertEquals(230.0, below.yAt(0), 1e-6)
        assertEquals(360.0, last.yAt(0), 1e-6)

        val collapse = OmitCut.collapse(page, page.rooms.single())
        assertNotNull(collapse)
        assertEquals(410.0, page.height, 1e-6)
        assertEquals(180.0, below.yAt(0), 1e-6)
        assertEquals(310.0, last.yAt(0), 1e-6)
        assertTrue(!page.rooms.single().revealed)

        val restore = OmitCut.restore(page, page.rooms.single())
        assertNotNull(restore)
        assertEquals(460.0, page.height, 1e-6)
        assertEquals(400.0, page.sourceHeight, 1e-6)
        assertEquals(listOf(Room(120.0, 60.0)), page.rooms)
        assertEquals(230.0, below.yAt(0), 1e-6)
        assertEquals(360.0, last.yAt(0), 1e-6)
        restore!!.undo()
        assertEquals(410.0, page.height, 1e-6)
        assertEquals(180.0, below.yAt(0), 1e-6)
    }

    @Test fun omitAcrossInsertedRoomAndContentRestoresMixedBand() {
        val page = Page(200.0, 400.0, mutableListOf(line(50.0), line(120.0), line(250.0), line(350.0)))
        assertNotNull(RoomCut.open(page, 100.0, 50.0))
        val hidden = page.items[1] as Stroke
        val after1 = page.items[2] as Stroke
        val after2 = page.items[3] as Stroke
        assertEquals(170.0, hidden.yAt(0), 1e-6)
        assertEquals(300.0, after1.yAt(0), 1e-6)
        assertEquals(400.0, after2.yAt(0), 1e-6)

        val cmd = OmitCut.omit(page, 100.0, 220.0, marker = 10.0)
        assertNotNull(cmd)
        assertEquals(340.0, page.height, 1e-6)
        assertEquals(400.0, page.sourceHeight, 1e-6)
        val room = page.rooms.single()
        assertEquals(10.0, room.size, 1e-6)
        assertEquals(120.0, room.omitted, 1e-6)
        assertEquals(70.0, room.sourceHidden, 1e-6)
        assertEquals(-60.0, room.delta, 1e-6)
        assertEquals(listOf(BlankSpan(0.0, 50.0)), room.blankSpans)
        assertEquals(1, hidden.omittedBy)
        assertEquals(190.0, after1.yAt(0), 1e-6)
        assertEquals(290.0, after2.yAt(0), 1e-6)

        val reveal = OmitCut.reveal(page, page.rooms.single())
        assertNotNull(reveal)
        assertEquals(450.0, page.height, 1e-6)
        assertEquals(400.0, page.sourceHeight, 1e-6)
        assertEquals(0, hidden.omittedBy)
        assertEquals(170.0, hidden.yAt(0), 1e-6)
        assertEquals(300.0, after1.yAt(0), 1e-6)
        assertEquals(400.0, after2.yAt(0), 1e-6)
        // Revealed mapping matches the original inserted room: source 100..120 lands after the blank band.
        assertEquals(170.0, Rooms.toDisplay(page.rooms, 120.0, false), 1e-6)
        assertEquals(300.0, Rooms.toDisplay(page.rooms, 250.0, false), 1e-6)
        assertEquals(120.0, Rooms.toSource(page.rooms, 170.0, false), 1e-6)
        val bands = Rooms.bands(page.rooms, page.sourceHeight, false)
        assertEquals(2, bands.size)
        assertEquals(0.0, bands[0].shift, 1e-6)
        assertEquals(50.0, bands[1].shift, 1e-6)

        val collapse = OmitCut.collapse(page, page.rooms.single())
        assertNotNull(collapse)
        assertEquals(340.0, page.height, 1e-6)
        assertEquals(1, hidden.omittedBy)
        assertEquals(190.0, after1.yAt(0), 1e-6)
        assertEquals(290.0, after2.yAt(0), 1e-6)

        OmitCut.reveal(page, page.rooms.single())!!
        val restore = OmitCut.restore(page, page.rooms.single())
        assertNotNull(restore)
        assertEquals(450.0, page.height, 1e-6)
        assertEquals(400.0, page.sourceHeight, 1e-6)
        assertEquals(listOf(Room(100.0, 50.0)), page.rooms)
        assertEquals(170.0, hidden.yAt(0), 1e-6)
        assertEquals(300.0, after1.yAt(0), 1e-6)
        assertEquals(400.0, after2.yAt(0), 1e-6)
    }

    @Test fun omitClipsInsertedRoomAtBandEdgesAndRestoresIt() {
        val page = Page(200.0, 400.0, mutableListOf(line(50.0), line(250.0)))
        assertNotNull(RoomCut.open(page, 80.0, 50.0))
        val below = page.items[1] as Stroke
        assertEquals(300.0, below.yAt(0), 1e-6)
        val cmd = OmitCut.omit(page, 100.0, 220.0, marker = 10.0)
        assertNotNull(cmd)
        assertEquals(340.0, page.height, 1e-6)
        assertEquals(400.0, page.sourceHeight, 1e-6)
        assertEquals(listOf(Room(80.0, 20.0), Room(100.0, 10.0, omitted = 120.0, omissionId = 1, blankSpans = listOf(BlankSpan(0.0, 30.0)))), page.rooms)
        assertEquals(190.0, below.yAt(0), 1e-6)
        assertNotNull(OmitCut.reveal(page, page.rooms.last()))
        assertNotNull(OmitCut.restore(page, page.rooms.last()))
        assertEquals(450.0, page.height, 1e-6)
        assertEquals(listOf(Room(80.0, 50.0)), page.rooms)
        assertEquals(300.0, below.yAt(0), 1e-6)
    }

    @Test fun mixedOmissionWithBlankSpansSurvivesSaveAndReopen() {
        val doc = Document()
        val page = Page(200.0, 400.0, mutableListOf(line(50.0), line(120.0), line(250.0)))
        doc.pages += page
        RoomCut.open(page, 100.0, 50.0)!!
        OmitCut.omit(page, 100.0, 220.0, marker = 10.0)!!
        val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())
        val bytes = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        val back = codec.read(ByteArrayInputStream(bytes), imageDir = Files.createTempDirectory("omit-blank").toFile()).pages.single()
        assertEquals(page.rooms, back.rooms)
        assertEquals(listOf(BlankSpan(0.0, 50.0)), back.rooms.single().blankSpans)
        assertEquals(page.height, back.height, 1e-6)
        assertNotNull(OmitCut.reveal(back, back.rooms.single()))
        assertEquals(400.0, back.sourceHeight, 1e-6)
        assertNotNull(OmitCut.restore(back, back.rooms.single()))
        assertEquals(listOf(Room(100.0, 50.0)), back.rooms)
    }

    @Test fun omitMarkerColourSurvivesSaveAndReopen() {
        val doc = Document()
        val page = page()
        val color = Rgba(180, 60, 40, 255)
        doc.pages += page
        assertNotNull(OmitCut.omit(page, 120.0, 220.0, marker = 10.0, color = color))
        assertEquals(color, page.rooms.single().color)
        val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())
        val bytes = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        val back = codec.read(ByteArrayInputStream(bytes), imageDir = Files.createTempDirectory("omit-color").toFile()).pages.single()
        assertEquals(color, back.rooms.single().color)
        assertEquals(page.rooms, back.rooms)
    }
}
