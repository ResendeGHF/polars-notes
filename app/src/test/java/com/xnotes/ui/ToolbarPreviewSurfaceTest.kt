package com.xnotes.ui

import com.xnotes.core.infinite.CanvasBackground
import com.xnotes.core.model.PagePattern
import com.xnotes.core.model.PageStyle
import com.xnotes.core.model.Rgba
import com.xnotes.settings.Preferences
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolbarPreviewSurfaceTest {
    private val palette = Palette.DEFAULT.copy(
        paper = Rgba(32, 34, 38, 255),
        paperBorder = Rgba(70, 72, 78, 255),
    )

    @Test fun defaultNoteUsesThemePaperAndNoRuling() {
        val surface = toolbarPreviewNoteSurface(PageStyle(), Preferences(), palette)
        assertEquals(palette.paper, surface.paper)
        assertEquals(palette.paperBorder, surface.border)
        assertNull(surface.template)
        assertNull(surface.canvasPattern)
    }

    @Test fun notePaperPrefersPageStyleThenGlobalPreferenceThenTheme() {
        val blue = Rgba(10, 20, 30, 255)
        val red = Rgba(120, 20, 20, 255)
        assertEquals(
            red,
            toolbarPreviewNoteSurface(PageStyle(pageColor = red), Preferences(pageColor = blue), palette).paper,
        )
        assertEquals(
            blue,
            toolbarPreviewNoteSurface(PageStyle(), Preferences(pageColor = blue), palette).paper,
        )
        assertEquals(
            palette.paper,
            toolbarPreviewNoteSurface(PageStyle(), Preferences(), palette).paper,
        )
    }

    @Test fun invertedDefaultNoteInvertsPaperAndInk() {
        val paper = Rgba(245, 245, 240, 255)
        val ink = Rgba(90, 120, 150, 128)
        val style = PageStyle(pageColor = paper, patternColor = ink)
        val surface = toolbarPreviewNoteSurface(style, Preferences(invertColorsByDefault = true), palette)
        assertEquals(paper.inverted(), surface.paper)
        assertEquals(ink.inverted(), surface.ink)
    }

    @Test fun hidingPageBordersDropsThePreviewOutline() {
        val surface = toolbarPreviewNoteSurface(PageStyle(), Preferences(hidePageBorders = true), palette)
        assertNull(surface.border)
    }

    @Test fun canvasDefaultsFollowThemePaperAndGrid() {
        val surface = toolbarPreviewCanvasSurface(null, Preferences(), palette)
        assertEquals(palette.paper, surface.paper)
        assertEquals(PagePattern.GRID, surface.canvasPattern)
        assertEquals(CanvasBackground.DEFAULT_PATTERN_COLOR, surface.ink)
        assertEquals(CanvasBackground().clampedSpacing, surface.canvasSpacing, 0.0)
        assertNull(surface.border)
    }

    @Test fun customInvertedCanvasInvertsPaperAndPattern() {
        val paper = Rgba(250, 250, 250, 255)
        val ink = Rgba(40, 80, 120, 100)
        val bg = CanvasBackground(
            pattern = PagePattern.DOTS,
            patternColor = ink,
            spacing = 96.0,
            paperColor = paper,
            invertColors = true,
        )
        val surface = toolbarPreviewCanvasSurface(bg, Preferences(), palette)
        assertEquals(paper.inverted(), surface.paper)
        assertEquals(ink.inverted(), surface.ink)
        assertEquals(PagePattern.DOTS, surface.canvasPattern)
        assertEquals(96.0, surface.canvasSpacing, 0.0)
    }
}
