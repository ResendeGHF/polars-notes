package com.xnotes.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SpeechModelManifestTest {
    @Test
    fun manifestPinsWhisperTinyFiles() {
        assertEquals("whisper-tiny", SpeechModelManifest.ID)
        assertEquals("1.0", SpeechModelManifest.VERSION)
        assertEquals(
            listOf("encoder_model_quantized.onnx", "decoder_model_merged_quantized.onnx", "vocab.json"),
            SpeechModelManifest.FILES.map { it.name },
        )
        val revision = "5332fcc35e32a33b86612b9a57a89be7906102b1"
        for (f in SpeechModelManifest.FILES) {
            assertTrue(f.url.startsWith("https://huggingface.co/Xenova/whisper-tiny/resolve/$revision/"))
            assertTrue(f.size > 0)
            // Hugging Face LFS SHA-256 oids are pinned; no wildcard or mutable refs.
            assertTrue(f.sha256.matches(Regex("[0-9a-f]{64}")))
            assertFalse(f.name.endsWith(".so") || f.name.endsWith(".apk"))
        }
        assertEquals(1_036_584L, SpeechModelManifest.FILES.first { it.name == "vocab.json" }.size)
        assertEquals(
            SpeechModelManifest.FILES.sumOf { it.size },
            SpeechModelManifest.downloadBytes,
        )
        assertTrue("download should stay near 42 MB", SpeechModelManifest.downloadBytes in 35_000_000..50_000_000)
    }

    @Test
    fun completeDirectoryRequiresVersionMarkerAndExactSizes() {
        val dir = Files.createTempDirectory("speech-model-test").toFile()
        try {
            assertFalse(SpeechModelManifest.isCompleteDir(dir))
            for (f in SpeechModelManifest.FILES) {
                File(dir, f.name).writeBytes(ByteArray(f.size.toInt()))
            }
            assertFalse("marker is required", SpeechModelManifest.isCompleteDir(dir))
            File(dir, SpeechModelManifest.VERSION_FILE).writeText(SpeechModelManifest.VERSION)
            assertTrue(SpeechModelManifest.isCompleteDir(dir))
            // Truncating any one file invalidates the install.
            val first = File(dir, SpeechModelManifest.FILES.first().name)
            first.writeBytes(ByteArray(4))
            assertFalse(SpeechModelManifest.isCompleteDir(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun sha256MatchesKnownVector() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            SpeechModelManifest.sha256Hex(ByteArray(0)),
        )
    }
}
