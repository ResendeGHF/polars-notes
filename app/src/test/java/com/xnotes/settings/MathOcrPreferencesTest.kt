package com.xnotes.settings

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.json.JSONArray
import org.junit.Test

class MathOcrPreferencesTest {

    @Test fun mathOcrDefaultsToTexTellerAndRoundTrips() {
        val defaults = Preferences()
        assertEquals("texteller", defaults.mathOcrModel)
        assertEquals(defaults, Preferences.fromJson(defaults.toJson()))

        val saved = defaults.copy(
            mathOcrModel = "pp-formulanet-l",
            mathLlmUrl = "https://api.example.com/v1",
            mathLlmModel = "vision-model",
            mathLlmPrompt = "Transcribe carefully",
        )
        val back = Preferences.fromJson(saved.toJson())
        assertEquals("pp-formulanet-l", back.mathOcrModel)
        assertEquals("https://api.example.com/v1", back.mathLlmUrl)
        assertEquals("vision-model", back.mathLlmModel)
        assertEquals("Transcribe carefully", back.mathLlmPrompt)
    }

    @Test fun unknownMathModelFallsBackToTexTellerAndCustomIsKept() {
        assertEquals("texteller", Preferences.fromJson(JSONObject().put("math_model", "unknown")).mathOcrModel)
        assertEquals("custom-llm", Preferences.fromJson(JSONObject().put("math_model", "custom-llm")).mathOcrModel)
        assertEquals("pix2text-mfr", Preferences.fromJson(JSONObject().put("math_model", "pix2text-mfr")).mathOcrModel)
    }

    @Test fun mathLlmFieldsStayOutOfProfileSecrets() {
        val prefs = Preferences().copy(
            mathOcrModel = "custom-llm",
            mathLlmUrl = "http://192.168.1.5:11434/v1",
            mathLlmModel = "local-model",
        )
        val json = prefs.toJson()
        assertEquals("http://192.168.1.5:11434/v1", json.getString("math_llm_url"))
        assertEquals("local-model", json.getString("math_llm_model"))
        // API keys live in SecureBlob prefs, never in Preferences JSON/settings backups.
        assertEquals(false, json.has("math_llm_key"))
        assertEquals(false, json.has("api_key"))
        // Settings backup preferences include the non-secret custom endpoint fields.
        val backup = Settings(prefs = prefs).toJson()
        assertEquals("local-model", backup.getJSONObject("prefs").getString("math_llm_model"))
    }
}
