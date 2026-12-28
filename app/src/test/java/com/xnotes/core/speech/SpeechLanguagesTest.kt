package com.xnotes.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechLanguagesTest {
    @Test fun mapsBcp47TagsToWhisperTokens() {
        assertEquals(WhisperSpec.LANG_START, SpeechLanguages.whisperToken("en-US"))
        assertEquals(WhisperSpec.LANG_START + 8, SpeechLanguages.whisperToken("pt-BR"))
        assertEquals(WhisperSpec.LANG_START + 3, SpeechLanguages.whisperToken("es"))
        assertEquals("pt", SpeechLanguages.baseTag("pt_BR"))
        assertNull(SpeechLanguages.whisperToken(""))
        assertNull(SpeechLanguages.whisperToken(null))
        assertNull(SpeechLanguages.whisperToken("not-a-language"))
        assertNull(SpeechLanguages.systemTag("  "))
        assertEquals("pt-BR", SpeechLanguages.systemTag(" pt-BR "))
    }
}
