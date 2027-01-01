package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.LeanAnchorItem
import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanProject
import com.xnotes.core.model.LeanStatus
import com.xnotes.core.model.Rgba
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files

/** Infinite-canvas Lean projects and proof icons must round-trip and stay undoable. */
class LeanAnchorCanvasTest {
    private val codec = CanvasCodec(FakeImageCodec(), FakeTextMeasurer())

    @Test fun canvasRoundTripPreservesLeanProjectsAnchorColorAndStatus() {
        val doc = InfiniteDocument()
        val project = LeanProject(
            id = "proof-canvas",
            name = "My Proof",
            files = mutableListOf(LeanFile("Main.lean", "theorem t (n : Nat) : n + 0 = n := by rfl\n")),
            activeFile = 0,
            toolchain = "leanprover/lean4:v4.37.1",
            status = LeanStatus.VERIFIED.id,
            backendMode = "on_device",
        )
        doc.leanProjects.add(project)
        val color = LeanAnchorItem.PALETTE[5]
        doc.add(LeanAnchorItem(Rect(20.0, 30.0, LeanAnchorItem.WIDTH, LeanAnchorItem.HEIGHT), project.id, project.name, project.status, color))
        val out = ByteArrayOutputStream()
        codec.write(doc, out)
        val dir = Files.createTempDirectory("xnotes-lean-canvas").toFile()
        val back = codec.read(ByteArrayInputStream(out.toByteArray()), imageDir = dir)
        val p = back.leanProjects.single()
        assertEquals("proof-canvas", p.id)
        assertEquals("My Proof", p.name)
        assertEquals("on_device", p.backendMode)
        assertEquals(LeanStatus.VERIFIED.id, p.status)
        assertTrue(p.files.single().source.contains("n + 0 = n"))
        val icon = back.items.single() as LeanAnchorItem
        assertEquals("proof-canvas", icon.projectId)
        assertEquals("My Proof", icon.title)
        assertEquals(LeanStatus.VERIFIED.id, icon.status)
        assertEquals(color, icon.color)
    }

    @Test fun legacyWideLeanAnchorMigratesToSquareIconAroundItsCentre() {
        val doc = InfiniteDocument()
        doc.leanProjects.add(LeanProject(id = "old", name = "Old Proof"))
        // Simulate an old 238x58 card round-tripping through the forgiving reader.
        val bundle = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bundle).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("manifest.json"))
            val manifest = """
                {"format":"pcanva","version":3,"dpi":150,
                 "items":[{"kind":"lean_anchor","rect":[100.0,200.0,238.0,58.0],"lean_project":"old","lean_title":"Old Proof","lean_status":"verified"}],
                 "lean_projects":[{"id":"old","name":"Old Proof","files":[{"name":"Main.lean","source":"theorem t : True := by trivial"}]}]}
            """.trimIndent()
            zos.write(manifest.toByteArray())
            zos.closeEntry()
        }
        val back = codec.read(ByteArrayInputStream(bundle.toByteArray()))
        val icon = back.items.single() as LeanAnchorItem
        assertEquals(LeanAnchorItem.WIDTH, icon.rect.w, 1e-9)
        assertEquals(LeanAnchorItem.HEIGHT, icon.rect.h, 1e-9)
        assertEquals(100.0 + 238.0 / 2.0, icon.rect.centerX, 1e-9)
        assertEquals(200.0 + 58.0 / 2.0, icon.rect.centerY, 1e-9)
        assertEquals(Rgba(45, 104, 196, 255), icon.color)
        assertEquals("verified", icon.status)
    }

    @Test fun deleteLeanProjectOnCanvasRestoresProjectAndAnchorsOnUndo() {
        val doc = InfiniteDocument()
        val project = LeanProject(id = "p1", name = "Proof")
        doc.leanProjects.add(project)
        val icon = LeanAnchorItem(Rect(1.0, 2.0, 48.0, 48.0), "p1", "Proof", "verified")
        doc.add(icon)
        val cmd = com.xnotes.core.history.DeleteLeanProjectOnCanvas(doc, project, 0, listOf(0 to icon))
        cmd.redo()
        assertFalse(doc.leanProjects.contains(project))
        assertFalse(doc.items.contains(icon))
        cmd.undo()
        assertTrue(doc.leanProjects.single() === project)
        assertTrue(doc.items.single() === icon)
    }
}
