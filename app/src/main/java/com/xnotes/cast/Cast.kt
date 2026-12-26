package com.xnotes.cast

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xnotes.R
import com.xnotes.core.model.Page
import com.xnotes.platform.AndroidRenderer
import com.xnotes.ui.Editor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Pick the next JPEG quality from how long the last encode took, keeping the stream responsive. */
internal fun nextCastQuality(current: Int, encodeMs: Long): Int = when {
    encodeMs > 46L -> (current - 6).coerceAtLeast(Cast.JPEG_QUALITY_MIN)
    encodeMs < 16L -> (current + 2).coerceAtMost(Cast.JPEG_QUALITY_MAX)
    else -> current
}

/** Casts the note in front to browsers on the local network, as the whole page or as it is on screen. */
@Stable
class Cast internal constructor(private val context: Context?, private val pane: () -> Editor) {

    /** What a browser opens to watch, or null while nothing is cast. */
    var url by mutableStateOf<String?>(null)
        private set

    var viewers by mutableIntStateOf(0)
        private set

    /** The last [start] found no network to cast on. */
    var failed by mutableStateOf(false)
        private set

    /** The page in view, whole, instead of what the screen shows. An infinite canvas is always cast as shown. */
    var wholePage by mutableStateOf(true)

    /** Something that is not the note covers it, so viewers keep the last frame. */
    var covered = false

    private val main: Handler by lazy { Handler(Looper.getMainLooper()) }
    private var server: CastServer? = null
    private var job: Job? = null
    /** Wakes the capture loop when a viewer joins or an encode finishes, instead of polling blindly. */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    fun start() {
        stop()
        val ctx = context ?: run { failed = true; return }
        val host = localAddress()
        val server = CastServer(CastServer.viewerPage(ctx.getString(R.string.cast_ended), ctx.getString(R.string.cast_viewer_hint))) { n ->
            main.post {
                viewers = n
                wake.trySend(Unit)
            }
        }
        failed = host == null || try {
            server.start(host)
            false
        } catch (_: IOException) {
            true
        }
        if (failed || host == null) return
        this.server = server
        url = "http://${host.hostAddress}:${server.port}"
        job = CoroutineScope(Dispatchers.Main).launch { run(server) }
    }

    fun stop() {
        job?.cancel()
        job = null
        server?.stop()
        server = null
        url = null
        failed = false
        viewers = 0
        lastPage = null
        pageBitmap = null
        detachWindowObserver()
    }

    /** One compressed JPEG waiting to be handed to the server, or null when compression failed. */
    private class Encoded(val bytes: ByteArray?, val elapsedMs: Long)

    /**
     * Single background encoder. Two capture buffers let the next frame be copied while the
     * previous one compresses; the buffer is only reset once that job has finished reading it.
     * [onDone] wakes the capture loop the moment compression completes so the newest frame does
     * not wait out the rest of the frame budget. Quality is chosen per frame so slow devices
     * automatically trade a little detail for responsiveness.
     */
    private class Encoder(private val scope: CoroutineScope, private val onDone: () -> Unit) {
        private val buffer = ByteArrayOutputStream(128 * 1024)
        private var active: Deferred<Encoded?>? = null

        fun start(bitmap: Bitmap, quality: Int) {
            if (active != null) return
            val job = scope.async(Dispatchers.Default) {
                val t0 = SystemClock.elapsedRealtime()
                val bytes = try {
                    buffer.reset()
                    if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, buffer)) buffer.toByteArray() else null
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                Encoded(bytes, SystemClock.elapsedRealtime() - t0)
            }
            active = job
            job.invokeOnCompletion { onDone() }
        }

        /** Returns the finished encode exactly once, or null while still working (or idle). */
        suspend fun poll(): Encoded? {
            val job = active ?: return null
            if (!job.isCompleted) return null
            active = null
            return try {
                job.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }

        /** Wait out a stale in-flight encode (on a mode switch) and drop its result. */
        suspend fun discard() {
            val job = active ?: return
            active = null
            try {
                job.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // A dropped frame is not an error; the next capture publishes the newest state.
            }
        }
    }

    private class ScreenStamp(val window: Long, val canvas: Long, val ink: Long)

    private var windowObserverRoot: View? = null
    private var windowObserver: ViewTreeObserver? = null
    private var windowFrames = 0L
    private val onWindowDraw = ViewTreeObserver.OnDrawListener { windowFrames++ }

