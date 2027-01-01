package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Document
import com.xnotes.core.model.LeanAnchorItem
import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanProject
import com.xnotes.core.model.LeanStatus
import com.xnotes.core.model.Page
import com.xnotes.core.model.snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/** Bundle round-trip for Lean projects and canvas anchors. */
class LeanStudioBundleTest {
    private val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())

    @Test fun leanProjectsAndAnchorsRoundTripThroughStreamAndChannel() {
        val project = LeanProject(
            id = "proof-1",
            name = "GroupProof.lean",
            files = mutableListOf(
                LeanFile("Main.lean", "import Mathlib\n\ntheorem foo : True := by trivial\n"),
                LeanFile("Lemma.lean", "lemma bar : 1 = 1 := rfl\n"),
            ),
            activeFile = 1,
            toolchain = "leanprover/lean4:v4.10.0",
            serverUrl = "wss://lean.example.test/lsp",
            status = LeanStatus.VERIFIED.id,
            cachedGoal = "⊢ 1 = 1",
            updatedAt = 123456789L,
            backendMode = "companion",
        )
        val anchorColor = LeanAnchorItem.PALETTE[4]
        val anchor = LeanAnchorItem(Rect(40.0, 50.0, LeanAnchorItem.WIDTH, LeanAnchorItem.HEIGHT), "proof-1", "foo", LeanStatus.VERIFIED.id, anchorColor)
        val doc = Document(pages = mutableListOf(Page(1000.0, 1400.0).apply { items.add(anchor) }))
        doc.leanProjects.add(project)
        val out = ByteArrayOutputStream()
        codec.write(doc, out)
        val bytes = out.toByteArray()

        val parent = Files.createTempDirectory("lean-read").toFile().apply { deleteOnExit() }
        val viaStream = codec.read(ByteArrayInputStream(bytes), imageDir = parent)
        val p1 = viaStream.leanProjects.single()
        assertEquals("proof-1", p1.id)
        assertEquals("GroupProof.lean", p1.name)
        assertEquals(2, p1.files.size)
        assertEquals("Main.lean", p1.files[0].name)
        assertTrue(p1.files[0].source.contains("theorem foo"))
        assertEquals(1, p1.activeFile)
        assertEquals("leanprover/lean4:v4.10.0", p1.toolchain)
        assertEquals("wss://lean.example.test/lsp", p1.serverUrl)
        assertEquals(LeanStatus.VERIFIED.id, p1.status)
        assertEquals("⊢ 1 = 1", p1.cachedGoal)
        assertEquals("companion", p1.backendMode)
        val a1 = viaStream.pages.single().items.single() as LeanAnchorItem
        assertEquals("proof-1", a1.projectId)
        assertEquals("foo", a1.title)
        assertEquals("verified", a1.status)
        assertEquals(anchorColor, a1.color)

        val file = File.createTempFile("lean-bundle", ".pnote").apply { writeBytes(bytes); deleteOnExit() }
        val channelDir = File(parent, "channel").apply { mkdirs() }
        val viaChannel = RandomAccessFile(file, "r").use { raf -> codec.read(raf.channel, imageDir = channelDir) }
        val p2 = viaChannel!!.leanProjects.single()
        assertEquals("GroupProof.lean", p2.name)
        assertTrue(p2.files[1].source.contains("lemma bar"))
        val a2 = viaChannel.pages.single().items.single() as LeanAnchorItem
        assertEquals("proof-1", a2.projectId)
        assertEquals("verified", a2.status)
        assertEquals(anchorColor, a2.color)
        assertEquals("companion", p2.backendMode)

        val peek = codec.peek(ByteArrayInputStream(bytes))
        assertNotNull(peek)
        assertEquals(1, peek!!.leanProjects)
        val channelPeek = RandomAccessFile(file, "r").use { raf -> codec.peek(raf.channel) }
        assertEquals(1, channelPeek!!.leanProjects)

        // snapshot deep-copies projects so an autosave snapshot stays coherent
        val snap = viaStream.snapshot()
        assertEquals(2, snap.leanProjects.single().files.size)
        assertTrue(snap.leanProjects.single() !== viaStream.leanProjects.single())
    }
}
