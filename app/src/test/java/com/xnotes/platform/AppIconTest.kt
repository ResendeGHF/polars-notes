package com.xnotes.platform

import com.xnotes.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppIconTest {
    @Test fun builtInIconsIncludeClassicBearAndSuppliedPackages() {
        assertEquals(
            listOf("CLASSIC", "BLUE", "GREEN", "INVERSE", "ORANGE", "PINK", "PURPLE", "RED", "SOLID", "YELLOW"),
            AppIcon.entries.map { it.name },
        )
        assertTrue(AppIcon.entries.all { it.alias.startsWith("com.xnotes.") && it.alias.endsWith(it.name.lowercase().replaceFirstChar(Char::uppercase)) })
        assertEquals(AppIcon.entries.size, AppIcon.entries.map { it.icon }.distinct().size)
        assertEquals(AppIcon.entries.size, AppIcon.entries.map { it.label }.distinct().size)
        assertEquals(R.mipmap.ic_launcher_classic, AppIcon.CLASSIC.icon)
        assertEquals(R.string.icon_classic, AppIcon.CLASSIC.label)
    }
}
