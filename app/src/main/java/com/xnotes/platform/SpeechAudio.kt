package com.xnotes.platform

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streaming decode of any Android-playable audio file to mono 16 kHz float PCM for local speech
 * recognition. Nothing is retained: decoded chunks are handed to [sink] and discarded. Works on
 * the app's own permanently stored recordings and attached audio as well as temporary dictation.
 */
object SpeechAudio {
    private const val OUT_RATE = 16_000

    /**
     * Decode [file] and emit mono 16 kHz samples in [-1, 1] to [sink]; returns early when
     * [cancelled] becomes true. Throws when the file cannot be decoded.
     */
    fun decodeTo16kMono(
        file: File,
        cancelled: () -> Boolean = { false },
        sink: (FloatArray, Int) -> Unit,
    ) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.path)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    format = f
                    break
                }
            }
            if (track < 0 || format == null) throw IllegalStateException("no audio track")
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: throw IllegalStateException("no mime")
            var inRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var pcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            val decoder = MediaCodec.createDecoderByType(mime).also { codec = it }
            decoder.configure(format, null, null, 0)
            decoder.start()

            var resampler = Resampler(inRate, OUT_RATE, sink)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var mono = FloatArray(0)

            while (!outputDone) {
                if (cancelled()) return
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = decoder.getInputBuffer(inIdx)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = decoder.dequeueOutputBuffer(info, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outFormat = decoder.outputFormat
                    val newRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
                    val newChannels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    val newEncoding = if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    } else {
                        AudioFormat.ENCODING_PCM_16BIT
                    }
                    if (newRate != inRate || newChannels != channels) {
                        resampler.flush()
                        inRate = newRate
                        channels = newChannels
                        resampler = Resampler(inRate, OUT_RATE, sink)
                    }
                    pcmEncoding = newEncoding
                    continue
                }
                if (outIdx < 0) continue
                val outBuf = decoder.getOutputBuffer(outIdx)
                if (outBuf != null && info.size > 0) {
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    outBuf.order(ByteOrder.LITTLE_ENDIAN)
                    val frames = when (pcmEncoding) {
                        AudioFormat.ENCODING_PCM_FLOAT -> info.size / 4 / channels
                        AudioFormat.ENCODING_PCM_8BIT -> info.size / channels
                        else -> info.size / 2 / channels
                    }
                    if (mono.size < frames) mono = FloatArray(frames)
                    var pos = info.offset
                    val limit = info.offset + info.size
                    when (pcmEncoding) {
                        AudioFormat.ENCODING_PCM_FLOAT -> {
                            for (f in 0 until frames) {
                                var sum = 0f
                                for (c in 0 until channels) {
                                    sum += if (pos + 4 <= limit) outBuf.getFloat(pos) else 0f
                                    pos += 4
                                }
                                mono[f] = sum / channels
                            }
                        }
                        AudioFormat.ENCODING_PCM_8BIT -> {
                            for (f in 0 until frames) {
                                var sum = 0f
                                for (c in 0 until channels) {
                                    val v = if (pos < limit) outBuf.get(pos).toInt() and 0xFF else 128
                                    sum += (v - 128) / 128f
                                    pos += 1
                                }
                                mono[f] = sum / channels
                            }
                        }
                        else -> {
                            for (f in 0 until frames) {
                                var sum = 0f
                                for (c in 0 until channels) {
                                    val v = if (pos + 2 <= limit) outBuf.getShort(pos).toInt() else 0
                                    sum += v / 32768f
                                    pos += 2
                                }
                                mono[f] = sum / channels
                            }
                        }
                    }
                    if (frames > 0) resampler.feed(mono, frames)
                }
                decoder.releaseOutputBuffer(outIdx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
            resampler.flush()
        } finally {
            codec?.let { runCatching { it.stop() }; runCatching { it.release() } }
            runCatching { extractor.release() }
        }
    }

    /**
     * Stream raw little-endian 16-bit mono 16 kHz PCM (the temporary dictation file) to [sink]
     * without loading the whole recording into memory.
     */
    fun readPcm16Mono(
        file: File,
        cancelled: () -> Boolean = { false },
        sink: (FloatArray, Int) -> Unit,
    ) {
        val bytes = ByteArray(16 * 1024)
        val out = FloatArray(bytes.size / 2)
        file.inputStream().use { input ->
            while (true) {
                if (cancelled()) return
                var n = 0
                while (n < bytes.size) {
                    val read = input.read(bytes, n, bytes.size - n)
                    if (read < 0) break
                    n += read
                }
                if (n < 2) break
                val samples = n / 2
                var bi = 0
                for (i in 0 until samples) {
                    val lo = bytes[bi++].toInt() and 0xFF
                    val hi = bytes[bi++].toInt()
                    out[i] = ((hi shl 8) or lo).toShort() / 32768f
                }
                sink(out, samples)
                if (n < bytes.size) break
            }
        }
    }

    /** Streaming linear-interpolation resampler for mono float PCM. */
    private class Resampler(rateIn: Int, rateOut: Int, private val sink: (FloatArray, Int) -> Unit) {
        private val step = rateIn.toDouble() / rateOut.toDouble()
        private var buf = FloatArray(4096)
        private var len = 0
        private var pos = 0.0
        private val out = FloatArray(4096)
        private var outLen = 0

        fun feed(input: FloatArray, count: Int) {
            if (count <= 0) return
            if (len + count > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + count))
            input.copyInto(buf, len, 0, count)
            len += count
            var i = pos.toInt()
            while (i + 1 < len) {
                val frac = (pos - i).toFloat()
                val a = buf[i]
                val b = buf[i + 1]
                out[outLen++] = a + (b - a) * frac
                if (outLen == out.size) emit()
                pos += step
                i = pos.toInt()
            }
            val drop = pos.toInt().coerceAtMost(len)
            if (drop > 0) {
                val remain = len - drop
                if (remain > 0) buf.copyInto(buf, 0, drop, len)
                len = remain
                pos -= drop
            }
        }

        fun flush() {
            if (outLen > 0) emit()
        }

        private fun emit() {
            if (outLen > 0) {
                sink(out.copyOf(outLen), outLen)
                outLen = 0
            }
        }
    }
}
