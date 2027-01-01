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
 * document operations and receives state/memory/definition callbacks, so a Lean crash, memory
 * guard stop or Android LMK kill cannot take the editor, notes or unsaved source with it.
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
            mathlibSrcPath: String?,
        ) {
            generation.incrementAndGet()
            monitorGeneration.incrementAndGet()
            closeRuntimeOnly()
            val lib = mathlibLibPath?.takeIf { it.isNotBlank() }?.let { File(it) }
            val src = mathlibSrcPath?.takeIf { it.isNotBlank() }?.let { File(it) }
            val limits = WorkerMemoryPolicy.lean(applicationContext)
            val opened = runCatching {
                LeanLocalRuntime.start(
                    applicationContext,
                    extraLeanPath = lib,
                    sourceLeanPath = src,
                    memoryLimitMb = limits.leanCapMb,
                    maxHeartbeats = limits.maxHeartbeats,
                )
            }.getOrNull()
            if (opened == null) {
                emit(LeanLspState("error", message = "Built-in Lean 4 runtime failed to start"))
                return
            }
            runtime = opened
            val lsp = LeanLspClient.local(
                opened,
                { state -> emit(state) },
                { definition -> emitDefinition(definition) },
            )
            client = lsp
            lsp.start(documentUri, text, line, character)
            val token = monitorGeneration.incrementAndGet()
            startMemoryMonitor(token, opened.pid, limits)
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
        override fun requestDefinition(line: Int, character: Int) {
            client?.requestDefinition(line, character)
        }

        @Synchronized
        override fun close() {
            monitorGeneration.incrementAndGet()
            closeRuntimeOnly()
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

    private fun emitMemory(memory: LeanWorkerMemory) {
        val cb = callback ?: return
        runCatching { cb.onMemory(LeanWorkerMemoryCodec.encode(memory)) }
            .onFailure { Log.w(TAG, "Lean memory callback failed", it) }
    }

    private fun emitDefinition(definition: LeanDefinitionLocation?) {
        val cb = callback ?: return
        runCatching { cb.onDefinition(LeanDefinitionCodec.encode(definition)) }
            .onFailure { Log.w(TAG, "Lean definition callback failed", it) }
    }

    private fun startMemoryMonitor(token: Int, rootPid: Long, limits: LeanMemoryLimits) {
        if (rootPid <= 0L) return
        Thread({
            while (monitorGeneration.get() == token) {
                try {
                    Thread.sleep(1_500L)
                } catch (_: InterruptedException) {
                    break
                }
                if (monitorGeneration.get() != token) break
                val mem = LeanProcessMemory.readTree(rootPid)
                if (mem.processes == 0) break
                val reached = mem.pssBytes >= limits.hardKillBytes
                val warning = reached || mem.pssBytes >= limits.softWarnBytes
                emitMemory(
                    LeanWorkerMemory(
                        pssBytes = mem.pssBytes,
                        anonBytes = mem.anonBytes,
                        rssBytes = mem.rssBytes,
                        softLimitBytes = limits.softWarnBytes,
                        hardLimitBytes = limits.hardKillBytes,
                        warning = warning,
                        limitReached = reached,
                        processes = mem.processes,
                    ),
                )
                if (reached) {
                    if (monitorGeneration.compareAndSet(token, token + 1)) {
                        closeRuntimeOnly()
                        val usedMb = mem.pssBytes / (1024L * 1024L)
                        emit(LeanLspState("error", message = "Lean stopped: memory limit exceeded ($usedMb MB)"))
                        val killToken = generation.incrementAndGet()
                        mainHandler.postDelayed({ if (generation.get() == killToken) leaveProcess() }, IDLE_SHUTDOWN_MS)
                    }
                    break
                }
            }
        }, "lean-memory-monitor").apply {
            isDaemon = true
            start()
        }
    }

    private fun closeRuntimeOnly() {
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
        monitorGeneration.incrementAndGet()
        closeRuntimeOnly()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LeanWorkerService"
        private const val IDLE_SHUTDOWN_MS = 5_000L
        private val generation = AtomicInteger(0)
        private val monitorGeneration = AtomicInteger(0)
    }
}
