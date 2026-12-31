package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Document
import com.xnotes.core.model.HtmlPage
import com.xnotes.core.model.HtmlPageAssets
import com.xnotes.core.model.HtmlPageLayout
import com.xnotes.core.model.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Interactive HTML page import bounds, bundle storage and header peek. */
class HtmlPageBundleTest {
    private val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun tempDir(prefix: String): File =
        Files.createTempDirectory(prefix).toFile().apply { deleteOnExit() }

    private fun manifestOf(bundle: ByteArray): String {
        ZipInputStream(ByteArrayInputStream(bundle)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (e.name == "manifest.json") return zis.readBytes().decodeToString()
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        return ""
    }

    @Test fun safeRelativeRejectsEscapesAndAcceptsNestedAssets() {
        assertEquals("sim/index.html", HtmlPageAssets.safeRelative("./sim/index.html"))
        assertEquals("a/b/c.js", HtmlPageAssets.safeRelative("a\\b\\c.js"))
        for (bad in listOf("", "/etc/passwd", "../secret", "a/../../b", "a//b", "C:/x", "a:b", "a\u0000b", "x".repeat(241))) {
            assertNull("expected reject: $bad", HtmlPageAssets.safeRelative(bad))
        }
    }

    @Test fun importsSingleHtmlAndRejectsUnknownFiles() {
        val parent = tempDir("html-import")
        val html = "<!doctype html><h1>Hello</h1>".toByteArray()
        val page = HtmlPageAssets.import(ByteArrayInputStream(html), "demo.html", parent)
        assertNotNull(page)
        assertEquals("demo", page!!.title)
        assertEquals("index.html", page.entry)
        assertEquals("<!doctype html><h1>Hello</h1>", page.entryFile!!.readText())
        assertFalse(page.allowNetwork)

        assertNull(HtmlPageAssets.import(ByteArrayInputStream(byteArrayOf(1, 2, 3)), "program.exe", parent))
        assertEquals(1, parent.listFiles()?.size)
    }

    @Test fun importsZipWithNestedEntryAndAssets() {
        val parent = tempDir("html-zip")
        val bytes = zip(
            listOf(
                "site/index.html" to "<h1>Nested</h1>".toByteArray(),
                "site/js/app.js" to "console.log(1)".toByteArray(),
                "site/style.css" to "body{}".toByteArray(),
                "__MACOSX/._site" to byteArrayOf(0),
            ),
        )
        val page = HtmlPageAssets.import(ByteArrayInputStream(bytes), "Physics.zip", parent)
        assertNotNull(page)
        assertEquals("Physics", page!!.title)
        assertEquals("site/index.html", page.entry)
        val dir = page.directory!!
        assertEquals("<h1>Nested</h1>", File(dir, "site/index.html").readText())
        assertEquals("console.log(1)", File(dir, "site/js/app.js").readText())
        assertEquals(listOf("site/index.html", "site/js/app.js", "site/style.css"), HtmlPageAssets.walk(dir))
    }

    @Test fun rejectsZipTraversalAndLeftoversAreRemoved() {
        val parent = tempDir("html-traversal")
        val bytes = zip(
            listOf(
                "index.html" to "<h1>ok</h1>".toByteArray(),
                "../escape.txt" to "bad".toByteArray(),
            ),
        )
        assertNull(HtmlPageAssets.import(ByteArrayInputStream(bytes), "site.zip", parent))
        assertFalse(File(parent, "escape.txt").exists())
        assertEquals(0, parent.listFiles()?.size ?: 0)
    }

    @Test fun rejectsZipOverEntryLimit() {
        val parent = tempDir("html-many")
        val entries = ArrayList<Pair<String, ByteArray>>(HtmlPageAssets.MAX_ENTRIES + 1)
        entries += "index.html" to "<h1>x</h1>".toByteArray()
        for (i in 1..HtmlPageAssets.MAX_ENTRIES) entries += "f$i.txt" to byteArrayOf(1)
        assertNull(HtmlPageAssets.import(ByteArrayInputStream(zip(entries)), "many.zip", parent))
        assertEquals(0, parent.listFiles()?.size ?: 0)
    }

    @Test fun bundleRoundTripsHtmlPageAssetsSnapshotAndChannelPath() {
        val site = tempDir("html-site").apply {
            File(this, "js").mkdirs()
            File(this, "index.html").writeText("<canvas id=c></canvas>")
            File(this, "js/sim.js").writeText("window.x=1")
        }
        val snapshot = File.createTempFile("htmlsnap", ".png").apply {
            writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47))
            deleteOnExit()
        }
        val html = HtmlPage(
            title = "Orbit simulator",
            directory = site,
            entry = "index.html",
            sourceUrl = "https://example.test/sim",
            allowNetwork = true,
            snapshotFile = snapshot,
        )
        val doc = Document(pages = mutableListOf(Page(1000.0, 1400.0, htmlPage = html)))
        val out = ByteArrayOutputStream()
        codec.write(doc, out)
        val bytes = out.toByteArray()
        val manifest = manifestOf(bytes)
        assertTrue(manifest.contains("\"html_page\""))
        assertTrue(manifest.contains("\"html_pages\":1"))
        assertTrue(manifest.contains("asset_root"))
        assertTrue(manifest.contains("html-000"))
        assertTrue(manifest.contains("html-snapshot-000.png"))
        val entries = ArrayList<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) { entries += e.name; e = zis.nextEntry }
        }
        assertTrue(entries.contains("assets/html-000/index.html"))
        assertTrue(entries.contains("assets/html-000/js/sim.js"))
        assertTrue(entries.contains("assets/html-snapshot-000.png"))

        val parent = tempDir("html-read")
        val viaStream = codec.read(ByteArrayInputStream(bytes), imageDir = File(parent, "stream").apply { mkdirs() })
        val streamPage = viaStream.pages.single().htmlPage!!
        assertEquals("Orbit simulator", streamPage.title)
        assertEquals("index.html", streamPage.entry)
        assertEquals("https://example.test/sim", streamPage.sourceUrl)
        assertTrue(streamPage.allowNetwork)
        assertEquals("<canvas id=c></canvas>", streamPage.entryFile!!.readText())
        assertEquals("window.x=1", File(streamPage.directory!!, "js/sim.js").readText())
        assertEquals(4, streamPage.snapshotFile!!.length())

        val file = File.createTempFile("html-bundle", ".pnote").apply { writeBytes(bytes); deleteOnExit() }
        val channelDir = File(parent, "channel").apply { mkdirs() }
        val viaChannel = RandomAccessFile(file, "r").use { raf -> codec.read(raf.channel, imageDir = channelDir) }
        val channelPage = viaChannel!!.pages.single().htmlPage!!
        assertEquals("Orbit simulator", channelPage.title)
        assertEquals("<canvas id=c></canvas>", channelPage.entryFile!!.readText())
        assertEquals("window.x=1", File(channelPage.directory!!, "js/sim.js").readText())
        assertEquals(4, channelPage.snapshotFile!!.length())

        val peek = codec.peek(ByteArrayInputStream(bytes))
        assertEquals(1, peek?.pages)
        assertEquals(1, peek?.htmlPages)
        val channelPeek = RandomAccessFile(file, "r").use { raf -> codec.peek(raf.channel) }
        assertEquals(1, channelPeek?.htmlPages)
    }

    @Test fun fitDocumentForcesFixedPageViewport() {
        val src = "<html><head><meta name='viewport' content='width=device-width, initial-scale=1'><style>body{color:red}</style></head><body><canvas></canvas></body></html>"
        val out = HtmlPageAssets.fitDocumentToViewport(src, 1240, 1600)
        assertTrue(out.contains("content=\"width=1240, height=1600, user-scalable=no\""))
        assertTrue(out.contains("xnotes-html-fit"))
        assertFalse(out.contains("width=device-width"))
        assertFalse(out.contains("overflow:hidden"))
        assertTrue(out.indexOf("xnotes-html-fit") < out.indexOf("</head>"))
        val noHead = HtmlPageAssets.fitDocumentToViewport("<body>hi</body>", 800, 600)
        assertTrue(noHead.contains("width=800, height=600"))
        assertTrue(noHead.contains("<body>hi</body>"))
    }

    @Test fun renderResolutionRespectsLayerAreaBudgetAndKeepsCssAspect() {
        val page = Page(1240.1574803149608, 1753.9370078740158)
        val (cw, ch) = HtmlPageLayout.viewportPx(page)
        val (rw, rh) = HtmlPageLayout.renderPx(cw, ch)
        assertTrue(rw >= 1 && rh >= 1)
        assertTrue(rw.toLong() * rh.toLong() <= 3_000_000L)
        assertEquals(cw.toDouble() / ch, rw.toDouble() / rh, 0.006)
        val huge = Page(4000.0, 8000.0)
        val (hcw, hch) = HtmlPageLayout.viewportPx(huge)
        val (hrw, hrh) = HtmlPageLayout.renderPx(hcw, hch)
        assertTrue(hrw >= 1 && hrh >= 1)
        assertTrue(hrw.toLong() * hrh.toLong() <= 3_000_000L)
        assertTrue(maxOf(hrw, hrh) <= 3584)
        assertEquals(hcw.toDouble() / hch, hrw.toDouble() / hrh, 0.006)
    }

    @Test fun layoutKeepsHeaderBoundedAndFitsSnapshotAspect() {
        val page = Page(1000.0, 1400.0)
        val header = HtmlPageLayout.headerRect(page)
        val body = HtmlPageLayout.bodyRect(page)
        assertTrue(header.h > 0.0)
        assertTrue(header.h <= page.height * 0.2)
        assertEquals(header.bottom, body.top, 0.0)
        assertTrue(body.h > 0.0)
        val fit = HtmlPageLayout.fit(200, 100, Rect(0.0, 0.0, 400.0, 400.0))
        assertEquals(400.0, fit.w, 0.0)
        assertEquals(200.0, fit.h, 0.0)
        assertEquals(100.0, fit.y, 0.0)

        // Fixed HTML viewport resolution follows the page size/orientation, independent of zoom,
        // and never exceeds the bounded max side.
        val (vw, vh) = HtmlPageLayout.viewportPx(page)
        assertTrue(vw in 1..2048 && vh in 1..2048)
        assertEquals(body.w / body.h, vw.toDouble() / vh.toDouble(), 0.002)
        val landscape = Page(1400.0, 1000.0)
        val (lw, lh) = HtmlPageLayout.viewportPx(landscape)
        assertTrue(lw > lh)
        val huge = Page(4000.0, 8000.0)
        val (hw, hh) = HtmlPageLayout.viewportPx(huge)
        assertTrue(hw in 1..2048 && hh in 1..2048)
        assertEquals(2048, hh)
        assertEquals(HtmlPageLayout.bodyRect(huge).w / HtmlPageLayout.bodyRect(huge).h, hw.toDouble() / hh.toDouble(), 0.002)
    }
}
