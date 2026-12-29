package com.xnotes.settings

import com.xnotes.core.model.Orientation
import com.xnotes.core.model.PageSize
import com.xnotes.core.model.Rgba
import com.xnotes.core.tools.InkPalette
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolbarLayout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {

    @Test fun emptyJsonYieldsDefaults() {
        val s = Settings.fromJson(JSONObject())
        assertEquals(InkPalette.dark, s.toolbarColorsDark)
        assertEquals(InkPalette.light, s.toolbarColorsLight)
        assertEquals(7, s.toolbarColorCount)
        assertEquals(0, s.activeColor)
        assertEquals(1.0, s.renderScale, 1e-9)
        assertFalse(s.sidebarVisible)
        assertEquals(PageSize.A4, s.prefs.defaultPageSize)
        assertEquals("dark", s.prefs.uiAppearance)
        assertEquals(com.xnotes.canvas.ViewSettings(), s.viewDefaults)
    }

    @Test fun speechDictationPreferencesRoundTripAndDefaultToSystem() {
        val defaults = Preferences()
        assertTrue(defaults.speechUseSystem)
        assertEquals("", defaults.speechLanguage)
        val custom = Preferences(speechUseSystem = false, speechLanguage = "pt-BR")
        val back = Preferences.fromJson(custom.toJson())
        assertFalse(back.speechUseSystem)
        assertEquals("pt-BR", back.speechLanguage)
        assertEquals("", Preferences.fromJson(org.json.JSONObject().put("speech_language", "bad tag!")).speechLanguage)
    }

    @Test fun sidebarTemplatesSectionPreferenceRoundTrips() {
        assertTrue(Preferences().sidebarTemplates)
        val off = Settings(prefs = Preferences(sidebarTemplates = false))
        assertFalse(Settings.fromJson(off.toJson()).prefs.sidebarTemplates)
        assertFalse(Preferences.fromJson(JSONObject().put("sidebar_templates", false)).sidebarTemplates)
    }

    @Test fun scrollMomentumIsOnUntilTurnedOff() {
        assertTrue(Settings.fromJson(JSONObject()).prefs.scrollMomentum)
        val off = Settings(prefs = Preferences(scrollMomentum = false))
        assertFalse(Settings.fromJson(off.toJson()).prefs.scrollMomentum)
    }

    @Test fun viewDefaultsStartWithoutColorInversionInEitherTheme() {
        val light = com.xnotes.canvas.ViewSettings.factory(dark = false)
        val dark = com.xnotes.canvas.ViewSettings.factory(dark = true)
        assertEquals(0, light.invert)
        assertEquals(0, dark.invert)
        assertTrue(light.keepImages)
        assertTrue(dark.keepImages)
        val defaults = Settings()
        assertEquals(0, defaults.viewDefaultsLight.invert)
        assertEquals(0, defaults.viewDefaultsDark.invert)
        val back = Settings.fromJson(defaults.toJson())
        assertEquals(0, back.viewDefaultsLight.invert)
        assertEquals(0, back.viewDefaultsDark.invert)
    }

    @Test fun viewDefaultsRoundTrip() {
        val original = Settings(
            viewDefaults = com.xnotes.canvas.ViewSettings(
                mode = com.xnotes.canvas.ViewingMode.DOUBLE,
                invert = 100,
                keepImages = true,
                scrollbar = true,
                freeMovement = true,
            ),
        )
        val back = Settings.fromJson(original.toJson())
        assertEquals(original.viewDefaults, back.viewDefaults)
    }

    @Test fun legacyPdfDarkModeSeedsTheViewDefaults() {
        // Settings written before the View menu's Global tab: the old checkboxes migrate.
        val legacy = JSONObject().put(
            "prefs",
            JSONObject().put("pdf_dark_mode", true).put("pdf_keep_image_colors", true),
        )
        val s = Settings.fromJson(legacy)
        assertEquals(100, s.viewDefaults.invert)
        assertTrue(s.viewDefaults.keepImages)
        // Once written back, the migrated defaults persist on their own.
        val back = Settings.fromJson(s.toJson())
        assertEquals(100, back.viewDefaults.invert)
        assertTrue(back.viewDefaults.keepImages)
    }

    @Test fun roundTripPreservesValues() {
        val original = Settings(
            tools = mapOf(Tool.PEN to com.xnotes.core.tools.ToolConfig(5.0, false, 0.2, 0.1, Rgba(1, 2, 3, 255))),
            toolbarColorsDark = InkPalette.dark.reversed(),
            toolbarColorsLight = InkPalette.light.map { it.copy(a = 128) },
            activeColor = 2,
            renderScale = 1.5,
            sidebarVisible = true,
            prefs = Preferences(
                uiAppearance = "light",
                defaultPageSize = PageSize.LETTER,
                defaultPageOrientation = Orientation.LANDSCAPE,
                pageColor = Rgba(20, 20, 20),
                hidePageBorders = true,
            ),
        )
        val back = Settings.fromJson(original.toJson())
        assertEquals(5.0, back.configFor(Tool.PEN).baseWidth, 1e-9)
        assertFalse(back.configFor(Tool.PEN).pressureEnabled)
        assertEquals(2, back.activeColor)
        assertEquals(original.toolbarColorsDark, back.toolbarColorsDark)
        assertEquals(original.toolbarColorsLight, back.toolbarColorsLight)
        assertEquals(1.5, back.renderScale, 1e-9)
        assertTrue(back.sidebarVisible)
        assertEquals("light", back.prefs.uiAppearance)
        assertEquals(PageSize.LETTER, back.prefs.defaultPageSize)
        assertEquals(Orientation.LANDSCAPE, back.prefs.defaultPageOrientation)
        assertEquals(Rgba(20, 20, 20, 255), back.prefs.pageColor)
        assertTrue(back.prefs.hidePageBorders)
    }

    @Test fun penOpacityCircleSelectAndExpandRangeRoundTrip() {
        val pen = com.xnotes.core.tools.ToolDefaults.configFor(Tool.PEN)
            .copy(baseWidth = 42.0, opacityEnabled = true, opacity = 0.4, expandRange = true)
        val lasso = com.xnotes.core.tools.ToolDefaults.configFor(Tool.LASSO).copy(circleLasso = true)
        val saved = Settings(tools = mapOf(Tool.PEN to pen, Tool.LASSO to lasso))
        val back = Settings.fromJson(saved.toJson())
        assertTrue(back.configFor(Tool.PEN).opacityEnabled)
        assertEquals(0.4, back.configFor(Tool.PEN).opacity, 1e-9)
        assertTrue(back.configFor(Tool.PEN).expandRange)
        assertTrue(back.configFor(Tool.LASSO).circleLasso)
        assertEquals(42.0, back.configFor(Tool.PEN).baseWidth, 1e-9)

        // Older settings without expand_range reopen expanded when their width needs it.
        val legacy = saved.toJson().apply {
            getJSONObject("tools").getJSONObject(Tool.PEN.id).remove("expand_range")
        }
        assertTrue(Settings.fromJson(legacy).configFor(Tool.PEN).expandRange)
    }

    @Test fun highlighterOptionsRoundTripAndKeepExpandedByDefault() {
        val hl = com.xnotes.core.tools.ToolDefaults.configFor(Tool.HIGHLIGHTER).copy(
            baseWidth = 72.0, highlighterSquareTip = true, highlighterBehind = true, expandRange = true,
        )
        val saved = Settings(tools = mapOf(Tool.HIGHLIGHTER to hl))
        val back = Settings.fromJson(saved.toJson()).configFor(Tool.HIGHLIGHTER)
        assertTrue(back.highlighterSquareTip)
        assertTrue(back.highlighterBehind)
        assertTrue(back.expandRange)
        assertEquals(72.0, back.baseWidth, 1e-9)

        // Older settings without expand_range reopen expanded for the highlighter's historical 4..120 range.
        val legacy = saved.toJson().apply {
            getJSONObject("tools").getJSONObject(Tool.HIGHLIGHTER.id).remove("expand_range")
        }
        assertTrue(Settings.fromJson(legacy).configFor(Tool.HIGHLIGHTER).expandRange)

        // A narrow choice is remembered too.
        val narrow = hl.copy(baseWidth = 20.0, expandRange = false)
        val narrowBack = Settings.fromJson(Settings(tools = mapOf(Tool.HIGHLIGHTER to narrow)).toJson()).configFor(Tool.HIGHLIGHTER)
        assertFalse(narrowBack.expandRange)
        assertEquals(20.0, narrowBack.baseWidth, 1e-9)
    }

    @Test fun starredZoomsSurviveTheSettingsRoundTrip() {
        val starred = Settings(favoriteZooms = listOf(1.5f, 3f))
        assertEquals(starred.favoriteZooms, Settings.fromJson(starred.toJson()).favoriteZooms)
    }

    @Test fun pencilcaseItemsSurviveTheSettingsRoundTrip() {
        val items = listOf(
            com.xnotes.core.tools.PencilcaseItem(
                Tool.CALLIGRAPHY,
                com.xnotes.core.tools.ToolDefaults.configFor(Tool.CALLIGRAPHY).copy(baseWidth = 7.5, neon = true),
                color = Rgba(10, 20, 30, 255),
            ),
            com.xnotes.core.tools.PencilcaseItem(
                Tool.SHAPE,
                shape = com.xnotes.core.tools.ShapeConfig(strokeWidth = 5.0, dashed = true),
                color = Rgba(200, 0, 0, 255),
            ),
        )
        val back = Settings.fromJson(Settings(pencilcase = items).toJson()).pencilcase
        assertEquals(items.map { it.tool to it.color }, back.map { it.tool to it.color })
        assertEquals(items[0].config.copy(rgba = back[0].config.rgba), back[0].config)
        assertEquals(items[1].shape, back[1].shape)
    }

    @Test fun aSavedPencilcaseItemEqualsItsReloadedCopy() {
        val pen = com.xnotes.core.tools.PencilcaseItem.of(
            Tool.PEN,
            com.xnotes.core.tools.ToolDefaults.configFor(Tool.PEN).copy(rgba = Rgba(1, 2, 3, 255)),
            com.xnotes.core.tools.ShapeConfig(strokeWidth = 9.0),
            Rgba(10, 20, 30, 255),
        ).copy(name = "Fine liner")
        assertEquals(listOf(pen), Settings.fromJson(Settings(pencilcase = listOf(pen)).toJson()).pencilcase)
    }

    @Test fun aSavedPencilcaseTableKeepsItsSizeWidthAndColour() {
        fun table(cols: Int, width: Double, own: Rgba?) = com.xnotes.core.tools.PencilcaseItem.of(
            Tool.TABLE,
            com.xnotes.core.tools.ToolDefaults.configFor(Tool.TABLE),
            com.xnotes.core.tools.ShapeConfig(),
            Rgba(10, 20, 30, 255),
            com.xnotes.canvas.TableToolDefaults(
                cols = cols, rows = 5, color = own,
                look = com.xnotes.core.model.TableLook(
                    width,
                    com.xnotes.core.model.BoxStyle(Rgba(1, 2, 3, 64), Rgba(4, 5, 6, 255), 2.5, 8.0),
                    com.xnotes.core.model.TableLines(dashed = true, dashLength = 12.0, neon = true, neonStrength = 0.3),
                    headerRow = true,
                    bandedRows = true,
                    cellPadding = 9.0,
                ),
            ),
        )
        val red = table(2, 4.0, Rgba(200, 0, 0, 255))
        assertEquals(Rgba(200, 0, 0, 255), red.color)
        assertEquals(Rgba(10, 20, 30, 255), table(2, 4.0, null).color)
        assertNotEquals(red, table(3, 4.0, Rgba(200, 0, 0, 255)))
        assertNotEquals(red, table(2, 6.0, Rgba(200, 0, 0, 255)))
        assertEquals(listOf(red), Settings.fromJson(Settings(pencilcase = listOf(red)).toJson()).pencilcase)
    }

    @Test fun pencilcaseDropsToolsItCannotHold() {
        val json = Settings().toJson().put("pencilcase", org.json.JSONArray().put(JSONObject().put("tool", "text")).put(JSONObject().put("tool", "nope")))
        assertEquals(emptyList<Any>(), Settings.fromJson(json).pencilcase)
    }

    @Test fun pencilConfigPersistsInSettings() {
        val pencil = com.xnotes.core.tools.ToolDefaults.configFor(Tool.PENCIL).copy(
            baseWidth = 5.0, pressureMinFactor = 0.5,
        )
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.PENCIL to pencil)).toJson()).configFor(Tool.PENCIL)
        assertEquals(5.0, back.baseWidth, 1e-9)
        assertEquals(0.5, back.pressureMinFactor, 1e-9)
        assertTrue(Settings().toJson().getJSONObject("tools").has(Tool.PENCIL.id))
    }

    @Test fun thePencilcasePrefsRoundTrip() {
        assertFalse(Preferences().showPencilcase)
        assertEquals("number", Preferences().pencilcaseWidthMark)
        val back = Settings.fromJson(Settings(prefs = Preferences(showPencilcase = true, pencilcaseWidthMark = "dot")).toJson()).prefs
        assertTrue(back.showPencilcase)
        assertEquals("dot", back.pencilcaseWidthMark)
        assertEquals("number", Preferences.fromJson(JSONObject().put("pencilcase_width_mark", "bogus")).pencilcaseWidthMark)
    }

    @Test fun aSettingsFileWithoutStarredZoomsFallsBackToTheDefaults() {
        assertEquals(DEFAULT_FAVORITE_ZOOMS, Settings.fromJson(JSONObject()).favoriteZooms)
    }

    @Test fun starringAZoomAddsItAndStarringItAgainDropsIt() {
        val starred = Settings(favoriteZooms = listOf(2f)).toggleFavoriteZoom(3.25f)
        assertEquals(listOf(2f, 3.25f), starred.favoriteZooms)
        assertEquals(listOf(2f), starred.toggleFavoriteZoom(3.25f).favoriteZooms)
    }

    @Test fun aZoomWithinToleranceOfAStarredOneIsTheSameJump() {
        val starred = Settings(favoriteZooms = listOf(2f)).toggleFavoriteZoom(2f + ZOOM_MATCH_TOLERANCE / 2f)
        assertEquals(emptyList<Float>(), starred.favoriteZooms)
    }

    @Test fun theZoomBarIsOffUntilTurnedOn() {
        assertFalse(Settings.fromJson(JSONObject()).prefs.showZoomBar)
        assertTrue(Settings.fromJson(Settings(prefs = Preferences(showZoomBar = true)).toJson()).prefs.showZoomBar)
    }

    @Test fun savingPastTheCapKeepsTheNewZoom() {
        val full = Settings(favoriteZooms = (1..MAX_FAVORITE_ZOOMS).map { it * 0.25f })
        val saved = full.toggleFavoriteZoom(8f).favoriteZooms
        assertEquals(MAX_FAVORITE_ZOOMS, saved.size)
        assertEquals(8f, saved.last())
    }

    @Test fun theSpeedPensSmoothingAndTopSpeedRoundTrip() {
        val speed = com.xnotes.core.tools.ToolDefaults.configFor(Tool.SPEED).copy(speedSmoothing = 0.6, speedTop = 0.9)
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.SPEED to speed)).toJson()).configFor(Tool.SPEED)
        assertEquals(0.6, back.speedSmoothing, 1e-9)
        assertEquals(0.9, back.speedTop, 1e-9)
    }

    @Test fun stabilizationRoundTripsPerPen() {
        val pen = com.xnotes.core.tools.ToolDefaults.configFor(Tool.PEN).copy(stabilize = true, stabilizeTrail = 7.2, stabilizeCrossover = 30.0)
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.PEN to pen)).toJson())
        assertEquals(true, back.configFor(Tool.PEN).stabilize)
        assertEquals(7.2, back.configFor(Tool.PEN).stabilizeTrail, 1e-9)
        assertEquals(30.0, back.configFor(Tool.PEN).stabilizeCrossover, 1e-9)
        assertEquals(false, back.configFor(Tool.HIGHLIGHTER).stabilize)
    }

    @Test fun theInsertSpaceStyleRoundTrips() {
        val insert = Settings().configFor(Tool.INSERT_SPACE).copy(insertWholeStrokes = true, colorOverride = Rgba(1, 2, 3))
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.INSERT_SPACE to insert)).toJson()).configFor(Tool.INSERT_SPACE)
        assertTrue(back.insertWholeStrokes)
        assertEquals(Rgba(1, 2, 3), back.colorOverride)
        val legacy = Settings(tools = mapOf(Tool.INSERT_SPACE to insert)).toJson()
        legacy.getJSONObject("tools").getJSONObject("insert_space").remove("insert_whole_strokes")
        assertFalse(Settings.fromJson(legacy).configFor(Tool.INSERT_SPACE).insertWholeStrokes)
    }

    @Test fun theOmitStyleRoundTrips() {
        val omit = Settings().configFor(Tool.OMIT).copy(insertWholeStrokes = true, colorOverride = Rgba(4, 5, 6))
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.OMIT to omit)).toJson()).configFor(Tool.OMIT)
        assertTrue(back.insertWholeStrokes)
        assertEquals(Rgba(4, 5, 6), back.colorOverride)
        assertFalse(Settings().configFor(Tool.OMIT).insertWholeStrokes)
    }

    @Test fun theMarkupToolsModeAndIntensityRoundTrip() {
        val markup = com.xnotes.core.tools.ToolConfig(markupMode = com.xnotes.core.tools.MarkupMode.SQUIGGLY, markupIntensity = 0.8)
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.MARKUP to markup)).toJson())
        assertEquals(com.xnotes.core.tools.MarkupMode.SQUIGGLY, back.configFor(Tool.MARKUP).markupMode)
        assertEquals(0.8, back.configFor(Tool.MARKUP).markupIntensity, 1e-9)
        val wild = Settings(tools = mapOf(Tool.MARKUP to markup)).toJson()
        wild.getJSONObject("tools").getJSONObject("markup").put("markup_intensity", 7.0)
        assertEquals(1.0, Settings.fromJson(wild).configFor(Tool.MARKUP).markupIntensity, 1e-9)
    }

    @Test fun theEraserTakesTextMarkupsUnlessSwitchedOff() {
        assertTrue(Settings().configFor(Tool.ERASER).eraseMarkups)
        val off = Settings().configFor(Tool.ERASER).copy(eraseMarkups = false)
        val json = Settings(tools = mapOf(Tool.ERASER to off)).toJson()
        assertFalse(Settings.fromJson(json).configFor(Tool.ERASER).eraseMarkups)
        // Settings saved before the switch existed read as on.
        json.getJSONObject("tools").getJSONObject("eraser").remove("erase_markups")
        assertTrue(Settings.fromJson(json).configFor(Tool.ERASER).eraseMarkups)
    }

    @Test fun theTapeToolsModeAndPatternRoundTrip() {
        val d = Settings().configFor(Tool.TAPE)
        assertEquals("new tape starts on a width stop", 35.0, d.baseWidth, 0.0)
        assertEquals("new tape is striped", com.xnotes.core.model.TapePattern.STRIPES, d.tapePattern)
        val tape = d.copy(tapeMode = com.xnotes.core.model.TapeMode.FREEHAND, tapePattern = com.xnotes.core.model.TapePattern.DOTS, baseWidth = 64.0)
        val json = Settings(tools = mapOf(Tool.TAPE to tape)).toJson()
        val back = Settings.fromJson(json).configFor(Tool.TAPE)
        assertEquals(com.xnotes.core.model.TapeMode.FREEHAND, back.tapeMode)
        assertEquals(com.xnotes.core.model.TapePattern.DOTS, back.tapePattern)
        assertEquals(64.0, back.baseWidth, 0.0)
    }

    @Test fun eraserLassoDynamicSpeedAndErasableKindsRoundTrip() {
        fun k(id: String) = com.xnotes.core.tools.SelectKind.fromId(id)!!
        val cfg = Settings().configFor(Tool.ERASER).copy(
            eraseMode = com.xnotes.core.tools.EraseMode.LASSO,
            dynamicErase = true,
            erasableKinds = setOf(k("ink"), k("shapes")),
        )
        val json = Settings(tools = mapOf(Tool.ERASER to cfg)).toJson()
        val saved = Settings.fromJson(json).configFor(Tool.ERASER)
        assertEquals(com.xnotes.core.tools.EraseMode.LASSO, saved.eraseMode)
        assertTrue(saved.dynamicErase)
        assertEquals(setOf(k("ink"), k("shapes")), saved.erasableKinds)
        assertEquals("lasso", com.xnotes.core.tools.EraseMode.LASSO.id)

        // Sponka's inverted off-list also reads back, and an empty filter falls back to defaults.
        val old = json.getJSONObject("tools").getJSONObject(Tool.ERASER.id)
        old.remove("erasable_kinds")
        old.put("erasable_kinds_off", org.json.JSONArray(listOf("images", "tables")))
        assertEquals(
            com.xnotes.core.tools.SelectKind.ALL - setOf(k("images"), k("tables")),
            Settings.fromJson(json).configFor(Tool.ERASER).erasableKinds,
        )
        old.put("erasable_kinds", org.json.JSONArray())
        assertEquals(
            com.xnotes.core.tools.SelectKind.ERASER_DEFAULT,
            Settings.fromJson(json).configFor(Tool.ERASER).erasableKinds,
        )
    }

    @Test fun snapRotationKeepsTheOld90SwitchAndOnlyKnownSteps() {
        assertTrue(Preferences().snapRotation)
        assertEquals(1, Preferences().snapRotationStep)
        assertEquals(90, Preferences.fromJson(JSONObject().put("snap_rotation_90", true)).snapRotationStep)
        assertTrue(Preferences.fromJson(JSONObject().put("snap_rotation_90", true)).snapRotation)
        assertEquals(1, Preferences.fromJson(JSONObject().put("snap_rotation_90", false)).snapRotationStep)
        assertFalse(Preferences.fromJson(JSONObject().put("snap_rotation_90", false)).snapRotation)
        assertEquals(15, Preferences.fromJson(JSONObject().put("snap_rotation_90", true).put("snap_rotation_step", 15)).snapRotationStep)
        assertEquals(1, Preferences.fromJson(JSONObject().put("snap_rotation_step", 7)).snapRotationStep)
        assertEquals(45, Preferences.fromJson(JSONObject().put("snap_rotation", true).put("snap_rotation_step", 45)).snapRotationStep)
        val back = Preferences.fromJson(Preferences(snapRotation = false, snapRotationStep = 90).toJson())
        assertEquals(false, back.snapRotation)
        assertEquals(90, back.snapRotationStep)
    }

    @Test fun panAxesSensitivityAndGlideRoundTrip() {
        val pan = Settings().configFor(Tool.PAN)
        assertFalse(pan.lockPanX)
        assertFalse(pan.lockPanY)
        assertEquals(5, pan.panSensitivity)
        assertTrue(pan.panGlide)
        val saved = pan.copy(lockPanX = true, lockPanY = true, panSensitivity = 9, panGlide = false)
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.PAN to saved)).toJson()).configFor(Tool.PAN)
        assertTrue(back.lockPanX)
        assertTrue(back.lockPanY)
        assertEquals(9, back.panSensitivity)
        assertFalse(back.panGlide)
        // Out-of-range sensitivity clamps, and old settings without pan keys use defaults.
        val json = Settings(tools = mapOf(Tool.PAN to saved)).toJson()
        json.getJSONObject("tools").getJSONObject(Tool.PAN.id).remove("pan_sensitivity")
        assertEquals(5, Settings.fromJson(json).configFor(Tool.PAN).panSensitivity)
        json.getJSONObject("tools").getJSONObject(Tool.PAN.id).put("pan_sensitivity", 99)
        assertEquals(10, Settings.fromJson(json).configFor(Tool.PAN).panSensitivity)
    }

    @Test fun scribbleToEraseIsOffUnlessSwitchedOn() {
        assertFalse(Settings().configFor(Tool.ERASER).scribbleErase)
        val on = Settings().configFor(Tool.ERASER).copy(scribbleErase = true)
        val json = Settings(tools = mapOf(Tool.ERASER to on)).toJson()
        assertTrue(Settings.fromJson(json).configFor(Tool.ERASER).scribbleErase)
        // Settings saved before the switch existed read as off.
        json.getJSONObject("tools").getJSONObject("eraser").remove("scribble_erase")
        assertFalse(Settings.fromJson(json).configFor(Tool.ERASER).scribbleErase)
    }

    @Test fun everyTapGestureMappingRoundTrips() {
        val prefs = Preferences(
            twoFingerTap = "undo",
            threeFingerTap = "redo",
            stylusDoubleTap = "toggle_eraser",
            stylusButtonTap = "toggle_pan",
            stylusButton2Tap = "undo",
        )
        val back = Settings.fromJson(Settings(prefs = prefs).toJson()).prefs
        assertEquals("undo", back.twoFingerTap)
        assertEquals("redo", back.threeFingerTap)
        assertEquals("toggle_eraser", back.stylusDoubleTap)
        assertEquals("toggle_pan", back.stylusButtonTap)
        assertEquals("undo", back.stylusButton2Tap)
    }

    @Test fun theToolSettingsTapRoundTrips() {
        val prefs = Preferences(stylusButtonTap = "tool_settings")
        assertEquals("tool_settings", Settings.fromJson(Settings(prefs = prefs).toJson()).prefs.stylusButtonTap)
    }

    @Test fun redmiFirstButtonBecomesTheFirstButtonsTap() {
        fun tapOf(prefs: JSONObject) = Settings.fromJson(JSONObject().put("prefs", prefs)).prefs.stylusButtonTap
        assertEquals("toggle_lasso", tapOf(JSONObject().put("stylus_button_1_tap", "toggle_lasso")))
        // A tap already set on the first button keeps it.
        assertEquals("undo", tapOf(JSONObject().put("stylus_button_tap", "undo").put("stylus_button_1_tap", "toggle_lasso")))
        assertFalse(Settings(prefs = Preferences(stylusButtonTap = "undo")).toJson().getJSONObject("prefs").has("stylus_button_1_tap"))
    }

    @Test fun secondSideButtonPansUntilSetOtherwise() {
        assertEquals("pan", Settings.fromJson(JSONObject()).prefs.penButton2Tool)
        val back = Settings.fromJson(Settings(prefs = Preferences(penButton2Tool = "select")).toJson()).prefs
        assertEquals("select", back.penButton2Tool)
        assertEquals("eraser", back.penButtonTool)
    }

    @Test fun frontBufferingIsOnUntilItIsTurnedOff() {
        // Settings written before the switch existed, which is every install that has one.
        assertFalse(Settings.fromJson(JSONObject()).prefs.disableFrontBuffering)
        val back = Settings.fromJson(Settings(prefs = Preferences(disableFrontBuffering = true)).toJson()).prefs
        assertTrue(back.disableFrontBuffering)
    }

    @Test fun invertColorsByDefaultIsOffUntilTurnedOn() {
        // Settings written before the switch existed default it off.
        assertFalse(Settings.fromJson(JSONObject()).prefs.invertColorsByDefault)
        val back = Settings.fromJson(Settings(prefs = Preferences(invertColorsByDefault = true)).toJson()).prefs
        assertTrue(back.invertColorsByDefault)
    }

    @Test fun headingBookmarksAreOnUntilTurnedOff() {
        assertTrue(Settings.fromJson(JSONObject()).prefs.pdfHeadingBookmarks)
        val back = Settings.fromJson(Settings(prefs = Preferences(pdfHeadingBookmarks = false)).toJson()).prefs
        assertFalse(back.pdfHeadingBookmarks)
    }

    @Test fun autoImportSdocxIsOffUntilTurnedOn() {
        assertFalse(Settings.fromJson(JSONObject()).prefs.autoImportSdocx)
        val back = Settings.fromJson(Settings(prefs = Preferences(autoImportSdocx = true)).toJson()).prefs
        assertTrue(back.autoImportSdocx)
        assertFalse(Preferences.fromJson(JSONObject().put("auto_import_sdocx", false)).autoImportSdocx)
    }

    @Test fun customPageSizeRoundTripsAndSizesANewPage() {
        val prefs = Preferences(
            defaultPageSize = PageSize.CUSTOM,
            defaultPageOrientation = Orientation.LANDSCAPE,
            customPageWidthMm = 254.0,
            customPageHeightMm = 127.0,
        )
        val back = Settings.fromJson(Settings(prefs = prefs).toJson()).prefs
        assertEquals(PageSize.CUSTOM, back.defaultPageSize)
        assertEquals(254.0, back.customPageWidthMm, 1e-9)
        assertEquals(127.0, back.customPageHeightMm, 1e-9)
        // Taken as typed: the landscape chip does not swap a custom page's sides.
        val (w, h) = back.newPagePixels(150)
        assertEquals(1500.0, w, 1e-6)
        assertEquals(750.0, h, 1e-6)
    }

    @Test fun aNamedSizeStillFollowsTheOrientation() {
        val prefs = Preferences(defaultPageSize = PageSize.LEGAL, defaultPageOrientation = Orientation.LANDSCAPE)
        val (w, h) = prefs.newPagePixels(150)
        assertEquals(PageSize.mmToPx(355.6, 150), w, 1e-6)
        assertEquals(PageSize.mmToPx(215.9, 150), h, 1e-6)
    }

    @Test fun anExplicitOrientationOverridesTheDefault() {
        val prefs = Preferences(defaultPageSize = PageSize.A4, defaultPageOrientation = Orientation.PORTRAIT)
        val (w, h) = prefs.newPagePixels(150, Orientation.LANDSCAPE)
        assertEquals(PageSize.mmToPx(297.0, 150), w, 1e-6)
        assertEquals(PageSize.mmToPx(210.0, 150), h, 1e-6)
    }

    @Test fun anOutOfRangeCustomSideIsPulledBackIn() {
        val o = JSONObject().put(
            "prefs",
            JSONObject().put("custom_page_width_mm", 9000.0).put("custom_page_height_mm", 0.0),
        )
        val back = Settings.fromJson(o).prefs
        assertEquals(PageSize.CUSTOM_MAX_MM, back.customPageWidthMm, 1e-9)
        assertEquals(PageSize.CUSTOM_MIN_MM, back.customPageHeightMm, 1e-9)
    }

    @Test fun malformedAppearanceFallsBackToDark() {
        val o = JSONObject().put("prefs", JSONObject().put("ui_appearance", "rainbow"))
        assertEquals("dark", Settings.fromJson(o).prefs.uiAppearance)
    }

    @Test fun toolbarColorsPaddedToFifteen() {
        val o = JSONObject().put(
            "toolbar_colors",
            org.json.JSONArray().put(org.json.JSONArray().put(0).put(0).put(0).put(255)),
        )
        val s = Settings.fromJson(o)
        assertEquals(15, s.toolbarColorsDark.size)
        assertEquals(15, s.toolbarColorsLight.size)
    }

    // The single swatch set every version before the light and dark sets wrote.
    private val oldSwatches = listOf(
        Rgba(0, 230, 118), Rgba(236, 236, 236), Rgba(255, 92, 92), Rgba(255, 199, 64), Rgba(88, 196, 255),
        Rgba(199, 134, 255), Rgba(128, 128, 128), Rgba(255, 145, 60), Rgba(255, 105, 180), Rgba(70, 120, 255),
        Rgba(190, 240, 60), Rgba(0, 190, 180), Rgba(160, 110, 70), Rgba(40, 60, 140), Rgba(20, 20, 20),
    )

    private fun oldSettings(colors: List<Rgba>) = JSONObject().put("toolbar_colors", org.json.JSONArray().apply {
        colors.forEach { put(org.json.JSONArray().put(it.r).put(it.g).put(it.b).put(it.a)) }
    })

    @Test fun untouchedSwatchesTakeTheNewLightAndDarkSets() {
        for (saved in listOf(oldSwatches, oldSwatches.take(5))) {
            val s = Settings.fromJson(oldSettings(saved))
            assertEquals(InkPalette.dark, s.toolbarColorsDark)
            assertEquals(InkPalette.light, s.toolbarColorsLight)
        }
    }

    @Test fun editedSwatchesServeBothAppearancesUntilOneIsEdited() {
        val edited = oldSwatches.toMutableList().also { it[3] = Rgba(1, 2, 3) }
        val s = Settings.fromJson(oldSettings(edited))
        assertEquals(edited, s.toolbarColorsDark)
        assertEquals(edited, s.toolbarColorsLight)
        val lightEdited = s.copy(toolbarColorsLight = edited.toMutableList().also { it[0] = Rgba(4, 5, 6) })
        val back = Settings.fromJson(lightEdited.toJson())
        assertEquals(edited, back.toolbarColorsDark)
        assertEquals(Rgba(4, 5, 6), back.toolbarColorsLight[0])
    }

    @Test fun theLegacyPresetsAreTheOldSwatches() {
        assertEquals(oldSwatches, InkPalette.legacyPresets)
        assertEquals(InkPalette.dark.size, InkPalette.light.size)
    }

    @Test fun toolbarColorCountDefaultsToSeven() {
        assertEquals(7, Settings.fromJson(JSONObject()).toolbarColorCount)
    }

    @Test fun defaultInkPickerUsesTheRequestedSevenColors() {
        val expected = listOf(
            Rgba(234, 234, 234, 255), Rgba(21, 72, 144, 255), Rgba(180, 30, 34, 255),
            Rgba(24, 106, 59, 255), Rgba(180, 83, 9, 255), Rgba(149, 149, 149, 255),
            Rgba(255, 235, 0, 255),
        )
        assertEquals(expected, InkPalette.dark.take(7))
        assertEquals(expected, InkPalette.light.take(7))
        assertEquals(expected.first(), InkPalette.DEFAULT)
    }

    @Test fun toolbarColorCountRoundTripsAndClamps() {
        assertEquals(15, Settings.fromJson(Settings(toolbarColorCount = 15).toJson()).toolbarColorCount)
        assertEquals(1, Settings.fromJson(Settings(toolbarColorCount = 0).toJson()).toolbarColorCount)
        assertEquals(15, Settings.fromJson(Settings(toolbarColorCount = 99).toJson()).toolbarColorCount)
    }

    @Test fun toolbarWidthsDefaultAndRoundTrip() {
        val defaults = Settings.fromJson(JSONObject())
        assertEquals(Settings.DEFAULT_TOOLBAR_WIDTHS, defaults.toolbarWidths)
        assertEquals(1, defaults.activeWidth)
        assertFalse(defaults.followThickness)
        assertEquals(com.xnotes.core.tools.Tool.THICKNESS_TOOLS.toSet(), defaults.followThicknessTools)

        val original = Settings(
            toolbarWidths = listOf(1.0, 3.5, 9.0),
            activeWidth = 2,
            followThickness = true,
            followThicknessTools = setOf(com.xnotes.core.tools.Tool.PEN, com.xnotes.core.tools.Tool.SHAPE),
        )
        val back = Settings.fromJson(original.toJson())
        assertEquals(listOf(1.0, 3.5, 9.0), back.toolbarWidths)
        assertEquals(2, back.activeWidth)
        assertTrue(back.followThickness)
        assertEquals(setOf(com.xnotes.core.tools.Tool.PEN, com.xnotes.core.tools.Tool.SHAPE), back.followThicknessTools)
    }

    @Test fun toolbarActiveWidthClampsToPresets() {
        assertEquals(1, Settings.fromJson(Settings(toolbarWidths = listOf(2.0, 4.0), activeWidth = 9).toJson()).activeWidth)
        assertEquals(0, Settings.fromJson(Settings(toolbarWidths = listOf(2.0), activeWidth = -3).toJson()).activeWidth)
    }

    @Test fun rememberColorDedupesAndCaps() {
        var s = Settings()
        repeat(30) { s = s.rememberColor(Rgba(it, it, it)) }
        assertEquals(24, s.recentColors.size)
        s = s.rememberColor(Rgba(5, 5, 5))
        assertEquals(Rgba(5, 5, 5, 255), s.recentColors.first())
        assertEquals(24, s.recentColors.size)
    }

    @Test fun swatchesStartAtTheirDefaultsAndWriteNothing() {
        val s = Settings.fromJson(JSONObject())
        SwatchRole.entries.forEach { assertEquals(it.defaults, s.swatchesFor(it)) }
        assertEquals(false, s.toJson().has("swatches"))
    }

    @Test fun aRecolouredSwatchRoundTripsAndLeavesOtherRolesAlone() {
        val s = Settings().withSwatch(SwatchRole.LINES, 2, Rgba(1, 2, 3))
        val back = Settings.fromJson(s.toJson())
        assertEquals(Rgba(1, 2, 3), back.swatchesFor(SwatchRole.LINES)[2])
        assertEquals(SwatchRole.LINES.defaults[0], back.swatchesFor(SwatchRole.LINES)[0])
        assertEquals(SwatchRole.PAPER.defaults, back.swatchesFor(SwatchRole.PAPER))
    }

    @Test fun aShortSavedSwatchListIsPaddedFromTheDefaults() {
        val o = JSONObject().put(
            "swatches",
            JSONObject().put("accent", org.json.JSONArray().put(org.json.JSONArray().put(9).put(9).put(9).put(255))),
        )
        val accent = Settings.fromJson(o).swatchesFor(SwatchRole.ACCENT)
        assertEquals(SwatchRole.COUNT, accent.size)
        assertEquals(Rgba(9, 9, 9), accent[0])
        assertEquals(SwatchRole.ACCENT.defaults[4], accent[4])
    }

    @Test fun recolouringAMissingSwatchChangesNothing() {
        val s = Settings()
        assertEquals(s, s.withSwatch(SwatchRole.PAPER, SwatchRole.COUNT, Rgba(1, 1, 1)))
    }

    @Test fun pageColorNullByDefault() {
        assertNull(Settings.fromJson(JSONObject()).prefs.pageColor)
    }

    @Test fun newNoteStyleEmptyByDefaultAndUnwritten() {
        val s = Settings.fromJson(JSONObject())
        assertTrue(s.newNoteStyle.isEmpty)
        assertFalse(s.toJson().has("new_note_style"))
    }

    @Test fun newNoteStyleRoundTrips() {
        val style = com.xnotes.core.model.PageStyle(
            pageColor = Rgba(255, 250, 230),
            template = "0123456789abcdef",
            patternColor = Rgba(100, 120, 140, 80),
            spacing = 48.0,
            accentColor = Rgba(200, 10, 10, 150),
            params = mapOf("rows" to 7.0),
            colors = mapOf("frame" to Rgba(1, 2, 3)),
        )
        val back = Settings.fromJson(Settings(newNoteStyle = style).toJson())
        assertEquals(style, back.newNoteStyle)
    }

    @Test fun newNoteStylePartialFieldsStayNull() {
        val style = com.xnotes.core.model.PageStyle(template = com.xnotes.core.model.PagePattern.LINES.id)
        val back = Settings.fromJson(Settings(newNoteStyle = style).toJson())
        assertEquals(style, back.newNoteStyle)
        assertNull(back.newNoteStyle.pageColor)
        assertNull(back.newNoteStyle.spacing)
    }

    @Test fun newCanvasBackgroundNullByDefaultAndUnwritten() {
        val s = Settings.fromJson(JSONObject())
        assertNull(s.newCanvasBackground)
        assertFalse(s.toJson().has("new_canvas_background"))
    }

    @Test fun newCanvasBackgroundRoundTrips() {
        val bg = com.xnotes.core.infinite.CanvasBackground(
            pattern = com.xnotes.core.model.PagePattern.DOTS,
            patternColor = Rgba(40, 60, 90, 120),
            spacing = 52.0,
            paperColor = Rgba(250, 244, 226),
        )
        val back = Settings.fromJson(Settings(newCanvasBackground = bg).toJson())
        assertEquals(bg, back.newCanvasBackground)
    }

    @Test fun newCanvasBackgroundKeepsThemePaperWhenUnset() {
        val bg = com.xnotes.core.infinite.CanvasBackground(pattern = com.xnotes.core.model.PagePattern.NONE)
        val back = Settings.fromJson(Settings(newCanvasBackground = bg).toJson())
        assertEquals(bg, back.newCanvasBackground)
        assertNull(back.newCanvasBackground?.paperColor)
    }

    @Test fun newCanvasBackgroundInvertFlagsRoundTrip() {
        val bg = com.xnotes.core.infinite.CanvasBackground(
            pattern = com.xnotes.core.model.PagePattern.GRID,
            invertColors = true,
            invertImages = true,
        )
        val back = Settings.fromJson(Settings(newCanvasBackground = bg).toJson())
        assertEquals(bg, back.newCanvasBackground)
        assertTrue(back.newCanvasBackground!!.invertColors)
        assertTrue(back.newCanvasBackground!!.invertImages)
        val plain = Settings.fromJson(Settings(newCanvasBackground = com.xnotes.core.infinite.CanvasBackground()).toJson())
        assertFalse(plain.newCanvasBackground!!.invertColors)
        assertFalse(plain.newCanvasBackground!!.invertImages)
        assertFalse(plain.toJson().optJSONObject("new_canvas_background")!!.has("invert_colors"))
    }

    @Test fun fingerDrawAutoCheckedDefaultsFalse() {
        assertFalse(Settings.fromJson(JSONObject()).fingerDrawAutoChecked)
    }

    @Test fun pdfNotificationsAskedDefaultsFalseAndRoundTrips() {
        assertFalse(Settings.fromJson(JSONObject()).pdfNotificationsAsked)
        assertTrue(Settings.fromJson(Settings(pdfNotificationsAsked = true).toJson()).pdfNotificationsAsked)
    }

    @Test fun onboardingDoneDefaultsFalseAndExistingRootsCountAsDone() {
        assertFalse(Settings.fromJson(JSONObject()).onboardingDone)
        assertTrue(Settings.fromJson(JSONObject().put("browse_root", "content://tree/notes")).onboardingDone)
        assertFalse(
            Settings.fromJson(JSONObject().put("browse_root", "content://tree/notes").put("onboarding_done", false)).onboardingDone,
        )
        assertTrue(Settings.fromJson(Settings(onboardingDone = true).toJson()).onboardingDone)
    }

    @Test fun fingerDrawAutoCheckedRoundTrips() {
        val back = Settings.fromJson(Settings(fingerDrawAutoChecked = true).toJson())
        assertTrue(back.fingerDrawAutoChecked)
    }

    @Test fun toolbarLayoutDefaultsWhenAbsent() {
        assertEquals(ToolbarLayout.DEFAULT, Settings.fromJson(JSONObject()).toolbarLayout)
    }

    @Test fun toolbarLayoutRoundTrips() {
        val custom = ToolbarLayout.DEFAULT.toggleVisible(2, 0).addSection()
        val back = Settings.fromJson(Settings(toolbarLayout = custom).toJson())
        assertEquals(custom, back.toolbarLayout)
    }

    @Test fun tapGesturesDefaultToNone() {
        val p = Preferences.fromJson(JSONObject())
        assertEquals("none", p.twoFingerTap)
        assertEquals("none", p.threeFingerTap)
    }

    @Test fun tapGesturesRoundTrip() {
        val back = Preferences.fromJson(
            Preferences(twoFingerTap = "undo", threeFingerTap = "toggle_eraser").toJson(),
        )
        assertEquals("undo", back.twoFingerTap)
        assertEquals("toggle_eraser", back.threeFingerTap)
    }

    @Test fun tapGestureMalformedFallsBackToNone() {
        val o = JSONObject().put("two_finger_tap", "explode")
        assertEquals("none", Preferences.fromJson(o).twoFingerTap)
    }

    @Test fun fourFingerTapShowsTheDebugMenuByDefault() {
        assertEquals("debug", Preferences.fromJson(JSONObject()).fourFingerTap)
        assertEquals("debug", Preferences.fromJson(JSONObject().put("four_finger_tap", "explode")).fourFingerTap)
        assertEquals("none", Preferences.fromJson(Preferences(fourFingerTap = "none").toJson()).fourFingerTap)
    }

    @Test fun hideTabsAndDebugAreTapActions() {
        val back = Preferences.fromJson(Preferences(twoFingerTap = "hide_tabs", threeFingerTap = "debug", fourFingerTap = "hide_tabs").toJson())
        assertEquals("hide_tabs", back.twoFingerTap)
        assertEquals("debug", back.threeFingerTap)
        assertEquals("hide_tabs", back.fourFingerTap)
    }

    @Test fun openInTabsIsOffUntilTurnedOn() {
        assertFalse(Preferences.fromJson(JSONObject()).openInTabs)
        assertFalse(Preferences().toJson().has("open_in_tabs"))
        assertTrue(Preferences.fromJson(Preferences(openInTabs = true).toJson()).openInTabs)
    }

    @Test fun startFullscreenNullByDefaultAndUnwritten() {
        assertNull(Preferences.fromJson(JSONObject()).startFullscreen)
        assertFalse(Preferences().toJson().has("start_fullscreen"))
    }

    @Test fun classicPaletteKeysAreDroppedOnLoad() {
        val o = JSONObject().put("accent_color", "#ff8a1e").put("oled_palette_style", "classic").put("dark_palette_style", "classic")
        val json = Preferences.fromJson(o).toJson()
        for (key in listOf("accent_color", "system_palette_style", "dark_palette_style", "light_palette_style", "oled_palette_style")) {
            assertFalse(key, json.has(key))
        }
    }

    @Test fun materialDefaultsUseTheRequestedDarkDualToneTheme() {
        val defaults = Preferences.fromJson(JSONObject())
        assertEquals("dark", defaults.uiAppearance)
        assertEquals(MaterialColourMode.CUSTOM, defaults.materialMode)
        assertEquals(Rgba(0, 141, 183), defaults.materialAccent)
        assertEquals(Rgba(87, 113, 142), defaults.materialSurface)
        assertEquals(MaterialStyle.VIBRANT, defaults.materialStyle)
        assertEquals(CornerStyle.SOFT, defaults.cornerStyle)
        val json = defaults.toJson()
        assertEquals("dual", json.getString("material_mode"))
        assertEquals("#008db7", json.getString("material_dual_seed"))
        assertEquals("#57718e", json.getString("material_surface_seed"))
        assertFalse(json.has("material_style"))
        assertFalse(json.has("corner_style"))
    }

    @Test fun legacySingleToneLoadsAsAnAccentWithoutSurface() {
        val loaded = Preferences.fromJson(JSONObject().put("material_seed", "#2196f3"))
        assertEquals(MaterialColourMode.CUSTOM, loaded.materialMode)
        assertEquals(Rgba(33, 150, 243), loaded.materialAccent)
        assertNull(loaded.materialSurface)
        assertEquals(loaded, Preferences.fromJson(loaded.toJson()))
    }

    @Test fun legacyDualToneLoadsBothColours() {
        val loaded = Preferences.fromJson(JSONObject()
            .put("material_dual_tone", true).put("material_seed", "#800000")
            .put("material_surface_seed", "#000080"))
        assertEquals(MaterialColourMode.CUSTOM, loaded.materialMode)
        assertEquals(Rgba(128, 0, 0), loaded.materialAccent)
        assertEquals(Rgba(0, 0, 128), loaded.materialSurface)
        assertEquals(loaded, Preferences.fromJson(loaded.toJson()))
    }

    @Test fun legacyDualToneRetainsOldFallbackColours() {
        val json = JSONObject().put("material_dual_tone", true)
        val loaded = Preferences.fromJson(json)
        assertEquals(Preferences.LEGACY_ACCENT, loaded.materialAccent)
        assertEquals(Rgba(33, 150, 243), loaded.materialSurface)
        val classicAccent = Preferences.fromJson(json.put("accent_color", "#123456"))
        assertEquals(Rgba(18, 52, 86), classicAccent.materialAccent)
        assertEquals(classicAccent, Preferences.fromJson(classicAccent.toJson()))
    }

    @Test fun separateToneSeedsMergeOnTheActiveModesColours() {
        // Dual tone active, with an older single-tone accent saved beside it.
        val dual = Preferences.fromJson(JSONObject().put("material_mode", "dual").put("material_single_seed", "#009688")
            .put("material_seed", "#ff6b9a").put("material_dual_tone", true).put("material_surface_seed", "#7a5cff"))
        assertEquals(MaterialColourMode.CUSTOM, dual.materialMode)
        assertEquals(Rgba(255, 107, 154), dual.materialAccent)
        assertEquals(Rgba(122, 92, 255), dual.materialSurface)
        val single = Preferences.fromJson(JSONObject().put("material_mode", "single").put("material_single_seed", "#009688")
            .put("material_dual_seed", "#800000").put("material_surface_seed", "#000080"))
        assertEquals(Rgba(0, 150, 136), single.materialAccent)
        assertNull(single.materialSurface)
        assertEquals(Rgba(244, 67, 54), Preferences.fromJson(JSONObject().put("material_mode", "single")).materialAccent)
    }

    @Test fun olderVersionsStillReadTheColours() {
        val single = Preferences(materialAccent = Rgba(4, 5, 6), materialSurface = null).toJson()
        assertEquals("single", single.getString("material_mode"))
        assertEquals("#040506", single.getString("material_single_seed"))
        val dual = Preferences(materialAccent = Rgba(4, 5, 6), materialSurface = Rgba(7, 8, 9)).toJson()
        assertEquals("dual", dual.getString("material_mode"))
        assertEquals("#040506", dual.getString("material_dual_seed"))
        assertEquals("#070809", dual.getString("material_surface_seed"))
        assertTrue(dual.getBoolean("material_dual_tone"))
    }

    @Test fun untouchedMorningMovesToCurrentDefault() {
        // What a two-tone install that never changed its colours saved while Morning was the default.
        val loaded = Preferences.fromJson(JSONObject().put("material_mode", "dual")
            .put("material_seed", "#9a7c42").put("material_dual_tone", true).put("material_surface_seed", "#3d75e6"))
        assertEquals(MaterialColourMode.CUSTOM, loaded.materialMode)
        assertEquals(Preferences.DEFAULT_MATERIAL_ACCENT, loaded.materialAccent)
        assertEquals(Preferences.DEFAULT_MATERIAL_SURFACE, loaded.materialSurface)
        assertEquals(loaded, Preferences.fromJson(loaded.toJson()))
    }

    @Test fun morningChosenSinceCurrentDefaultStays() {
        val morning = Preferences(materialMode = MaterialColourMode.CUSTOM,
            materialAccent = Rgba(154, 124, 66), materialSurface = Rgba(61, 117, 230))
        assertEquals(morning, Preferences.fromJson(morning.toJson()))
        val ownSurface = Preferences.fromJson(JSONObject().put("material_mode", "dual")
            .put("material_seed", "#9a7c42").put("material_dual_tone", true).put("material_surface_seed", "#000080"))
        assertEquals(Rgba(154, 124, 66), ownSurface.materialAccent)
        assertEquals(Rgba(0, 0, 128), ownSurface.materialSurface)
    }

    @Test fun customMaterialOptionsDefaultForgivingly() {
        for (value in listOf<Any>(JSONObject.NULL, "unknown", "medium", "high", 123, JSONObject())) {
            val p = Preferences.fromJson(JSONObject().put("material_style", value).put("material_contrast", value))
            assertEquals(MaterialStyle.VIBRANT, p.materialStyle)
            assertFalse(p.toJson().has("material_contrast"))
        }
        val defaults = Preferences.fromJson(JSONObject())
        assertEquals(MaterialStyle.VIBRANT, defaults.materialStyle)
        assertFalse(defaults.toJson().has("material_style"))
        assertFalse(defaults.toJson().has("material_contrast"))
    }

    @Test fun materialOptionsDefaultForgivingly() {
        for (value in listOf<Any>(JSONObject.NULL, "unknown", 123, JSONObject())) {
            val loaded = Preferences.fromJson(JSONObject()
                .put("material_mode", value).put("material_dual_tone", value)
                .put("material_seed", value).put("material_single_seed", value)
                .put("material_dual_seed", value).put("material_surface_seed", value))
            assertEquals(MaterialColourMode.CUSTOM, loaded.materialMode)
            assertEquals(Preferences.DEFAULT_MATERIAL_ACCENT, loaded.materialAccent)
            assertEquals(Preferences.DEFAULT_MATERIAL_SURFACE, loaded.materialSurface)
        }
    }

    @Test fun customColoursSurviveSystemColoursAndRestarts() {
        fun reload(p: Preferences) = Preferences.fromJson(p.toJson())
        for (surface in listOf(null, Rgba(10, 11, 12))) {
            val custom = reload(Preferences(materialAccent = Rgba(7, 8, 9), materialSurface = surface))
            val system = reload(custom.copy(materialMode = MaterialColourMode.SYSTEM))
            assertFalse(system.toJson().has("material_seed"))
            assertFalse(system.toJson().has("material_dual_tone"))
            assertEquals(custom, reload(system.copy(materialMode = MaterialColourMode.CUSTOM)))
        }
    }

    @Test fun materialColoursAndStylesSurviveAllModesAndAppearanceSwitches() {
        for (style in MaterialStyle.entries) for (mode in MaterialColourMode.entries) for (surface in listOf(null, Rgba(0, 0, 128))) {
            val p = Preferences(materialMode = mode, materialAccent = Rgba(128, 0, 0), materialSurface = surface, materialStyle = style)
            assertEquals(p, Preferences.fromJson(p.toJson()))
            for (appearance in listOf("light", "dark", "oled", "system")) {
                val changed = p.copy(uiAppearance = appearance)
                assertEquals(changed, Preferences.fromJson(changed.toJson()))
            }
        }
    }

    @Test fun materialContrastRoundTripsAndRejectsOutOfRange() {
        for (level in listOf(-1.0, -0.3, 0.5, 1.0)) {
            val p = Preferences(materialContrast = level)
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
        assertEquals(0.0, Preferences.fromJson(JSONObject().put("material_contrast", 1.5)).materialContrast, 0.0)
    }

    @Test fun cornerStyleRoundTripsAndDefaultsToSoft() {
        for (style in CornerStyle.entries) {
            val p = Preferences(cornerStyle = style)
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
        assertEquals(CornerStyle.SOFT, Preferences.fromJson(JSONObject().put("corner_style", "blobby")).cornerStyle)
    }

    @Test fun toolbarLookRoundTripsAndDefaults() {
        for (size in ToolbarSize.entries) for (position in ToolbarPosition.entries) for (floating in listOf(false, true)) {
            val p = Preferences(toolbarLook = ToolbarLook(position, size, floating))
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
        val junk = JSONObject().put("toolbar_size", "huge").put("toolbar_position", "middle")
        assertEquals(ToolbarLook(), Preferences.fromJson(junk).toolbarLook)
        assertFalse(Preferences().toJson().has("toolbar_size"))
        assertFalse(Preferences().toJson().has("toolbar_position"))
        assertFalse(Preferences().toJson().has("toolbar_floating"))
    }

    @Test fun liquidGlassIsOffByDefaultAndRoundTrips() {
        assertFalse(Preferences().liquidGlass)
        assertEquals(Preferences.GLASS_DEFAULT, Preferences().glassIntensity)
        assertFalse(Preferences().toJson().has("liquid_glass"))
        assertFalse(Preferences().toJson().has("glass_intensity"))
        for (intensity in listOf(0, 37, 50, 100)) {
            val p = Preferences(liquidGlass = true, glassIntensity = intensity)
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
        assertEquals(100, Preferences.fromJson(JSONObject().put("glass_intensity", 250)).glassIntensity)
    }

    @Test fun defaultPresetsRoundTripInEveryMode() {
        for (mode in MaterialColourMode.entries) {
            val p = Preferences(materialMode = mode)
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
    }

    @Test fun startFullscreenRoundTrips() {
        assertEquals(false, Preferences.fromJson(Preferences(startFullscreen = false).toJson()).startFullscreen)
        assertEquals(true, Preferences.fromJson(Preferences(startFullscreen = true).toJson()).startFullscreen)
    }

    @Test fun markdownInputDefaultsOnAndRoundTrips() {
        assertTrue(Preferences().markdownInput)
        assertTrue(Settings.fromJson(JSONObject()).prefs.markdownInput)
        val off = Settings(prefs = Preferences(markdownInput = false))
        assertFalse(Settings.fromJson(off.toJson()).prefs.markdownInput)
    }

    @Test fun slashCommandsDefaultsOnAndRoundTrips() {
        assertTrue(Preferences().slashCommands)
        assertTrue(Settings.fromJson(JSONObject()).prefs.slashCommands)
        val off = Settings(prefs = Preferences(slashCommands = false))
        assertFalse(Settings.fromJson(off.toJson()).prefs.slashCommands)
    }

    @Test fun theTwoTypingPreferencesAreIndependent() {
        val s = Settings(prefs = Preferences(markdownInput = false, slashCommands = true))
        val back = Settings.fromJson(s.toJson()).prefs
        assertFalse(back.markdownInput)
        assertTrue(back.slashCommands)
    }

    @Test fun mathInputDefaultsOnAndRoundTrips() {
        assertTrue(Preferences().mathInput)
        assertTrue(Settings.fromJson(JSONObject()).prefs.mathInput)
        val off = Settings(prefs = Preferences(mathInput = false))
        assertFalse(Settings.fromJson(off.toJson()).prefs.mathInput)
    }

    @Test fun translateCalloutsDefaultsOnAndRoundTrips() {
        assertTrue(Preferences().translateCallouts)
        assertTrue(Settings.fromJson(JSONObject()).prefs.translateCallouts)
        val off = Settings(prefs = Preferences(translateCallouts = false))
        assertFalse(Settings.fromJson(off.toJson()).prefs.translateCallouts)
    }

    @Test fun mathAndCalloutPreferencesAreIndependent() {
        val s = Settings(prefs = Preferences(mathInput = false, translateCallouts = false, markdownInput = true))
        val back = Settings.fromJson(s.toJson()).prefs
        assertFalse(back.mathInput)
        assertFalse(back.translateCallouts)
        assertTrue(back.markdownInput)
    }

    @Test fun theTextBoxDefaultsRoundTrip() {
        val box = com.xnotes.core.model.BoxDefaults(
            face = com.xnotes.core.pal.FontFace.SERIF,
            sizePt = 18.0,
            color = com.xnotes.core.model.Rgba(10, 20, 30, 255),
            box = com.xnotes.core.model.BoxStyle(
                fill = com.xnotes.core.model.Rgba(255, 241, 150, 255),
                border = com.xnotes.core.model.Rgba(0, 0, 0, 255),
                borderWidth = 2.5,
                corner = 8.0,
            ),
        )
        val back = Settings.fromJson(Settings(textBox = box).toJson())
        assertEquals(box, back.textBox)
        // Unset, it stays the factory's and is not written.
        assertNull(Settings.fromJson(Settings().toJson()).textBox)
        assertFalse(Settings().toJson().has("text_box"))
    }

    @Test fun textBoxDefaultsClampOutOfRangeFrameValues() {
        val json = JSONObject().put("text_box", JSONObject()
            .put("face", "sans").put("size_pt", 14.0).put("border_width", 99.0).put("corner", -4.0))
        val back = Settings.fromJson(json).textBox!!
        assertEquals(com.xnotes.core.model.BoxStyle.MAX_BORDER, back.box.borderWidth, 1e-9)
        assertEquals(0.0, back.box.corner, 1e-9)
    }


    @Test fun theShapeToolsChipFillAndHeadsRoundTrip() {
        val shape = com.xnotes.core.tools.ShapeConfig(
            preset = "arrow", fill = true, fillColor = com.xnotes.core.model.Rgba(1, 2, 3),
            headStart = com.xnotes.core.shapes.Head.FILLED_DIAMOND, headEnd = com.xnotes.core.shapes.Head.OPEN, n = 6, shapePage = 0,
        )
        val back = Settings.fromJson(Settings(shapeConfig = shape).toJson()).shapeConfig
        assertEquals(shape, back)
    }

    @Test fun thePerfectSwitchRoundTripsAndStartsOff() {
        val on = com.xnotes.core.tools.ShapeConfig(perfect = true)
        assertTrue(Settings.fromJson(Settings(shapeConfig = on).toJson()).shapeConfig.perfect)
        val older = JSONObject().put("tools", JSONObject().put("shape", JSONObject().put("shape", "rectangle")))
        assertFalse(Settings.fromJson(older).shapeConfig.perfect)
    }

    @Test fun anOldShapeSettingPicksItsChip() {
        val legacy = JSONObject().put("tools", JSONObject().put("shape", JSONObject().put("shape", "arrow").put("fill", true)))
        val c = Settings.fromJson(legacy).shapeConfig
        assertEquals("arrow", c.preset)
        assertEquals(com.xnotes.core.shapes.Head.OPEN, c.headEnd)
        assertTrue(c.fill)
    }

    @Test fun aChosenConnectorAndItsPageRoundTrip() {
        val shape = com.xnotes.core.tools.ShapeConfig().choose(com.xnotes.core.shapes.ConnectorPresets.byKey("uml_aggregation_elbow")!!)
            .copy(connectorPage = 1)
        val back = Settings.fromJson(Settings(shapeConfig = shape).toJson()).shapeConfig
        assertEquals(shape, back)
        assertEquals("uml_aggregation_elbow", back.connector!!.key)
    }
}

