package com.xnotes.platform

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Icon
import com.xnotes.MainActivity
import com.xnotes.R
import com.xnotes.core.branding.AppIconPack
import com.xnotes.core.branding.AppIconPackParser
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import org.json.JSONObject

/** One user-imported launcher icon, stored under the app's private files directory. */
data class CustomAppIcon(
    val id: String,
    val name: String,
    val dir: File,
    val preview: File,
    val foreground: File?,
    val background: File?,
    val monochrome: File?,
    val legacy: File?,
    val createdAt: Long,
    val stamp: Long,
)

/**
 * Local store for custom app icons imported from IconKitchen-style zips. Built-in icons live in
 * [AppIcons]; these are user content kept beside the app's other private imported assets.
 */
object CustomAppIcons {
    private const val DIR = "app_icons"
    private const val PREFS = "custom_app_icons"
    private const val ACTIVE = "active_id"
    private const val SHORTCUT_ID = "polars-icon-preview"
    private const val PREVIEW_SIDE = 512
    private const val MAX_EDGE = 4096

    private fun root(context: Context): File = File(context.applicationContext.filesDir, DIR)

    fun list(context: Context): List<CustomAppIcon> {
        val files = root(context).listFiles() ?: return emptyList()
        return files.filter { it.isDirectory && !it.name.startsWith(".") }
            .mapNotNull { readIcon(it) }
            .sortedWith(compareBy<CustomAppIcon> { it.createdAt }.thenBy { it.name.lowercase() }.thenBy { it.id })
    }

    fun find(context: Context, id: String?): CustomAppIcon? {
        if (id.isNullOrBlank() || !safeId(id)) return null
        val dir = File(root(context), id)
        return if (dir.isDirectory) readIcon(dir) else null
    }

