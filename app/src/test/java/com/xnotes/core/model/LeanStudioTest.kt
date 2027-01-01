package com.xnotes.core.model

import com.xnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Pure Lean 4 studio helpers: shortcuts, syntax, Markdown/LaTeX, export zip and status. */
class LeanStudioTest {
    @Test fun unicodeShortcutsExpandOnDelimiter() {
        val t = LeanText.expandUnicodeShortcut("\\to ", 4)
        assertNotNull(t)
        assertEquals("→ ", t!!.first)
        assertEquals(2, t.second)
        val f = LeanText.expandUnicodeShortcut("\\forall x", 7)
        assertNotNull(f)
        assertEquals("∀ x", f!!.first)
        // Typing \top must not expand the \to prefix.
        assertEquals(null, LeanText.expandUnicodeShortcut("\\tox ", 5))
        assertEquals(null, LeanText.expandUnicodeShortcut("hello ", 5))
        assertTrue("∈" in LeanText.QUICK_SYMBOLS)
    }

    @Test fun lspPositionAndStatus() {
        assertEquals(0 to 3, LeanText.lspPosition("abc\ndef", 3))
        assertEquals(1 to 1, LeanText.lspPosition("abc\ndef", 5))
        assertEquals(1, LeanText.lspPosition("abc\ndef", 99).first)
        assertEquals(LeanStatus.SORRY, LeanText.localStatus("theorem t : True := by sorry", false, false, false))
        assertEquals(LeanStatus.ERROR, LeanText.localStatus("theorem t : True := by simp", true, true, false))
        assertEquals(LeanStatus.UNCHECKED, LeanText.localStatus("theorem t : True := by simp", false, false, false))
        assertEquals(LeanStatus.VERIFIED, LeanText.localStatus("theorem t : True := by simp", true, false, false))
    }

    @Test fun axiomAndCommentHandlingBlockVerifiedStatus() {
        val axiom = "axiom cheat : False\ntheorem t : False := cheat\n"
        assertTrue(LeanText.hasCustomAxiom(axiom))
        assertEquals(LeanStatus.SORRY, LeanText.localStatus(axiom, true, false, false))
        assertEquals(LeanStatus.SORRY, LeanText.localStatus(axiom, false, false, false))
        // Keywords inside comments/strings must not count as axioms or sorry.
        assertFalse(LeanText.hasCustomAxiom("-- axiom fake\ntheorem t : True := by trivial\n"))
        assertFalse(LeanText.hasSorryOrAdmit("-- sorry\ntheorem t : True := by trivial\n"))
        assertFalse(LeanText.hasCustomAxiom("def s := \"axiom\"\ntheorem t : True := by trivial\n"))
        assertEquals(LeanStatus.VERIFIED, LeanText.localStatus("-- comment\ntheorem t : True := by trivial\n", true, false, false))
    }

    @Test fun leanAnchorKeepsColorInSnapshotAndDeepCopy() {
        val color = LeanAnchorItem.PALETTE[2]
        val a = LeanAnchorItem(Rect(10.0, 20.0, LeanAnchorItem.WIDTH, LeanAnchorItem.HEIGHT), "p1", "My Proof", "verified", color)
        val snap = a.snapshotGeometry()
        a.color = LeanAnchorItem.PALETTE[3]
        a.title = "Changed"
        a.restoreGeometry(snap)
        assertEquals(color, a.color)
        assertEquals("My Proof", a.title)
        val copy = a.deepCopy(com.xnotes.core.FakeTextMeasurer()) as LeanAnchorItem
        assertEquals(color, copy.color)
        assertEquals("My Proof", copy.title)
        assertEquals("p1", copy.projectId)
    }

    @Test fun theoremNameMarkdownAndLatex() {
        val src = "import Mathlib\n\ntheorem add_zero (n : ℕ) : n + 0 = n := by\n  simp\n"
        assertEquals("add_zero", LeanText.theoremName(src))
        val p = LeanProject(name = "Proof.lean", files = mutableListOf(LeanFile("Main.lean", src)))
        val md = LeanText.toMarkdown(p)
        assertTrue(md.contains("### add_zero"))
        assertTrue(md.contains("$$"))
        assertTrue(md.contains("\\mathbb{N}"))
        assertTrue(md.contains("```lean"))
        assertTrue(md.contains("simp"))
    }

