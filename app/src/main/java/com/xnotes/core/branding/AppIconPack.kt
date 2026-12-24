package com.xnotes.core.branding

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * The image layers extracted from an IconKitchen-style app icon zip. [foreground] and
 * [background] are the adaptive-icon layers, [legacy] the stand-alone launcher render,
 * [preview] a Play Store / web render when present, and [monochrome] the themed-icon layer.
 */
data class AppIconPack(
    val foreground: ByteArray? = null,
    val background: ByteArray? = null,
    val monochrome: ByteArray? = null,
    val legacy: ByteArray? = null,
    val preview: ByteArray? = null,
) {
    val isEmpty: Boolean
        get() = foreground == null && background == null && monochrome == null && legacy == null && preview == null
}

/**
 * Reads the Android output of an IconKitchen export (or a similar launcher-icon zip):
 * Android `mipmap-*` launcher PNGs plus optional `play_store_512.png` and web icons.
 * Picks the highest-resolution image of each role. Pure Kotlin, bounded against zip bombs.
 */
object AppIconPackParser {
    const val MAX_ZIP_BYTES = 32 * 1024 * 1024
    const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    const val MAX_TOTAL_BYTES = 48 * 1024 * 1024
    const val MAX_IMAGE_DIM = 4096

    private enum class Role { FOREGROUND, BACKGROUND, MONOCHROME, LEGACY, PREVIEW, GENERIC }

    private class Candidate(val bytes: ByteArray, val width: Int, val height: Int, val rank: Int) {
        val area: Long get() = width.toLong() * height.toLong()
        fun betterThan(other: Candidate?): Boolean {
            if (other == null) return true
            if (area != other.area) return area > other.area
            if (rank != other.rank) return rank < other.rank
            return bytes.size > other.bytes.size
        }
    }

    fun parse(zip: ByteArray): AppIconPack? {
        if (zip.isEmpty() || zip.size > MAX_ZIP_BYTES) return null
        val picked = arrayOfNulls<Candidate>(Role.entries.size)
        var total = 0L
        return try {
            ZipInputStream(ByteArrayInputStream(zip)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val rawName = entry.name.replace('\\', '/')
                    if (rawName.startsWith("/") || rawName.split('/').any { it == ".." }) {
                        zis.closeEntry()
                        continue
                    }
                    val base = rawName.substringAfterLast('/').lowercase()
                    val ext = base.substringAfterLast('.', "")
                    if (ext !in IMAGE_EXTS) {
                        zis.closeEntry()
                        continue
                    }
                    val role = roleOf(base) ?: Role.GENERIC.also {
                        // Only keep plausible square icons as a fallback; the role names above
                        // already cover IconKitchen and Android Studio exports.
                        if (!base.contains("icon") && !base.contains("launcher") && !base.contains("logo")) {
                            zis.closeEntry()
                            continue
                        }
                    }
                    val bytes = readBounded(zis, MAX_IMAGE_BYTES)
                    if (bytes == null) return null
                    total += bytes.size
                    if (total > MAX_TOTAL_BYTES) return null
                    val size = imageSize(bytes)
                    if (size == null) {
                        if (ext == "png") continue
                        // A webp/jpeg is accepted only when we can read its dimensions.
                        continue
                    }
                    val (w, h) = size
                    if (w <= 0 || h <= 0 || w > MAX_IMAGE_DIM || h > MAX_IMAGE_DIM) continue
                    if (role == Role.GENERIC) {
                        val ratio = w.toDouble() / h.toDouble()
                        if (w < 48 || h < 48 || ratio < 0.75 || ratio > 1.34) continue
                    }
                    val cand = Candidate(bytes, w, h, if (base.contains("round")) 1 else 0)
                    val index = role.ordinal
                    if (cand.betterThan(picked[index])) picked[index] = cand
                }
            }
            val fg = picked[Role.FOREGROUND.ordinal]
            val bg = picked[Role.BACKGROUND.ordinal]
            val mono = picked[Role.MONOCHROME.ordinal]
            val legacy = picked[Role.LEGACY.ordinal]
            val preview = picked[Role.PREVIEW.ordinal] ?: picked[Role.GENERIC.ordinal]
            val pack = AppIconPack(
                foreground = fg?.bytes,
                background = bg?.bytes,
                monochrome = mono?.bytes,
                legacy = legacy?.bytes,
                preview = preview?.bytes,
            )
            if (pack.isEmpty) null else pack
        } catch (_: Exception) {
            null
        }
    }

    private fun roleOf(base: String): Role? {
        val stem = base.substringBeforeLast('.')
        return when {
            stem.startsWith("ic_launcher_foreground") -> Role.FOREGROUND
            stem.startsWith("ic_launcher_background") -> Role.BACKGROUND
            stem.startsWith("ic_launcher_monochrome") -> Role.MONOCHROME
            stem == "ic_launcher" || stem == "ic_launcher_round" -> Role.LEGACY
            stem.startsWith("play_store") || stem.startsWith("icon-512") || stem.startsWith("icon_512") ||
                stem.startsWith("icon-192") || stem.startsWith("icon_192") || stem == "apple-touch-icon" -> Role.PREVIEW
            else -> null
        }
    }

    private fun readBounded(zis: ZipInputStream, max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = zis.read(buf)
            if (n < 0) break
            total += n
            if (total > max) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    internal fun imageSize(bytes: ByteArray): Pair<Int, Int>? = pngSize(bytes) ?: webpSize(bytes)

    private fun pngSize(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size < 24) return null
        val sig = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (i in sig.indices) if (bytes[i].toInt() and 0xFF != sig[i]) return null
        val w = readIntBe(bytes, 16)
        val h = readIntBe(bytes, 20)
        return if (w > 0 && h > 0) w to h else null
    }

    private fun readIntBe(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 24) or
            ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or
            (bytes[at + 3].toInt() and 0xFF)

    private fun readIntLe(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or
            ((bytes[at + 1].toInt() and 0xFF) shl 8) or
            ((bytes[at + 2].toInt() and 0xFF) shl 16) or
            ((bytes[at + 3].toInt() and 0xFF) shl 24)

    private fun webpSize(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size < 30) return null
        if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" || String(bytes, 8, 4, Charsets.US_ASCII) != "WEBP") return null
        val chunk = String(bytes, 12, 4, Charsets.US_ASCII)
        return when (chunk) {
            "VP8X" -> {
                val w = 1 + ((bytes[24].toInt() and 0xFF) or ((bytes[25].toInt() and 0xFF) shl 8) or ((bytes[26].toInt() and 0xFF) shl 16))
                val h = 1 + ((bytes[27].toInt() and 0xFF) or ((bytes[28].toInt() and 0xFF) shl 8) or ((bytes[29].toInt() and 0xFF) shl 16))
                w to h
            }
            "VP8L" -> {
                if ((bytes[20].toInt() and 0xFF) != 0x2F) null else {
                    val bits = readIntLe(bytes, 21)
                    val w = 1 + (bits and 0x3FFF)
                    val h = 1 + ((bits shr 14) and 0x3FFF)
                    w to h
                }
            }
            "VP8 " -> {
                val w = readIntLe(bytes, 26) and 0x3FFF
                val h = readIntLe(bytes, 28) and 0x3FFF
                if (w > 0 && h > 0) w to h else null
            }
            else -> null
        }
    }

    private val IMAGE_EXTS = setOf("png", "webp")
}
