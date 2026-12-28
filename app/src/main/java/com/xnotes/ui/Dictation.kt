package com.xnotes.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.xnotes.R
import com.xnotes.core.speech.WhisperSpec
import com.xnotes.platform.LocalWhisper
import com.xnotes.platform.SpeechModel
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

/**
 * On-device speech dictation. While the microphone is held (tapped to start, tapped again to
 * finish) raw 16 kHz PCM is written only to one private temporary file under `cacheDir/dictation`.
 * As soon as local transcription finishes — or the dictation is cancelled or fails — that file is
 * deleted. No audio or transcript text leaves the device. The permanent class-recording feature
 * ([AudioRecording]) is a separate path and is never touched here.
 */
internal object Dictation {
    enum class Phase { IDLE, RECORDING, TRANSCRIBING }

    sealed interface StartResult {
        data object Started : StartResult
        data object MissingModel : StartResult
        data class Error(val message: String) : StartResult
    }

    var phase by mutableStateOf(Phase.IDLE)
        private set
    var seconds by mutableIntStateOf(0)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    /** Live partial transcript of the latest audio while recording; empty when unavailable. */
    var partial by mutableStateOf("")
        private set

    val isActive: Boolean get() = phase != Phase.IDLE

    private const val MAX_DURATION_MS = 5 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private var job: Job? = null
    private var app: Context? = null
    private var tempFile: File? = null
    @Volatile private var stopRequested = false
    @Volatile private var cancelled = false
    private var activeRecord: AudioRecord? = null
    private var deliver: ((String) -> Unit)? = null
    private var failed: ((String) -> Unit)? = null
    private var runToken = 0

    fun dir(context: Context): File = File(context.cacheDir, "dictation").apply { mkdirs() }

    /** Clear any temporary dictation audio left by a killed process. */
    fun init(context: Context) {
        app = context.applicationContext
        cleanup(context)
    }

    private fun cleanup(context: Context) {
        runCatching { dir(context).listFiles()?.forEach { it.delete() } }
    }

    fun start(
        context: Context,
        onText: (String) -> Unit,
        onError: (String) -> Unit = {},
    ): StartResult {
        if (phase != Phase.IDLE || job?.isActive == true) return StartResult.Error(context.getString(R.string.dictation_busy))
        if (AudioRecording.session != null) return StartResult.Error(context.getString(R.string.dictation_recording_busy))
        if (!SpeechModel.installed(context)) return StartResult.MissingModel
        val ctx = context.applicationContext
        app = ctx
        AudioPlayback.close()
        cleanup(ctx)
        val file = runCatching { File.createTempFile("dict-", ".pcm", dir(ctx)) }.getOrNull()
            ?: return StartResult.Error(context.getString(R.string.dictation_failed))
        tempFile = file
        deliver = onText
        failed = onError
        stopRequested = false
        cancelled = false
        val token = ++runToken
        phase = Phase.RECORDING
        seconds = 0
        level = 0f
        partial = ""
        val startedJob = scope.launch {
            val self = coroutineContext[Job]
            val isCancelled = { cancelled || self?.isActive == false || token != runToken }
            var text: String? = null
            var error: Throwable? = null
            var noSpeech = false
            var partialJob: Job? = null
            try {
                // While recording, transcribe the recent tail periodically so the status pill shows
                // words as they are spoken instead of staying silent until the final pass.
                partialJob = scope.launch {
                    val selfPartial = coroutineContext[Job]
                    val partialCancelled = { cancelled || stopRequested || selfPartial?.isActive != true || token != runToken }
                    while (selfPartial?.isActive == true && !stopRequested && !cancelled) {
                        delay(900L)
                        if (stopRequested || cancelled) break
                        val len = file.length()
                        if (len < WhisperSpec.SAMPLE_RATE / 2) continue
                        val res = runCatching {
                            LocalWhisper.transcribePcmTail(ctx, file, maxSeconds = 6, cancelled = partialCancelled)
                        }.getOrNull()
                        if (!res.isNullOrBlank() && !partialCancelled()) {
                            main.post { if (!partialCancelled()) partial = res }
                        }
                    }
                }
                val recorded = record(ctx, file)
                partialJob.cancel()
                if (!isCancelled()) {
                    if (!recorded || file.length() < 2) {
                        error = IllegalStateException("recording failed")
                    } else {
                        main.post {
                            if (!isCancelled()) {
                                phase = Phase.TRANSCRIBING
                                seconds = 0
                                level = 0f
                            }
                        }
                        val result = LocalWhisper.transcribePcmFile(ctx, file, isCancelled)
                        if (result.isBlank()) noSpeech = true else text = result
                    }
                }
            } catch (e: CancellationException) {
                // Cancelled by the user or lifecycle.
            } catch (e: Throwable) {
                error = e
            } finally {
                partialJob?.cancel()
                runCatching { file.delete() }
                if (tempFile === file) tempFile = null
                val outcome = text
                val err = error
                val empty = noSpeech
                val userCancelled = isCancelled()
                main.post {
                    if (token != runToken) return@post
                    if (job === self) job = null
                    phase = Phase.IDLE
                    seconds = 0
                    level = 0f
                    partial = ""
                    val target = deliver
                    val onFail = failed
                    deliver = null
                    failed = null
                    if (!userCancelled) {
                        when {
                            outcome != null -> target?.invoke(outcome)
                            empty -> onFail?.invoke(ctx.getString(R.string.dictation_no_speech))
                            err != null -> onFail?.invoke(ctx.getString(R.string.dictation_failed))
                        }
                    }
                }
            }
        }
        job = startedJob
        return StartResult.Started
    }

