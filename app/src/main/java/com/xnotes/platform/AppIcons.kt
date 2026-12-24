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

/** A shipped built-in launcher icon: its manifest activity alias, adaptive icon and picker label. */
enum class AppIcon(val alias: String, @param:DrawableRes val icon: Int, @param:StringRes val label: Int) {
    CLASSIC("com.xnotes.IconClassic", R.mipmap.ic_launcher_classic, R.string.icon_classic),
    BLUE("com.xnotes.IconBlue", R.mipmap.ic_launcher_blue, R.string.icon_blue),
    GREEN("com.xnotes.IconGreen", R.mipmap.ic_launcher_green, R.string.icon_green),
    INVERSE("com.xnotes.IconInverse", R.mipmap.ic_launcher_inverse, R.string.icon_inverse),
    ORANGE("com.xnotes.IconOrange", R.mipmap.ic_launcher_orange, R.string.icon_orange),
    PINK("com.xnotes.IconPink", R.mipmap.ic_launcher_pink, R.string.icon_pink),
    PURPLE("com.xnotes.IconPurple", R.mipmap.ic_launcher_purple, R.string.icon_purple),
    RED("com.xnotes.IconRed", R.mipmap.ic_launcher_red, R.string.icon_red),
    SOLID("com.xnotes.IconSolid", R.mipmap.ic_launcher_solid, R.string.icon_solid),
    YELLOW("com.xnotes.IconYellow", R.mipmap.ic_launcher_yellow, R.string.icon_yellow),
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
