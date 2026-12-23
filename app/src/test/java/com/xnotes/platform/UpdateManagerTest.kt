package com.xnotes.platform

import com.xnotes.settings.Preferences
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManagerTest {
    @Test fun newerReleaseVersionsCompareNumerically() {
        assertTrue(UpdateManager.isNewerVersion("1.0.01", "1.0.00"))
        assertTrue(UpdateManager.isNewerVersion("v1.0.10", "1.0.9"))
        assertTrue(UpdateManager.isNewerVersion("1.0.00", "0.9.14-0.51"))
        assertFalse(UpdateManager.isNewerVersion("1.0.00", "1.0.00"))
        assertFalse(UpdateManager.isNewerVersion("v1.0", "1.0.00"))
        assertFalse(UpdateManager.isNewerVersion("0.9.14-0.51", "1.0.00"))
    }

    @Test fun releaseMetadataPrefersTheApkAttachment() {
        val json = JSONObject()
            .put("tag_name", "v1.0.01")
            .put("name", "Polars 1.0.01")
            .put("body", "Fixes and improvements")
            .put("html_url", "https://github.com/ResendeGHF/polars-notes/releases/tag/v1.0.01")
            .put(
                "assets",
                JSONArray()
                    .put(JSONObject().put("name", "notes.txt").put("browser_download_url", "https://example.test/notes.txt"))
                    .put(
                        JSONObject()
                            .put("name", "Polars-1.0.01.apk")
                            .put("browser_download_url", "https://example.test/Polars-1.0.01.apk")
                            .put("size", 12345),
                    ),
            )
        val release = UpdateManager.parseRelease(json)
        assertNotNull(release)
        release!!
        assertEquals("1.0.01", release.version)
        assertEquals("v1.0.01", release.tag)
        assertEquals("https://example.test/Polars-1.0.01.apk", release.apkUrl)
        assertEquals(12345L, release.size)
        assertEquals("Fixes and improvements", release.notes)
    }

    @Test fun releaseWithoutTagIsIgnored() {
        val release = UpdateManager.parseRelease(JSONObject().put("name", ""))
        assertEquals(null, release)
    }

    @Test fun automaticUpdatesPrefDefaultsOnAndRoundTrips() {
        assertTrue(Preferences.fromJson(JSONObject()).automaticUpdates)
        val off = Preferences(automaticUpdates = false)
        assertFalse(Preferences.fromJson(off.toJson()).automaticUpdates)
    }
}
