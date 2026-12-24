package com.xnotes.platform

import com.xnotes.R
import org.junit.Assert.assertEquals
import org.junit.Test

class AppIconTest {
    @Test fun classicPolygonBearIsTheOnlyBuiltInIcon() {
        assertEquals(listOf(AppIcon.CLASSIC), AppIcon.entries.toList())
        assertEquals(R.mipmap.ic_launcher_classic, AppIcon.CLASSIC.icon)
        assertEquals(R.string.icon_classic, AppIcon.CLASSIC.label)
    }
}
