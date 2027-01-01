package com.xnotes.platform

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owns the bundled Lean 4 LSP process inside `android:process=":lean"`. The studio UI only sends
 * document operations and receives [LeanLspState] snapshots, so a Lean crash or an Android LMK
 * kill cannot take the editor, notes or unsaved source with it.
 */
class LeanWorkerService : Service() {
    private var runtime: LeanLocalRuntime.Session? = null
    private var client: LeanLspClient? = null
    private var callback: ILeanWorkerCallback? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val binder = object : ILeanWorker.Stub() {
        override fun setCallback(callback: ILeanWorkerCallback?) {
            this@LeanWorkerService.callback = callback
        }

        @Synchronized
        override fun start(
            documentUri: String,
            text: String,
            line: Int,
            character: Int,
            mathlibLibPath: String?,
        ) {
            generation.incrementAndGet()
            closeLocked()
            val extra = mathlibLibPath?.takeIf { it.isNotBlank() }?.let { File(it) }
            val opened = runCatching { LeanLocalRuntime.start(applicationContext, extra) }.getOrNull()
            if (opened == null) {
                emit(LeanLspState("error", message = "Built-in Lean 4 runtime failed to start"))
                return
            }
            runtime = opened
            val lsp = LeanLspClient.local(opened) { state -> emit(state) }
            client = lsp
            lsp.start(documentUri, text, line, character)
        }

        @Synchronized
        override fun updateDocument(text: String, line: Int, character: Int) {
            client?.updateDocument(text, line, character)
        }

        @Synchronized
        override fun updateCursor(line: Int, character: Int) {
            client?.updateCursor(line, character)
        }

        @Synchronized
        override fun close() {
            closeLocked()
            // Keep the isolated process warm for a moment (file switches reuse it), then release
            // its memory when the user has really left the studio.
            val token = generation.incrementAndGet()
            mainHandler.postDelayed({ if (generation.get() == token) leaveProcess() }, IDLE_SHUTDOWN_MS)
        }
    }

    private fun emit(state: LeanLspState) {
        val cb = callback ?: return
        runCatching { cb.onState(LeanLspStateCodec.encode(state)) }
            .onFailure { Log.w(TAG, "Lean worker callback failed", it) }
    }

    private fun closeLocked() {
        runCatching { client?.close() }
        runCatching { runtime?.close() }
        client = null
        runtime = null
    }

    private fun leaveProcess() {
        stopSelf()
        mainHandler.postDelayed({ Process.killProcess(Process.myPid()) }, 250)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    @Synchronized
    override fun onDestroy() {
        closeLocked()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LeanWorkerService"
        private const val IDLE_SHUTDOWN_MS = 5_000L
        private val generation = AtomicInteger(0)
    }
}
