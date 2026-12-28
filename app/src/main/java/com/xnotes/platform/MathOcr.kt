package com.xnotes.platform

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Stroke
import com.xnotes.core.text.RecognizedLatex
import com.xnotes.settings.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest

/**
 * Handwritten maths to LaTeX. The user picks one of the on-device ONNX models in
 * [MathOcrManifest] (TexTeller 3.0 by default, pix2text-mfr 1.5, PP-FormulaNet-L 1.0) or a custom
 * OpenAI-compatible LLM API ([MathLlm]). ONNX Runtime ships in the APK; model weights are
 * downloaded from pinned Sponka-Math-Models releases with per-file size + SHA-256 checks and then
 * run fully offline. Without an installed model, the editor falls back to [InkMathOcr].
 */
object MathOcr {

    sealed interface State {
        data object Missing : State
        data class Downloading(val done: Long, val total: Long) : State
        data object Installed : State
        data class Failed(val message: String) : State
    }

    private const val MAX_ATTEMPTS = 4

    private val _states = MutableStateFlow<Map<String, State>>(emptyMap())
    /** Per model id; a model missing from the map is [State.Missing]. */
    val states: StateFlow<Map<String, State>> = _states

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var download: Job? = null
    private var cancelledDownload: Job? = null
    @Volatile private var downloadingId: String? = null

    fun dir(context: Context) = File(context.filesDir, "addons/math-ocr")
    fun modelDir(context: Context, id: String) = File(dir(context), "models/$id")

    private fun currentPrefs(context: Context): Preferences =
        runCatching { Preferences.fromJson(JsonStore.settings(context).read().optJSONObject("prefs")) }
            .getOrDefault(Preferences())

    fun selectedModel(context: Context): String =
        MathOcrManifest.normalizeId(currentPrefs(context).mathOcrModel)

    /** The installed copy of [id], when its marker and every file size match the pinned manifest. */
    fun installed(context: Context, id: String): MathModel? {
        migrateLegacy(context)
        val model = MathOcrManifest.model(id) ?: return null
        return model.takeIf { MathOcrManifest.isCompleteDir(modelDir(context, id), it) }
    }

    fun isInstalled(
        context: Context,
        modelId: String = selectedModel(context),
        prefs: Preferences? = null,
    ): Boolean = when (val id = MathOcrManifest.normalizeId(modelId)) {
        MathOcrManifest.CUSTOM_LLM -> MathLlm.ready(context, prefs ?: currentPrefs(context))
        else -> installed(context, id) != null
    }

    /** Move the old single-model pix2text files into models/pix2text-mfr so they are not downloaded again. */
    private fun migrateLegacy(context: Context) {
        val root = dir(context)
        val model = MathOcrManifest.model(MathOcrManifest.PIX2TEXT) ?: return
        if (model.files.none { File(root, it.name).exists() }) return
        val target = modelDir(context, model.id).apply { mkdirs() }
        for (f in model.files) {
            val src = File(root, f.name)
            val dst = File(target, f.name)
            if (src.exists() && !dst.exists()) src.renameTo(dst)
        }
        if (model.files.all { File(target, it.name).length() == it.size }) {
            File(target, MathOcrManifest.VERSION_FILE).writeText(model.version)
        }
        File(root, MathOcrManifest.VERSION_FILE).delete()
    }

    /** Sync [states] with what is on disk; an in-flight or failed download keeps its own status. */
    fun refresh(context: Context) {
        migrateLegacy(context)
        val states = HashMap(_states.value)
        for (model in MathOcrManifest.MODELS) {
            if (downloadingId == model.id && states[model.id] is State.Downloading) continue
            if (states[model.id] is State.Failed) continue
            states[model.id] = if (installed(context, model.id) != null) State.Installed else State.Missing
        }
        _states.value = states
    }

