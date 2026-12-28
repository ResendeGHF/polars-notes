package com.xnotes.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

class MathOcrManifestTest {

    @Test fun catalogDefaultsToTexTellerAndListsAllChoices() {
        assertEquals("texteller", MathOcrManifest.DEFAULT_MODEL)
        assertEquals(
            listOf("texteller", "pix2text-mfr", "pp-formulanet-l"),
            MathOcrManifest.MODELS.map { it.id },
        )
        val tex = MathOcrManifest.model(MathOcrManifest.TEXT_TELLER)!!
        assertEquals("TexTeller", tex.name)
        assertEquals("3.0", tex.version)
        assertEquals("Apache-2.0", tex.license)
        assertEquals("encoder-decoder", tex.pipeline)
        assertEquals(448, tex.input.width)
        assertEquals(448, tex.input.height)
        assertEquals(1, tex.input.channels)
        assertEquals(MathInputPadding.TOP_LEFT_MEAN, tex.input.padding)
        assertEquals(2L, tex.decode.bos)
        assertEquals(512, tex.decode.maxTokens)
        assertEquals(2, tex.decode.beam)

        val pix = MathOcrManifest.model(MathOcrManifest.PIX2TEXT)!!
        assertEquals("1.5", pix.version)
        assertEquals("MIT", pix.license)
        assertEquals(384, pix.input.width)
        assertEquals(3, pix.input.channels)
        assertEquals(4, pix.decode.beam)

        val pp = MathOcrManifest.model(MathOcrManifest.PP_FORMULANET)!!
        assertEquals("1.0", pp.version)
        assertEquals("Apache-2.0", pp.license)
        assertEquals("end-to-end", pp.pipeline)
        assertEquals(768, pp.input.width)
        assertEquals(MathInputPadding.CENTER_BLACK, pp.input.padding)
        assertEquals("x", pp.onnx.pixels)
        assertEquals(23, pp.decode.skipBelow)
    }

    @Test fun urlsPointAtPinnedModelReleasesAndPinDigests() {
        val tags = mapOf(
            MathOcrManifest.TEXT_TELLER to "texteller-v3.0",
            MathOcrManifest.PIX2TEXT to "pix2text-mfr-v1.5",
            MathOcrManifest.PP_FORMULANET to "pp-formulanet-l-v1.0",
        )
        for (model in MathOcrManifest.MODELS) {
            val tag = tags[model.id] ?: error("missing tag for ${model.id}")
            for (f in model.files) {
                assertTrue(
                    "${f.name} should resolve from its pinned release",
                    f.url == "https://github.com/NeDDy3z/Sponka-Math-Models/releases/download/$tag/${f.name}",
                )
                assertTrue(f.size > 0)
                assertTrue("${f.name} must pin a SHA-256", Regex("[0-9a-f]{64}").matches(f.sha256))
            }
        }
    }

    @Test fun downloadsAreModelFilesOnlyAndSizesAreExact() {
        val tex = MathOcrManifest.model(MathOcrManifest.TEXT_TELLER)!!
        val pix = MathOcrManifest.model(MathOcrManifest.PIX2TEXT)!!
        val pp = MathOcrManifest.model(MathOcrManifest.PP_FORMULANET)!!
        assertEquals(88_257_161L + 228_614_392L + 1_370_259L, tex.downloadBytes)
        assertEquals(87_510_770L + 32_026_253L + 113_168L, pix.downloadBytes)
        assertEquals(368_314_416L + 1_825_749L, pp.downloadBytes)
        assertEquals(3, tex.files.size)
        assertEquals(3, pix.files.size)
        assertEquals(2, pp.files.size)
        assertTrue(MathOcrManifest.MODELS.flatMap { it.files }.none { it.name.endsWith(".so") || it.name.endsWith(".gz") })
    }

    @Test fun completeDirNeedsVersionMarkerAndExactSizesForEveryModel() {
        for (model in MathOcrManifest.MODELS) {
            val dir = Files.createTempDirectory("mathocr-${model.id}").toFile()
            try {
                assertFalse(MathOcrManifest.isCompleteDir(dir, model))
                for (f in model.files) {
                    RandomAccessFile(File(dir, f.name), "rw").use { it.setLength(f.size) }
                }
                // Sizes alone are not enough without the version marker.
                assertFalse(MathOcrManifest.isCompleteDir(dir, model))
                File(dir, MathOcrManifest.VERSION_FILE).writeText(model.version)
                assertTrue(MathOcrManifest.isCompleteDir(dir, model))
                // A truncated or updated file breaks completeness.
                File(dir, model.files.first().name).writeBytes(ByteArray(10))
                assertFalse(MathOcrManifest.isCompleteDir(dir, model))
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test fun normalizeIdDefaultsToTexTellerAndKeepsCustom() {
        assertEquals("texteller", MathOcrManifest.normalizeId(""))
        assertEquals("texteller", MathOcrManifest.normalizeId(null))
        assertEquals("texteller", MathOcrManifest.normalizeId("unknown"))
        assertEquals("pix2text-mfr", MathOcrManifest.normalizeId("pix2text-mfr"))
        assertEquals("pp-formulanet-l", MathOcrManifest.normalizeId(" pp-formulanet-l "))
        assertEquals("custom-llm", MathOcrManifest.normalizeId("custom-llm"))
        assertNotNull(MathOcrManifest.model(MathOcrManifest.DEFAULT_MODEL))
    }

    @Test fun sha256HexMatchesKnownDigest() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            MathOcrManifest.sha256Hex(ByteArray(0)),
        )
    }
}
