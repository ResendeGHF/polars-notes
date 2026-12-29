package com.xnotes.platform

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.xnotes.core.speech.SpeechLanguages
import com.xnotes.core.speech.WhisperMel
import com.xnotes.core.speech.WhisperSpec
import com.xnotes.core.speech.WhisperText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Fully local speech-to-text with Whisper Tiny in ONNX Runtime. Once the optional model is
 * installed (size + SHA-256 verified by [SpeechModel]), every step — resampling, log-mel features,
 * encoder, decoder and detokenisation — runs on-device with no network access and no audio copied
 * out of the app's private storage. Long recordings are streamed in ~30-second chunks so memory
 * stays bounded.
 */
object LocalWhisper {
    private const val SILENCE_RMS = 0.0010f
    private const val MIN_PEAK = 0.003f
    private const val MIN_CHUNK_SAMPLES = 1_600 // 0.1 s
    private const val FRAME_SAMPLES = 320 // 20 ms at 16 kHz

    private class Loaded(
        val env: OrtEnvironment,
        val encoder: OrtSession,
        val decoder: OrtSession,
        val vocab: Map<Int, String>,
        val emptyPast: Map<String, OnnxTensor>,
        val useCache: OnnxTensor,
        val noCache: OnnxTensor,
        val mel: WhisperMel,
    ) {
        fun close() {
            runCatching { encoder.close() }
            runCatching { decoder.close() }
            emptyPast.values.forEach { runCatching { it.close() } }
            runCatching { useCache.close() }
            runCatching { noCache.close() }
        }
    }

    private val lock = Any()
    private var loaded: Loaded? = null
    private var idle: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val suppressedMask = WhisperSpec.suppressedMask()
    private val beginSuppressedMask = BooleanArray(WhisperSpec.VOCAB_SIZE).also { m ->
        for (t in WhisperSpec.BEGIN_SUPPRESS) if (t in m.indices) m[t] = true
    }

    private val pastKinds = arrayOf("decoder.key", "decoder.value", "encoder.key", "encoder.value")
    private val firstOutputs: Set<String> = buildSet {
        add("logits")
        for (i in 0 until 4) for (kind in pastKinds) add("present.$i.$kind")
    }
    private val nextOutputs: Set<String> = buildSet {
        add("logits")
        for (i in 0 until 4) {
            add("present.$i.decoder.key")
            add("present.$i.decoder.value")
        }
    }

    private fun releaseLocked() {
        idle?.cancel()
        idle = null
        loaded?.close()
        loaded = null
    }

    /** Close cached sessions and free their memory (also called when the model is deleted). */
    fun release() {
        synchronized(lock) { releaseLocked() }
    }

    private fun boolTensor(env: OrtEnvironment, value: Boolean): OnnxTensor {
        val buf = ByteBuffer.allocateDirect(1).put(if (value) 1.toByte() else 0.toByte())
        buf.flip()
        return OnnxTensor.createTensor(env, buf, longArrayOf(1), OnnxJavaType.BOOL)
    }

