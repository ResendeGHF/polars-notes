package com.xnotes.sdocx

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.AudioItem
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.TextItem
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.ImageSize
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.ImageCodec
import com.xnotes.core.pal.LineMetrics
import com.xnotes.core.pal.TextFlags
import com.xnotes.core.pal.TextMeasurer
import com.xnotes.core.text.CharStyle
import com.xnotes.core.text.ListKind
import com.xnotes.core.text.ParaAlign
import com.xnotes.core.text.Paragraph
import com.xnotes.core.text.Run
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Typed Samsung notes store flowing text in note.note (including per-run colour,
 * highlight and decoration spans plus paragraph alignment/list/heading) and page
 * text boxes carry per-character spans too. These tests cover those rich-text
 * paths in both directions without binary fixtures.
 */
class SdocxRichTextTest {
    private val fakeImages = object : ImageCodec {
        override fun probeFile(path: String): ImageSize? = ImageSize(100, 100)
    }
    private val fakeMeasurer = object : TextMeasurer {
        override fun measure(text: String, font: FontSpec, wrapWidth: Double, flags: TextFlags): Rect =
            Rect(0.0, 0.0, wrapWidth, 20.0)
        override fun lineHeight(font: FontSpec): Double = 20.0
        override fun metrics(font: FontSpec): LineMetrics = LineMetrics(16.0, 4.0)
        override fun advances(text: String, font: FontSpec): DoubleArray = DoubleArray(text.length) { 10.0 }
    }

    // --- synthetic Samsung binary builders ---

    private fun frameBK(kind: Int, props: ByteArray, fields: ByteArray, fixed: ByteArray, flex: ByteArray): ByteArray {
        val propSize = 1 + props.size
        val fieldSize = 1 + fields.size
        val headerSize = 2 + 4 + propSize + fieldSize
        val flexOffset = if (flex.isEmpty() && fields.all { it == 0.toByte() }) 0 else 4 + headerSize + fixed.size
        val size = 4 + headerSize + fixed.size + flex.size
        val w = SdocxWriter()
        w.writeU32(size.toLong())
        w.writeI16(kind)
        w.writeU32(flexOffset.toLong())
        w.writeU8(props.size); w.writeBytes(props)
        w.writeU8(fields.size); w.writeBytes(fields)
        w.writeBytes(fixed); w.writeBytes(flex)
        return w.bytes()
    }

    private fun baseFrame(bbox: DoubleArray): ByteArray {
        val fixed = SdocxWriter()
        fixed.writeU32(4000)
        fixed.writeUtf8U16(UUID.randomUUID().toString())
        fixed.writeI64(0)
        for (v in bbox) fixed.writeF64(v)
        fixed.writeI32(0); fixed.writeU8(0)
        return frameBK(0, byteArrayOf(0xBF.toByte(), 0x01), byteArrayOf(0x00, 0x60, 0x00, 0x00), fixed.bytes(), ByteArray(0))
    }

    private fun shapeBaseFrame(): ByteArray {
        val fixed = SdocxWriter()
        fixed.writeU32(0); fixed.writeU32(4); fixed.writeU32(0); fixed.writeU8(0)
        return frameBK(6, byteArrayOf(0x00), byteArrayOf(0x00), fixed.bytes(), ByteArray(0))
    }

    private fun colorSpan(kind: Int, start: Int, end: Int, argb: Int): ByteArray {
        val payload = SdocxWriter().also { it.writeU32(argb.toLong() and 0xFFFFFFFFL); it.writeU32(0) }.bytes()
        val rec = SdocxWriter().also {
            it.writeU32(kind.toLong()); it.writeU32(start.toLong()); it.writeU32(end.toLong())
            it.writeU32(0); it.writeBytes(payload)
        }.bytes()
        return SdocxWriter().also { it.writeU16(rec.size); it.writeBytes(rec) }.bytes()
    }

    private fun boolSpan(kind: Int, start: Int, end: Int, on: Boolean = true): ByteArray {
        val payload = SdocxWriter().also { it.writeU16(if (on) 1 else 0) }.bytes()
        val rec = SdocxWriter().also {
            it.writeU32(kind.toLong()); it.writeU32(start.toLong()); it.writeU32(end.toLong())
            it.writeU32(0); it.writeBytes(payload)
        }.bytes()
        return SdocxWriter().also { it.writeU16(rec.size); it.writeBytes(rec) }.bytes()
    }

