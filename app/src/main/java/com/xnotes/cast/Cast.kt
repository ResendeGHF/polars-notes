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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import kotlin.coroutines.resume
import kotlin.math.roundToInt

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

    fun start() {
        stop()
        val ctx = context ?: run { failed = true; return }
        val host = localAddress()
        val server = CastServer(CastServer.viewerPage(ctx.getString(R.string.cast_ended), ctx.getString(R.string.cast_viewer_hint))) { n ->
            main.post { viewers = n }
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
        liveBitmap = null
    }

    private suspend fun run(server: CastServer) {
        val buffer = ByteArrayOutputStream(128 * 1024)
        var shownShot: ScreenShot? = null
        var spareShot: ScreenShot? = null
        while (true) {
            val started = SystemClock.elapsedRealtime()
            val editor = pane()
            if (viewers > 0 && !covered && editor.noteOpen) {
                if (wholePage && !editor.canvasOpen) {
                    val frame = page(editor)
                    if (frame != null) {
                        val jpeg = withContext(Dispatchers.Default) {
                            buffer.reset()
                            frame.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, buffer)
                            buffer.toByteArray()
                        }
                        server.show(jpeg)
                    }
                } else {
                    val shot = captureScreen(editor, spareShot)
                    if (shot != null) {
                        spareShot = null
                        val (same, jpeg) = withContext(Dispatchers.Default) {
                            val same = shownShot?.out?.sameAs(shot.out) == true
                            if (same) true to null else {
                                buffer.reset()
                                shot.out.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, buffer)
                                false to buffer.toByteArray()
                            }
                        }
                        if (same) {
                            spareShot = shot
                        } else {
                            server.show(jpeg!!)
                            val old = shownShot
                            shownShot = shot
                            spareShot = old?.takeIf { it.matches(shot.width, shot.height, shot.layered) }
                        }
                    }
                }
            }
            // Pace by frame start so capture and encoding time is part of the budget; a slow frame
            // drops straight into the next latest one instead of accumulating lag.
            val elapsed = SystemClock.elapsedRealtime() - started
            delay((FRAME_MS - elapsed).coerceAtLeast(1L))
        }
    }

    // --- the whole page ---

    /** What the last page frame was of; the same again needs no new one. */
    private data class PageShot(val page: Page, val content: Int, val thumbs: Int, val rotation: Int, val inkPoints: Int)

    private var lastPage: PageShot? = null
    private var pageBitmap: Bitmap? = null
    private var liveBitmap: Bitmap? = null

    private suspend fun page(editor: Editor): Bitmap? {
        val state = editor.state
        val index = state.currentPageIndex()
        val page = state.document.pages.getOrNull(index) ?: return null
        val live = editor.controller.liveStrokeForCast()?.takeIf { it.first == index }?.second
        val shot = PageShot(page, editor.contentVersion, editor.pdfThumbTick, state.rotationDeg, live?.sampleCount ?: 0)
        val last = lastPage
        if (shot == last) return null
        val base = pageBitmap?.takeIf { shot.copy(inkPoints = 0) == last?.copy(inkPoints = 0) }
            ?: editor.castPage(page, LONG_PX) ?: return null
        pageBitmap = base
        lastPage = shot
        if (live == null) return base
        val scale = base.width / state.displayW(page)
        return withContext(Dispatchers.Default) {
            val out = liveBitmap?.takeIf {
                !it.isRecycled && it.width == base.width && it.height == base.height
            } ?: Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888).also { liveBitmap = it }
            val canvas = Canvas(out)
            canvas.drawBitmap(base, 0f, 0f, null)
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
        lastPage = null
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
        if (!copied { PixelCopy.request(window, inWindow, shot.top, it, main) }) return null
        if (layered) {
            val under = shot.under ?: return null
            if (!copied { PixelCopy.request(canvas!!.view, clear, under, it, main) }) return null
            Canvas(under).drawBitmap(shot.top, 0f, 0f, null)
        }
        return shot
    }

    private fun clear(area: View, left: Double, top: Double, right: Double, bottom: Double) =
        Rect(left.roundToInt(), top.roundToInt(), area.width - right.roundToInt(), area.height - bottom.roundToInt())

    private suspend fun copied(request: (PixelCopy.OnPixelCopyFinishedListener) -> Unit): Boolean = suspendCancellableCoroutine { done ->
        try {
            request { done.resume(it == PixelCopy.SUCCESS) }
        } catch (_: IllegalArgumentException) { // the window or the surface is gone
            done.resume(false)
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

    private companion object {
        const val LONG_PX = 1280
        const val JPEG_QUALITY = 80
        const val FRAME_MS = 50L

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
