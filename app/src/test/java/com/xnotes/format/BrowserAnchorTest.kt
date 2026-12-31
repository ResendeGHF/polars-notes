package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.BrowserAnchorItem
import com.xnotes.core.model.Document
import com.xnotes.core.model.EraseRule
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.deepCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files

class BrowserAnchorTest {
    private val measurer = FakeTextMeasurer()
    private val canvasCodec = CanvasCodec(FakeImageCodec(), measurer)
    private val docCodec = DocumentCodec(FakeImageCodec(), measurer)

    private fun anchor(): BrowserAnchorItem = BrowserAnchorItem(
        Rect(12.0, 34.0, BrowserAnchorItem.ICON_SIZE, BrowserAnchorItem.ICON_SIZE),
        title = "Simulation",
        url = "https://example.com/sim",
        html = "<b>hello</b>",
        color = Rgba(10, 120, 220, 255),
        htmlColor = Rgba(255, 248, 225, 255),
        allowNetwork = true,
        allowStorage = true,
        sessionJson = "{\"v\":1,\"url\":\"https://example.com/sim\"}",
    )

    @Test fun anchorDeepCopyKeepsEveryFieldAndIsIndependent() {
        val item = anchor()
        val copy = item.deepCopy(measurer) as BrowserAnchorItem
        assertEquals(item.rect, copy.rect)
        assertEquals("Simulation", copy.title)
        assertEquals("https://example.com/sim", copy.url)
        assertEquals("<b>hello</b>", copy.html)
        assertEquals(item.color, copy.color)
        assertEquals(item.htmlColor, copy.htmlColor)
        assertTrue(copy.allowNetwork)
        assertTrue(copy.allowStorage)
        assertEquals("", copy.sessionJson)
        copy.translate(5.0, 6.0)
        assertEquals(12.0, item.rect.x, 1e-9)
        assertEquals(17.0, copy.rect.x, 1e-9)
    }

    @Test fun anchorIsAWholeErasableMathIcon() {
        val item = anchor()
        assertTrue(EraseRule.whole(item))
        assertTrue(EraseRule.takes(item, 12.0 + 20.0, 34.0 + 20.0, 4.0, com.xnotes.core.tools.SelectKind.ALL))
    }

    @Test fun pagedNoteRoundTripPreservesBrowserAnchor() {
        val doc = Document(dpi = 150)
        doc.pages += Page(1240.0, 1754.0).also { it.items.add(anchor()) }
        val out = ByteArrayOutputStream()
        docCodec.write(doc, out)
        val back = docCodec.read(ByteArrayInputStream(out.toByteArray()))
        val item = back.pages.single().items.single() as BrowserAnchorItem
        assertEquals("Simulation", item.title)
        assertEquals("https://example.com/sim", item.url)
        assertEquals("<b>hello</b>", item.html)
        assertEquals(Rgba(10, 120, 220, 255), item.color)
        assertEquals(Rgba(255, 248, 225, 255), item.htmlColor)
        assertTrue(item.allowNetwork)
        assertTrue(item.allowStorage)
        assertEquals("{\"v\":1,\"url\":\"https://example.com/sim\"}", item.sessionJson)
        assertEquals(12.0, item.rect.x, 1e-9)
    }

    @Test fun canvasRoundTripPreservesBrowserAnchor() {
        val doc = InfiniteDocument()
        doc.add(anchor())
        val out = ByteArrayOutputStream()
        canvasCodec.write(doc, out)
        val dir = Files.createTempDirectory("xnotes-browser-img").toFile()
        val back = canvasCodec.read(ByteArrayInputStream(out.toByteArray()), imageDir = dir)
        val item = back.items.single() as BrowserAnchorItem
        assertEquals("Simulation", item.title)
        assertEquals("https://example.com/sim", item.url)
        assertEquals("<b>hello</b>", item.html)
        assertTrue(item.allowNetwork)
        assertTrue(item.allowStorage)
        assertTrue(item.sessionJson.contains("example.com"))
    }
}
