package com.xnotes.settings

import com.xnotes.core.tools.SelectionAction
import com.xnotes.core.tools.SelectionBarLayout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SelectionBarPreferencesTest {
    @Test fun defaultLayoutIsOmittedAndCustomLayoutRoundTrips() {
        assertEquals(SelectionBarLayout.DEFAULT, Preferences.fromJson(Preferences().toJson()).selectionBarLayout)
        assertFalse(Preferences().toJson().has("selection_bar_layout"))

        val custom = SelectionBarLayout.DEFAULT
            .moveItem(SelectionBarLayout.MORE, 0, SelectionBarLayout.BAR, 0)
            .toggleVisible(SelectionBarLayout.BAR, 0)
        val restored = Preferences.fromJson(Preferences(selectionBarLayout = custom).toJson()).selectionBarLayout
        assertEquals(custom, restored)
        assertEquals(SelectionAction.AUDIO_RENAME, restored.bar.first().action)
        assertFalse(restored.bar.first().visible)
    }

    @Test fun malformedSavedLayoutFallsBackToTheDefault() {
        val bad = JSONObject().put("selection_bar_layout", "not-an-array")
        assertEquals(SelectionBarLayout.DEFAULT, Preferences.fromJson(bad).selectionBarLayout)
        val oneRow = JSONObject().put("selection_bar_layout", org.json.JSONArray().put(org.json.JSONArray()))
        assertEquals(SelectionBarLayout.DEFAULT, Preferences.fromJson(oneRow).selectionBarLayout)
    }
}
