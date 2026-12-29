package com.xnotes.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class WhisperCodecTest {
    @Test
    fun melFeaturesMatchWhisperReference() {
        val sr = WhisperSpec.SAMPLE_RATE
        val x = FloatArray(sr)
        for (i in 0 until 8000) {
            val t = i.toDouble() / sr
            x[i] = (0.3 * sin(2.0 * PI * 440.0 * t) + 0.15 * sin(2.0 * PI * 1000.0 * t)).toFloat()
        }
        val f = WhisperMel().logMel(x)
        assertEquals(80 * 3000, f.size)
        assertClose(0.9145957231521606f, f[0 * 3000 + 0], 2e-4f)
        assertClose(0.9174637198448181f, f[1 * 3000 + 0], 2e-4f)
        assertClose(-0.6727199554443359f, f[0 * 3000 + 40], 2e-4f)
        assertClose(1.2378134727478027f, f[10 * 3000 + 40], 2e-4f)
        assertClose(0.76695317029953f, f[1 * 3000 + 50], 2e-4f)
        assertClose(0.8203833103179932f, f[5 * 3000 + 50], 2e-4f)
        // Overall checksum is a strong guard against frame-layout or filter regressions.
        var sum = 0.0
        for (v in f) sum += v.toDouble()
        assertEquals(-160452.488, sum, 2.0)
    }

    @Test
    fun tokenDecodeUsesGpt2ByteAlphabetAndHandlesMultiByteUtf8() {
        val vocab = HashMap<Int, String>()
        fun put(id: Int, text: String) {
            vocab[id] = text.map { WhisperText.encodeByte(it.code) }.joinToString("")
        }
        put(10, "caf")
        // "é" in UTF-8 is 0xC3 0xA9, split across two BPE tokens.
        vocab[11] = WhisperText.encodeByte(0xC3).toString()
        vocab[12] = WhisperText.encodeByte(0xA9).toString()
        assertEquals("café", WhisperText.decode(intArrayOf(10, 11, 12), vocab))
        // Special tokens are ignored rather than rendered as garbage.
        assertEquals("caf", WhisperText.decode(intArrayOf(WhisperSpec.SOT, 10, WhisperSpec.EOT), vocab))
    }

    @Test
    fun dictatedTextAddsOnlyNeededSpacing() {
        assertEquals("hello", WhisperText.dictatedText("", "", " hello "))
        assertEquals(" world", WhisperText.dictatedText("hello", "", "world"))
        assertEquals(", world", WhisperText.dictatedText("hello", "", ", world"))
        assertEquals("world", WhisperText.dictatedText("hello\n", "", "world"))
        assertEquals("", WhisperText.dictatedText("hello", "", "   "))
        assertEquals("world", WhisperText.dictatedText("", "", "world"))
    }

    @Test
    fun annotationDetectionDropsNonSpeechBrackets() {
        assertTrue(WhisperText.isAnnotation("[BLANK_AUDIO]"))
        assertTrue(WhisperText.isAnnotation("(music)"))
        assertTrue(WhisperText.isAnnotation("  "))
        assertFalse(WhisperText.isAnnotation("Hello, class."))
        assertFalse(WhisperText.isAnnotation("(Note: this is speech)"))
    }

    @Test
    fun degenerateLoopDetectionTrimsOnlyRepeatedSuffix() {
        val loop = IntArray(3) { it + 1 } + IntArray(16) { 500 + (it % 4) }
        assertTrue(WhisperText.hasDegenerateTail(loop))
        assertEquals(3, WhisperText.trimDegenerate(loop).size)
        val natural = intArrayOf(1, 2, 1, 2, 3, 4, 5, 8)
        assertFalse(WhisperText.hasDegenerateTail(natural))
        assertEquals(natural.size, WhisperText.trimDegenerate(natural).size)
        // Repeating a whole phrase twice is speech, not a stuck decoder loop.
        val twice = intArrayOf(10, 11, 12, 10, 11, 12)
        assertFalse(WhisperText.hasDegenerateTail(twice))
    }

    @Test
    fun joinChunksNormalisesSpacingAndDropsAnnotations() {
        assertEquals("one two, three", WhisperText.joinChunks(listOf(" one ", "[BLANK_AUDIO]", "two,", "", "three")))
    }

    @Test
    fun repeatedChunksAndDecodeLoopsAreFiltered() {
        val loop = List(12) { "Thank you for watching. " }.joinToString("")
        assertTrue(WhisperText.compressionRatio(loop) > 2.4)
        assertTrue(WhisperText.looksUnreliable(loop, -0.2f))
        assertTrue(WhisperText.looksUnreliable("hello there", -1.4f))
        assertFalse(WhisperText.looksUnreliable("This is a normal transcript of a lecture about mathematics and physics.", -0.4f))
        assertEquals(
            "First sentence. Second sentence.",
            WhisperText.joinChunks(listOf("First sentence.", "Second sentence.", "SECOND SENTENCE.")),
        )
    }

    @Test
    fun suppressionMaskBlocksSpecialAndTimestampTokensButNotEot() {
        val mask = WhisperSpec.suppressedMask()
        assertFalse(mask[WhisperSpec.EOT])
        assertFalse(mask[400])
        assertTrue(mask[WhisperSpec.SOT])
        assertTrue(mask[WhisperSpec.LANG_START])
        assertTrue(mask[WhisperSpec.TRANSCRIBE])
        assertTrue(mask[WhisperSpec.NO_TIMESTAMPS])
        assertTrue(mask[WhisperSpec.TIMESTAMP_START])
        assertTrue(mask[WhisperSpec.VOCAB_SIZE - 1])
    }

    private fun assertClose(expected: Float, actual: Float, tolerance: Float) {
        assertTrue("expected $expected but was $actual", abs(expected - actual) <= tolerance)
    }
}

