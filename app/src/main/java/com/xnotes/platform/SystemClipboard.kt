package com.xnotes.platform

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri

/**
 * What the Android clipboard is holding, in the terms this app cares about: an image.
 *
 * Both canvases paste images and both ask the same two questions, so they ask them here rather than
 * each keeping its own copy of the answer.
 */
object SystemClipboard {

    private fun manager(context: Context) = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    /** Whether the clip declares an image. Asks only the clipboard service, never the app that copied it, so a touch can afford it. */
    fun hasImage(context: Context): Boolean = manager(context)?.primaryClipDescription?.hasMimeType("image/*") == true

    /** Whether the clip declares text, asked as cheaply as [hasImage]. */
    fun hasText(context: Context): Boolean = manager(context)?.primaryClipDescription?.hasMimeType("text/*") == true

    /** SVG markup sitting on the clipboard as plain text (copied source), as insertable bytes. */
    private fun svgBytes(clip: android.content.ClipData): ByteArray? {
        val text = clip.getItemAt(0).text?.toString() ?: return null
        val t = text.trimStart('﻿').trimStart()
        val looksSvg = t.startsWith("<svg") || ((t.startsWith("<?xml") || t.startsWith("<!")) && t.contains("<svg"))
        return if (looksSvg) text.toByteArray() else null
    }

    /** Fork compatibility: SVG markup on the clipboard, read from the current clip. */
    fun svgBytes(context: Context): ByteArray? {
        val clip = manager(context)?.primaryClip?.takeIf { it.itemCount > 0 } ?: return null
        return svgBytes(clip)
    }

    /** Fork compatibility: an image the clipboard is holding by uri, or null when it holds something else. */
    fun imageUri(context: Context): Uri? {
        val clip = manager(context)?.primaryClip?.takeIf { it.itemCount > 0 } ?: return null
        val uri = clip.getItemAt(0).uri ?: return null
        val type = context.contentResolver.getType(uri)
        val isImage = type?.startsWith("image/") == true || clip.description?.hasMimeType("image/*") == true
        return if (isImage) uri else null
    }

    /** Write [bmp] as a PNG to the FileProvider-exposed cache and make it the primary clip; false when that failed. */
    fun putImage(context: Context, bmp: android.graphics.Bitmap, label: String): Boolean = runCatching {
        val dir = java.io.File(context.cacheDir, "clipboard").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = java.io.File(dir, "capture.png")
        java.io.FileOutputStream(file).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = android.content.ClipData.newUri(context.contentResolver, label, uri)
        markSensitive(clip)
        cm.setPrimaryClip(clip)
        true
    }.getOrDefault(false)

    /**
     * PNG-encode [bmp] and publish it to the clipboard off the main thread; [done] is invoked on
     * the main thread with the result. Rendering itself should be snapshotted before calling.
     */
    fun putImageAsync(context: Context, bmp: android.graphics.Bitmap, label: String, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread({
            val ok = runCatching {
                val dir = java.io.File(app.cacheDir, "clipboard").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val file = java.io.File(dir, "capture.png")
                java.io.FileOutputStream(file).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) null else uri
            }.getOrNull()
            main.post {
                val published = if (ok != null) runCatching {
                    val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = android.content.ClipData.newUri(app.contentResolver, label, ok)
                    markSensitive(clip)
                    cm.setPrimaryClip(clip)
                    true
                }.getOrDefault(false) else false
                runCatching { bmp.recycle() }
                done(published)
            }
        }, "clipboard-encode").apply { isDaemon = true; start() }
    }

    /** Mark clipboard content sensitive so Android 13+ hides it from clipboard previews. */
    fun markSensitive(clip: android.content.ClipData): android.content.ClipData {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val extras = android.os.PersistableBundle().apply {
                putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
            clip.description.extras = extras
        }
        return clip
    }

    /** Put sensitive copied note text on the clipboard with the Android 13+ sensitive flag. */
    fun putText(cm: ClipboardManager, label: String, text: String) {
        cm.setPrimaryClip(markSensitive(android.content.ClipData.newPlainText(label, text)))
    }

    /** The declared image's bytes, or copied SVG source. Reads from the app that copied it, so never call it on the main thread. */
    fun imageBytes(context: Context): ByteArray? {
        val clip = manager(context)?.primaryClip?.takeIf { it.itemCount > 0 } ?: return null
        val uri = clip.getItemAt(0).uri?.takeIf { clip.description.hasMimeType("image/*") }
        if (uri != null) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                .getOrNull()
                ?.let { return it }
        }
        return svgBytes(clip)
    }
}