    private fun paraRecord(kind: Int, start: Int, end: Int, vararg values: Int): ByteArray {
        val payload = SdocxWriter().also { w -> for (v in values) w.writeU32(v.toLong() and 0xFFFFFFFFL) }.bytes()
        val rec = SdocxWriter().also {
            it.writeU32(kind.toLong()); it.writeU32(start.toLong()); it.writeU32(end.toLong()); it.writeBytes(payload)
        }.bytes()
        return SdocxWriter().also { it.writeU16(rec.size); it.writeBytes(rec) }.bytes()
    }

    private fun textCommonFlex(
        text: String,
        spans: List<ByteArray>,
        paras: List<ByteArray>,
    ): ByteArray {
        val common = SdocxWriter()
        common.writeUtf16U32(text)
        common.writeU32(spans.size.toLong())
        for (s in spans) common.writeBytes(s)
        common.writeU32(paras.size.toLong())
        for (p in paras) common.writeBytes(p)
        common.writeF32(0f); common.writeF32(0f); common.writeF32(0f); common.writeF32(0f)
        common.writeU8(0)
        common.writeU16(0)
        common.writeU32(0); common.writeU32(0)
        val cb = common.bytes()
        return SdocxWriter().also { it.writeU32(cb.size.toLong()); it.writeBytes(cb) }.bytes()
    }

    private fun textObjectBlob(
        text: String,
        spans: List<ByteArray> = emptyList(),
        paras: List<ByteArray> = emptyList(),
    ): ByteArray {
        val flex = textCommonFlex(text, spans, paras)
        val out = ByteArrayOutputStream()
        out.write(baseFrame(doubleArrayOf(0.0, 0.0, 0.0, 0.0)))
        out.write(shapeBaseFrame())
        out.write(frameBK(7, byteArrayOf(0x00), byteArrayOf(0x01), ByteArray(0), flex))
        return out.toByteArray()
    }

    private fun noteFile(width: Int, height: Int, title: ByteArray, body: ByteArray): ByteArray {
        val w = SdocxWriter()
        w.writeU32(0) // flexible offset (unused here)
        w.writeMask(SdocxMask(byteArrayOf(0x00)))
        w.writeMask(SdocxMask(byteArrayOf(0x00)))
        w.writeU32(5400)
        w.writeUtf16U16("")
        w.writeU32(2) // revision
        w.writeI64(0) // created
        w.writeI64(0) // modified
        w.writeU32(width.toLong())
        w.writeU32(height.toLong())
        w.writeU32(0); w.writeU32(0); w.writeU32(5400)
        w.writeU32(title.size.toLong()); w.writeBytes(title)
        w.writeU32(body.size.toLong()); w.writeBytes(body)
        return w.bytes()
    }

    private fun wrapObj(type: Int, payload: ByteArray): ByteArray {
        val w = SdocxWriter()
        w.writeU8(type); w.writeU16(0); w.writeU32((payload.size + 32).toLong())
        w.writeBytes(payload); w.writeBytes(ByteArray(32))
        return w.bytes()
    }

    private fun pageWithObjects(uuid: String, objects: List<ByteArray>, w: Int = 1440, h: Int = 2036): ByteArray {
        val header = SdocxWriter()
        header.writeMask(SdocxMask(byteArrayOf(0x00, 0x00, 0x00, 0x00)))
        header.writeMask(SdocxMask(byteArrayOf(0x70, 0x00, 0x00, 0x00)))
        header.writeU32(0); header.writeU32(w.toLong()); header.writeU32(h.toLong())
        header.writeU32(0); header.writeU32(0)
        header.writeUtf16U16(uuid); header.writeI64(0)
        header.writeU32(5400); header.writeU32(5400)
        val flex = SdocxWriter().also {
            it.writeU32(2); it.writeU32(0xFFFCFCFC); it.writeU32(w.toLong())
        }.bytes()
        val propOff = 0x80
        val out = SdocxWriter()
        out.writeU32((propOff + flex.size).toLong()); out.writeU32(propOff.toLong())
        out.writeBytes(header.bytes()); out.writeBytes(flex)
        val layerId = UUID.randomUUID().toString()
        val extra = SdocxWriter().also { it.writeUtf16U16(layerId); it.writeI64(0) }.bytes()
        val layer = SdocxWriter()
        layer.writeU32((16 + extra.size).toLong()); layer.writeU32(0)
        layer.writeU8(1); layer.writeU8(0x02); layer.writeU8(1); layer.writeU8(0x18)
        layer.writeU32(0); layer.writeBytes(extra)
        layer.writeU32(objects.size.toLong())
        for (o in objects) layer.writeBytes(o)
        layer.writeBytes(ByteArray(32))
        out.writeU16(1); out.writeU16(0); out.writeBytes(layer.bytes())
        return out.bytes()
    }

