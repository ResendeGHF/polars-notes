package com.xnotes.core.room

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.PageTurn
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
}
