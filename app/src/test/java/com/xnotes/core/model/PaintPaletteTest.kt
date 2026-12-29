package com.xnotes.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Predefined paint palettes and custom palette persistence. */
class PaintPaletteTest {
    @Test fun builtInPalettesAreSeveralVariedAndUnique() {
        assertTrue(PaintPalettes.BUILT_IN.size >= 8)
        assertEquals(PaintPalettes.BUILT_IN.size, PaintPalettes.BUILT_IN.map { it.id }.toSet().size)
        assertTrue(PaintPalettes.BUILT_IN.all { it.builtIn && it.colors.size >= 8 })
        assertTrue(PaintPalettes.BUILT_IN.all { p -> p.colors.all { it.a == 255 } })
        assertTrue(PaintPalettes.BUILT_IN.any { it.id == PaintPalettes.DEFAULT_ID })
        assertTrue(PaintPalettes.isBuiltIn("builtin_rainbow"))
        assertFalse(PaintPalettes.isBuiltIn("custom_1"))
        assertEquals(PaintPalettes.DEFAULT_ID, PaintPalettes.find("missing", emptyList()).id)
        val custom = PaintPalette("custom_1", "Mine", listOf(Rgba(1, 2, 3)), builtIn = false)
        assertEquals(custom, PaintPalettes.find("custom_1", listOf(custom)))
    }

    @Test fun customPaletteCodecRoundTripsAndRejectsBadEntries() {
        val custom = listOf(
            PaintPalette("custom_2", "Meu ateliê", listOf(Rgba(255, 0, 0), Rgba(0, 0, 255), Rgba(12, 34, 56)), builtIn = false),
            PaintPalette("custom_7", "Warm grays", listOf(Rgba(10, 10, 10), Rgba(240, 240, 240)), builtIn = false),
        )
        val encoded = PaintPaletteCodec.encode(custom)
        assertTrue(encoded.startsWith(PaintPaletteCodec.HEADER))
        val back = PaintPaletteCodec.decode(encoded)
        assertEquals(2, back.size)
        assertEquals("Meu ateliê", back[0].name)
        assertEquals(listOf(Rgba(255, 0, 0), Rgba(0, 0, 255), Rgba(12, 34, 56)), back[0].colors)
        assertFalse(back[0].builtIn)
        assertEquals(custom, back)

        // Malformed, unsafe ids, built-in ids and empty colour lists are skipped.
        val bad = """
            ${PaintPaletteCodec.HEADER}
            ../evil	Zm9v	ff0000
            custom_1	Zm9v	
            builtin_rainbow	Zm9v	ff0000
            custom_1	Zm9v	zzzzzz
            custom_2	not-base64	ff0000
            custom_3	QmFk	nothex
            custom_4	T2s=	ff0000,00ff00
        """.trimIndent()
        val parsed = PaintPaletteCodec.decode(bad)
        assertEquals(1, parsed.size)
        assertEquals("custom_4", parsed[0].id)
        assertEquals("Ok", parsed[0].name)
        assertEquals(listOf(Rgba(255, 0, 0), Rgba(0, 255, 0)), parsed[0].colors)
        assertTrue(PaintPaletteCodec.decode(null).isEmpty())
        assertTrue(PaintPaletteCodec.decode("garbage").isEmpty())
    }

    @Test fun paletteNormalisationAndNewIds() {
        val p = PaintPalette("x", "   ", listOf(Rgba(300, -5, 10, 100))).normalized()
        assertEquals("Palette", p.name)
        assertEquals(Rgba(255, 0, 10, 255), p.colors.single())
        assertTrue(p.colors.single().a == 255)
        val existing = listOf(
            PaintPalette("custom_1", "A", listOf(Rgba(0, 0, 0))),
            PaintPalette("custom_2", "B", listOf(Rgba(0, 0, 0))),
        )
        assertEquals("custom_3", PaintPalettes.newCustomId(existing))
    }
}
