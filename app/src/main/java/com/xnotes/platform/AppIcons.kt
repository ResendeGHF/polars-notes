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

/** A launcher icon xnotes ships, in the order the picker shows them: its activity alias and its adaptive icon. */
enum class AppIcon(val alias: String, @param:DrawableRes val icon: Int, @param:StringRes val label: Int) {
    BUBBLEGUM("com.xnotes.MainActivity", R.mipmap.ic_launcher, R.string.icon_bubblegum),
    CREAM_ROSE("com.xnotes.IconCreamRose", R.mipmap.ic_launcher_cream_rose, R.string.icon_cream_rose),
    INK_TILE("com.xnotes.IconInkTile", R.mipmap.ic_launcher_ink_tile, R.string.icon_ink_tile),
    GRAPHITE("com.xnotes.IconGraphite", R.mipmap.ic_launcher_graphite, R.string.icon_graphite),
    SUMI("com.xnotes.IconSumi", R.mipmap.ic_launcher_sumi, R.string.icon_sumi),
    POW("com.xnotes.IconPow", R.mipmap.ic_launcher_pow, R.string.icon_pow),
    MARBLING("com.xnotes.IconMarbling", R.mipmap.ic_launcher_marbling, R.string.icon_marbling),
    CLASSIC("com.xnotes.IconClassic", R.mipmap.ic_launcher_classic, R.string.icon_classic),
}

/** What the app is showing as its icon: a shipped launcher alias or an imported custom icon. */
sealed interface AppIconChoice {
    val key: String

    data class BuiltIn(val icon: AppIcon) : AppIconChoice {
        override val key: String get() = "builtin:${icon.alias}"
    }

    data class Custom(val icon: CustomAppIcon) : AppIconChoice {
        override val key: String get() = "custom:${icon.id}"
    }
}

/** Which launcher icon shows. Exactly one alias is enabled; the system keeps that across updates. */
object AppIcons {
    // One at a time, so quick taps cannot interleave and leave every alias off.
    private val worker = Executors.newSingleThreadExecutor()

    // Aliases of icons no longer offered, kept so a launcher entry using one stays; each draws as the icon it maps to.
    private val retired = mapOf(
        "com.xnotes.IconLime" to AppIcon.BUBBLEGUM,
        "com.xnotes.IconAqua" to AppIcon.BUBBLEGUM,
        "com.xnotes.IconCreamTile" to AppIcon.INK_TILE,
    )

    fun current(context: Context): AppIcon =
        AppIcon.entries.firstOrNull { isOn(context, it.alias) }
            ?: retired.entries.firstOrNull { isOn(context, it.key) }?.value
            ?: AppIcon.BUBBLEGUM

    /** The icon to draw in the app: the selected custom icon, otherwise the enabled built-in alias. */
    fun currentChoice(context: Context): AppIconChoice =
        CustomAppIcons.active(context)?.let { AppIconChoice.Custom(it) }
            ?: AppIconChoice.BuiltIn(current(context))

    /** Whether built-in [icon] is the one on the launcher. */
    fun shows(context: Context, icon: AppIcon): Boolean = isOn(context, icon.alias)

    /** Show a built-in [icon] and clear any selected custom icon. */
    fun apply(context: Context, icon: AppIcon) {
        CustomAppIcons.clearActive(context)
        enqueueAlias(context, icon)
    }

    /**
     * Select [choice]: built-ins switch the launcher alias; custom icons become the active in-app,
     * recents and shortcut icon while the current built-in alias stays as Android's launcher
     * fallback. A newly selected custom icon also offers to pin its home-screen shortcut.
     */
    fun applyChoice(context: Context, choice: AppIconChoice, offerShortcut: Boolean = true) {
        when (choice) {
            is AppIconChoice.BuiltIn -> {
                CustomAppIcons.clearActive(context)
                enqueueAlias(context, choice.icon)
            }
            is AppIconChoice.Custom -> CustomAppIcons.setActive(context, choice.icon.id)
        }
        CustomAppIcons.updateShortcut(context, choice, promptIfMissing = offerShortcut && choice is AppIconChoice.Custom)
    }

    fun choiceLabel(context: Context, choice: AppIconChoice): String = when (choice) {
        is AppIconChoice.BuiltIn -> context.getString(choice.icon.label)
        is AppIconChoice.Custom -> choice.icon.name
    }

    /** [sizePx] square bitmap of [choice], for recents/shortcut icons. */
    fun bitmap(context: Context, choice: AppIconChoice, sizePx: Int): Bitmap? = when (choice) {
        is AppIconChoice.BuiltIn -> runCatching { context.getDrawable(choice.icon.icon)?.toBitmap(sizePx, sizePx) }.getOrNull()
        is AppIconChoice.Custom -> CustomAppIcons.previewBitmap(choice.icon, sizePx)
    }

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
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == AppIcon.BUBBLEGUM.alias // the manifest enables it alone
            else -> false
        }

    private fun set(context: Context, alias: String, state: Int) {
        runCatching { context.packageManager.setComponentEnabledSetting(ComponentName(context, alias), state, PackageManager.DONT_KILL_APP) }
    }
}
