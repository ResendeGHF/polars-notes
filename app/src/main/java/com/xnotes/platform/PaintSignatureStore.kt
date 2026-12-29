package com.xnotes.platform

import android.content.Context
import com.xnotes.paint.PaintSignature
import com.xnotes.paint.PaintSignatureCodec
import java.io.File

/** Stores the user's one saved handwritten signature in app-private storage (never sent anywhere). */
object PaintSignatureStore {
    private const val FILE = "paint_signature.txt"

    fun load(context: Context): PaintSignature? = runCatching {
        val file = File(context.filesDir, FILE)
        if (!file.isFile) null else PaintSignatureCodec.decode(file.readText(Charsets.UTF_8))
    }.getOrNull()

    fun save(context: Context, signature: PaintSignature): Boolean = runCatching {
        val dir = context.filesDir.apply { mkdirs() }
        val target = File(dir, FILE)
        val tmp = File.createTempFile("signature", ".tmp", dir)
        try {
            tmp.writeText(PaintSignatureCodec.encode(signature), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        true
    }.getOrDefault(false)

    fun clear(context: Context): Boolean = runCatching {
        File(context.filesDir, FILE).delete()
        true
    }.getOrDefault(false)
}
