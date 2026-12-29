package com.xnotes.core.speech

import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Fixed parameters of the on-device Whisper Tiny model used for speech dictation and audio
 * transcription. Pure Kotlin so unit tests can pin the contract without Android dependencies.
 */
object WhisperSpec {
    const val SAMPLE_RATE = 16_000
    const val CHUNK_SECONDS = 30
    const val CHUNK_SAMPLES = SAMPLE_RATE * CHUNK_SECONDS
    const val N_FFT = 400
    const val HOP_LENGTH = 160
    const val FEATURE_SIZE = 80
    const val FRAMES = 3_000
    const val VOCAB_SIZE = 51_865

    const val EOT = 50_257
    const val SOT = 50_258
    const val LANG_START = 50_259
    const val LANG_END = 50_357
    const val TRANSCRIBE = 50_359
    const val NOSPEECH = 50_362
    const val NO_TIMESTAMPS = 50_363
    const val TIMESTAMP_START = 50_364
    const val MAX_GENERATED_TOKENS = 440

    /** Applied only to the first generated token, as in Whisper's generation config. */
    val BEGIN_SUPPRESS = intArrayOf(220, EOT)

    /** Tokens never emitted among normal text (copied from the model's generation config). */
    val SUPPRESS = intArrayOf(
        1, 2, 7, 8, 9, 10, 14, 25, 26, 27, 28, 29, 31, 58, 59, 60, 61, 62, 63, 90, 91, 92, 93,
        359, 503, 522, 542, 873, 893, 902, 918, 922, 931, 1350, 1853, 1982, 2460, 2627, 3246,
        3253, 3268, 3536, 3846, 3961, 4183, 4667, 6585, 6647, 7273, 9061, 9383, 10428, 10929,
        11938, 12033, 12331, 12562, 13793, 14157, 14635, 15265, 15618, 16553, 16604, 18362,
        18956, 20075, 21675, 22520, 26130, 26161, 26435, 28279, 29464, 31650, 32302, 32470,
        36865, 42863, 47425, 49870, 50254, 50258, 50358, 50359, 50360, 50361, 50362, 50363,
    )

    /** A mask for every id the decoder must not choose for plain transcript text. */
    fun suppressedMask(): BooleanArray = BooleanArray(VOCAB_SIZE).also { mask ->
        for (t in SUPPRESS) if (t in mask.indices) mask[t] = true
        for (t in SOT until VOCAB_SIZE) mask[t] = true
        // Empty token, used only as padding.
        mask[50_256] = true
    }
}

/**
 * Log-mel feature extraction matching Whisper's 16 kHz, 80-bin, 30-second frontend.
 * The 400-point real DFT is computed as an exact mixed-radix decomposition (16 x 25), which is
 * several times cheaper than a direct 400-point DFT while matching it numerically.
 */
