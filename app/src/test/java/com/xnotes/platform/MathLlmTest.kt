package com.xnotes.platform

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathLlmTest {

    @Test fun endpointAppendsChatCompletionsOnce() {
        assertEquals("https://api.example.com/v1/chat/completions", MathLlm.endpoint("https://api.example.com/v1"))
        assertEquals("https://api.example.com/v1/chat/completions", MathLlm.endpoint("https://api.example.com/v1/"))
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            MathLlm.endpoint("https://api.example.com/v1/chat/completions"),
        )
    }

    @Test fun requestCarriesImageAndOptionalTuning() {
        val tuned = MathLlm.request("vision-model", "Read this", "aGVsbG8=", tuned = true)
        assertEquals("vision-model", tuned.getString("model"))
        assertEquals(0, tuned.getInt("temperature"))
        assertEquals(512, tuned.getInt("max_tokens"))
        val content = tuned.getJSONArray("messages").getJSONObject(0).getJSONArray("content")
        assertEquals("Read this", content.getJSONObject(0).getString("text"))
        assertEquals("data:image/png;base64,aGVsbG8=", content.getJSONObject(1).getJSONObject("image_url").getString("url"))

        val plain = MathLlm.request("vision-model", "Read this", "aGVsbG8=", tuned = false)
        assertFalse(plain.has("temperature"))
        assertFalse(plain.has("max_tokens"))
    }

    @Test fun replyStripsFencesAndMathDelimiters() {
        fun reply(content: String): String = MathLlm.reply(
            JSONObject()
                .put(
                    "choices",
                    org.json.JSONArray().put(
                        JSONObject().put("message", JSONObject().put("content", content)),
                    ),
                )
                .toString(),
        )
        assertEquals("x^{2}", reply("```latex\n${'$'}${'$'}x^{2}${'$'}${'$'}\n```"))
        assertEquals("\\frac{1}{2}", reply("\$\\frac{1}{2}\$"))
        assertEquals("x+1", reply("\\(x + 1\\)"))
        assertEquals("", reply("   "))
    }

    @Test fun insecureHttpOutsideLocalNetworkOnly() {
        assertFalse(MathLlm.insecure("https://api.example.com/v1"))
        assertFalse(MathLlm.insecure("http://localhost:11434/v1"))
        assertFalse(MathLlm.insecure("http://127.0.0.1:8080/v1"))
        assertFalse(MathLlm.insecure("http://192.168.1.20:11434/v1"))
        assertFalse(MathLlm.insecure("http://10.0.0.5/v1"))
        assertFalse(MathLlm.insecure("http://172.20.1.2/v1"))
        assertFalse(MathLlm.insecure("http://box.local:8080/v1"))
        assertTrue(MathLlm.insecure("http://api.example.com/v1"))
        assertTrue(MathLlm.insecure("http://172.32.0.1/v1"))
    }

    @Test fun errorMessageReadsProviderError() {
        assertEquals(
            "HTTP 401: bad key",
            MathLlm.errorMessage(401, JSONObject().put("error", JSONObject().put("message", "bad key")).toString()),
        )
        assertEquals("HTTP 500", MathLlm.errorMessage(500, "oops"))
    }
}