    /** The icon the user selected, or null when a built-in launcher icon is active. */
    fun active(context: Context): CustomAppIcon? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = prefs.getString(ACTIVE, null) ?: return null
        return find(context, id)
    }

    fun activeId(context: Context): String? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ACTIVE, null)

    fun setActive(context: Context, id: String?) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val edit = prefs.edit()
        if (id.isNullOrBlank()) edit.remove(ACTIVE) else edit.putString(ACTIVE, id)
        edit.apply()
    }

    fun clearActive(context: Context) = setActive(context, null)

    /** Permanently remove a custom icon. Built-in icons are not in this store and cannot be removed here. */
    fun remove(context: Context, id: String): Boolean {
        if (!safeId(id)) return false
        val dir = File(root(context), id)
        if (!dir.isDirectory) return false
        val deleted = dir.deleteRecursively()
        if (deleted && activeId(context) == id) clearActive(context)
        return deleted
    }

    fun importZip(context: Context, zipBytes: ByteArray, sourceName: String?): Result<CustomAppIcon> {
        val pack = AppIconPackParser.parse(zipBytes)
            ?: return Result.failure(IllegalArgumentException(context.getString(R.string.app_icon_import_failed)))
        return runCatching {
            val decoded = decodePack(pack, context.getString(R.string.app_icon_import_failed))
            var previewBmp: Bitmap? = null
            try {
                val fg = decoded.foreground
                val bg = decoded.background
                val play = decoded.preview
                val legacy = decoded.legacy
                previewBmp = when {
                    fg != null && bg != null -> renderIcon(bg, fg, null)
                    play != null -> renderIcon(null, null, play)
                    legacy != null -> renderIcon(null, null, legacy)
                    fg != null -> renderIcon(null, fg, null)
                    bg != null -> renderIcon(null, null, bg)
                    else -> null
                } ?: throw IllegalArgumentException(context.getString(R.string.app_icon_import_failed))
                val base = root(context).apply { mkdirs() }
                val id = "icon-" + UUID.randomUUID().toString()
                val temp = File(base, ".tmp-$id")
                val dest = File(base, id)
                try {
                    temp.mkdirs()
                    previewBmp?.let { writePng(File(temp, "preview.png"), it) }
                    decoded.foreground?.let { writePng(File(temp, "foreground.png"), it) }
                    decoded.background?.let { writePng(File(temp, "background.png"), it) }
                    decoded.monochrome?.let { writePng(File(temp, "monochrome.png"), it) }
                    decoded.legacy?.let { writePng(File(temp, "legacy.png"), it) }
                    val name = uniqueName(context, cleanName(sourceName))
                    val createdAt = System.currentTimeMillis()
                    File(temp, "meta.json").writeText(
                        JSONObject()
                            .put("id", id)
                            .put("name", name)
                            .put("created_at", createdAt)
                            .toString(),
                    )
                    if (!temp.renameTo(dest)) {
                        // Fall back to copying file by file if the directory rename is refused.
                        dest.mkdirs()
                        temp.listFiles()?.forEach { f -> f.copyTo(File(dest, f.name), overwrite = true) }
                        temp.deleteRecursively()
                    }
                    readIcon(dest) ?: throw IllegalArgumentException(context.getString(R.string.app_icon_import_failed))
                } catch (t: Throwable) {
                    temp.deleteRecursively()
                    dest.deleteRecursively()
                    throw t
                }
            } finally {
                listOfNotNull(previewBmp, decoded.foreground, decoded.background, decoded.monochrome, decoded.legacy)
                    .distinctBy { System.identityHashCode(it) }
                    .forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    /** Decode [icon]'s stored preview to a bitmap no larger than roughly [targetPx]. */
    fun previewBitmap(icon: CustomAppIcon, targetPx: Int): Bitmap? {
        if (!icon.preview.isFile) return null
        val wanted = targetPx.coerceAtLeast(1)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(icon.preview.path, bounds) }.getOrNull() ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= wanted && bounds.outHeight / (sample * 2) >= wanted) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeFile(icon.preview.path, opts) }.getOrNull()
    }

    /**
     * Update or offer to pin a home-screen shortcut using the selected icon. Built-in icons
     * update an already-pinned preview shortcut silently; a custom icon asks the launcher to pin
     * one when it is not pinned yet. This is the launcher-visible surface for arbitrary imports,
     * since Android only permits manifest activity aliases to replace the app-drawer icon.
     */
    fun updateShortcut(context: Context, choice: AppIconChoice, promptIfMissing: Boolean) {
        runCatching {
            val manager = context.getSystemService(ShortcutManager::class.java) ?: return
            val bmp = AppIcons.bitmap(context, choice, 192) ?: return
            val label = AppIcons.choiceLabel(context, choice)
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val shortcut = ShortcutInfo.Builder(context, SHORTCUT_ID)
                .setShortLabel(context.getString(R.string.app_name))
                .setLongLabel(context.getString(R.string.app_icon_shortcut_long, label))
                .setIcon(Icon.createWithBitmap(bmp))
                .setIntent(intent)
                .build()
            val pinned = runCatching { manager.pinnedShortcuts.any { it.id == SHORTCUT_ID } }.getOrDefault(false)
            when {
                pinned -> runCatching { manager.updateShortcuts(listOf(shortcut)) }
                promptIfMissing && runCatching { manager.isRequestPinShortcutSupported }.getOrDefault(false) ->
                    runCatching { manager.requestPinShortcut(shortcut, null) }
            }
        }
    }

    private class Decoded(
        val foreground: Bitmap?,
        val background: Bitmap?,
        val monochrome: Bitmap?,
        val legacy: Bitmap?,
        val preview: Bitmap?,
    )

    private fun decodePack(pack: AppIconPack, failMessage: String): Decoded {
        var foreground: Bitmap? = null
        var background: Bitmap? = null
        var monochrome: Bitmap? = null
        var legacy: Bitmap? = null
        var preview: Bitmap? = null
        try {
            foreground = pack.foreground?.let { decodeRole(it) }
            background = pack.background?.let { decodeRole(it) }
            monochrome = pack.monochrome?.let { decodeRole(it) }
            legacy = pack.legacy?.let { decodeRole(it) }
            preview = pack.preview?.let { decodeRole(it) }
            return Decoded(foreground, background, monochrome, legacy, preview)
        } catch (t: Throwable) {
            listOfNotNull(foreground, background, monochrome, legacy, preview)
                .distinctBy { System.identityHashCode(it) }
                .forEach { if (!it.isRecycled) it.recycle() }
            throw IllegalArgumentException(failMessage)
        }
    }

    private fun decodeRole(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outWidth > MAX_EDGE || bounds.outHeight > MAX_EDGE
        ) throw IllegalArgumentException("invalid icon image")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw IllegalArgumentException("invalid icon image")
    }

    private fun renderIcon(background: Bitmap?, foreground: Bitmap?, single: Bitmap?, side: Int = PREVIEW_SIDE): Bitmap {
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val dst = RectF(0f, 0f, side.toFloat(), side.toFloat())
        if (background != null) {
            background.density = Bitmap.DENSITY_NONE
            canvas.drawBitmap(background, null, dst, paint)
        }
        if (foreground != null) {
            foreground.density = Bitmap.DENSITY_NONE
            canvas.drawBitmap(foreground, null, dst, paint)
        }
        if (background == null && foreground == null && single != null) {
            single.density = Bitmap.DENSITY_NONE
            canvas.drawBitmap(single, null, dst, paint)
        }
        return out
    }

    private fun writePng(file: File, bitmap: Bitmap) {
        FileOutputStream(file).use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw java.io.IOException("png encode failed")
        }
    }

    private fun readIcon(dir: File): CustomAppIcon? {
        if (!dir.isDirectory || !safeId(dir.name)) return null
        val preview = File(dir, "preview.png")
        if (!preview.isFile) return null
        val meta = runCatching { JSONObject(File(dir, "meta.json").readText()) }.getOrNull()
        val id = dir.name
        val name = meta?.optString("name")?.trim()?.takeIf { it.isNotEmpty() } ?: id
        val createdAt = meta?.optLong("created_at", dir.lastModified()) ?: dir.lastModified()
        val stamp = maxOf(preview.lastModified(), File(dir, "meta.json").lastModified(), dir.lastModified())
        fun existing(f: String): File? = File(dir, f).takeIf { it.isFile }
        return CustomAppIcon(
            id = id,
            name = name,
            dir = dir,
            preview = preview,
            foreground = existing("foreground.png"),
            background = existing("background.png"),
            monochrome = existing("monochrome.png"),
            legacy = existing("legacy.png"),
            createdAt = createdAt,
            stamp = stamp,
        )
    }

    private fun cleanName(source: String?): String {
        val raw = source.orEmpty().substringAfterLast('/').trim()
        val stem = if (raw.endsWith(".zip", ignoreCase = true)) raw.dropLast(4) else raw
        return stem.replace(Regex("[\\x00-\\x1f]"), "").replace(Regex("\\s+"), " ").trim().take(64)
            .ifEmpty { "Imported icon" }
    }

    private fun uniqueName(context: Context, base: String): String {
        val used = list(context).mapTo(HashSet()) { it.name.lowercase() }
        if (base.lowercase() !in used) return base
        var n = 2
        while (true) {
            val candidate = "$base ($n)"
            if (candidate.lowercase() !in used) return candidate
            n++
        }
    }

    private fun safeId(id: String): Boolean =
        id.isNotEmpty() && id.length <= 96 && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }
}