class WhisperMel {
    private val window = FloatArray(WhisperSpec.N_FFT) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / WhisperSpec.N_FFT)).toFloat()
    }

    // Slaney-normalised triangular mel filters, sparse per mel band.
    private val melStart = IntArray(WhisperSpec.FEATURE_SIZE)
    private val melEnd = IntArray(WhisperSpec.FEATURE_SIZE)
    private val melWeights = Array(WhisperSpec.FEATURE_SIZE) { FloatArray(201) }

    private val cos25 = FloatArray(25 * 25)
    private val sin25 = FloatArray(25 * 25)
    private val cos400 = FloatArray(201 * 16)
    private val sin400 = FloatArray(201 * 16)

    private val yRe = FloatArray(16 * 25)
    private val yIm = FloatArray(16 * 25)
    private val frame = FloatArray(WhisperSpec.N_FFT)
    private val power = FloatArray(201)

    init {
        buildMelFilters()
        buildTrigTables()
    }

    private fun hertzToMel(hz: Double): Double =
        if (hz < 1000.0) 3.0 * hz / 200.0 else 15.0 + ln(hz / 1000.0) * (27.0 / ln(6.4))

    private fun melToHertz(mel: Double): Double =
        if (mel < 15.0) 200.0 * mel / 3.0 else 1000.0 * kotlin.math.exp((ln(6.4) / 27.0) * (mel - 15.0))

    private fun buildMelFilters() {
        val n = WhisperSpec.FEATURE_SIZE
        val melMin = hertzToMel(0.0)
        val melMax = hertzToMel(8000.0)
        val centers = DoubleArray(n + 2) { i -> melToHertz(melMin + (melMax - melMin) * i / (n + 1)) }
        for (m in 0 until n) {
            val f0 = centers[m]
            val f1 = centers[m + 1]
            val f2 = centers[m + 2]
            val norm = 2.0 / (f2 - f0)
            var first = -1
            var last = -1
            for (k in 0..200) {
                val hz = 8000.0 * k / 200.0
                val w = when {
                    hz <= f0 || hz >= f2 -> 0.0
                    hz <= f1 -> (hz - f0) / (f1 - f0)
                    else -> (f2 - hz) / (f2 - f1)
                } * norm
                if (w > 0.0) {
                    melWeights[m][k] = w.toFloat()
                    if (first < 0) first = k
                    last = k
                }
            }
            melStart[m] = if (first < 0) 0 else first
            melEnd[m] = if (last < 0) -1 else last
        }
    }

    private fun buildTrigTables() {
        for (r in 0 until 25) {
            for (j in 0 until 25) {
                val angle = -2.0 * PI * r * j / 25.0
                cos25[r * 25 + j] = cos(angle).toFloat()
                sin25[r * 25 + j] = sin(angle).toFloat()
            }
        }
        for (k in 0..200) {
            for (j in 0 until 16) {
                val angle = -2.0 * PI * k * j / 400.0
                cos400[k * 16 + j] = cos(angle).toFloat()
                sin400[k * 16 + j] = sin(angle).toFloat()
            }
        }
    }

    /**
     * Features for up to 30 seconds of mono 16 kHz samples in [-1, 1], shaped [80, 3000] row-major.
     * Samples beyond 30 seconds are ignored; missing samples are silence.
     */
    fun logMel(samples: FloatArray): FloatArray {
        val out = FloatArray(WhisperSpec.FEATURE_SIZE * WhisperSpec.FRAMES)
        var maxLog = -1e30f
        val n = samples.size.coerceAtMost(WhisperSpec.CHUNK_SAMPLES)
        val total = WhisperSpec.CHUNK_SAMPLES
        for (t in 0 until WhisperSpec.FRAMES) {
            val base = t * WhisperSpec.HOP_LENGTH - WhisperSpec.N_FFT / 2
            for (i in 0 until WhisperSpec.N_FFT) {
                val raw = base + i
                val idx = when {
                    raw < 0 -> -raw
                    raw >= total -> 2 * total - 2 - raw
                    else -> raw
                }
                val s = if (idx in 0 until n) samples[idx] else 0f
                frame[i] = s * window[i]
            }
            computePower()
            for (m in 0 until WhisperSpec.FEATURE_SIZE) {
                var sum = 0f
                val start = melStart[m]
                val end = melEnd[m]
                if (end >= start) {
                    val weights = melWeights[m]
                    for (k in start..end) sum += weights[k] * power[k]
                }
                val logv = log10(max(sum.toDouble(), 1e-10)).toFloat()
                out[m * WhisperSpec.FRAMES + t] = logv
                if (logv > maxLog) maxLog = logv
            }
        }
        val floor = maxLog - 8f
        for (i in out.indices) {
            val v = max(out[i], floor)
            out[i] = (v + 4f) / 4f
        }
        return out
    }

    private fun computePower() {
        // Inner 25-point DFTs for each of the 16 polyphase offsets.
        for (n1 in 0 until 16) {
            val yBase = n1 * 25
            for (r in 0 until 25) {
                var re = 0f
                var im = 0f
                val tBase = r * 25
                for (n2 in 0 until 25) {
                    val x = frame[n1 + 16 * n2]
                    re += x * cos25[tBase + n2]
                    im += x * sin25[tBase + n2]
                }
                yRe[yBase + r] = re
                yIm[yBase + r] = im
            }
        }
        // Outer 16-point combination at every non-negative frequency bin.
        for (k in 0..200) {
            val r = k % 25
            var re = 0f
            var im = 0f
            val tBase = k * 16
            for (n1 in 0 until 16) {
                val yr = yRe[n1 * 25 + r]
                val yi = yIm[n1 * 25 + r]
                val c = cos400[tBase + n1]
                val s = sin400[tBase + n1]
                re += yr * c - yi * s
                im += yr * s + yi * c
            }
            power[k] = re * re + im * im
        }
    }
}

/**
 * Decodes Whisper BPE token ids to UTF-8 text. [vocab] maps ids to the byte-level BPE strings
 * stored in the model's vocab.json; special tokens (>= 50257) are ignored.
 */
object WhisperText {
    private val byteDecoder: Map<Char, Byte> by lazy {
        val bs = ArrayList<Int>(256)
        for (b in 33..126) bs.add(b)
        for (b in 161..172) bs.add(b)
        for (b in 174..255) bs.add(b)
        val cs = bs.toMutableList()
        var n = 0
        for (b in 0..255) {
            if (b !in bs) {
                bs.add(b)
                cs.add(256 + n)
                n++
            }
        }
        bs.indices.associate { cs[it].toChar() to bs[it].toByte() }
    }

    fun decode(tokens: IntArray, vocab: Map<Int, String>): String {
        val bytes = ByteArrayOutputStream()
        for (id in tokens) {
            if (id < 0 || id >= WhisperSpec.SOT) continue
            val piece = vocab[id] ?: continue
            for (ch in piece) byteDecoder[ch]?.let { bytes.write(it.toInt()) }
        }
        return bytes.toByteArray().toString(Charsets.UTF_8).trim()
    }

