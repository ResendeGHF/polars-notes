package com.xnotes.platform

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.graphics.drawable.toBitmap
import com.xnotes.R
import java.util.concurrent.Executors

/** The shipped launcher icon: the current Classic polygon bear, and the only built-in option for now. */
enum class AppIcon(val alias: String, @param:DrawableRes val icon: Int, @param:StringRes val label: Int) {
    CLASSIC("com.xnotes.IconClassic", R.mipmap.ic_launcher_classic, R.string.icon_classic),
}

/** Which launcher icon shows. Exactly one alias is enabled; the system keeps that across updates. */
object AppIcons {
    // One at a time, so quick taps cannot interleave and leave every alias off.
    private val worker = Executors.newSingleThreadExecutor()

    private const val MAIN_ACTIVITY_ALIAS = "com.xnotes.MainActivity"

    // Removed built-in aliases stay in the manifest as migration shims so an existing launcher
    // entry never vanishes; every one of them now draws the one Classic bear.
    private val retired = listOf(
        MAIN_ACTIVITY_ALIAS,
        "com.xnotes.IconCreamRose",
        "com.xnotes.IconInkTile",
        "com.xnotes.IconGraphite",
        "com.xnotes.IconSumi",
        "com.xnotes.IconPow",
        "com.xnotes.IconMarbling",
        "com.xnotes.IconLime",
        "com.xnotes.IconAqua",
        "com.xnotes.IconCreamTile",
    ).associateWith { AppIcon.CLASSIC }

    fun current(context: Context): AppIcon =
        AppIcon.entries.firstOrNull { isOn(context, it.alias) }
            ?: retired.entries.firstOrNull { isOn(context, it.key) }?.value
            ?: AppIcon.CLASSIC

    /** Show built-in [icon] on the launcher. */
    fun apply(context: Context, icon: AppIcon) {
        enqueueAlias(context, icon)
    }

    /** [sizePx] square bitmap of built-in [icon], for the Recents task icon. */
    fun bitmap(context: Context, icon: AppIcon, sizePx: Int): Bitmap? =
        runCatching { context.getDrawable(icon.icon)?.toBitmap(sizePx, sizePx) }.getOrNull()

    private fun enqueueAlias(context: Context, icon: AppIcon) {
        val app = context.applicationContext
        worker.execute {
            set(app, icon.alias, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            (AppIcon.entries.map { it.alias } + retired.keys).filter { it != icon.alias && isOn(app, it) }
                .forEach { set(app, it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
        }
    }

    private fun isOn(context: Context, alias: String): Boolean =
        when (runCatching { context.packageManager.getComponentEnabledSetting(ComponentName(context, alias)) }.getOrNull()) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            // MainActivity is the manifest's default launcher entry; aliases default to off.
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == MAIN_ACTIVITY_ALIAS
            else -> false
        }

    private fun set(context: Context, alias: String, state: Int) {
        runCatching { context.packageManager.setComponentEnabledSetting(ComponentName(context, alias), state, PackageManager.DONT_KILL_APP) }
    }
}
