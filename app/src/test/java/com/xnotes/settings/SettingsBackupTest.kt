package com.xnotes.settings

import com.xnotes.core.model.Rgba
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SettingsBackupTest {

    private fun tempDir(): File = Files.createTempDirectory("backup").toFile()

    private val mine = Settings(
        browseRoot = "content://tree/mine",
        toolbarColorCount = 3,
        recentDocs = listOf(RecentDoc("content://a", "a", 1L)),
        prefs = Preferences(fingerDraws = true, maxCacheResolution = 4096, codeThemePath = "/data/mine.toml", autoImportSdocx = true),
        onboardingDone = true,
    )

    @Test fun roundTripKeepsSettingsAndAssets() {
        val from = tempDir()
        File(from, "fonts").mkdirs()
        File(from, "fonts/Mine.ttf").writeText("font")
        File(from, "theme").mkdirs()
        File(from, "theme/code.toml").writeText("theme")
        val settings = JSONObject()
            .put("browse_root", "content://old")
            .put("toolbar_color_count", 5)
            .put("prefs", JSONObject().put("markdown_input", true).put("code_theme_path", "/old/theme/code.toml"))
        val zip = ByteArrayOutputStream().also { SettingsBackup.export(settings, from, it) }.toByteArray()

        val to = tempDir()
        val current = JSONObject().put("browse_root", "content://here")
        val adopted = SettingsBackup.import(ByteArrayInputStream(zip), current, to)!!
        assertEquals(5, adopted.getInt("toolbar_color_count"))
        assertEquals("content://here", adopted.getString("browse_root"))
        assertTrue(adopted.getJSONObject("prefs").getBoolean("markdown_input"))
        assertEquals(File(to, "theme/code.toml").path, adopted.getJSONObject("prefs").getString("code_theme_path"))
        assertEquals("font", File(to, "fonts/Mine.ttf").readText())
    }

    @Test fun rejectsAZipWithoutSettings() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { it.putNextEntry(ZipEntry("fonts/a.ttf")); it.write(1); it.closeEntry() }
        }.toByteArray()
        val to = tempDir()
        assertNull(SettingsBackup.import(ByteArrayInputStream(bytes), JSONObject(), to))
        assertFalse(File(to, "fonts/a.ttf").exists())
    }

    @Test fun ignoresPathsThatClimbOut() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use {
                it.putNextEntry(ZipEntry("settings.json")); it.write("{}".toByteArray()); it.closeEntry()
                it.putNextEntry(ZipEntry("fonts/../../evil")); it.write(1); it.closeEntry()
            }
        }.toByteArray()
        val to = tempDir()
        SettingsBackup.import(ByteArrayInputStream(bytes), JSONObject(), to)
        assertFalse(File(to.parentFile, "evil").exists())
    }

    @Test fun anExportLeavesDeviceStateBehindButKeepsEveryPreference() {
        val out = SettingsBackup.portable(mine.toJson())
        assertFalse(out.has("browse_root"))
        assertFalse(out.has("recent_docs"))
        assertFalse(out.has("onboarding_done"))
        assertEquals(3, out.getInt("toolbar_color_count"))
        val prefs = out.getJSONObject("prefs")
        assertTrue(prefs.getBoolean("finger_draws"))
        assertEquals(4096, prefs.getInt("max_cache_resolution"))
        assertEquals("/data/mine.toml", prefs.getString("code_theme_path"))
        assertTrue(prefs.getBoolean("auto_import_sdocx"))
        assertTrue(prefs.getBoolean("automatic_updates"))
    }

    @Test fun anImportTakesWhatItCarriesAndKeepsTheRest() {
        val theirs = Settings(
            browseRoot = "content://tree/theirs",
            toolbarColorCount = 9,
            recentDocs = listOf(RecentDoc("content://b", "b", 2L)),
            prefs = Preferences(
                fingerDraws = false,
                maxCacheResolution = 1024,
                cacheMemoryMb = 512,
                tabMemoryMb = 128,
                disableFrontBuffering = true,
                startFullscreen = true,
                codeThemePath = "/data/theirs.toml",
                codeThemeName = "Theirs",
                syncDownloads = "auto",
                syncInterval = 15,
                syncWifiOnly = true,
                autoImportSdocx = false,
                automaticUpdates = false,
                pageColor = Rgba(1, 2, 3, 255),
            ),
        )
        val incoming = SettingsBackup.portable(theirs.toJson())
        incoming.remove("toolbar_layout")
        incoming.put("from_a_newer_version", true)
        val next = Settings.fromJson(SettingsBackup.merged(mine.toJson(), incoming))
        assertEquals(9, next.toolbarColorCount)
        assertFalse(next.prefs.fingerDraws)
        assertEquals(Rgba(1, 2, 3, 255), next.prefs.pageColor)
        // This device's own folder and recents stay; every preference travels with the backup.
        assertEquals("content://tree/mine", next.browseRoot)
        assertEquals(1, next.recentDocs.size)
        assertEquals(1024, next.prefs.maxCacheResolution)
        assertEquals(512, next.prefs.cacheMemoryMb)
        assertEquals(128, next.prefs.tabMemoryMb)
        assertTrue(next.prefs.disableFrontBuffering)
        assertEquals(true, next.prefs.startFullscreen)
        assertEquals("/data/theirs.toml", next.prefs.codeThemePath)
        assertEquals("Theirs", next.prefs.codeThemeName)
        assertEquals("auto", next.prefs.syncDownloads)
        assertEquals(15, next.prefs.syncInterval)
        assertTrue(next.prefs.syncWifiOnly)
        assertFalse(next.prefs.autoImportSdocx)
        assertFalse(next.prefs.automaticUpdates)
        assertTrue(next.onboardingDone)
        assertEquals(mine.toolbarLayout, next.toolbarLayout)
    }

    @Test fun everyAppPreferenceRoundTripsThroughBackupZipAndPortableMerge() {
        val prefs = Preferences(
            uiAppearance = "light",
            materialMode = MaterialColourMode.CUSTOM,
            materialAccent = Rgba(1, 2, 3, 255),
            materialSurface = Rgba(4, 5, 6, 255),
            materialStyle = MaterialStyle.FIDELITY,
            materialContrast = 0.5,
            cornerStyle = CornerStyle.SHARP,
            liquidGlass = true,
            glassIntensity = 70,
            startFullscreen = false,
            pageTemplatePdf = "/templates/course.pdf",
            pageColor = Rgba(7, 8, 9, 255),
            fingerDraws = true,
            invertColorsByDefault = true,
            showZoomBar = true,
            showPencilcase = true,
            detectShapes = false,
            snapRotation = true,
            snapRotationStep = 45,
            autoScrollSpeed = 45,
            cacheMemoryMb = 512,
            maxCacheResolution = 4096,
            tabMemoryMb = 256,
            disableFrontBuffering = true,
            codeThemePath = "/tmp/code.toml",
            codeThemeName = "Mine",
            syncDownloads = "auto",
            syncInterval = 15,
            syncWifiOnly = true,
            autoImportSdocx = true,
            automaticUpdates = false,
            hiddenShapes = setOf("line"),
            mathInput = false,
            translateCallouts = false,
        )
        val source = Settings(prefs = prefs)

        val portable = SettingsBackup.portable(source.toJson())
        val viaPortable = Settings.fromJson(SettingsBackup.merged(JSONObject(), portable))
        assertEquals(prefs, viaPortable.prefs)

        val from = tempDir()
        File(from, "theme").mkdirs()
        File(from, "theme/code.toml").writeText("theme")
        val zip = ByteArrayOutputStream().also { SettingsBackup.export(source.toJson(), from, it) }.toByteArray()
        val to = tempDir()
        val adopted = SettingsBackup.import(ByteArrayInputStream(zip), JSONObject(), to)!!
        val expected = prefs.copy(codeThemePath = File(to, "theme/code.toml").path)
        assertEquals(expected, Settings.fromJson(adopted).prefs)
    }

    @Test fun textBoxDefaultsTravelThroughBackup() {
        val box = com.xnotes.core.model.BoxDefaults(
            face = com.xnotes.core.pal.FontFace.SERIF,
            sizePt = 20.0,
            color = Rgba(10, 20, 30, 255),
            box = com.xnotes.core.model.BoxStyle(Rgba(1, 2, 3, 255), Rgba(4, 5, 6, 255), 2.0, 8.0),
        )
        val source = Settings(textBox = box)
        val portable = SettingsBackup.portable(source.toJson())
        val viaPortable = Settings.fromJson(SettingsBackup.merged(JSONObject(), portable))
        assertEquals(box, viaPortable.textBox)
    }

    @Test fun aBackupWithoutPreferencesKeepsThem() {
        val next = Settings.fromJson(SettingsBackup.merged(mine.toJson(), JSONObject().put("toolbar_color_count", 4)))
        assertEquals(4, next.toolbarColorCount)
        assertTrue(next.prefs.fingerDraws)
        assertNull(next.newNoteFlow)
    }
}
