package com.xnotes.platform

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.FloatBuffer

class MathTokensTest {

    @Test fun vocabReadsMapAndAddedTokens() {
        val tokenizer = JSONObject()
            .put(
                "model",
                JSONObject().put(
                    "vocab",
                    JSONObject().put("hello", 10).put("<bos>", 1),
                ),
            )
            .put("added_tokens", JSONArray().put(JSONObject().put("id", 2).put("content", "<sep>")))
        val vocab = MathTokens.vocab(tokenizer)
        assertEquals("hello", vocab[10])
        assertEquals("<bos>", vocab[1])
        assertEquals("<sep>", vocab[2])
    }

    @Test fun decodeByteBpeAndMetaspace() {
        val vocab = mapOf(1 to "<bos>", 5 to "x", 7 to "+", 8 to "\u2581y", 9 to "<0x2B>")
        assertEquals("x+", MathTokens.decode(listOf(1, 5, 7), vocab, "byte-bpe", skipBelow = 5))
        assertEquals("y+", MathTokens.decode(listOf(8, 9), vocab, "metaspace", skipBelow = 5))
    }

    @Test fun normalizeHandlesGreyAndRgbChannels() {
        val grey = MathModelInput(
            width = 2,
            height = 1,
            channels = 1,
            mean = floatArrayOf(0.5f),
            std = floatArrayOf(0.5f),
            keepAspect = false,
        )
        val px = intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt())
        val g = MathTokens.normalize(px, grey)
        assertEquals(1f, g[0], 1e-6f)
        assertEquals(-1f, g[1], 1e-6f)

        val rgb = MathModelInput(
            width = 1,
            height = 1,
            channels = 3,
            mean = floatArrayOf(0.5f, 0.5f, 0.5f),
            std = floatArrayOf(0.5f, 0.5f, 0.5f),
            keepAspect = false,
        )
        val c = MathTokens.normalize(intArrayOf(0xFFFF0000.toInt()), rgb)
        assertEquals(1f, c[0], 1e-6f)
        assertEquals(-1f, c[1], 1e-6f)
        assertEquals(-1f, c[2], 1e-6f)
    }

    @Test fun extendRanksBestTokensPerBeam() {
        // One beam, two steps, three-token vocabulary; last step logits are [0, 2, 1].
        val logits = floatArrayOf(0f, 0f, 0f, 0f, 2f, 1f)
        val next = MathTokens.extend(FloatBuffer.wrap(logits), vocab = 3, scores = listOf(0.0), steps = 2, width = 2)
        assertEquals(1L, next[0].second)
        assertEquals(2L, next[1].second)
    }
}
