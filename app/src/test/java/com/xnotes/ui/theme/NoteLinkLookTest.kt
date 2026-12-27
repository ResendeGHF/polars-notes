package com.xnotes.ui.theme

import com.xnotes.core.model.NoteLinkLook
import com.xnotes.core.model.Rgba
import com.xnotes.settings.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Note-link buttons use layered theme colours whose text stays readable on the inner button. */
class NoteLinkLookTest {
    private val accents = listOf(Rgba(0, 102, 255), Rgba(0, 230, 118), Preferences.DEFAULT_MATERIAL_DUAL)

    @Test fun layeredColoursComeFromThemeAndRemainReadableAtEveryCornerStyle() {
        for (accent in accents) {
            val dark = MaterialColors.seeded(accent, dark = true)
            val light = MaterialColors.seeded(accent, dark = false)
            val palettes = listOf(Palette.materialDark(dark), Palette.materialOled(dark), Palette.materialLight(light))
            for (p in palettes) {
                for (scale in listOf(0.35f, 1f, 1.75f)) {
                    val look = p.noteLinkLook(scale)
                    assertEquals(255, look.background.a)
                    assertEquals(255, look.innerBackground.a)
                    assertEquals(255, look.text.a)
                    assertEquals(255, look.secondaryText.a)
                    assertEquals(p.bg.withAlpha(255), look.background)
                    assertEquals(scale, look.cornerScale)
                    assertTrue(
                        "inner button should be a lighter shade of the background for $accent",
                        ColorMath.relativeLuminance(look.innerBackground) >=
                            ColorMath.relativeLuminance(look.background),
                    )
                    assertTrue(
                        "link text unreadable on inner button for $accent: ${look.text} on ${look.innerBackground}",
                        ColorMath.contrastRatio(look.text, look.innerBackground) >= 4.5,
                    )
                    assertTrue(
                        "secondary link text unreadable on inner button for $accent: ${look.secondaryText} on ${look.innerBackground}",
                        ColorMath.contrastRatio(look.secondaryText, look.innerBackground) >= 4.5,
                    )
                }
            }
        }
    }

    @Test fun cornerScaleFollowsTheAppPreference() {
        val palette = Palette.DEFAULT
        val soft = palette.noteLinkLook(com.xnotes.settings.CornerStyle.SOFT.scale)
        assertEquals(com.xnotes.settings.CornerStyle.SOFT.scale, soft.cornerScale)
        assertEquals(NoteLinkLook.DEFAULT_CORNER_SCALE, palette.noteLinkLook().cornerScale)
    }
}
