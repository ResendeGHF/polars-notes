package com.xnotes.ui

import com.xnotes.cast.Cast
import com.xnotes.core.tray.TrayItem
import com.xnotes.core.tray.TraySide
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
            TrayItem.DEFAULT_VISIBLE.forEach { if (tray.has(it)) tray.toggle(it) }
            val custom = listOf(TrayItem.CLOCK, TrayItem.TIMER, TrayItem.PREFERENCES)
            tray.reorder(custom)
            tray.toggle(TrayItem.TIMER)
            tray.toggle(TrayItem.CLOCK)
            tray.cast.wholePage = false
            tray.persist()

            val restored = Tray(JsonStore(file), cast)
            assertEquals(
                listOf(
                    TrayItem.HOME, TrayItem.SIDEBAR,
                    TrayItem.CLOCK, TrayItem.TIMER, TrayItem.PREFERENCES,
                    TrayItem.POMODORO, TrayItem.STOPWATCH, TrayItem.HIDE_TOOLBAR, TrayItem.SPLIT_VIEW, TrayItem.SETTINGS, TrayItem.TODOS, TrayItem.CAST,
                    TrayItem.COMPUTE,
                ),
                restored.ordered,
            )
            assertEquals(listOf(TrayItem.CLOCK, TrayItem.TIMER), restored.items)
            assertTrue(restored.has(TrayItem.CLOCK))
            assertFalse(restored.has(TrayItem.PREFERENCES))
            assertFalse(restored.cast.wholePage)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun legacyTrayOrderMovesHomeAndSideLeftAndPrefsSettingsCastRight() {
        val dir = Files.createTempDirectory("tray-legacy-order").toFile()
        try {
            val file = java.io.File(dir, "tray.json")
            JsonStore(file).write(
                org.json.JSONObject()
                    .put("items", org.json.JSONArray().put("cast").put("preferences"))
                    .put(
                        "order",
                        org.json.JSONArray().put("timer").put("pomodoro").put("stopwatch")
                            .put("cast").put("clock").put("hide_toolbar").put("preferences"),
                    ),
            )
            val cast = Cast(null) { error("cast not used in this test") }
            val restored = Tray(JsonStore(file), cast)
            assertEquals(listOf(TrayItem.HOME, TrayItem.SIDEBAR), restored.ordered.take(2))
            assertEquals(listOf(TrayItem.SPLIT_VIEW, TrayItem.SETTINGS, TrayItem.CAST, TrayItem.COMPUTE), restored.ordered.takeLast(4))
            assertEquals(listOf(TrayItem.PREFERENCES, TrayItem.SPLIT_VIEW, TrayItem.CAST, TrayItem.COMPUTE), restored.items)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun tabBarToolsKeepTheirSideAndDefaultOrder() {
        assertEquals(listOf(TrayItem.HOME, TrayItem.SIDEBAR), TrayItem.entries.filter { it.side == TraySide.LEFT })
        assertEquals(listOf(TrayItem.CAST, TrayItem.CLOCK, TrayItem.COMPUTE), TrayItem.entries.filter { it.side == TraySide.RIGHT }.takeLast(3))
    }

    @Test fun freshInstallShowsHomeSideSettingsCastAndTimeWithBattery() {
        val dir = Files.createTempDirectory("tray-defaults").toFile()
        try {
            val cast = Cast(null) { error("cast not used in this test") }
            val tray = Tray(JsonStore(java.io.File(dir, "tray.json")), cast)
            assertEquals(
                listOf(TrayItem.HOME, TrayItem.SIDEBAR, TrayItem.SPLIT_VIEW, TrayItem.SETTINGS, TrayItem.CAST, TrayItem.CLOCK, TrayItem.COMPUTE),
                tray.items,
            )
            assertTrue(tray.showBattery)
            tray.toggle(TrayItem.CAST)
            tray.toggle(TrayItem.CLOCK)
            tray.toggle(TrayItem.PREFERENCES)
            tray.toggleBattery()
            tray.resetDefaults()
            assertEquals(TrayItem.DEFAULT_VISIBLE, tray.items)
            assertTrue(tray.showBattery)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun splitViewButtonDefaultsDirectlyLeftOfSettings() {
        val dir = Files.createTempDirectory("tray-split-default").toFile()
        try {
            val cast = Cast(null) { error("cast not used in this test") }
            val tray = Tray(JsonStore(java.io.File(dir, "tray.json")), cast)
            val order = tray.ordered.filter { it.side == TraySide.RIGHT }
            assertEquals(TrayItem.SETTINGS, order[order.indexOf(TrayItem.SPLIT_VIEW) + 1])
            assertTrue(tray.has(TrayItem.SPLIT_VIEW))
            tray.toggle(TrayItem.SPLIT_VIEW)
            tray.persist()
            assertFalse(Tray(JsonStore(java.io.File(dir, "tray.json")), cast).has(TrayItem.SPLIT_VIEW))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun computeCanBeHiddenFromTrayAndComesBackOnlyWhenSelected() {
        val dir = Files.createTempDirectory("tray-compute").toFile()
        try {
            val file = java.io.File(dir, "tray.json")
            val cast = Cast(null) { error("cast not used in this test") }
            val tray = Tray(JsonStore(file), cast)
            assertTrue(tray.has(TrayItem.COMPUTE))
            assertTrue(TrayItem.COMPUTE in tray.ordered)
            tray.toggle(TrayItem.COMPUTE)
            tray.persist()
            val restored = Tray(JsonStore(file), cast)
            assertFalse(restored.has(TrayItem.COMPUTE))
            // Still an option in the + menu and Tab bar tools, so it can be turned on again.
            assertTrue(TrayItem.COMPUTE in restored.ordered)
            restored.toggle(TrayItem.COMPUTE)
            restored.persist()
            assertTrue(Tray(JsonStore(file), cast).has(TrayItem.COMPUTE))
        } finally {
            dir.deleteRecursively()
        }
    }
}