    /** Note every software/compose window draw. GL and wet-ink surfaces report their own stamps. */
    private fun watchWindow(root: View) {
        val observer = root.viewTreeObserver
        if (windowObserver === observer && windowObserverRoot === root && observer.isAlive) return
        detachWindowObserver()
        if (!observer.isAlive) return
        observer.addOnDrawListener(onWindowDraw)
        windowObserver = observer
        windowObserverRoot = root
        // The first capture after attaching must run even if no draw has happened since the cast started.
        windowFrames++
    }

    private fun detachWindowObserver() {
        windowObserver?.takeIf { it.isAlive }?.let { observer ->
            runCatching { observer.removeOnDrawListener(onWindowDraw) }
        }
        windowObserver = null
        windowObserverRoot = null
    }

    private suspend fun run(server: CastServer) = coroutineScope {
        val encoder = Encoder(this) { wake.trySend(Unit) }
        var encodeKind = ENCODE_NONE
        var quality = JPEG_QUALITY
        // Drop any wake token left over from starting; the loop still captures once immediately.
        while (wake.tryReceive().isSuccess) { /* drain */ }

        // Screen capture keeps two reusable surfaces. The newest accepted frame may be compressing
        // in the background while the other captures the next shot; if that next shot differs it is
        // held as pending until the encoder frees up.
        var screenShown: ScreenShot? = null
        var screenSpare: ScreenShot? = null
        var screenPending = false
        var serverHasScreen = false
        var lastScreenStamp: ScreenStamp? = null

        // Whole-page capture similarly double-buffers its composited output while encoding.
        var pageShown: Bitmap? = null
        var pageSpare: Bitmap? = null
        var pagePending = false

        while (true) {
            val started = SystemClock.elapsedRealtime()

            val finished = encoder.poll()
            if (finished != null) {
                quality = nextCastQuality(quality, finished.elapsedMs)
                when (encodeKind) {
                    ENCODE_SCREEN -> {
                        val bytes = finished.bytes
                        if (bytes != null) {
                            server.show(bytes)
                            serverHasScreen = true
                        } else {
                            serverHasScreen = false
                            lastScreenStamp = null
                        }
                        encodeKind = ENCODE_NONE
                        if (screenPending) {
                            val old = screenShown
                            screenShown = screenSpare
                            screenSpare = old
                            screenPending = false
                            val next = screenShown
                            if (next != null) {
                                encoder.start(next.out, quality)
                                encodeKind = ENCODE_SCREEN
                            }
                        }
                    }
                    ENCODE_PAGE -> {
                        val bytes = finished.bytes
                        if (bytes != null) {
                            server.show(bytes)
                            serverHasScreen = false
                        } else {
                            lastPage = null
                        }
                        encodeKind = ENCODE_NONE
                        if (pagePending) {
                            val old = pageShown
                            pageShown = pageSpare
                            pageSpare = old
                            pagePending = false
                            val next = pageShown
                            if (next != null) {
                                encoder.start(next, quality)
                                encodeKind = ENCODE_PAGE
                            }
                        }
                    }
                }
            }

            val editor = pane()
            val streaming = viewers > 0 && !covered && editor.noteOpen
            val pageMode = streaming && wholePage && !editor.canvasOpen
            val screenMode = streaming && !pageMode

            if (!streaming || pageMode) {
                if (encodeKind == ENCODE_SCREEN) {
                    encoder.discard()
                    encodeKind = ENCODE_NONE
                    screenPending = false
                    serverHasScreen = false
                    lastScreenStamp = null
                }
            }
            if (!streaming || screenMode) {
                if (encodeKind == ENCODE_PAGE) {
                    encoder.discard()
                    encodeKind = ENCODE_NONE
                    pagePending = false
                    lastPage = null
                }
            }
            if (!streaming) {
                screenPending = false
                pagePending = false
                lastScreenStamp = null
                serverHasScreen = false
                lastPage = null
            }
            // Drop the other mode's capture surfaces when switching, so casting does not hold both
            // page bitmaps and screen pairs in memory at once.
            if (pageMode && screenShown != null) {
                screenShown = null
                screenSpare = null
                screenPending = false
                lastScreenStamp = null
                serverHasScreen = false
            }
            if (screenMode && pageShown != null) {
                pageShown = null
                pageSpare = null
                pagePending = false
            }

            if (pageMode) {
                if (!pagePending) {
                    val frame = page(editor, if (pageShown == null) null else pageSpare)
                    if (frame != null) {
                        if (pageShown == null) {
                            pageShown = frame
                            encoder.start(frame, quality)
                            encodeKind = ENCODE_PAGE
                        } else {
                            pageSpare = frame
                            if (encodeKind == ENCODE_NONE) {
                                val old = pageShown
                                pageShown = pageSpare
                                pageSpare = old
                                encoder.start(pageShown!!, quality)
                                encodeKind = ENCODE_PAGE
                            } else {
                                pagePending = true
                            }
                        }
                    }
                }
            } else if (screenMode) {
                lastPage = null
                pageBitmap = null
                if (!screenPending) {
                    val canvas = editor.castCanvas?.takeIf { editor.canvasOpen }
                    val area: View = canvas?.surfaces ?: editor.surfaces
                    watchWindow(area.rootView)
                    val stamp = ScreenStamp(
                        window = windowFrames,
                        canvas = canvas?.view?.frameStamp ?: 0L,
                        ink = canvas?.pad?.frameStamp ?: 0L,
                    )
                    val changed = stamp != lastScreenStamp
                    val needsPublish = !serverHasScreen && encodeKind != ENCODE_SCREEN
                    if (changed || needsPublish) {
                        val reuse = if (screenShown == null) null else screenSpare
                        val shot = captureScreen(editor, reuse)
                        if (shot != null) {
                            lastScreenStamp = stamp
                            val compare = screenShown != null && (serverHasScreen || encodeKind == ENCODE_SCREEN)
                            val same = if (compare) {
                                withContext(Dispatchers.Default) { screenShown!!.out.sameAs(shot.out) }
                            } else false
                            if (same) {
                                screenSpare = shot
                            } else if (screenShown == null) {
                                screenShown = shot
                                screenSpare = null
                                encoder.start(shot.out, quality)
                                encodeKind = ENCODE_SCREEN
                            } else if (encodeKind == ENCODE_NONE) {
                                screenSpare = shot
                                val old = screenShown
                                screenShown = screenSpare
                                screenSpare = old
                                val next = screenShown!!
                                encoder.start(next.out, quality)
                                encodeKind = ENCODE_SCREEN
                            } else {
                                screenSpare = shot
                                screenPending = true
                            }
                        }
                    }
                }
            } else {
                lastPage = null
            }

            // Pace by frame start so capture and encoding time is part of the budget; a slow frame
            // drops straight into the next latest one instead of accumulating lag. Wait on the wake
            // channel so a viewer joining or an encode completing is handled immediately.
            val elapsed = SystemClock.elapsedRealtime() - started
            val budget = when {
                !streaming -> IDLE_MS
                pageMode -> PAGE_FRAME_MS
                else -> SCREEN_FRAME_MS
            }
            withTimeoutOrNull((budget - elapsed).coerceAtLeast(1L)) { wake.receive() }
        }
    }

