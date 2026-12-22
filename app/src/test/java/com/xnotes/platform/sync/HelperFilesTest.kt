package com.xnotes.platform.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class HelperFilesTest {
    @Test fun noteMetadataMergesEntryByEntry() {
        val base = """{"version":1,"notes":{"a.pnote":{"abstract":"old","keywords":["x"]},"gone.pnote":{"abstract":"bye","keywords":[]}}}"""
        val mine = """{"version":1,"notes":{"a.pnote":{"abstract":"mine","keywords":["x"]},"b.pnote":{"abstract":"new","keywords":["m","n"]}}}"""
        val theirs = """{"version":1,"notes":{"a.pnote":{"abstract":"theirs","keywords":["x"]},"gone.pnote":{"abstract":"bye","keywords":[]}}}"""
        val merged = HelperFiles.merge("metadata.json", base, mine, theirs, mineNewer = true)
        assertNotNull(merged)
        val notes = JSONObject(merged!!).getJSONObject("notes")
        assertEquals("mine", notes.getJSONObject("a.pnote").getString("abstract"))
        assertEquals("new", notes.getJSONObject("b.pnote").getString("abstract"))
        assertFalse(notes.has("gone.pnote"))
        assertEquals(listOf("m", "n"), (0 until notes.getJSONObject("b.pnote").getJSONArray("keywords").length()).map { notes.getJSONObject("b.pnote").getJSONArray("keywords").getString(it) })
    }
}
