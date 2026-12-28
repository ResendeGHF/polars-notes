package com.xnotes.platform

/** One pinned file of the local speech-to-text model. */
data class SpeechModelFile(
    val name: String,
    val url: String,
    val size: Long,
    val sha256: String,
)

/**
 * Fixed description of the optional on-device Whisper Tiny model. Pure Kotlin (no Android imports)
 * so tests can pin every download URL, byte size and SHA-256 digest. The model is fetched only when
 * the user asks to download it; audio and transcripts are never sent anywhere.
 */
object SpeechModelManifest {
    const val ID = "whisper-tiny"
    const val VERSION = "1.0"
    const val VERSION_FILE = "version.txt"

    private const val REVISION = "5332fcc35e32a33b86612b9a57a89be7906102b1"
    private const val BASE = "https://huggingface.co/Xenova/whisper-tiny/resolve/$REVISION"

    val FILES: List<SpeechModelFile> = listOf(
        SpeechModelFile(
            "encoder_model_quantized.onnx",
            "$BASE/onnx/encoder_model_quantized.onnx",
            10_124_910,
            "fd9d995b9dcb0520f0dbf6cf68651af639fc385f594d9d876e69ca2802dc438e",
        ),
        SpeechModelFile(
            "decoder_model_merged_quantized.onnx",
            "$BASE/onnx/decoder_model_merged_quantized.onnx",
            30_727_765,
            "6c0c125986b007d2e3734bec84c18bda0152071b90b87fadac6d7764499927a0",
        ),
        SpeechModelFile(
            "vocab.json",
            "$BASE/vocab.json",
            1_036_584,
            "50d6a919f0a0601d56a04eb583c780d18553aa388254ba3158eb6a00f13e2c1a",
        ),
    )

    val downloadBytes: Long get() = FILES.sumOf { it.size }

    /** True when [dir] holds this model's version marker and every file at its expected size. */
    fun isCompleteDir(dir: java.io.File): Boolean {
        if (dir.resolve(VERSION_FILE).takeIf { it.isFile }?.readText()?.trim() != VERSION) return false
        return FILES.all { dir.resolve(it.name).length() == it.size }
    }

    /** Lowercase hex SHA-256 of [bytes]. */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
