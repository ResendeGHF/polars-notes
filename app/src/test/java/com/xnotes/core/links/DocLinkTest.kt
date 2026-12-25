package com.xnotes.core.links

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocLinkTest {
    @Test fun pointLinksRoundTrip() {
        val encoded = DocLink.point(2, 123.456, 78.9)
        val parsed = DocLink.parse(encoded) as LinkTarget.Point
        assertEquals(2, parsed.page)
        assertEquals(123.46, parsed.x, 1e-9)
        assertEquals(78.9, parsed.y, 1e-9)
        assertTrue(DocLink.isPoint(encoded))
        assertEquals("Location (page 3)", DocLink.shortLabel(encoded))
    }

    @Test fun webAndMailUrlsStayPlain() {
        assertEquals(LinkTarget.Url("https://example.com"), DocLink.parse("https://example.com"))
        assertEquals(LinkTarget.Url("http://example.com/a?b=1"), DocLink.parse(" http://example.com/a?b=1 "))
        assertEquals(LinkTarget.Url("mailto:a@b.com"), DocLink.parse("mailto:a@b.com"))
    }

    @Test fun invalidAndForeignSchemesDoNotParse() {
        assertNull(DocLink.parse(""))
        assertNull(DocLink.parse("example.com"))
        assertNull(DocLink.parse("content://notes/file.pnote"))
        assertNull(DocLink.parse("xnotes-doc://point?page=-1&x=1&y=2"))
        assertNull(DocLink.parse("xnotes-doc://point?page=1&x=NaN&y=2"))
    }

    @Test fun websiteTextNormalizesToOpenableTargets() {
        assertEquals("https://example.com", DocLink.normalizeWeb("example.com"))
        assertEquals("https://www.example.com/a", DocLink.normalizeWeb("www.example.com/a"))
        assertEquals("mailto:a@b.com", DocLink.normalizeWeb("a@b.com"))
        assertEquals("https://example.com", DocLink.normalizeWeb(" https://example.com "))
        assertNull(DocLink.normalizeWeb(""))
        assertNull(DocLink.normalizeWeb("not a link"))
        assertNull(DocLink.normalizeWeb("javascript:alert(1)"))
    }
}