    @Test fun syntaxTokenizerFindsTokens() {
        val src = "-- proof\nimport Mathlib\ntheorem foo (n : ℕ) : n = n := by\n  simp\n  -- done\n"
        val spans = LeanSyntax.spans(src)
        val kinds = spans.groupBy { it.kind }.keys
        assertTrue(LeanTokenKind.COMMENT in kinds)
        assertTrue(LeanTokenKind.KEYWORD in kinds)
        assertTrue(LeanTokenKind.TACTIC in kinds)
        // Each span is in bounds and ordered.
        for (s in spans) {
            assertTrue(s.start >= 0 && s.end <= src.length && s.start < s.end)
        }
        val strings = LeanSyntax.spans("def s := \"hello\\nworld\" -- c")
        assertTrue(strings.any { it.kind == LeanTokenKind.STRING })
        val ops = LeanSyntax.spans("theorem h : ∀ x, x ∈ s → x = x")
        assertTrue(ops.any { it.kind == LeanTokenKind.OPERATOR })
    }

    @Test fun exportProjectZipContainsLeanLakeAndToolchain() {
        val p = LeanProject(
            name = "MyProof.lean",
            files = mutableListOf(LeanFile("Main.lean", "theorem x : True := by trivial\n"), LeanFile("Helpers.lean", "def one := 1\n")),
            toolchain = "leanprover/lean4:v4.10.0",
        )
        val zip = LeanText.exportProjectZip(p)
        val names = ArrayList<String>()
        val contents = HashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(zip)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                names += e.name
                contents[e.name] = zis.readBytes().decodeToString()
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        assertTrue(names.containsAll(listOf("Main.lean", "Helpers.lean", "lakefile.lean", "lean-toolchain")))
        assertTrue(contents["lakefile.lean"]!!.contains("import Lake"))
        assertTrue(contents["lakefile.lean"]!!.contains("`Main") && contents["lakefile.lean"]!!.contains("`Helpers"))
        assertEquals("leanprover/lean4:v4.10.0\n", contents["lean-toolchain"])
        assertEquals("theorem x : True := by trivial\n", contents["Main.lean"])
    }

    @Test fun lspEndpointValidationRequiresSecureRemoteOrLoopback() {
        assertEquals("wss", com.xnotes.platform.LeanLspClient.parseEndpoint("wss://lean.example.test/lsp").scheme)
        assertEquals("ws", com.xnotes.platform.LeanLspClient.parseEndpoint("ws://localhost:8080/lsp").scheme)
        assertEquals("ws", com.xnotes.platform.LeanLspClient.parseEndpoint("ws://127.0.0.1:8080").scheme)
        for (bad in listOf("http://example.test/lsp", "ws://192.168.1.5:8080/lsp", "wss://", "file:///tmp/x")) {
            var failed = false
            try { com.xnotes.platform.LeanLspClient.parseEndpoint(bad) } catch (_: Exception) { failed = true }
            assertTrue("should reject $bad", failed)
        }
        assertEquals("file:///lean/p-1/Main.lean", com.xnotes.platform.LeanLspClient.documentUri("p-1", "Main.lean"))
    }

    @Test fun fileNamesAutoIndentAndLspOffsets() {
        assertEquals("Lemma.lean", LeanText.normalizeFileName("  ../Lemma  "))
        assertEquals("My_File.lean", LeanText.normalizeFileName("My File"))
        assertEquals("Proof.lean", LeanText.normalizeFileName("Proof.lean.lean"))
        assertEquals("Main_2.lean", LeanText.uniqueFileName("Main.lean", listOf("Main.lean", "Other.lean")))
        assertEquals("Main_3.lean", LeanText.uniqueFileName("Main.lean", listOf("Main.lean", "Main_2.lean")))
        assertEquals("New.lean", LeanText.normalizeFileName("   "))

        val before = "theorem foo : True := by"
        val after = before + "\n"
        val indented = LeanText.autoIndentAfterNewline(before, after, after.length)
        assertNotNull(indented)
        assertEquals("theorem foo : True := by\n  ", indented!!.first)
        assertEquals(indented.first.length, indented.second)
        val nestedBefore = "  intro h\n  "
        val nestedAfter = nestedBefore + "\n"
        val nested = LeanText.autoIndentAfterNewline(nestedBefore, nestedAfter, nestedAfter.length)
        assertEquals("  intro h\n  \n  ", nested!!.first)
        assertEquals(null, LeanText.autoIndentAfterNewline("x", "y", 1))

        val text = "abc\ndef\nghi"
        assertEquals(0, LeanText.offsetForLspPosition(text, 0, 0))
        assertEquals(3, LeanText.offsetForLspPosition(text, 0, 99))
        assertEquals(4, LeanText.offsetForLspPosition(text, 1, 0))
        assertEquals(6, LeanText.offsetForLspPosition(text, 1, 2))
        assertEquals(text.length, LeanText.offsetForLspPosition(text, 99, 0))
    }