    private fun load(context: Context): Loaded {
        loaded?.let { return it }
        releaseLocked()
        val dir = SpeechModel.modelDir(context)
        if (!SpeechModelManifest.isCompleteDir(dir)) {
            throw IllegalStateException("speech model is not downloaded")
        }
        val env = OrtEnvironment.getEnvironment()
        runCatching { env.setTelemetry(false) }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 6))
            // Keep the same CPU-kernel safety guard as the math models.
            addConfigEntry("mlas.disable_kleidiai", "1")
        }
        var encoder: OrtSession? = null
        var decoder: OrtSession? = null
        val tensors = ArrayList<OnnxTensor>()
        try {
            encoder = env.createSession(File(dir, "encoder_model_quantized.onnx").path, opts)
            decoder = env.createSession(File(dir, "decoder_model_merged_quantized.onnx").path, opts)
            val emptyPast = HashMap<String, OnnxTensor>()
            for (i in 0 until 4) {
                for (kind in pastKinds) {
                    val t = OnnxTensor.createTensor(
                        env,
                        FloatBuffer.allocate(0),
                        longArrayOf(1, 6, 0, 64),
                    )
                    tensors.add(t)
                    emptyPast["past_key_values.$i.$kind"] = t
                }
            }
            val useCache = boolTensor(env, true).also { tensors.add(it) }
            val noCache = boolTensor(env, false).also { tensors.add(it) }
            val vocab = loadVocab(File(dir, "vocab.json"))
            val l = Loaded(env, encoder, decoder, vocab, emptyPast, useCache, noCache, WhisperMel())
            loaded = l
            return l
        } catch (e: Throwable) {
            runCatching { encoder?.close() }
            runCatching { decoder?.close() }
            tensors.forEach { runCatching { it.close() } }
            throw e
        }
    }

    private fun loadVocab(file: File): Map<Int, String> {
        val obj = JSONObject(file.readText())
        val out = HashMap<Int, String>(WhisperSpec.SOT)
        val keys = obj.keys()
        while (keys.hasNext()) {
            val token = keys.next()
            val id = obj.optInt(token, -1)
            if (id in 0 until WhisperSpec.SOT) out[id] = token
        }
        return out
    }

    /**
     * Transcribe a temporary dictation file (raw little-endian PCM16, 16 kHz mono). Blocks; call
     * off the main thread. [cancelled] is polled between chunks and decoder tokens.
     */
    fun transcribePcmFile(
        context: Context,
        file: File,
        cancelled: () -> Boolean = { false },
        languageTag: String? = null,
    ): String = synchronized(lock) {
        val l = load(context)
        try {
            val collector = Collector(l, cancelled, languageTag)
            SpeechAudio.readPcm16Mono(file, cancelled) { samples, n -> collector.feed(samples, n) }
            collector.finish()
        } finally {
            scheduleRelease(l)
        }
    }

    /**
     * Transcribe only the latest [maxSeconds] of a growing raw PCM dictation file, for live partial
     * captions while recording. Blocks; call off the main thread. Does not modify the file.
     */
    fun transcribePcmTail(
        context: Context,
        file: File,
        maxSeconds: Int = 6,
        cancelled: () -> Boolean = { false },
        languageTag: String? = null,
    ): String = synchronized(lock) {
        val l = load(context)
        try {
            val maxBytes = maxSeconds.coerceIn(1, 12) * WhisperSpec.SAMPLE_RATE * 2
            val len = file.length()
            val minBytes = (WhisperSpec.SAMPLE_RATE * 2) * 2 / 5 // 0.4 s
            if (len < minBytes) "" else {
                val start = ((len - maxBytes).coerceAtLeast(0L)) and 1L.inv()
                val count = ((len - start).coerceAtMost(maxBytes.toLong()).toInt()) and 1.inv()
                val bytes = ByteArray(count)
                java.io.RandomAccessFile(file, "r").use { raf ->
                    raf.seek(start)
                    raf.readFully(bytes)
                }
                val samples = FloatArray(count / 2)
                var bi = 0
                for (i in samples.indices) {
                    val lo = bytes[bi++].toInt() and 0xFF
                    val hi = bytes[bi++].toInt()
                    samples[i] = ((hi shl 8) or lo).toShort() / 32768f
                }
                if (cancelled()) "" else {
                    val c = Collector(l, cancelled, languageTag)
                    c.feed(samples, samples.size)
                    c.finish()
                }
            }
        } finally {
            scheduleRelease(l)
        }
    }

    /**
     * Transcribe a permanently stored recording or attached audio file. Decodes and resamples on
     * the fly; the original file is never modified. Blocks; call off the main thread.
     */
    fun transcribeAudioFile(
        context: Context,
        file: File,
        languageTag: String? = null,
        durationMs: Int = 0,
        onProgress: (doneMs: Int, totalMs: Int) -> Unit = { _, _ -> },
        cancelled: () -> Boolean = { false },
    ): String = synchronized(lock) {
        val l = load(context)
        try {
            val collector = Collector(l, cancelled, languageTag, durationMs, onProgress, strict = true)
            SpeechAudio.decodeTo16kMono(file, cancelled) { samples, n -> collector.feed(samples, n) }
            collector.finish()
        } finally {
            scheduleRelease(l)
        }
    }

    private fun scheduleRelease(l: Loaded) {
        idle?.cancel()
        idle = scope.launch {
            delay(60_000)
            synchronized(lock) {
                if (loaded === l) releaseLocked()
            }
        }
    }

    private class Collector(
        private val l: Loaded,
        private val cancelled: () -> Boolean,
        languageTag: String? = null,
        private val durationMs: Int = 0,
        private val onProgress: (Int, Int) -> Unit = { _, _ -> },
        private val strict: Boolean = false,
    ) {
        private val buffer = FloatArray(WhisperSpec.CHUNK_SAMPLES + 32_768)
        private var count = 0
        private val texts = ArrayList<String>()
        private var language: Int? = SpeechLanguages.whisperToken(languageTag)
        private val languageVotes = FloatArray(WhisperSpec.LANG_END - WhisperSpec.LANG_START + 1)
        private var voicedChunks = 0
        private var consumedSamples = 0L
        private var lastReportedSecond = -1

        private fun reportProgress(force: Boolean = false) {
            val doneMs = (consumedSamples * 1000L / WhisperSpec.SAMPLE_RATE).toInt()
            val totalMs = if (durationMs > 0) durationMs else doneMs
            val sec = doneMs / 1000
            if (force || sec != lastReportedSecond) {
                lastReportedSecond = sec
                if (totalMs > 0) onProgress(doneMs, totalMs)
            }
        }

        fun feed(samples: FloatArray, n: Int) {
            if (n <= 0 || cancelled()) return
            var off = 0
            while (off < n) {
                val room = buffer.size - count
                val take = minOf(room, n - off)
                samples.copyInto(buffer, count, off, off + take)
                count += take
                off += take
                if (count >= WhisperSpec.CHUNK_SAMPLES) flushChunk()
            }
        }

        fun finish(): String {
            if (count >= MIN_CHUNK_SAMPLES && !cancelled()) {
                val chunk = buffer.copyOf(count)
                transcribeInto(chunk)
                consumedSamples += chunk.size
                count = 0
            }
            reportProgress(force = true)
            return WhisperText.joinChunks(texts)
        }

        private fun flushChunk() {
            val split = chooseSplit(buffer, count)
            val chunk = buffer.copyOfRange(0, split)
            val remain = count - split
            if (remain > 0) buffer.copyInto(buffer, 0, split, count)
            count = remain
            transcribeInto(chunk)
            consumedSamples += chunk.size
            reportProgress()
        }

        /** Prefer a quiet 100 ms window in the last few seconds of the 30 s window to avoid cutting speech. */
        private fun chooseSplit(buf: FloatArray, total: Int): Int {
            val maxLen = WhisperSpec.CHUNK_SAMPLES.coerceAtMost(total)
            val minSplit = 20 * WhisperSpec.SAMPLE_RATE
            if (maxLen <= minSplit + 1_600) return maxLen
            val from = maxLen - 6 * WhisperSpec.SAMPLE_RATE
            var bestEnd = maxLen
            var bestRms = Float.MAX_VALUE
            var start = from.coerceAtLeast(0)
            val win = 1_600
            while (start + win <= maxLen) {
                var sum = 0.0
                for (i in start until start + win) sum += buf[i] * buf[i]
                val rms = sqrt(sum / win).toFloat()
                if (rms < bestRms) {
                    bestRms = rms
                    bestEnd = start + win
                }
                start += win
            }
            return bestEnd.coerceIn(minSplit, maxLen)
        }

        /**
         * Trim leading/trailing silence, skip near-silent or very quiet chunks, and return null when
         * less than ~0.1 s of speech-like energy remains. Padding a full 30 s window with silence
         * is what makes Whisper Tiny hallucinate on long recordings.
         */
        private fun trimToSpeech(samples: FloatArray): FloatArray? {
            if (samples.size < MIN_CHUNK_SAMPLES) return null
            var peak = 0f
            for (s in samples) {
                val a = abs(s)
                if (a > peak) peak = a
            }
            if (peak < MIN_PEAK) return null
            val frames = samples.size / FRAME_SAMPLES
            if (frames <= 0) return null
            val rms = FloatArray(frames)
            var maxRms = 0f
            var minRms = Float.MAX_VALUE
            for (f in 0 until frames) {
                val base = f * FRAME_SAMPLES
                var sum = 0.0
                for (i in base until base + FRAME_SAMPLES) sum += samples[i] * samples[i]
                val r = sqrt(sum / FRAME_SAMPLES).toFloat()
                rms[f] = r
                if (r > maxRms) maxRms = r
                if (r < minRms) minRms = r
            }
            if (maxRms < SILENCE_RMS) return null
            // Use a relative floor when there are quiet gaps, but never demand more than a
            // fraction of the loudest frame so continuous quiet speech survives.
            val floor = maxOf(SILENCE_RMS, maxRms * 0.08f, if (minRms < maxRms * 0.25f) minRms * 2.2f else 0f)
            var first = -1
            var last = -1
            var active = 0
            for (f in 0 until frames) {
                if (rms[f] >= floor) {
                    if (first < 0) first = f
                    last = f
                    active++
                }
            }
            if (active < 5 || first < 0) return null
            val from = maxOf(0, (first - 3) * FRAME_SAMPLES)
            val to = minOf(samples.size, (last + 4) * FRAME_SAMPLES)
            if (to - from < MIN_CHUNK_SAMPLES) return null
            return samples.copyOfRange(from, to)
        }

        private fun transcribeInto(chunk: FloatArray) {
            if (cancelled() || chunk.size < MIN_CHUNK_SAMPLES) return
            val speech = if (strict) {
                trimToSpeech(chunk) ?: return
            } else {
                var sum = 0.0
                for (s in chunk) sum += s * s
                val rms = sqrt(sum / chunk.size).toFloat()
                if (rms < 0.0008f) return
                chunk
            }
            val text = transcribeChunk(l, speech, language, cancelled)
            if (text.isNotBlank() && !WhisperText.isAnnotation(text)) {
                texts.add(text)
                if (language == null) {
                    val guess = detectedLanguage
                    val margin = detectedMargin
                    if (guess != null && guess in WhisperSpec.LANG_START..WhisperSpec.LANG_END) {
                        val seconds = chunk.size.toFloat() / WhisperSpec.SAMPLE_RATE
                        languageVotes[guess - WhisperSpec.LANG_START] +=
                            seconds * (0.25f + margin.coerceIn(0f, 4f))
                        voicedChunks++
                        // Prefer a weighted vote across voiced chunks over trusting one noisy chunk;
                        // only lock after two chunks or one full-length highly confident verdict.
                        val confidentSingle = voicedChunks == 1 &&
                            chunk.size >= 20 * WhisperSpec.SAMPLE_RATE && margin >= 3.5f
                        if (voicedChunks >= 2 || confidentSingle) {
                            var best = -1
                            var bestScore = -1f
                            var second = -1f
                            for (i in languageVotes.indices) {
                                val v = languageVotes[i]
                                if (v > bestScore) {
                                    second = bestScore
                                    bestScore = v
                                    best = i
                                } else if (v > second) {
                                    second = v
                                }
                            }
                            if (best >= 0 && bestScore > second.coerceAtLeast(0f) * 1.05f + 0.001f) {
                                language = WhisperSpec.LANG_START + best
                            }
                        }
                    }
                }
            }
        }

        // Updated by transcribeChunk on the same thread.
        private var detectedLanguage: Int? = null
        private var detectedMargin = 0f

        private fun transcribeChunk(
            l: Loaded,
            samples: FloatArray,
            fixedLanguage: Int?,
            cancelled: () -> Boolean,
        ): String {
            detectedLanguage = null
            detectedMargin = 0f
            val env = l.env
            val features = l.mel.logMel(samples)
            val featureTensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(features),
                longArrayOf(1, WhisperSpec.FEATURE_SIZE.toLong(), WhisperSpec.FRAMES.toLong()),
            )
            featureTensor.use { feat ->
                l.encoder.run(mapOf("input_features" to feat), setOf("last_hidden_state")).use { encResult ->
                    if (cancelled()) return ""
                    val hidden = encResult.get("last_hidden_state")
                        .orElseThrow { IllegalStateException("missing encoder output") } as OnnxTensor
                    val lang = fixedLanguage ?: detectLanguage(l, hidden, cancelled).also { (guess, margin) ->
                        detectedLanguage = guess
                        detectedMargin = margin
                    }.first
                    if (cancelled()) return ""
                    val prompt = longArrayOf(
                        WhisperSpec.SOT.toLong(),
                        lang.toLong(),
                        WhisperSpec.TRANSCRIBE.toLong(),
                        WhisperSpec.NO_TIMESTAMPS.toLong(),
                    )
                    return decode(l, hidden, prompt, cancelled)
                }
            }
        }

        private val logitsRow = FloatArray(WhisperSpec.VOCAB_SIZE)

        /** Returns (language token, confidence margin over the runner-up). */
        private fun detectLanguage(l: Loaded, hidden: OnnxTensor, cancelled: () -> Boolean): Pair<Int, Float> {
            val ids = longArrayOf(WhisperSpec.SOT.toLong())
            val token = OnnxTensor.createTensor(
                l.env,
                LongBuffer.wrap(ids),
                longArrayOf(1, 1),
            )
            token.use { idTensor ->
                val inputs = HashMap<String, OnnxTensor>()
                inputs["input_ids"] = idTensor
                inputs["encoder_hidden_states"] = hidden
                inputs["use_cache_branch"] = l.noCache
                inputs.putAll(l.emptyPast)
                l.decoder.run(inputs, setOf("logits")).use { res ->
                    val logits = res.get("logits").orElseThrow { IllegalStateException("missing logits") } as OnnxTensor
                    val row = readLastLogits(logits)
                    var best = WhisperSpec.LANG_START
                    var bestScore = Float.NEGATIVE_INFINITY
                    var secondScore = Float.NEGATIVE_INFINITY
                    for (t in WhisperSpec.LANG_START..WhisperSpec.LANG_END) {
                        val v = row[t]
                        if (v > bestScore) {
                            secondScore = bestScore
                            bestScore = v
                            best = t
                        } else if (v > secondScore) {
                            secondScore = v
                        }
                    }
                    val margin = if (secondScore.isFinite()) (bestScore - secondScore).coerceAtLeast(0f) else 0f
                    return best to margin
                }
            }
        }

        private class Decoded(
            val tokens: IntArray,
            val degenerate: Boolean,
            val avgLogProb: Float,
            val noSpeechProb: Float,
        )

        private fun decode(l: Loaded, hidden: OnnxTensor, prompt: LongArray, cancelled: () -> Boolean): String {
            var fallback = IntArray(0)
            for (attempt in 0 until 2) {
                if (cancelled()) break
                val temperature = if (attempt == 0) 0f else 0.4f
                val rng = Random(0x5EEDL + attempt * 7919L)
                val result = decodeOnce(l, hidden, prompt, temperature, rng, cancelled)
                val trimmed = WhisperText.trimDegenerate(result.tokens)
                val text = WhisperText.decode(trimmed, l.vocab)
                if (strict) {
                    if (text.isBlank() || WhisperText.isAnnotation(text)) return ""
                    val unreliable = result.degenerate || result.noSpeechProb > 0.8f ||
                        WhisperText.looksUnreliable(text, result.avgLogProb)
                    if (!unreliable) return text
                    // Retry a looping/low-confidence decode once with mild temperature sampling;
                    // if it still looks unreliable, return nothing rather than inject a hallucination.
                } else {
                    if (!result.degenerate) return text
                    if (trimmed.size > fallback.size) fallback = trimmed
                }
            }
            return if (strict) "" else WhisperText.decode(fallback, l.vocab)
        }

        private var selectedLogProb = 0f

        private fun decodeOnce(
            l: Loaded,
            hidden: OnnxTensor,
            prompt: LongArray,
            temperature: Float,
            rng: Random,
            cancelled: () -> Boolean,
        ): Decoded {
            val env = l.env
            val promptTensor = OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(prompt),
                longArrayOf(1, prompt.size.toLong()),
            )
            val generated = ArrayList<Int>(64)
            var degenerate = false
            var sumLogProb = 0.0
            var tokenCount = 0
            var noSpeechProb = 0f
            promptTensor.use { ids ->
                val inputs = HashMap<String, OnnxTensor>()
                inputs["input_ids"] = ids
                inputs["encoder_hidden_states"] = hidden
                inputs["use_cache_branch"] = l.noCache
                inputs.putAll(l.emptyPast)
                l.decoder.run(inputs, firstOutputs).use { first ->
                    if (cancelled()) return@use
                    noSpeechProb = if (strict) noSpeechProbability(first) else 0f
                    var next = sampleToken(first, firstToken = generated.isEmpty(), temperature = temperature, rng = rng)
                    var prev: OrtSession.Result? = null
                    try {
                        while (next != WhisperSpec.EOT && generated.size < WhisperSpec.MAX_GENERATED_TOKENS) {
                            if (cancelled()) break
                            generated.add(next)
                            sumLogProb += selectedLogProb
                            tokenCount++
                            if (generated.size >= 12 && WhisperText.hasDegenerateTail(generated.toIntArray())) {
                                degenerate = true
                                break
                            }
                            val stepIds = OnnxTensor.createTensor(
                                env,
                                LongBuffer.wrap(longArrayOf(next.toLong())),
                                longArrayOf(1, 1),
                            )
                            val result = stepIds.use { idTensor ->
                                val stepInputs = HashMap<String, OnnxTensor>()
                                stepInputs["input_ids"] = idTensor
                                stepInputs["encoder_hidden_states"] = hidden
                                stepInputs["use_cache_branch"] = l.useCache
                                for (i in 0 until 4) {
                                    val pastDecoder = prev ?: first
                                    stepInputs["past_key_values.$i.decoder.key"] =
                                        pastDecoder.get("present.$i.decoder.key").orElseThrow { IllegalStateException("missing decoder past") } as OnnxTensor
                                    stepInputs["past_key_values.$i.decoder.value"] =
                                        pastDecoder.get("present.$i.decoder.value").orElseThrow { IllegalStateException("missing decoder past") } as OnnxTensor
                                    stepInputs["past_key_values.$i.encoder.key"] =
                                        first.get("present.$i.encoder.key").orElseThrow { IllegalStateException("missing encoder past") } as OnnxTensor
                                    stepInputs["past_key_values.$i.encoder.value"] =
                                        first.get("present.$i.encoder.value").orElseThrow { IllegalStateException("missing encoder past") } as OnnxTensor
                                }
                                l.decoder.run(stepInputs, nextOutputs)
                            }
                            prev?.close()
                            prev = result
                            next = sampleToken(result, firstToken = generated.isEmpty(), temperature = temperature, rng = rng)
                        }
                    } finally {
                        prev?.close()
                    }
                }
            }
            val avgLogProb = if (tokenCount > 0) (sumLogProb / tokenCount).toFloat() else 0f
            return Decoded(generated.toIntArray(), degenerate, avgLogProb, noSpeechProb)
        }

        /** Probability of Whisper's no-speech token from the first decoder step. */
        private fun noSpeechProbability(result: OrtSession.Result): Float {
            val logits = result.get("logits").orElseThrow { IllegalStateException("missing logits") } as OnnxTensor
            val row = readLastLogits(logits)
            if (WhisperSpec.NOSPEECH !in row.indices) return 0f
            var maxV = Float.NEGATIVE_INFINITY
            var sumExp = 0.0
            for (v in row) {
                if (!v.isFinite()) continue
                if (v > maxV) {
                    sumExp = sumExp * exp((maxV - v).toDouble()) + 1.0
                    maxV = v
                } else {
                    sumExp += exp((v - maxV).toDouble())
                }
            }
            if (!maxV.isFinite() || sumExp <= 0.0) return 0f
            val logZ = maxV + ln(sumExp).toFloat()
            return exp((row[WhisperSpec.NOSPEECH] - logZ).toDouble()).toFloat().coerceIn(0f, 1f)
        }

        private fun sampleToken(result: OrtSession.Result, firstToken: Boolean, temperature: Float, rng: Random): Int {
            val logits = result.get("logits").orElseThrow { IllegalStateException("missing logits") } as OnnxTensor
            val row = readLastLogits(logits)
            var best = -1
            var bestScore = Float.NEGATIVE_INFINITY
            var maxLogit = Float.NEGATIVE_INFINITY
            var sumExp = 0.0
            for (t in 0 until WhisperSpec.VOCAB_SIZE) {
                if (suppressedMask[t]) continue
                if (firstToken && beginSuppressedMask[t]) continue
                val v = row[t]
                if (strict && v.isFinite()) {
                    if (v > maxLogit) {
                        sumExp = sumExp * exp((maxLogit - v).toDouble()) + 1.0
                        maxLogit = v
                    } else {
                        sumExp += exp((v - maxLogit).toDouble())
                    }
                }
                val score = if (temperature <= 0f) {
                    v
                } else {
                    // Gumbel-max sampling without normalising the tail.
                    val u = rng.nextDouble().coerceIn(1e-9, 1.0 - 1e-9)
                    val gumbel = -ln(-ln(u)).toFloat()
                    v / temperature + gumbel
                }
                if (score > bestScore) {
                    bestScore = score
                    best = t
                }
            }
            selectedLogProb = if (strict && best >= 0 && maxLogit.isFinite()) {
                val logZ = maxLogit + ln(sumExp).toFloat()
                row[best] - logZ
            } else 0f
            return if (best >= 0) best else WhisperSpec.EOT
        }

        private fun readLastLogits(logits: OnnxTensor): FloatArray {
            val shape = logits.info.shape
            val vocab = shape[shape.size - 1].toInt()
            val seq = if (shape.size >= 2) shape[shape.size - 2].toInt() else 1
            val buf = logits.floatBuffer
            buf.position((seq - 1) * vocab)
            val out = if (logitsRow.size == vocab) logitsRow else FloatArray(vocab)
            buf.get(out)
            return out
        }
    }
}