    // --- the whole page ---

    /** What the last page frame was of; the same again needs no new one. */
    private data class PageShot(
        val page: Page,
        val content: Int,
        val thumbs: Int,
        val rotation: Int,
        val inkPoints: Int,
        val tipX: Double,
        val tipY: Double,
    )

    private var lastPage: PageShot? = null
    private var pageBitmap: Bitmap? = null

    private suspend fun page(editor: Editor, reuse: Bitmap?): Bitmap? {
        val state = editor.state
        val index = state.currentPageIndex()
        val page = state.document.pages.getOrNull(index) ?: return null
        val live = editor.controller.liveStrokeForCast()?.takeIf { it.first == index }?.second
        val tip = live?.tip
        val shot = PageShot(
            page = page,
            content = editor.contentVersion,
            thumbs = editor.pdfThumbTick,
            rotation = state.rotationDeg,
            inkPoints = live?.sampleCount ?: 0,
            tipX = tip?.x ?: 0.0,
            tipY = tip?.y ?: 0.0,
        )
        if (shot == lastPage) return null
        val baseKey = shot.copy(inkPoints = 0, tipX = 0.0, tipY = 0.0)
        val lastBaseKey = lastPage?.copy(inkPoints = 0, tipX = 0.0, tipY = 0.0)
        val base = pageBitmap?.takeIf { baseKey == lastBaseKey } ?: editor.castPage(page, LONG_PX) ?: return null
        pageBitmap = base
        lastPage = shot
        // A still page is already in the encoded bitmap: no full-page copy needed. Only a live
        // wet stroke needs a composited frame layered over the cached base.
        if (live == null) return base
        return withContext(Dispatchers.Default) {
            val out = reuse?.takeIf { !it.isRecycled && it.width == base.width && it.height == base.height }
                ?: Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawBitmap(base, 0f, 0f, null)
            val scale = base.width / state.displayW(page)
            val r = AndroidRenderer(canvas)
            r.scale(scale, scale)
            state.applyPageTransform(r, page)
            live.paint(r)
            out
        }
    }

    // --- what the screen shows ---