    /** Ask the active microphone loop to finish and hand the temporary file to local transcription. */
    fun stop() {
        if (phase == Phase.RECORDING) stopRequested = true
    }

    /** Abort recording/transcription and delete the temporary audio immediately. */
    fun cancel() {
        cancelled = true
        stopRequested = true
        val token = runToken
        runCatching { activeRecord?.stop() }
        job?.cancel()
        tempFile?.delete()
        main.post {
            if (token != runToken) return@post
            phase = Phase.IDLE
            seconds = 0
            level = 0f
            partial = ""
            deliver = null
            failed = null
        }
    }

    private fun record(context: Context, file: File): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(
            WhisperSpec.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return false
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            WhisperSpec.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, 4096),
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return false
        }
        activeRecord = record
        val started = SystemClock.elapsedRealtime()
        var lastPost = 0L
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) return false
            val samples = ShortArray(2048)
            val bytes = ByteArray(samples.size * 2)
            FileOutputStream(file).use { out ->
                while (!stopRequested && !cancelled) {
                    val n = record.read(samples, 0, samples.size)
                    if (n <= 0) {
                        if (n < 0) break
                        continue
                    }
                    var peak = 0
                    var bi = 0
                    for (i in 0 until n) {
                        val s = samples[i].toInt()
                        val a = if (s < 0) -s else s
                        if (a > peak) peak = a
                        bytes[bi++] = (s and 0xFF).toByte()
                        bytes[bi++] = ((s shr 8) and 0xFF).toByte()
                    }
                    out.write(bytes, 0, bi)
                    val now = SystemClock.elapsedRealtime()
                    if (now - started >= MAX_DURATION_MS) stopRequested = true
                    if (now - lastPost >= 50L) {
                        lastPost = now
                        val sec = ((now - started) / 1000).toInt()
                        val lv = (peak / 32768f).coerceIn(0f, 1f)
                        main.post {
                            if (phase == Phase.RECORDING) {
                                seconds = sec
                                level = lv
                            }
                        }
                    }
                }
            }
            return !cancelled && file.length() >= 2
        } finally {
            activeRecord = null
            runCatching { record.stop() }
            runCatching { record.release() }
            main.post { level = 0f }
        }
    }
}

/**
 * Microphone button for local, on-device dictation. First use asks for the microphone; if the
 * optional speech model is missing it offers to download it instead of recording anything.
 */
