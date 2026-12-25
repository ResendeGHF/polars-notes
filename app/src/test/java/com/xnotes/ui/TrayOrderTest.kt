package com.xnotes.ui

import com.xnotes.cast.Cast
import com.xnotes.core.tray.TrayItem
import com.xnotes.platform.JsonStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class TrayOrderTest {
    @Test fun configuredOrderSurvivesRestartAndTogglingKeepsIt() {
        val dir = Files.createTempDirectory("tray-order").toFile()
        try {
            val file = java.io.File(dir, "tray.json")
            val cast = Cast(null) { error("cast not used in this test") }
            val tray = Tray(JsonStore(file), cast)
            val custom = listOf(TrayItem.CLOCK, TrayItem.TIMER, TrayItem.PREFERENCES)
            tray.reorder(custom)
            tray.toggle(TrayItem.TIMER)
            tray.toggle(TrayItem.CLOCK)
            tray.cast.wholePage = false
            tray.persist()

            val restored = Tray(JsonStore(file), cast)
            assertEquals(custom + TrayItem.entries.filter { it !in custom }, restored.ordered)
            assertEquals(listOf(TrayItem.CLOCK, TrayItem.TIMER), restored.items)
            assertTrue(restored.has(TrayItem.CLOCK))
            assertFalse(restored.has(TrayItem.PREFERENCES))
            assertFalse(restored.cast.wholePage)
        } finally {
            dir.deleteRecursively()
        }
    }
}
