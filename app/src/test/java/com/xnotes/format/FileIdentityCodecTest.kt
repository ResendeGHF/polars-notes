package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.Document
import com.xnotes.core.model.NoteLinkItem
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** The stable file id and note-link target id travel inside both bundle formats. */
class FileIdentityCodecTest {
    private val noteCodec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())
    private val canvasCodec = CanvasCodec(FakeImageCodec(), FakeTextMeasurer())

    @Test fun noteRoundTripsFileIdAndLinkTargetId() {
        val link = NoteLinkItem(
            Rect(10.0, 20.0, 200.0, 60.0),
            displayName = "Go",
            targetUri = "content://old/uri",
            targetName = "Target.pnote",
            pages = listOf(0, 2),
            color = Rgba(1, 2, 3, 255),
            targetId = "target-unique-id",
        )
        val doc = Document(pages = mutableListOf(Page(400.0, 600.0, mutableListOf(link))), fileId = "file-unique-id")
        val out = ByteArrayOutputStream()
        noteCodec.write(doc, out)
        val raw = out.toByteArray()
        val back = noteCodec.read(ByteArrayInputStream(raw))
        assertEquals("file-unique-id", back.fileId)
        val got = back.pages.single().items.single() as NoteLinkItem
        assertEquals("target-unique-id", got.targetId)
        assertEquals("content://old/uri", got.targetUri)
    }

    @Test fun canvasRoundTripsFileIdAndLinkTargetId() {
        val link = NoteLinkItem(
            Rect(1.0, 2.0, 120.0, 40.0),
            displayName = "Go",
            targetUri = "old-uri",
            targetName = "Other",
            pages = listOf(1),
            color = Rgba(4, 5, 6, 255),
            targetId = "target-canvas-id",
        )
        val doc = InfiniteDocument(fileId = "canvas-unique-id")
        doc.add(link)
        val out = ByteArrayOutputStream()
        canvasCodec.write(doc, out)
        val back = canvasCodec.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals("canvas-unique-id", back.fileId)
        val got = back.items.single() as NoteLinkItem
        assertEquals("target-canvas-id", got.targetId)
    }
}