    fun startDownload(context: Context, modelId: String) {
        if (download?.isActive == true) return
        val model = MathOcrManifest.model(modelId) ?: return
        val app = context.applicationContext
        if (installed(app, model.id) != null) {
            _states.value = _states.value + (model.id to State.Installed)
            return
        }
        val target = modelDir(app, model.id).apply { mkdirs() }
        val missing = model.files.sumOf { f ->
            val part = File(target, f.name + ".part").length()
            val done = File(target, f.name).let { if (it.length() == f.size) f.size else minOf(part, f.size) }
            (f.size - done).coerceAtLeast(0)
        }
        val free = runCatching { target.freeSpace }.getOrDefault(Long.MAX_VALUE)
        if (missing > 0 && free < missing + 32 * 1024 * 1024) {
            _states.value = _states.value + (model.id to State.Failed("not enough storage (needs ${missing / 1_000_000} MB free)"))
            return
        }
        downloadingId = model.id
        val previous = cancelledDownload
        cancelledDownload = null
        var done = model.files.sumOf { f ->
            val out = File(target, f.name)
            if (out.length() == f.size) f.size else minOf(File(target, f.name + ".part").length(), f.size)
        }
        _states.value = _states.value + (model.id to State.Downloading(done.coerceAtMost(model.downloadBytes), model.downloadBytes))
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            // A cancelled download can still be finishing a read; wait before touching its .part files.
            previous?.join()
            try {
                for (f in model.files) {
                    val out = File(target, f.name)
                    if (out.length() == f.size && shaMatches(out, f.sha256)) continue
                    if (out.length() == f.size) {
                        done -= f.size
                        out.delete()
                    } else {
                        out.delete()
                    }
                    downloadFile(f, File(target, f.name + ".part"), { isActive }) { n ->
                        done += n
                        _states.value = _states.value + (
                            model.id to State.Downloading(
                                done.coerceIn(0, model.downloadBytes),
                                model.downloadBytes,
                            )
                            )
                    }
                    if (!isActive) return@launch
                    val part = File(target, f.name + ".part")
                    if (part.length() != f.size || !shaMatches(part, f.sha256)) {
                        part.delete()
                        error("${f.name} is corrupt, try again")
                    }
                    part.renameTo(out)
                }
                File(target, MathOcrManifest.VERSION_FILE).writeText(model.version)
                _states.value = _states.value + (model.id to State.Installed)
            } catch (e: Exception) {
                if (!isActive) {
                    _states.value = _states.value + (
                        model.id to if (installed(app, model.id) != null) State.Installed else State.Missing
                        )
                } else {
                    _states.value = _states.value + (model.id to State.Failed(e.message ?: e.javaClass.simpleName))
                }
            } finally {
                if (download === coroutineContext[Job]) {
                    download = null
                    if (downloadingId == model.id) downloadingId = null
                }
            }
        }
        download = job
        job.start()
    }

    fun cancelDownload(context: Context) {
        val id = downloadingId
        cancelledDownload = download
        download?.cancel()
        download = null
        downloadingId = null
        // Keep .part files so the next attempt resumes instead of restarting.
        if (id != null) {
            _states.value = _states.value + (
                id to if (installed(context, id) != null) State.Installed else State.Missing
                )
        }
    }

    fun delete(context: Context, modelId: String) {
        migrateLegacy(context)
        if (downloadingId == modelId) cancelDownload(context)
        val model = MathOcrManifest.model(modelId) ?: return
        synchronized(lock) {
            if (loaded?.model?.id == model.id) releaseLocked()
        }
        modelDir(context, model.id).deleteRecursively()
        _states.value = _states.value + (model.id to State.Missing)
    }

    /**
     * Download [f] into [part], resuming from its current length, calling [onBytes]
     * for each fresh byte. Retries with backoff; throws on persistent failure.
     */
    private suspend fun downloadFile(
        f: MathModelFile,
        part: File,
        active: () -> Boolean,
        onBytes: (Long) -> Unit,
    ) {
        var attempt = 0
        var last: Exception? = null
        while (attempt < MAX_ATTEMPTS) {
            if (!active()) return
            try {
                fetchOnce(f, part, active, onBytes)
                return
            } catch (e: Exception) {
                last = e
                // Range-not-satisfiable means the part overran (stale); restart it.
                if (e.message?.contains("416") == true) part.delete()
                attempt++
                if (attempt < MAX_ATTEMPTS && active()) delay(1_000L shl attempt)
            }
        }
        throw last ?: IllegalStateException("download failed")
    }

    private fun fetchOnce(
        f: MathModelFile,
        part: File,
        active: () -> Boolean,
        onBytes: (Long) -> Unit,
    ) {
        val have = part.length().coerceAtMost(f.size)
        if (have >= f.size) return
        if (!active()) return
        val conn = URL(f.url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20_000
        conn.readTimeout = 30_000
        if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
        try {
            conn.connect()
            val code = conn.responseCode
            if (have > 0 && code == 416) error("HTTP 416")
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) error("HTTP $code")
            // A server that ignores Range restarts from zero: drop the part tail.
            val fromZero = have > 0 && code == HttpURLConnection.HTTP_OK
            RandomAccessFile(part, "rw").use { raf ->
                if (fromZero) raf.setLength(0)
                raf.seek(raf.length())
                conn.inputStream.use { src ->
                    val buf = ByteArray(64 * 1024)
                    while (active()) {
                        val n = src.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        onBytes(n.toLong())
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun shaMatches(file: File, expected: String): Boolean = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { src ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = src.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
    }.getOrDefault(false)

    // --- recognition ---

    private class Loaded(val model: MathModel, val sessions: List<OrtSession>, val vocab: Map<Int, String>) {
        fun close() = sessions.forEach { it.close() }
    }

    private val lock = Any()
    private var loaded: Loaded? = null
    private var idle: Job? = null

    private fun releaseLocked() {
        idle?.cancel()
        idle = null
        loaded?.close()
        loaded = null
    }

    private fun load(context: Context, id: String): Loaded {
        loaded?.let { if (it.model.id == id) return it }
        releaseLocked()
        val model = installed(context, id) ?: error("$id is not downloaded — download it in Preferences → OCR")
        val d = modelDir(context, id)
        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
            // KleidiAI's SME kernels trap (SIGILL) where a CPU reports SME it cannot run, as
            // emulators on SME hosts do; the plain kernels are plenty for these models.
            addConfigEntry("mlas.disable_kleidiai", "1")
        }
        val graphs = if (model.pipeline == "end-to-end") listOf(model.onnx.model) else listOf(model.onnx.encoder, model.onnx.decoder)
        val sessions = ArrayList<OrtSession>()
        try {
            for (graph in graphs) sessions.add(env.createSession(File(d, graph).path, opts))
        } catch (e: Throwable) {
            sessions.forEach { runCatching { it.close() } }
            throw e
        }
        val vocab = MathTokens.vocab(JSONObject(File(d, "tokenizer.json").readText()))
        return Loaded(model, sessions, vocab).also { loaded = it }
    }

    /**
     * Recognize [strokes] (content px, inside [bounds]) as LaTeX, or "" when the ink is blank.
     * Blocks, so call off the main thread; throws when the model/API fails.
     */
    fun recognize(
        context: Context,
        strokes: List<Stroke>,
        bounds: Rect,
        modelId: String = selectedModel(context),
        prefs: Preferences? = null,
    ): String {
        val id = MathOcrManifest.normalizeId(modelId)
        if (id == MathOcrManifest.CUSTOM_LLM) {
            return MathLlm.recognize(context, strokes, bounds, prefs ?: currentPrefs(context))
        }
        if (strokes.none { it.sampleCount > 0 }) return ""
        return synchronized(lock) {
            idle?.cancel()
            val l = load(context, id)
            try {
                val ids = if (l.model.pipeline == "end-to-end") listOf(runWhole(l, strokes, bounds)) else beamSearch(l, strokes, bounds)
                ids.asSequence()
                    .map { RecognizedLatex.clean(MathTokens.decode(it, l.vocab, l.model.tokenizer, l.model.decode.skipBelow)) }
                    .firstOrNull { it.isNotBlank() }
                    .orEmpty()
            } finally {
                idle = scope.launch {
                    delay(60_000)
                    synchronized(lock) {
                        if (loaded === l) releaseLocked()
                    }
                }
            }
        }
    }

    private fun runWhole(l: Loaded, strokes: List<Stroke>, bounds: Rect): List<Long> {
        val env = OrtEnvironment.getEnvironment()
        val i = l.model.input
        return OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(render(strokes, bounds, i)),
            longArrayOf(1, i.channels.toLong(), i.height.toLong(), i.width.toLong()),
        ).use { image ->
            l.sessions[0].run(mapOf(l.model.onnx.pixels to image)).use { out ->
                val t = out[0] as OnnxTensor
                val buf = t.longBuffer
                List(buf.remaining()) { buf.get(it) }
                    .dropWhile { it == l.model.decode.bos }
                    .takeWhile { it != l.model.decode.eos }
            }
        }
    }

    private class Beam(val ids: List<Long>, val score: Double)

    /** Up to `beam` token sequences, best first; all live beams run as one decoder batch per step. */
    private fun beamSearch(l: Loaded, strokes: List<Stroke>, bounds: Rect): List<List<Long>> {
        val env = OrtEnvironment.getEnvironment()
        val m = l.model
        val i = m.input
        val (enc, dec) = l.sessions
        val width = m.decode.beam
        return OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(render(strokes, bounds, i)),
            longArrayOf(1, i.channels.toLong(), i.height.toLong(), i.width.toLong()),
        ).use { image ->
            enc.run(mapOf(m.onnx.pixels to image)).use { encoded ->
                val hidden = encoded[0] as OnnxTensor
                val shape = hidden.info.shape
                val one = FloatArray(hidden.floatBuffer.remaining()).also { hidden.floatBuffer.get(it) }
                var tiled: Pair<Int, OnnxTensor>? = null
                var alive = listOf(Beam(listOf(m.decode.bos), 0.0))
                val done = ArrayList<Beam>()
                try {
                    while (alive.isNotEmpty() && alive[0].ids.size < m.decode.maxTokens && done.size < width) {
                        val b = alive.size
                        if (tiled?.first != b) {
                            tiled?.second?.close()
                            val all = FloatArray(one.size * b).also { a -> for (k in 0 until b) one.copyInto(a, k * one.size) }
                            tiled = b to OnnxTensor.createTensor(
                                env,
                                FloatBuffer.wrap(all),
                                longArrayOf(b.toLong(), shape[1], shape[2]),
                            )
                        }
                        val steps = alive[0].ids.size
                        val flat = LongArray(b * steps).also { a ->
                            alive.forEachIndexed { k, beam -> beam.ids.forEachIndexed { j, id -> a[k * steps + j] = id } }
                        }
                        val next = OnnxTensor.createTensor(
                            env,
                            LongBuffer.wrap(flat),
                            longArrayOf(b.toLong(), steps.toLong()),
                        ).use { ids ->
                            dec.run(mapOf(m.onnx.ids to ids, m.onnx.hidden to tiled!!.second)).use { out ->
                                val logits = out[0] as OnnxTensor
                                MathTokens.extend(
                                    logits.floatBuffer,
                                    logits.info.shape[2].toInt(),
                                    alive.map { it.score },
                                    steps,
                                    width,
                                )
                            }
                        }
                        val grown = ArrayList<Beam>()
                        // Only an end token among the step's top picks finishes a reading, as in standard beam search.
                        for ((rank, c) in next.withIndex()) {
                            val (k, token, score) = c
                            if (token == m.decode.eos) {
                                if (rank < width) done += Beam(alive[k].ids, score)
                            } else if (grown.size < width) {
                                grown += Beam(alive[k].ids + token, score)
                            }
                        }
                        alive = grown
                    }
                } finally {
                    tiled?.second?.close()
                }
                // Longer readings gather more negative log-probability; dividing by length keeps them in the race.
                val byScore = compareByDescending<Beam> { it.score / it.ids.size }
                (done.sortedWith(byScore) + alive.sortedWith(byScore)).take(width).map { it.ids.drop(1) }
            }
        }
    }

    // --- image ---

    /** Draws strokes black on white at the scale models read best, then fits them to the model input as normalized CHW floats. */
    private fun render(strokes: List<Stroke>, bounds: Rect, input: MathModelInput): FloatArray {
        val bmp = inkBitmap(strokes, bounds, input.margin)
        val w = bmp.width
        val h = bmp.height
        var fitted: Pair<Int, Int>? = null
        val sized = if (input.keepAspect) {
            val fit = minOf(input.width.toFloat() / w, input.height.toFloat() / h)
            val sw = (w * fit).toInt().coerceIn(1, input.width)
            val sh = (h * fit).toInt().coerceIn(1, input.height)
            fitted = sw to sh
            val small = Bitmap.createScaledBitmap(bmp, sw, sh, true)
            Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).apply {
                    drawColor(if (input.padding == MathInputPadding.CENTER_BLACK) Color.BLACK else Color.WHITE)
                    if (input.padding == MathInputPadding.TOP_LEFT_MEAN) drawBitmap(small, 0f, 0f, null)
                    else drawBitmap(small, ((input.width - sw) / 2).toFloat(), ((input.height - sh) / 2).toFloat(), null)
                }
                small.recycle()
            }
        } else {
            Bitmap.createScaledBitmap(bmp, input.width, input.height, true)
        }
        bmp.recycle()
        val px = IntArray(input.width * input.height)
        sized.getPixels(px, 0, input.width, 0, 0, input.width, input.height)
        sized.recycle()
        return MathTokens.normalize(px, input, fitted.takeIf { input.padding == MathInputPadding.TOP_LEFT_MEAN })
    }

    /** [strokes] black on white, glyphs about 160 px tall, with [margin] px of white around. */
    internal fun inkBitmap(strokes: List<Stroke>, bounds: Rect, margin: Int): Bitmap {
        val scale = minOf(160.0 / maxOf(bounds.h, bounds.w / 10.0, 1.0), 2400.0 / maxOf(bounds.w, 1.0))
        val pad = maxOf(margin, 2)
        val w = (bounds.w * scale).toInt() + 2 * pad
        val h = (bounds.h * scale).toInt() + 2 * pad
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (s in strokes) {
            val n = s.sampleCount
            if (n == 0) continue
            fun x(i: Int) = ((s.xAt(i) - bounds.left) * scale + pad).toFloat()
            fun y(i: Int) = ((s.yAt(i) - bounds.top) * scale + pad).toFloat()
            if (n == 1) {
                canvas.drawPoint(x(0), y(0), paint)
                continue
            }
            val path = Path().apply { moveTo(x(0), y(0)) }
            for (i in 1 until n) path.lineTo(x(i), y(i))
            canvas.drawPath(path, paint)
        }
        return bmp
    }
}
