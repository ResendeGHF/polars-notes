package com.xnotes.platform

import android.content.SharedPreferences
import com.xnotes.core.model.PaintPalette
import com.xnotes.core.model.PaintPaletteCodec

/** Persists custom paint palettes and the active palette id in the paint preferences. */
object PaintPaletteStore {
    const val PREF_CUSTOM = "palettes_custom"
    const val PREF_ACTIVE = "palette_active"

    fun loadCustom(prefs: SharedPreferences): List<PaintPalette> =
        PaintPaletteCodec.decode(prefs.getString(PREF_CUSTOM, null))

    fun saveCustom(prefs: SharedPreferences, palettes: List<PaintPalette>) {
        prefs.edit().putString(PREF_CUSTOM, PaintPaletteCodec.encode(palettes)).apply()
    }

    fun loadActiveId(prefs: SharedPreferences): String? = prefs.getString(PREF_ACTIVE, null)

    fun saveActiveId(prefs: SharedPreferences, id: String) {
        prefs.edit().putString(PREF_ACTIVE, id).apply()
    }
}
