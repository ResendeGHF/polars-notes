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

    /** The icon to draw in the app: the selected custom icon, otherwise the enabled built-in alias. */
    fun currentChoice(context: Context): AppIconChoice =
        CustomAppIcons.active(context)?.let { AppIconChoice.Custom(it) }
            ?: AppIconChoice.BuiltIn(current(context))

    /** Whether built-in [icon] is the one on the launcher. */
    fun shows(context: Context, icon: AppIcon): Boolean = current(context) == icon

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
            // MainActivity is the manifest's default launcher entry; aliases default to off.
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == MAIN_ACTIVITY_ALIAS
            else -> false
        }

    private fun set(context: Context, alias: String, state: Int) {
        runCatching { context.packageManager.setComponentEnabledSetting(ComponentName(context, alias), state, PackageManager.DONT_KILL_APP) }
    }
}