    private fun pageIdInfo(uuid: String): ByteArray =
        SdocxWriter().also {
            it.writeBytes(ByteArray(32)); it.writeU16(1); it.writeUtf16U16(uuid); it.writeBytes(ByteArray(32))
        }.bytes()

    private fun createTempDir(prefix: String): File =
        File.createTempFile(prefix, "x").also { it.delete(); it.mkdirs() }

    private fun import(parsed: SdocxDocument, tmp: File): Document? =
        SdocxImport.toDocument(
            parsed, 150,
            File(tmp, "i").apply { mkdirs() }, File(tmp, "p").apply { mkdirs() },
            fakeImages, fakeMeasurer,
        )

    // --- tests ---

    @Test fun typedNoteOnlyArchiveImportsFlowWithStylesAndParagraphAttributes() {
        val red = Rgba(255, 0, 0, 255).toArgb()
        val yellow = Rgba(255, 255, 0, 255).toArgb()
        val body = textObjectBlob(
            "Red\nItem",
            spans = listOf(
                colorSpan(1, 0, 3, red),
                colorSpan(17, 0, 3, yellow),
                boolSpan(5, 4, 8),
                boolSpan(6, 5, 7),
            ),
            paras = listOf(
                paraRecord(3, 0, 1, 2), // centered
                paraRecord(3, 1, 2, 0), // left
                paraRecord(10, 0, 1, 1, 0), // heading 2
                paraRecord(2, 1, 2, 2, 0), // indent 2
                paraRecord(5, 1, 2, 2, 0, 1, 0), // checked checkbox
            ),
        )
        val title = textObjectBlob("Samsung typed")
        val entries = mapOf("note.note" to noteFile(1080, 1527, title, body))
        val parsed = SdocxParser.parseArchive(entries)
        assertEquals(0, parsed.pages.size)
        assertEquals("Samsung typed", parsed.title)
        assertEquals(1080.0, parsed.noteWidth!!, 1e-9)
        assertEquals(1527.0, parsed.noteHeight!!, 1e-9)
        assertEquals(2, parsed.bodyParagraphs.size)

        val p0 = parsed.bodyParagraphs[0]
        assertEquals("Red", p0.plainText())
        assertEquals(ParaAlign.CENTER, p0.align)
        assertEquals(2, p0.headingLevel)
        assertEquals(Rgba(255, 0, 0, 255), p0.runs[0].style.color)
        assertEquals(Rgba(255, 255, 0, 255), p0.runs[0].style.highlight)
        assertFalse(p0.runs[0].style.bold)

        val p1 = parsed.bodyParagraphs[1]
        assertEquals("Item", p1.plainText())
        assertEquals(ParaAlign.LEFT, p1.align)
        assertEquals(2, p1.indent)
        assertEquals(ListKind.CHECK, p1.list)
        assertTrue(p1.checked)
        assertTrue(p1.runs.all { it.style.bold })
        assertEquals(listOf("I", "te", "m"), p1.runs.map { it.text })
        assertFalse(p1.runs[0].style.italic)
        assertTrue(p1.runs[1].style.italic)
        assertFalse(p1.runs[2].style.italic)

        val tmp = createTempDir("sdocx-typed")
        try {
            val doc = import(parsed, tmp)!!
            assertTrue(doc.pages.isNotEmpty())
            assertEquals(1080.0, doc.pages[0].width, 1e-9)
            assertEquals(1527.0, doc.pages[0].height, 1e-9)
            assertEquals("Red\nItem", doc.flow.plainText())
            assertEquals(2, doc.flow.paragraphs.size)
            assertEquals(ParaAlign.CENTER, doc.flow.paragraphs[0].align)
            assertEquals(2, doc.flow.paragraphs[0].headingLevel)
            assertEquals(Rgba(255, 0, 0, 255), doc.flow.paragraphs[0].runs[0].style.color)
            assertEquals(Rgba(255, 255, 0, 255), doc.flow.paragraphs[0].runs[0].style.highlight)
            assertEquals(ListKind.CHECK, doc.flow.paragraphs[1].list)
            assertTrue(doc.flow.paragraphs[1].checked)
            assertTrue(doc.flow.paragraphs[1].runs.all { it.style.bold })
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test fun pageTextBoxCarriesPerCharacterStyles() {
        val red = Rgba(255, 0, 0, 255).toArgb()
        val yellow = Rgba(255, 255, 0, 255).toArgb()
        val bbox = doubleArrayOf(100.0, 120.0, 600.0, 240.0)
        val payload = ByteArrayOutputStream().also {
            it.write(baseFrame(bbox))
            it.write(shapeBaseFrame())
            it.write(frameBK(7, byteArrayOf(0x00), byteArrayOf(0x01), ByteArray(0),
                textCommonFlex("Red ink", listOf(
                    boolSpan(6, 0, 1), colorSpan(1, 0, 3, red),
                    colorSpan(17, 4, 7, yellow), boolSpan(5, 4, 7),
                ), listOf(paraRecord(3, 0, 1, 2)))))
        }.toByteArray()
        val uuid = UUID.randomUUID().toString()
        val entries = mapOf(
            "$uuid.page" to pageWithObjects(uuid, listOf(wrapObj(2, payload))),
            "pageIdInfo.dat" to pageIdInfo(uuid),
        )
        val parsed = SdocxParser.parseArchive(entries)
        assertEquals(1, parsed.pages.size)
        val box = parsed.pages[0].textBoxes.single()
        assertEquals("Red ink", box.text)
        assertTrue("expected per-character spans", box.spans.isNotEmpty())
        assertTrue(box.spans.any { it.colorArgb == red && it.start == 0 && it.end == 1 && it.italic })
        assertTrue(box.spans.any { it.colorArgb == red && it.start == 1 && it.end == 3 && !it.italic })
        assertTrue(box.spans.any { it.highlightArgb == yellow && it.start == 4 && it.end == 7 && it.bold })

        val tmp = createTempDir("sdocx-boxspan")
        try {
            val doc = import(parsed, tmp)!!
            val item = doc.pages.flatMap { it.items }.filterIsInstance<TextItem>().single()
            assertEquals("Red ink", item.text)
            val para = item.flow.paragraphs.single()
            assertEquals(ParaAlign.CENTER, para.align)
            fun styleAt(offset: Int): CharStyle {
                var at = 0
                for (r in para.runs) {
                    if (offset < at + r.text.length) return r.style
                    at += r.text.length
                }
                error("offset $offset outside text")
            }
            assertTrue(styleAt(0).italic)
            assertEquals(Rgba(255, 0, 0, 255), styleAt(0).color)
            assertFalse(styleAt(1).italic)
            assertEquals(Rgba(255, 0, 0, 255), styleAt(1).color)
            assertFalse(styleAt(4).color == Rgba(255, 0, 0, 255))
            assertTrue(styleAt(4).bold)
            assertEquals(Rgba(255, 255, 0, 255), styleAt(4).highlight)
            assertTrue(styleAt(6).bold)
            assertEquals("", item.flow.plainText().replace("Red ink", "").replace("\n", ""))
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test fun flowTextAndRichTextBoxRoundTripThroughExport() {
        val blue = Rgba(30, 80, 200, 255)
        val red = Rgba(220, 30, 30, 255)
        val yellow = Rgba(255, 240, 100, 255)

        val tmp = createTempDir("sdocx-richrt")
        try {
            val doc = Document(dpi = 150)
            doc.flow.defaultColor = blue
            doc.flow.paragraphs.add(
                Paragraph(
                    mutableListOf(
                        Run("Hello ", CharStyle()),
                        Run("World", CharStyle(bold = true, color = red, highlight = yellow)),
                    ),
                    align = ParaAlign.CENTER,
                    headingLevel = 1,
                ),
            )
            doc.flow.paragraphs.add(
                Paragraph(
                    mutableListOf(Run("One", CharStyle(italic = true, underline = true, strike = true))),
                    align = ParaAlign.RIGHT,
                    indent = 2,
                    list = ListKind.ORDERED,
                    listStart = 3,
                ),
            )
            val page = Page(1440.0, 2036.0)
            val rich = TextItem(
                Pt(100.0, 400.0), 500.0, text = "Alpha\nBeta",
                rgba = Rgba(10, 20, 30, 255), pointSize = 16.0,
                face = FontFace.SANS, measurer = fakeMeasurer,
            )
            rich.flow.paragraphs.clear()
            rich.flow.paragraphs.add(
                Paragraph(
                    mutableListOf(
                        Run("Al", CharStyle(bold = true, color = red)),
                        Run("pha", CharStyle(italic = true, highlight = yellow)),
                    ),
                    align = ParaAlign.CENTER,
                ),
            )
            rich.flow.paragraphs.add(
                Paragraph(mutableListOf(Run("Beta", CharStyle(underline = true, strike = true))), align = ParaAlign.RIGHT),
            )
            rich.reflow()
            page.items.add(rich)
            doc.pages.add(page)

            val out = ByteArrayOutputStream()
            SdocxExport.writeDocument(doc, out)
            val entries = HashMap<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (!e.isDirectory) entries[e.name] = zis.readBytes()
                    zis.closeEntry()
                    e = zis.nextEntry
                }
            }
            val parsed = SdocxParser.parseArchive(entries)
            assertEquals(2, parsed.bodyParagraphs.size)
            assertEquals(1, parsed.pages.sumOf { it.textBoxes.size })

            val back = import(parsed, tmp)!!
            assertEquals("Hello World\nOne", back.flow.plainText())
            assertEquals(2, back.flow.paragraphs.size)
            val fp0 = back.flow.paragraphs[0]
            assertEquals(ParaAlign.CENTER, fp0.align)
            assertEquals(1, fp0.headingLevel)
            val world = fp0.runs.first { it.text == "World" }.style
            assertTrue(world.bold)
            assertEquals(red, world.color)
            assertEquals(yellow, world.highlight)
            val hello = fp0.runs.first { it.text == "Hello " }.style
            assertEquals(blue, hello.color ?: back.flow.defaultColor)

            val fp1 = back.flow.paragraphs[1]
            assertEquals(ParaAlign.RIGHT, fp1.align)
            assertEquals(2, fp1.indent)
            assertEquals(ListKind.ORDERED, fp1.list)
            assertEquals(3, fp1.listStart)
            val one = fp1.runs.first { it.text == "One" }.style
            assertTrue(one.italic && one.underline && one.strike)

            val box = back.pages.flatMap { it.items }.filterIsInstance<TextItem>().single()
            assertEquals("Alpha\nBeta", box.text)
            assertEquals(2, box.flow.paragraphs.size)
            val bp0 = box.flow.paragraphs[0]
            assertEquals(ParaAlign.CENTER, bp0.align)
            val al = bp0.runs.first { it.text == "Al" }.style
            assertTrue(al.bold)
            assertEquals(red, al.color)
            val pha = bp0.runs.first { it.text == "pha" }.style
            assertTrue(pha.italic)
            assertEquals(yellow, pha.highlight)
            val bp1 = box.flow.paragraphs[1]
            assertEquals(ParaAlign.RIGHT, bp1.align)
            val beta = bp1.runs.first { it.text == "Beta" }.style
            assertTrue(beta.underline && beta.strike)
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test fun unreadableNoteBodyDoesNotDropReadableTitle() {
        val title = textObjectBlob("Only title")
        val entries = mapOf("note.note" to noteFile(1440, 2036, title, byteArrayOf(1, 2, 3, 4)))
        val parsed = SdocxParser.parseArchive(entries)
        assertEquals("Only title", parsed.title)
        assertTrue(parsed.bodyParagraphs.isEmpty())
    }


    private fun fakeM4a(): ByteArray = SdocxWriter().also {
        it.writeU32(24)
        it.writeBytes(byteArrayOf(0x66, 0x74, 0x79, 0x70))
        it.writeBytes(byteArrayOf(0x4D, 0x34, 0x41, 0x20))
        it.writeBytes(ByteArray(12))
    }.bytes()

    @Test fun pageVoiceUsesNoteMetadataForNameDurationAndIdWithoutDuplicatingPill() {
        // A page voice frame carrying only its media bind id (no title/duration):
        // the note metadata voice record supplies those and is consumed, so the
        // recording surfaces exactly once with the right name and length.
        val audio = fakeM4a()
        val voicePayload = ByteArrayOutputStream().also {
            it.write(baseFrame(doubleArrayOf(100.0, 100.0, 400.0, 140.0)))
            val flex = SdocxWriter().also { f -> f.writeU32(31) }.bytes()
            it.write(frameBK(10, byteArrayOf(0x00), byteArrayOf(0x01), ByteArray(0), flex))
        }.toByteArray()
        val voice = SdocxParser.decodeVoice(voicePayload)
        assertNotNull(voice)
        assertEquals(31, voice!!.mediaId)

        val sdocx = SdocxDocument(
            pages = listOf(
                SdocxPage(
                    uuid = "v", width = 1440.0, height = 2036.0,
                    voices = listOf(SdocxVoice(voice.bbox, 31, "", 0)),
                ),
            ),
            mediaByBindId = mapOf(31 to SdocxMediaEntry(31, "31@voice.m4a", audio)),
            mediaByFileName = emptyMap(),
            noteVoices = listOf(SdocxNoteVoice(31, "recording", 3000, null, null)),
        )
        val tmp = createTempDir("sdocx-voice-meta")
        try {
            val doc = import(sdocx, tmp)!!
            val audios = doc.pages.flatMap { it.items }.filterIsInstance<AudioItem>()
            assertEquals(1, audios.size)
            assertEquals("recording", audios[0].name)
            assertEquals(3000, audios[0].audio.durationMs)
            assertEquals("m4a", audios[0].audio.ext)
            assertTrue(audios[0].audio.file.exists())

            // Missing own media id: match the metadata voice in order and import once.
            val sdocxNoId = SdocxDocument(
                pages = listOf(
                    SdocxPage(
                        uuid = "v2", width = 1440.0, height = 2036.0,
                        voices = listOf(SdocxVoice(SdocxRect(100.0, 100.0, 400.0, 140.0), null, "", 0)),
                    ),
                ),
                mediaByBindId = mapOf(31 to SdocxMediaEntry(31, "31@voice.m4a", audio)),
                mediaByFileName = emptyMap(),
                noteVoices = listOf(SdocxNoteVoice(31, "fallback name", 2500, null, null)),
            )
            val tmp2 = createTempDir("sdocx-voice-noid")
            try {
                val doc2 = import(sdocxNoId, tmp2)!!
                val audios2 = doc2.pages.flatMap { it.items }.filterIsInstance<AudioItem>()
                assertEquals(1, audios2.size)
                assertEquals("fallback name", audios2[0].name)
                assertEquals(2500, audios2[0].audio.durationMs)
            } finally {
                tmp2.deleteRecursively()
            }
        } finally {
            tmp.deleteRecursively()
        }
    }


    @Test fun brokenPageIsSkippedWithoutAbortingTheImport() {
        val goodUuid = UUID.randomUUID().toString()
        val good = pageWithObjects(goodUuid, emptyList())
        val entries = mapOf(
            "1.page" to good,
            "2.page" to ByteArray(8),
            "pageIdInfo.dat" to pageIdInfo(goodUuid),
        )
        val parsed = SdocxParser.parseArchive(entries)
        assertEquals(1, parsed.pages.size)
        assertEquals(goodUuid, parsed.pages[0].uuid)
        val tmp = createTempDir("sdocx-brokenpage")
        try {
            val doc = import(parsed, tmp)
            assertNotNull(doc)
            assertTrue(doc!!.pages.isNotEmpty())
        } finally {
            tmp.deleteRecursively()
        }
    }

}