    /** One reusable capture surface pair for the browser stream; alternating two keeps the last frame for comparison. */
    private class ScreenShot(val width: Int, val height: Int, val layered: Boolean) {
        val top: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val under: Bitmap? = if (layered) Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) else null
        val out: Bitmap = under ?: top
        fun matches(w: Int, h: Int, layered: Boolean): Boolean = width == w && height == h && this.layered == layered
    }

    private suspend fun captureScreen(editor: Editor, reuse: ScreenShot?): ScreenShot? {
        val canvas = editor.castCanvas?.takeIf { editor.canvasOpen }
        val area: View = canvas?.surfaces ?: editor.surfaces
        val window = window() ?: return null
        if (!area.isShown || area.windowVisibility != View.VISIBLE) return null
        // Only what the toolbar leaves uncovered.
        val clear = canvas?.viewport?.let { clear(area, it.insetLeft, it.insetTop, it.insetRight, it.insetBottom) }
            ?: editor.state.let { clear(area, it.insetLeft, it.insetTop, it.insetRight, it.insetBottom) }
        if (clear.width() <= 0 || clear.height() <= 0) return null
        val at = IntArray(2).also(area::getLocationInWindow)
        val inWindow = Rect(clear).apply { offset(at[0], at[1]) }
        val scale = (LONG_PX.toFloat() / maxOf(clear.width(), clear.height())).coerceAtMost(1f)
        val w = (clear.width() * scale).roundToInt().coerceAtLeast(1)
        val h = (clear.height() * scale).roundToInt().coerceAtLeast(1)
        val layered = canvas != null
        val shot = reuse?.takeIf { it.matches(w, h, layered) } ?: ScreenShot(w, h, layered)
        if (layered) {
            val under = shot.under ?: return null
            // The auto canvas is a surface of its own showing through the window's hole: read both
            // layers at once instead of paying two serial round trips through SurfaceFlinger.
            val copied = copiedPair(
                first = { PixelCopy.request(window, inWindow, shot.top, it, main) },
                second = { PixelCopy.request(canvas!!.view, clear, under, it, main) },
            )
            if (!copied) return null
            withContext(Dispatchers.Default) {
                Canvas(under).drawBitmap(shot.top, 0f, 0f, null)
            }
        } else {
            if (!copied { PixelCopy.request(window, inWindow, shot.top, it, main) }) return null
        }
        return shot
    }

    private fun clear(area: View, left: Double, top: Double, right: Double, bottom: Double) =
        Rect(left.roundToInt(), top.roundToInt(), area.width - right.roundToInt(), area.height - bottom.roundToInt())

    private suspend fun copied(request: (PixelCopy.OnPixelCopyFinishedListener) -> Unit): Boolean =
        suspendCancellableCoroutine { done ->
            var finished = false
            done.invokeOnCancellation { finished = true }
            try {
                request { result ->
                    if (!finished) {
                        finished = true
                        done.resume(result == PixelCopy.SUCCESS)
                    }
                }
            } catch (_: IllegalArgumentException) { // the window or the surface is gone
                if (!finished) {
                    finished = true
                    done.resume(false)
                }
            }
        }

    private suspend fun copiedPair(
        first: (PixelCopy.OnPixelCopyFinishedListener) -> Unit,
        second: (PixelCopy.OnPixelCopyFinishedListener) -> Unit,
    ): Boolean = suspendCancellableCoroutine { done ->
        var left = 2
        var ok = true
        var finished = false
        done.invokeOnCancellation { finished = true }
        fun finish(result: Int) {
            if (finished) return
            if (result != PixelCopy.SUCCESS) ok = false
            left--
            if (left == 0) {
                finished = true
                done.resume(ok)
            }
        }
        try {
            first(::finish)
            second(::finish)
        } catch (_: IllegalArgumentException) { // either surface went away
            if (!finished) {
                finished = true
                done.resume(false)
            }
        }
    }

    private fun window(): Window? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) return c.window
            c = c.baseContext
        }
        return null
    }

    internal companion object {
        // Responsiveness beats raw pixel count on a live network stream: 1280 px long side is
        // sharp on a browser while staying fast on mobile hardware.
        const val LONG_PX = 1280
        const val JPEG_QUALITY = 78
        internal const val JPEG_QUALITY_MIN = 62
        internal const val JPEG_QUALITY_MAX = 82
        const val SCREEN_FRAME_MS = 50L
        const val PAGE_FRAME_MS = 66L
        const val IDLE_MS = 120L
        const val ENCODE_NONE = 0
        const val ENCODE_SCREEN = 1
        const val ENCODE_PAGE = 2

        /** This device's address on the network it shares with others, Wi-Fi before any other. */
        fun localAddress(): InetAddress? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .sortedBy { !it.name.startsWith("wlan") }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        }.getOrNull()
    }
}
