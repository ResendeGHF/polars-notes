package com.xnotes.platform

/** How the rendered ink bitmap is fitted into a model's square input. */
enum class MathInputPadding {
    CENTER_WHITE,
    TOP_LEFT_MEAN,
    CENTER_BLACK,
}

data class MathModelFile(
    val name: String,
    val url: String,
    val size: Long,
    val sha256: String,
)

data class MathModelInput(
    val width: Int,
    val height: Int,
    val channels: Int,
    val mean: FloatArray,
    val std: FloatArray,
    val keepAspect: Boolean,
    val padding: MathInputPadding = MathInputPadding.CENTER_WHITE,
    val margin: Int = 24,
)

data class MathModelDecode(
    val bos: Long,
    val eos: Long,
    val skipBelow: Int,
    val maxTokens: Int,
    val beam: Int,
)

data class MathModelOnnx(
    val encoder: String = "encoder_model.onnx",
    val decoder: String = "decoder_model.onnx",
    val model: String = "model.onnx",
    val pixels: String = "pixel_values",
    val ids: String = "input_ids",
    val hidden: String = "encoder_hidden_states",
)

/** One downloadable handwritten-maths recognizer. [pipeline] is "encoder-decoder" or "end-to-end". */
data class MathModel(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val trainedOn: String,
    val license: String,
    val website: String,
    val recommendedRamMb: Int,
    val minRamMb: Int,
    val avgSeconds: Double,
    val files: List<MathModelFile>,
    val pipeline: String,
    val input: MathModelInput,
    val decode: MathModelDecode,
    val tokenizer: String,
    val onnx: MathModelOnnx,
) {
    val downloadBytes: Long get() = files.sumOf { it.size }
    val displayName: String get() = "$name $version"
}

/**
 * Fixed catalog of handwritten-maths models. Pure Kotlin (no Android imports) so tests can pin
 * every URL, size and digest. The converted ONNX weights are fetched from pinned
 * Sponka-Math-Models GitHub Releases; ONNX Runtime itself ships inside the APK.
 */
object MathOcrManifest {
    const val TEXT_TELLER = "texteller"
    const val PIX2TEXT = "pix2text-mfr"
    const val PP_FORMULANET = "pp-formulanet-l"
    const val CUSTOM_LLM = "custom-llm"

    /** The default here is TexTeller 3.0; the user can switch to any other entry in [MODELS] or [CUSTOM_LLM]. */
    const val DEFAULT_MODEL = TEXT_TELLER

    const val VERSION_FILE = "version.txt"
    private const val RELEASE_BASE = "https://github.com/NeDDy3z/Sponka-Math-Models/releases/download/"