@Composable
internal fun DictationMicButton(
    onText: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    onError: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var showModel by remember { mutableStateOf(false) }
    val phase = Dictation.phase
    val fallbackError: (String) -> Unit = { msg ->
        val cb = onError
        if (cb != null) cb(msg) else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }
    fun begin() {
        when (val result = Dictation.start(context, onText, fallbackError)) {
            is Dictation.StartResult.Started -> Unit
            is Dictation.StartResult.MissingModel -> showModel = true
            is Dictation.StartResult.Error -> fallbackError(result.message)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) begin() else fallbackError(context.getString(R.string.err_mic_needed))
    }
    val label = when (phase) {
        Dictation.Phase.RECORDING -> stringResource(R.string.dictation_stop)
        Dictation.Phase.TRANSCRIBING -> stringResource(R.string.dictation_cancel)
        Dictation.Phase.IDLE -> stringResource(R.string.dictation_start)
    }
    val activeTint = when (phase) {
        Dictation.Phase.RECORDING -> palette.danger.toComposeColor()
        Dictation.Phase.TRANSCRIBING -> palette.accent.toComposeColor()
        Dictation.Phase.IDLE -> tint ?: palette.textDim.toComposeColor()
    }
    Box(modifier) {
        Tooltip(label) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        when (phase) {
                            Dictation.Phase.RECORDING -> palette.danger.toComposeColor().copy(alpha = 0.14f)
                            else -> Color.Transparent
                        },
                    )
                    .clickable(enabled = enabled || phase != Dictation.Phase.IDLE) {
                        when (phase) {
                            Dictation.Phase.RECORDING -> Dictation.stop()
                            Dictation.Phase.TRANSCRIBING -> Dictation.cancel()
                            Dictation.Phase.IDLE -> {
                                if (!enabled) return@clickable
                                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                    PackageManager.PERMISSION_GRANTED
                                if (granted) begin() else permission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                if (phase == Dictation.Phase.TRANSCRIBING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = activeTint,
                    )
                } else {
                    Icon(
                        if (phase == Dictation.Phase.RECORDING) XnotesIcons.stop else XnotesIcons.mic,
                        contentDescription = label,
                        tint = if (enabled || phase != Dictation.Phase.IDLE) activeTint else palette.disabled.toComposeColor(),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        if (showModel) SpeechModelDownloadDialog(onDismiss = { showModel = false })
    }
}

/** A compact floating status strip with stop/cancel while dictation runs, so the temp file never lingers. */
@Composable
internal fun DictationStatusPill(modifier: Modifier = Modifier) {
    val phase = Dictation.phase
    if (phase == Dictation.Phase.IDLE) return
    val palette = LocalPalette.current
    val seconds = Dictation.seconds
    val partial = Dictation.partial
    val shape = RoundedCornerShape(50)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(shape)
                .background(palette.menuBg.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (phase == Dictation.Phase.RECORDING) {
                val red = palette.danger.toComposeColor()
                Box(Modifier.size(9.dp).clip(CircleShape).background(red))
                Text(
                    stringResource(R.string.dictation_listening, seconds / 60, seconds % 60),
                    color = palette.text.toComposeColor(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                PillAction(stringResource(R.string.dictation_stop)) { Dictation.stop() }
                PillAction(stringResource(R.string.dictation_cancel)) { Dictation.cancel() }
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = palette.accent.toComposeColor(),
                )
                Text(
                    stringResource(R.string.dictation_transcribing),
                    color = palette.text.toComposeColor(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                PillAction(stringResource(R.string.dictation_cancel)) { Dictation.cancel() }
            }
        }
        if (partial.isNotBlank()) {
            Text(
                partial,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.menuBg.toComposeColor().copy(alpha = 0.94f))
                    .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                color = palette.text.toComposeColor(),
                fontSize = 12.5.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PillAction(label: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Text(
        label,
        color = palette.accent.toComposeColor(),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
