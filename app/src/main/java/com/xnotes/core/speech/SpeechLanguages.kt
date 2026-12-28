package com.xnotes.core.speech

/**
 * Speech language choices shared by live dictation (system recognizer BCP-47 tags) and local
 * Whisper transcription (Whisper language token ids). Kept pure so both paths use the same mapping.
 */
object SpeechLanguages {
    /** BCP-47 tags offered in Preferences; empty means auto-detect / system default. */
    val UI_TAGS: List<String> = listOf(
        "", "en-US", "pt-BR", "es-ES", "fr-FR", "de-DE", "it-IT", "ja-JP", "zh-CN",
        "ru-RU", "ko-KR", "ar-SA", "hi-IN", "nl-NL", "pl-PL", "tr-TR", "uk-UA",
        "id-ID", "vi-VN",
    )

    /** Whisper's language-token order starting at [WhisperSpec.LANG_START]. */
    private val CODES = listOf(
        "en", "zh", "de", "es", "ru", "ko", "fr", "ja", "pt", "tr", "pl", "ca", "nl", "ar", "sv", "it",
        "id", "hi", "fi", "vi", "he", "uk", "el", "ms", "cs", "ro", "da", "hu", "ta", "no", "th", "ur",
        "hr", "bg", "lt", "la", "mi", "ml", "cy", "sk", "te", "fa", "lv", "bn", "sr", "az", "sl", "kn",
        "et", "mk", "br", "eu", "is", "hy", "ne", "mn", "bs", "kk", "sq", "sw", "gl", "mr", "pa", "si",
        "km", "sn", "yo", "so", "af", "oc", "ka", "be", "tg", "sd", "gu", "am", "yi", "lo", "uz", "fo",
        "ht", "ps", "tk", "nn", "mt", "sa", "lb", "my", "bo", "tl", "mg", "as", "tt", "haw", "ln", "ha",
        "ba", "jw", "su", "yue",
    )

    private val whisperIds: Map<String, Int> = CODES.withIndex().associate { (i, code) ->
        code to WhisperSpec.LANG_START + i
    }

    /** Base language subtag of a BCP-47 tag, lowercased (e.g. "pt-BR" -> "pt"). */
    fun baseTag(tag: String?): String =
        tag.orEmpty().trim().substringBefore('-').substringBefore('_').lowercase()

    /** Whisper language token for [tag], or null for auto/unknown so the model detects it. */
    fun whisperToken(tag: String?): Int? {
        val base = baseTag(tag)
        if (base.isEmpty()) return null
        return whisperIds[base]
    }

    /** Normalized BCP-47 tag for the system recognizer, or null for auto/system default. */
    fun systemTag(tag: String?): String? = tag?.trim()?.takeIf { it.isNotEmpty() }
}