    @Test fun defaultLeanProjectUsesBuiltInOnDeviceBackend() {
        val p = LeanProject(name = "Proof")
        assertEquals("on_device", p.backendMode)
        assertEquals("", p.serverUrl)
    }

    @Test fun backendTiersNormalizeAndClassify() {
        assertEquals("wss://host/websocket/mathlib", com.xnotes.platform.LeanBackend.normalizeEndpoint("https://host/websocket/mathlib"))
        assertEquals("ws://127.0.0.1:8080/websocket/mathlib", com.xnotes.platform.LeanBackend.normalizeEndpoint("http://127.0.0.1:8080/websocket/mathlib"))
        assertEquals(com.xnotes.platform.LeanBackend.MODE_ON_DEVICE, com.xnotes.platform.LeanBackend.modeFor(""))
        assertEquals(com.xnotes.platform.LeanBackend.MODE_ON_DEVICE, com.xnotes.platform.LeanBackend.modeFor("", "offline"))
        assertEquals(com.xnotes.platform.LeanBackend.MODE_ON_DEVICE, com.xnotes.platform.LeanBackend.modeFor("ws://127.0.0.1:8080/websocket/mathlib"))
        assertEquals(com.xnotes.platform.LeanBackend.MODE_ON_DEVICE, com.xnotes.platform.LeanBackend.modeFor("ws://localhost:8080/websocket/mathlib"))
        assertEquals(com.xnotes.platform.LeanBackend.MODE_COMPANION, com.xnotes.platform.LeanBackend.modeFor("wss://lean.example.test/websocket/mathlib"))
        assertEquals(
            com.xnotes.platform.LeanBackend.MODE_COMPANION,
            com.xnotes.platform.LeanBackend.modeFor("ws://127.0.0.1:3000/websocket/mathlib", com.xnotes.platform.LeanBackend.MODE_COMPANION),
        )
        assertNotNull(com.xnotes.platform.LeanBackend.validationError("ws://192.168.1.4:8080/lsp"))
        assertEquals(null, com.xnotes.platform.LeanBackend.validationError("ws://127.0.0.1:8080/websocket/mathlib"))
        assertEquals(null, com.xnotes.platform.LeanBackend.validationError(""))
    }

    @Test fun deleteLeanProjectCommandRestoresProjectAndAnchorsOnUndo() {
        val page = Page(1000.0, 1400.0)
        val doc = Document(pages = mutableListOf(page))
        val project = LeanProject(id = "p1", name = "Proof.lean", files = mutableListOf(LeanFile("Main.lean", "theorem t : True := trivial\n")))
        doc.leanProjects.add(project)
        val anchor = LeanAnchorItem(Rect(10.0, 20.0, LeanAnchorItem.WIDTH, LeanAnchorItem.HEIGHT), "p1", "t", "unchecked")
        page.items.add(anchor)
        val cmd = com.xnotes.core.history.DeleteLeanProject(doc, project, 0, listOf(page to anchor))
        cmd.redo()
        assertFalse(doc.leanProjects.contains(project))
        assertFalse(page.items.contains(anchor))
        cmd.undo()
        assertTrue(doc.leanProjects.single() === project)
        assertTrue(page.items.single() === anchor)
    }

    @Test fun anchorItemPaintsAndTransformsInsideBounds() {
        val a = LeanAnchorItem(Rect(10.0, 20.0, LeanAnchorItem.WIDTH, LeanAnchorItem.HEIGHT), "p1", "add_zero", "verified")
        assertEquals("p1", a.projectId)
        assertEquals(LeanStatus.VERIFIED.id, a.status)
        assertTrue(a.contains(a.centroid()))
        assertTrue(a.paintBounds().contains(a.centroid()))
        a.translate(5.0, -3.0)
        assertEquals(15.0, a.rect.x, 0.0)
        assertEquals(17.0, a.rect.y, 0.0)
        assertFalse(a.resizable)
    }
}