    val MODELS: List<MathModel> = listOf(
        MathModel(
            id = TEXT_TELLER,
            name = "TexTeller",
            version = "3.0",
            description = "ViT-based formula recognizer trained on a very large dataset. Strong on long and complex formulas; bigger and slower than pix2text-mfr.",
            trainedOn = "About 80M formula image and LaTeX pairs, printed and handwritten (latex-formulas-80M)",
            license = "Apache-2.0",
            website = "https://github.com/OleehyO/TexTeller",
            recommendedRamMb = 4096,
            minRamMb = 3072,
            avgSeconds = 6.0,
            files = listOf(
                MathModelFile(
                    "encoder_model.onnx",
                    RELEASE_BASE + "texteller-v3.0/encoder_model.onnx",
                    88_257_161,
                    "360e29298ee6b9ad62ea8d1069d96dfdd5a00f37b84662d703620647b2f62c46",
                ),
                MathModelFile(
                    "decoder_model.onnx",
                    RELEASE_BASE + "texteller-v3.0/decoder_model.onnx",
                    228_614_392,
                    "316c381005010134f9da55c28c6638eb0fa1edb3274e8d6017f0b8b21bc84207",
                ),
                MathModelFile(
                    "tokenizer.json",
                    RELEASE_BASE + "texteller-v3.0/tokenizer.json",
                    1_370_259,
                    "ec4ca954798a092faf6fefcfa47fb5f85d76cdf6ab170b624ae1a683d53dae14",
                ),
            ),
            pipeline = "encoder-decoder",
            input = MathModelInput(
                width = 448,
                height = 448,
                channels = 1,
                mean = floatArrayOf(0.9545467f),
                std = floatArrayOf(0.15394445f),
                keepAspect = true,
                padding = MathInputPadding.TOP_LEFT_MEAN,
                margin = 24,
            ),
            decode = MathModelDecode(bos = 2, eos = 2, skipBelow = 5, maxTokens = 512, beam = 2),
            tokenizer = "byte-bpe",
            onnx = MathModelOnnx(),
        ),
        MathModel(
            id = PIX2TEXT,
            name = "pix2text-mfr",
            version = "1.5",
            description = "Small TrOCR-style formula recognizer from the Pix2Text project. Good all-rounder for handwritten formulas and the lightest option.",
            trainedOn = "Printed and handwritten formula images (Pix2Text MFR datasets)",
            license = "MIT",
            website = "https://github.com/breezedeus/Pix2Text",
            recommendedRamMb = 3072,
            minRamMb = 2048,
            avgSeconds = 4.0,
            files = listOf(
                MathModelFile(
                    "encoder_model.onnx",
                    RELEASE_BASE + "pix2text-mfr-v1.5/encoder_model.onnx",
                    87_510_770,
                    "080a3f660f08bc9ebcacdd96e34be6b6400f8c7e62d7cd0dd8251badc37f610b",
                ),
                MathModelFile(
                    "decoder_model.onnx",
                    RELEASE_BASE + "pix2text-mfr-v1.5/decoder_model.onnx",
                    32_026_253,
                    "917deb98e91a0453c5f234f58a0f32f9fb037de8527c7eb4ed394daf9e692f2a",
                ),
                MathModelFile(
                    "tokenizer.json",
                    RELEASE_BASE + "pix2text-mfr-v1.5/tokenizer.json",
                    113_168,
                    "4ffbeb2143e6a38324bb6111b7a8109530d38a076a8439aa5777535f0a32758a",
                ),
            ),
            pipeline = "encoder-decoder",
            input = MathModelInput(
                width = 384,
                height = 384,
                channels = 3,
                mean = floatArrayOf(0.5f, 0.5f, 0.5f),
                std = floatArrayOf(0.5f, 0.5f, 0.5f),
                keepAspect = false,
                padding = MathInputPadding.CENTER_WHITE,
                margin = 24,
            ),
            decode = MathModelDecode(bos = 1, eos = 2, skipBelow = 5, maxTokens = 256, beam = 4),
            tokenizer = "byte-bpe",
            onnx = MathModelOnnx(),
        ),
        MathModel(
            id = PP_FORMULANET,
            name = "PP-FormulaNet-L",
            version = "1.0",
            description = "Large formula recognizer from PaddleOCR with the best accuracy on complex formulas here. The biggest and slowest option.",
            trainedOn = "Large mix of printed and handwritten formula images (PaddleOCR formula datasets)",
            license = "Apache-2.0",
            website = "https://github.com/PaddlePaddle/PaddleOCR",
            recommendedRamMb = 6144,
            minRamMb = 4096,
            avgSeconds = 8.0,
            files = listOf(
                MathModelFile(
                    "model.onnx",
                    RELEASE_BASE + "pp-formulanet-l-v1.0/model.onnx",
                    368_314_416,
                    "6a65cf674e164caee886c803dc935ed5f9d1aee487a8187e1ec19c68a66535e3",
                ),
                MathModelFile(
                    "tokenizer.json",
                    RELEASE_BASE + "pp-formulanet-l-v1.0/tokenizer.json",
                    1_825_749,
                    "ba7864b9ca01f034268ff00254fa62bc5ea8ec6fd037df43f3a9241f5d374d27",
                ),
            ),
            pipeline = "end-to-end",
            input = MathModelInput(
                width = 768,
                height = 768,
                channels = 1,
                mean = floatArrayOf(0.7931f),
                std = floatArrayOf(0.1738f),
                keepAspect = true,
                padding = MathInputPadding.CENTER_BLACK,
                margin = 0,
            ),
            decode = MathModelDecode(bos = 0, eos = 2, skipBelow = 23, maxTokens = 1024, beam = 1),
            tokenizer = "byte-bpe",
            onnx = MathModelOnnx(model = "model.onnx", pixels = "x"),
        ),
    )

    fun model(id: String): MathModel? = MODELS.firstOrNull { it.id == id }

    fun normalizeId(raw: String?): String {
        val id = raw?.trim().orEmpty()
        return if (id == CUSTOM_LLM || MODELS.any { it.id == id }) id else DEFAULT_MODEL
    }

    /** True when [dir] holds this model's version marker and every file at its expected size. */
    fun isCompleteDir(dir: java.io.File, model: MathModel): Boolean {
        if (dir.resolve(VERSION_FILE).takeIf { it.isFile }?.readText()?.trim() != model.version) return false
        return model.files.all { dir.resolve(it.name).length() == it.size }
    }

    /** Lowercase hex SHA-256 of [bytes]. */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
