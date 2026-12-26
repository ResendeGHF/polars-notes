package com.xnotes.ui.theme

import com.xnotes.core.model.Rgba
import com.xnotes.settings.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Note-link cards use an opaque theme gradient whose text stays readable on both stops. */
class NoteLinkLookTest {
    private val accents = listOf(Rgba(0, 102, 255), Rgba(0, 230, 118), Preferences.DEFAULT_MATERIAL_DUAL)

    @Test fun gradientAndTextComeFromThemeAndRemainReadable() {
        for (accent in accents) {
            val dark = MaterialColors.seeded(accent, dark = true)
            val light = MaterialColors.seeded(accent, dark = false)
            val palettes = listOf(Palette.materialDark(dark), Palette.materialOled(dark), Palette.materialLight(light))
            for (p in palettes) {
                val look = p.noteLinkLook()
                assertEquals(255, look.gradientStart.a)
                assertEquals(255, look.gradientEnd.a)
                assertEquals(255, look.text.a)
                assertEquals(255, look.secondaryText.a)
                assertEquals(p.materialColors.primaryContainer.withAlpha(255), look.gradientStart)
                assertEquals(p.materialColors.tertiaryContainer.withAlpha(255), look.gradientEnd)
                assertTrue(
                    "link text unreadable on gradient start for $accent: ${look.text} on ${look.gradientStart}",
                    ColorMath.contrastRatio(look.text, look.gradientStart) >= 4.5,
                )
                assertTrue(
                    "link text unreadable on gradient end for $accent: ${look.text} on ${look.gradientEnd}",
                    ColorMath.contrastRatio(look.text, look.gradientEnd) >= 4.5,
                )
            }
        }
    }
}
