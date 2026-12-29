package com.xnotes.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.Reader
import java.io.StringReader

/**
 * [JsonPull] interns repeated object keys and skips unknown values without building them. Both
 * paths have to agree with the general string/number readers, including across the 16 KiB read
 * buffer and for every escape form.
 */
class JsonPullSkipAndNamesTest {

    /** A reader that hands out at most [chunk] chars per call, to put tokens across buffer edges. */
    private class ChunkReader(text: String, private val chunk: Int) : Reader() {
        private val inner = StringReader(text)
        override fun read(cbuf: CharArray, off: Int, len: Int): Int =
            inner.read(cbuf, off, minOf(len, chunk))
        override fun close() = inner.close()
    }

    private fun pull(text: String, chunk: Int = Int.MAX_VALUE) =
        JsonPull(if (chunk == Int.MAX_VALUE) StringReader(text) else ChunkReader(text, chunk))

    @Test fun repeatedKeysComeBackAsTheSameInstance() {
        val p = pull("""{"alpha":1,"beta":"x","alpha":2,"alpha":3}""")
        p.beginObject()
        val first = p.nextName()
        assertEquals("alpha", first)
        assertEquals(1.0, p.nextDouble(), 0.0)
        assertEquals("beta", p.nextName())
        assertEquals("x", p.nextString())
        assertSame(first, p.nextName())
        assertEquals(2.0, p.nextDouble(), 0.0)
        assertSame(first, p.nextName())
        assertEquals(3.0, p.nextDouble(), 0.0)
        p.endObject()
    }

    @Test fun escapedKeysDecodeAndInternLikeUnescapedOnes() {
        val p = pull("""{"a\u0062":1,"ab":2,"line\nfeed":3,"a\"b":4,"a\"b":5}""")
        p.beginObject()
        val escaped = p.nextName()
        assertEquals("ab", escaped)
        assertEquals(1.0, p.nextDouble(), 0.0)
        val plain = p.nextName()
        assertEquals("ab", plain)
        assertSame("escaped and plain keys share the cache entry", escaped, plain)
        assertEquals(2.0, p.nextDouble(), 0.0)
        assertEquals("line\nfeed", p.nextName())
        assertEquals(3.0, p.nextDouble(), 0.0)
        val quoted = p.nextName()
        assertEquals("a\"b", quoted)
        assertEquals(4.0, p.nextDouble(), 0.0)
        assertSame(quoted, p.nextName())
        assertEquals(5.0, p.nextDouble(), 0.0)
        p.endObject()
    }

    @Test fun keysAndStringsAcrossEveryBufferSplit() {
        val json = """{"first":["hello \"quoted\" \\ world \u0041"],"second":{"nested key":"tail? yes"},"first":2}"""
        for (chunk in intArrayOf(1, 2, 3, 5, 7, 16)) {
            val p = pull(json, chunk)
            p.beginObject()
            val first = p.nextName()
            assertEquals("first", first)
            p.beginArray()
            assertEquals("hello \"quoted\" \\ world A", p.nextString())
            p.endArray()
            assertEquals("second", p.nextName())
            p.beginObject()
            assertEquals("nested key", p.nextName())
            assertEquals("tail? yes", p.nextString())
            p.endObject()
            assertSame("a key split across buffers is still interned", first, p.nextName())
            assertEquals(2.0, p.nextDouble(), 0.0)
            p.endObject()
        }
    }

    @Test fun skipValueHandlesNestedValuesEscapesAndNumbersAcrossBuffers() {
        val skipped = """{"a":[1,-2.5,3e10,true,false,null,{"b":"str \" \\ \u0041 \n"}],"c":{"d":[]}}"""
        val json = """{"keep":"after","skip":$skipped,"last":42.25}"""
        for (chunk in intArrayOf(1, 2, 3, 7, 4096, Int.MAX_VALUE)) {
            val p = pull(json, chunk)
            p.beginObject()
            assertEquals("keep", p.nextName())
            assertEquals("after", p.nextString())
            assertEquals("skip", p.nextName())
            p.skipValue()
            assertEquals("last", p.nextName())
            assertEquals(42.25, p.nextDouble(), 0.0)
            p.endObject()
        }
    }

    @Test fun longNumbersAndStringsSplitAtEveryCharacter() {
        val number = "-12345678901234567890.12345E-20"
        val text = "a".repeat(100) + "\"\\/\b\u000C\n\r\t\u20ac"
        val json = """{"n":$number,"s":"a${"a".repeat(99)}\"\\/\b\u000C\n\r\t\u20ac","after":1}"""
        val p = pull(json, 1)
        p.beginObject()
        assertEquals("n", p.nextName())
        assertEquals(number.toDouble(), p.nextDouble(), 0.0)
        assertEquals("s", p.nextName())
        assertEquals(text, p.nextString())
        assertEquals("after", p.nextName())
        assertEquals(1.0, p.nextDouble(), 0.0)
        p.endObject()
    }

    @Test fun moreDistinctKeysThanTheCacheHoldsStillParse() {
        val n = 500
        val json = (0 until n).joinToString(",", "{", "}") { "\"k$it\":$it" }
        val p = pull(json, 3)
        p.beginObject()
        for (i in 0 until n) {
            assertEquals("k$i", p.nextName())
            assertEquals(i.toDouble(), p.nextDouble(), 0.0)
        }
        p.endObject()
        // Very long keys are never cached, but still parse and appear again identically.
        val long = "x".repeat(80)
        val q = pull("{\"$long\":1,\"$long\":2}")
        q.beginObject()
        assertEquals(long, q.nextName())
        assertEquals(1.0, q.nextDouble(), 0.0)
        assertEquals(long, q.nextName())
        assertEquals(2.0, q.nextDouble(), 0.0)
        q.endObject()
    }

    @Test fun skippingMalformedValuesStillFails() {
        val bad = listOf(
            """{"a":"unterminated}""",
            """{"a":"bad \q escape"}""",
            """{"a":"bad \u12G4 escape"}""",
            """{"a":tru}""",
            """{"a":nul}""",
        )
        for (text in bad) for (chunk in intArrayOf(1, 100)) {
            val p = pull(text, chunk)
            p.beginObject()
            p.nextName()
            try {
                p.skipValue()
                fail("expected JsonPullException for $text (chunk=$chunk)")
            } catch (_: JsonPullException) {
                // expected
            }
        }
    }

    @Test fun skipValueKeepsSiblingContainersAligned() {
        val json = """[{"x":[1,2,{"y":"z"}]},{"x":[]},[true,null,"s"],17]"""
        val p = pull(json, 2)
        p.beginArray()
        p.skipValue()
        p.beginObject()
        assertEquals("x", p.nextName())
        p.beginArray()
        p.endArray()
        p.endObject()
        p.beginArray()
        assertTrue(p.nextBoolean())
        p.nextNull()
        assertEquals("s", p.nextString())
        p.endArray()
        assertEquals(17.0, p.nextDouble(), 0.0)
        p.endArray()
    }
}
