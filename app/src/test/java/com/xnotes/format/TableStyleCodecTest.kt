package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.BoxStyle
import com.xnotes.core.model.CellStyle
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.TableItem
import com.xnotes.core.model.TableLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class TableStyleCodecTest {
    private val notes = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun bytesOf(doc: Document) = ByteArrayOutputStream().also { notes.write(doc, it) }.toByteArray()

    private fun manifestOf(bundle: ByteArray): String = ZipInputStream(ByteArrayInputStream(bundle)).use { zis ->
        generateSequence { zis.nextEntry }.first { it.name == "manifest.json" }
        zis.readBytes().decodeToString()
    }

    private fun read(bytes: ByteArray): Document =
        notes.read(ByteArrayInputStream(bytes), imageDir = Files.createTempDirectory("table-img").toFile())

    private fun readManifest(manifest: String): Document {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use {
            it.putNextEntry(ZipEntry("manifest.json"))
            it.write(manifest.toByteArray())
            it.closeEntry()
        }
        return read(out.toByteArray())
    }

    @Test fun tableFrameLinesStylesAndTextValuesRoundTripTogether() {
        val table = TableItem.create(Rect(10.0, 20.0, 200.0, 100.0), 3, 3, Rgba(1, 2, 3, 255), 2.0).also {
            it.box = BoxStyle(Rgba(10, 20, 30, 80), Rgba(200, 0, 0, 255), 3.0, 16.0)
            it.lines = TableLines(dashed = true, dashLength = 12.0, dashGap = 5.0, neon = true, neonStrength = 0.9)
            it.headerRow = true
            it.bandedRows = true
            it.cellPadding = 9.5
            it.setCell(0, 0, "1/2")
            it.setCell(2, 2, "50%")
            it.setCellStyle(0, 0, CellStyle(fill = Rgba(255, 0, 0, 255)))
            it.setCellStyle(2, 1, CellStyle(border = Rgba(0, 0, 255, 255), borderWidth = 2.5))
            it.setCellTextColor(0, 0, Rgba(255, 0, 0, 255))
            it.setCellTextColor(2, 2, Rgba(0, 128, 255, 255))
        }
        val doc = Document().also { it.pages += Page(400.0, 400.0).also { p -> p.items += table } }
        val bytes = bytesOf(doc)
        val manifest = manifestOf(bytes)
        assertTrue(manifest.contains("\"kind\":\"table\""))
        assertTrue(manifest.contains("\"cells\":[[\"1\\/2\""))
        assertTrue(manifest.contains("\"cell_styles\""))
        assertTrue(manifest.contains("\"cell_text_colors\""))
        assertTrue(manifest.contains("\"box_fill\""))
        assertTrue(manifest.contains("\"neon_strength\":0.9"))
        assertTrue(manifest.contains("\"table_header\":true"))
        assertTrue(manifest.contains("\"table_banded\":true"))
        assertTrue(manifest.contains("\"table_padding\":9.5"))
        val t = read(bytes).pages.single().items.single() as TableItem
        assertEquals(table.box, t.box)
        assertEquals(table.lines, t.lines)
        assertTrue(t.headerRow)
        assertTrue(t.bandedRows)
        assertEquals(9.5, t.cellPadding, 1e-9)
        assertEquals("1/2", t.cell(0, 0))
        assertEquals("50%", t.cell(2, 2))
        val ringed = CellStyle(border = Rgba(0, 0, 255, 255), borderWidth = 2.5)
        assertEquals(
            mapOf((0 to 0) to CellStyle(fill = Rgba(255, 0, 0, 255)), (2 to 1) to ringed),
            t.cellStyles,
        )
        assertEquals(mapOf((0 to 0) to Rgba(255, 0, 0, 255), (2 to 2) to Rgba(0, 128, 255, 255)), t.cellTextColors)
        t.insertColumn(0)
        t.removeRows(1..1)
        assertEquals("1/2", t.cell(1, 0))
        assertEquals("50%", t.cell(3, 1))
        assertEquals(
            mapOf((0 to 1) to CellStyle(fill = Rgba(255, 0, 0, 255)), (1 to 2) to ringed),
            t.cellStyles,
        )
        assertEquals(mapOf((0 to 1) to Rgba(255, 0, 0, 255), (1 to 3) to Rgba(0, 128, 255, 255)), t.cellTextColors)
    }

    @Test fun aPlainTableWritesNoNewStyleFields() {
        val table = TableItem.create(Rect(0.0, 0.0, 100.0, 80.0), 2, 2, Rgba(0, 0, 0, 255))
        val doc = Document().also { it.pages += Page(400.0, 400.0).also { p -> p.items += table } }
        val manifest = manifestOf(bytesOf(doc))
        for (key in listOf("box_fill", "box_border", "box_border_width", "box_corner", "dashed", "neon", "cell_styles", "cell_text_colors", "table_header", "table_banded", "table_padding")) {
            assertFalse(key, manifest.contains("\"$key\""))
        }
    }

    @Test fun sponkaStyleCellObjectsInCellsStillParse() {
        val doc = readManifest(
            """{"format":"xnote","pages":[{"width":400,"height":400,"items":[
              {"kind":"table","rect":[0,0,100,100],"cols":[1],"rows":[1],"stroke_rgba":[0,0,0,255],"stroke_width":2,
               "cells":[{"row":0,"col":0,"fill":[255,0,0,255],"border":[0,0,255,255],"border_width":2.0}]}
            ]}]}""",
        )
        val t = doc.pages.single().items.single() as TableItem
        assertEquals(CellStyle(Rgba(255, 0, 0, 255), Rgba(0, 0, 255, 255), 2.0), t.cellStyles[0 to 0])
        assertTrue(t.cellGrid().flatten().all { it.isEmpty() })
    }
}