    /** True when [text] looks like a Whisper non-speech annotation such as "[BLANK_AUDIO]" or "(music)". */
    fun isAnnotation(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return true
        if (t.startsWith("[") && t.endsWith("]")) return true
        if (t.startsWith("(") && t.endsWith(")") && t.length < 80 && t.endsWith(")")) {
            // Parenthesised stage directions are commonly emitted for silence/music.
            val inside = t.substring(1, t.length - 1).lowercase()
            val annotation = listOf("music", "silence", "applause", "laughter", "blank_audio", "inaudible", "noise", "crosstalk", "speaking")
            if (annotation.any { inside.contains(it) }) return true
        }
        return false
    }

    /**
     * Insert [dictated] into text with a separating space when the characters on either side would
     * otherwise run together. Surrounding whitespace on the dictated piece is trimmed.
     */
    fun dictatedText(prefix: String, suffix: String, dictated: String): String {
        val core = dictated.trim()
        if (core.isEmpty()) return ""
        val first = core.first()
        val needsLead = prefix.isNotEmpty() && !prefix.last().isWhitespace() && !first.isWhitespace() &&
            first !in ".,;:!?)]}%"
        return if (needsLead) " $core" else core
    }

    /**
     * Index where a degenerate periodic suffix starts, or -1 when the token tail is not a loop.
     * Greedy Whisper decoding often gets stuck repeating a short phrase; detecting the loop early
     * stops generation and lets the caller retry with fallback decoding.
     */
    fun repeatedCycleStart(tokens: IntArray): Int {
        val n = tokens.size
        for (period in 1..6) {
            val need = when (period) {
                1 -> 8
                2 -> 5
                else -> 4
            }
            val span = period * need
            if (n < span) continue
            var ok = true
            for (rep in 1 until need) {
                for (j in 0 until period) {
                    if (tokens[n - 1 - j] != tokens[n - 1 - rep * period - j]) {
                        ok = false
                        break
                    }
                }
                if (!ok) break
            }
            if (ok) return n - span
        }
        return -1
    }

    fun hasDegenerateTail(tokens: IntArray): Boolean = repeatedCycleStart(tokens) >= 0

    /** Drop a looping suffix (if any) before detokenising a partially generated reply. */
    fun trimDegenerate(tokens: IntArray): IntArray {
        val start = repeatedCycleStart(tokens)
        return if (start > 0) tokens.copyOfRange(0, start) else if (start == 0) IntArray(0) else tokens
    }

    /**
     * LZ/zlib compression ratio of [text], the same statistic Whisper uses to spot a decoder that
     * has fallen into a repeating hallucination loop. Normal prose sits well below ~2.4.
     */
    fun compressionRatio(text: String): Double {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty()) return 1.0
        val deflater = java.util.zip.Deflater(java.util.zip.Deflater.DEFAULT_COMPRESSION)
        try {
            deflater.setInput(bytes)
            deflater.finish()
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            return bytes.size.toDouble() / out.size().coerceAtLeast(1).toDouble()
        } finally {
            deflater.end()
        }
    }

    /**
     * True when a decoded chunk looks untrustworthy: low model confidence or a repetitive loop.
     * Dropping such a chunk prevents Whisper Tiny from injecting hallucinated text into long
     * recordings, especially across silent or noisy stretches.
     */
    fun looksUnreliable(text: String, avgLogProb: Float): Boolean {
        if (avgLogProb < -1.0f) return true
        return compressionRatio(text) > 2.4
    }

    /** Join per-chunk transcripts with single spaces, dropping empty, annotation-only and exact duplicate chunks. */
    fun joinChunks(chunks: List<String>): String {
        val out = StringBuilder()
        val recent = ArrayDeque<String>()
        for (raw in chunks) {
            val piece = raw.trim()
            if (piece.isEmpty() || isAnnotation(piece)) continue
            val key = piece.lowercase().replace(Regex("\\s+"), " ")
            // Silence/noise often makes Tiny emit the same stock phrase again on neighbouring chunks.
            if (key.length >= 8 && recent.any { it == key }) continue
            recent.addLast(key)
            if (recent.size > 4) recent.removeFirst()
            if (out.isEmpty()) out.append(piece)
            else {
                val last = out.last()
                val first = piece.first()
                if (!last.isWhitespace() && !first.isWhitespace() && first !in ".,;:!?)]}%") out.append(' ')
                out.append(piece)
            }
        }
        return out.toString()
    }

    /** Build the GPT-2 byte-to-unicode encoder table, for tests and tokenizer tooling. */
    internal fun encodeByte(b: Int): Char {
        val bs = ArrayList<Int>(256)
        for (x in 33..126) bs.add(x)
        for (x in 161..172) bs.add(x)
        for (x in 174..255) bs.add(x)
        val cs = bs.toMutableList()
        var n = 0
        for (x in 0..255) {
            if (x !in bs) {
                bs.add(x)
                cs.add(256 + n)
                n++
            }
        }
        val i = bs.indexOf(b)
        return cs[i].toChar()
    }
}
