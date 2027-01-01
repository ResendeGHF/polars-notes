package com.xnotes.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Studio-side handle for the isolated built-in Lean worker. Starts [LeanWorkerService] on demand
 * and forwards document updates; the LSP client itself lives in the `:lean` process.
 */
class RemoteLeanSession(
    context: Context,
    private val mathlibLibPath: String?,
    private val mathlibSrcPath: String? = null,
    private val onMemory: (LeanWorkerMemory) -> Unit = {},
    private val onDefinition: (LeanDefinitionLocation?) -> Unit = {},
    private val listener: (LeanLspState) -> Unit,
) : LeanSession {
    private val appContext = context.applicationContext
    private val lock = Any()

    @Volatile private var worker: ILeanWorker? = null
    @Volatile private var bound = false
    @Volatile private var closed = false
    @Volatile private var started = false
    private val registered = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var connecting: CountDownLatch? = null
    private var initialText = ""
    private var latestText = ""
    private var latestLine = 0
    private var latestChar = 0

    private val callback = object : ILeanWorkerCallback.Stub() {
        override fun onState(stateJson: String) {
            if (closed) return
            runCatching { listener(LeanLspStateCodec.decode(stateJson)) }
        }

        override fun onMemory(memoryJson: String) {
            if (closed) return
            runCatching { onMemory(LeanWorkerMemoryCodec.decode(memoryJson)) }
        }

        override fun onDefinition(definitionJson: String) {
            if (closed) return
            runCatching { onDefinition(LeanDefinitionCodec.decode(definitionJson)) }
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val next = ILeanWorker.Stub.asInterface(service)
            worker = next
            runCatching { next?.setCallback(callback) }
            connecting?.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            worker = null
            started = false
            connecting?.countDown()
            synchronized(lock) {
                if (bound) {
                    runCatching { appContext.unbindService(this) }
                    bound = false
                }
            }
            if (!closed) {
                runCatching {
                    listener(
                        LeanLspState(
                            "error",
                            message = "Lean worker stopped (possibly due to device memory limits)",
                        ),
                    )
                }
            }
        }

        override fun onBindingDied(name: ComponentName?) = onServiceDisconnected(name)
        override fun onNullBinding(name: ComponentName?) = onServiceDisconnected(name)
    }

    private fun requireWorker(): ILeanWorker? {
        worker?.let { return it }
        val latch: CountDownLatch
        synchronized(lock) {
            if (closed) return null
            worker?.let { return it }
            latch = CountDownLatch(1)
            connecting = latch
            if (!bound) {
                val intent = Intent(appContext, LeanWorkerService::class.java)
                val ok = runCatching {
                    appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                }.getOrDefault(false)
                if (!ok) {
                    connecting = null
                    return null
                }
                bound = true
            }
        }
        latch.await(20_000L, TimeUnit.MILLISECONDS)
        return worker
    }

    override fun start(documentUri: String, text: String, line: Int, character: Int) {
        if (closed) return
        if (registered.compareAndSet(false, true)) LeanEngineState.sessionStarted()
        synchronized(lock) {
            initialText = text
            latestText = text
            latestLine = line
            latestChar = character
            started = false
        }
        thread(name = "xnotes-lean-worker-start", isDaemon = true) {
            val w = requireWorker()
            if (w == null) {
                if (!closed) listener(LeanLspState("error", message = "Lean worker process did not start"))
                return@thread
            }
            val result = runCatching {
                w.start(documentUri, initialText, line, character, mathlibLibPath, mathlibSrcPath)
            }
            if (result.isFailure) {
                if (!closed) {
                    val error = result.exceptionOrNull()
                    listener(LeanLspState("error", message = error?.message ?: "Lean worker failed to start"))
                }
                return@thread
            }
            val pending: Triple<String, Int, Int>?
            synchronized(lock) {
                started = true
                pending = if (latestText != initialText || latestLine != line || latestChar != character) {
                    Triple(latestText, latestLine, latestChar)
                } else null
            }
            pending?.let { (nextText, nextLine, nextChar) ->
                runCatching { w.updateDocument(nextText, nextLine, nextChar) }
            }
        }
    }

    override fun updateDocument(text: String, line: Int, character: Int) {
        val w: ILeanWorker?
        synchronized(lock) {
            if (closed) return
            latestText = text
            latestLine = line
            latestChar = character
            w = if (started) worker else null
        }
        if (w != null) runCatching { w.updateDocument(text, line, character) }
    }

    override fun requestDefinition(line: Int, character: Int) {
        val w: ILeanWorker?
        synchronized(lock) {
            if (closed) return
            w = if (started) worker else null
        }
        if (w != null) runCatching { w.requestDefinition(line, character) }
    }

    fun updateCursor(line: Int, character: Int) {
        val w: ILeanWorker?
        synchronized(lock) {
            if (closed) return
            latestLine = line
            latestChar = character
            w = if (started) worker else null
        }
        if (w != null) runCatching { w.updateCursor(line, character) }
    }

    override fun close() {
        if (closed) return
        closed = true
        if (registered.compareAndSet(true, false)) LeanEngineState.sessionClosed()
        val w = worker
        runCatching { w?.close() }
        worker = null
        val pending: CountDownLatch?
        synchronized(lock) {
            if (bound) {
                runCatching { appContext.unbindService(connection) }
                bound = false
            }
            pending = connecting
            connecting = null
        }
        pending?.countDown()
    }
}
