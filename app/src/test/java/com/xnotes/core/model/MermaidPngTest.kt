package com.xnotes.core.model

import com.xnotes.platform.PngBadges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MermaidPngTest {
    private fun minimalPng(): ByteArray = byteArrayOf(
        137.toByte(), 80, 78, 71, 13, 10, 26, 10,
        0, 0, 0, 13, 73, 72, 68, 82,
        0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0,
        31, 21, 196.toByte(), 137.toByte(),
        0, 0, 0, 0, 73, 69, 78, 68, 174.toByte(), 66, 96, 130.toByte(),
    )

    @Test fun sourceAndThemeRoundTripWithUtf8AndQuotes() {
        val source = "flowchart TD\n    A[\"Olá\"] --> B{Ready?}\n    B -->|Yes| C[Run]"
        val marked = MermaidPng.embed(minimalPng(), source, "forest")
        val spec = MermaidPng.readSpec(marked)
        assertNotNull(spec)
        assertEquals(source, spec!!.source)
        assertEquals("forest", spec.theme)
        val file = File.createTempFile("mermaid-test", ".png").apply { writeBytes(marked); deleteOnExit() }
        assertEquals(spec, MermaidPng.readSpec(file))
        assertTrue(MermaidPng.hasMarker(file.path))
        assertEquals(PngBadges.MERMAID, PngBadges.kind(file.path))
        assertEquals("default", MermaidPng.readSpec(MermaidPng.embed(minimalPng(), source, "unknown-theme"))!!.theme)
        assertTrue(MermaidPng.readSpec(minimalPng()) == null)
        assertTrue(MermaidPng.embed(byteArrayOf(1, 2, 3), source).contentEquals(byteArrayOf(1, 2, 3)))
    }

    @Test fun sourceIsBoundedAndBlankIsRejected() {
        val long = "flowchart LR\n" + "A --> B\n".repeat(MermaidPng.MAX_SOURCE_CHARS)
        val spec = MermaidPng.readSpec(MermaidPng.embed(minimalPng(), long))
        assertNotNull(spec)
        assertTrue(spec!!.source.length <= MermaidPng.MAX_SOURCE_CHARS)
        assertNull(MermaidPng.readSpec(MermaidPng.embed(minimalPng(), "   ")))
    }

    @Test fun badgeGeometryMatchesTopRightCorner() {
        val (bx, by, r) = MermaidPng.badge(600.0, 300.0, 2.0)
        assertTrue(r > 0.0)
        assertTrue(MermaidPng.hitsBadge(600.0, 300.0, 2.0, bx, by))
        assertFalse(MermaidPng.hitsBadge(600.0, 300.0, 2.0, 10.0, 290.0))
    }

    @Test fun bundledTemplatesAreUniqueNonEmptyAndUseKnownDiagramHeaders() {
        val headers = listOf("flowchart", "sequenceDiagram", "classDiagram", "stateDiagram-v2", "erDiagram", "gantt", "pie", "mindmap")
        assertTrue(MermaidTemplates.all.size >= 6)
        assertEquals(MermaidTemplates.all.size, MermaidTemplates.all.map { it.id }.toSet().size)
        for (t in MermaidTemplates.all) {
            assertTrue(t.source.isNotBlank())
            assertTrue("template ${t.id} source too long", t.source.length <= MermaidPng.MAX_SOURCE_CHARS)
            assertTrue("template ${t.id} has unknown header", headers.any { t.source.startsWith(it) })
            assertEquals(t, MermaidTemplates.byId(t.id))
        }
        assertEquals(MermaidTemplates.all.first(), MermaidTemplates.default)
    }
}
