package com.xnotes.core.branding

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppIconPackTest {
    private fun png(w: Int, h: Int): ByteArray {
        val out = ByteArray(33)
        val sig = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (i in sig.indices) out[i] = sig[i].toByte()
        out[12] = 'I'.code.toByte(); out[13] = 'H'.code.toByte(); out[14] = 'D'.code.toByte(); out[15] = 'R'.code.toByte()
        out[16] = (w shr 24).toByte(); out[17] = (w shr 16).toByte(); out[18] = (w shr 8).toByte(); out[19] = w.toByte()
        out[20] = (h shr 24).toByte(); out[21] = (h shr 16).toByte(); out[22] = (h shr 8).toByte(); out[23] = h.toByte()
        return out
    }

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, bytes) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test fun readsIconKitchenAndroidRolesAtHighestDensity() {
        val fgHd = png(432, 432) + byteArrayOf(1)
        val fgMd = png(144, 144)
        val bg = png(432, 432)
        val mono = png(432, 432)
        val legacy = png(432, 432)
        val play = png(512, 512)
        val bytes = zip(listOf(
            "android/res/mipmap-mdpi/ic_launcher_foreground.png" to fgMd,
            "android/res/mipmap-xxxhdpi/ic_launcher_foreground.png" to fgHd,
            "android/res/mipmap-xxxhdpi/ic_launcher_background.png" to bg,
            "android/res/mipmap-xxxhdpi/ic_launcher_monochrome.png" to mono,
            "android/res/mipmap-xxxhdpi/ic_launcher.png" to legacy,
            "android/play_store_512.png" to play,
            "ios/AppIcon@3x.png" to png(1024, 1024),
        ))
        val pack = AppIconPackParser.parse(bytes)
        assertNotNull(pack)
        assertEquals(432, AppIconPackParser.imageSize(pack!!.foreground!!)?.first)
        assertEquals(432, AppIconPackParser.imageSize(pack.background!!)?.first)
        assertEquals(432, AppIconPackParser.imageSize(pack.monochrome!!)?.first)
        assertEquals(432, AppIconPackParser.imageSize(pack.legacy!!)?.first)
        assertEquals(512, AppIconPackParser.imageSize(pack.preview!!)?.first)
        assertTrue(pack.foreground!!.size > fgMd.size)
    }

    @Test fun rejectsNonImageArchiveAndUnsafePaths() {
        assertNull(AppIconPackParser.parse(ByteArray(0)))
        assertNull(AppIconPackParser.parse("not a zip".toByteArray()))
        val bad = zip(listOf("../ic_launcher_foreground.png" to png(432, 432)))
        assertNull(AppIconPackParser.parse(bad))
    }

    @Test fun fallsBackToSquareLogoImage() {
        val pack = AppIconPackParser.parse(zip(listOf("branding/logo.png" to png(512, 512))))
        assertNotNull(pack)
        assertEquals(512, AppIconPackParser.imageSize(pack!!.preview!!)?.first)
    }
}
