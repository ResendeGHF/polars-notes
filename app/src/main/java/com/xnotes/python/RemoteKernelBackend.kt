package com.xnotes.python

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * UI-process proxy for the isolated Python worker. It binds to [PythonWorkerService] in
 * `android:process=":python"` on demand and never loads the interpreter into the UI process.
 */
class RemoteKernelBackend(context: Context) : KernelBackend {
    private val appContext = context.applicationContext
    private val lock = Any()

    @Volatile private var worker: IPythonWorker? = null
    @Volatile private var bound = false
    @Volatile private var expectingShutdown = false
    @Volatile private var connecting: CountDownLatch? = null

    /** Invoked (on the main thread) when the worker dies while the engine should be running. */
    var onDied: (() -> Unit)? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val next = IPythonWorker.Stub.asInterface(service)
            worker = next
            connecting?.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            val wasExpected = expectingShutdown
            worker = null
            connecting?.countDown()
            synchronized(lock) {
                if (bound) {
                    runCatching { appContext.unbindService(this) }
                    bound = false
                }
            }
            if (!wasExpected) runCatching { onDied?.invoke() }
        }

        override fun onBindingDied(name: ComponentName?) {
            onServiceDisconnected(name)
        }

        override fun onNullBinding(name: ComponentName?) {
            onServiceDisconnected(name)
        }
    }

    private fun requireWorker(timeoutMs: Long = 20_000L): IPythonWorker {
        worker?.let { if (!expectingShutdown) return it }
        val latch: CountDownLatch
        synchronized(lock) {
            worker?.let { if (!expectingShutdown) return it }
            expectingShutdown = false
            if (!bound) {
                latch = CountDownLatch(1)
                connecting = latch
                val intent = Intent(appContext, PythonWorkerService::class.java)
                val ok = runCatching {
                    appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                }.getOrDefault(false)
                if (!ok) {
                    connecting = null
                    throw IllegalStateException("Unable to start the Python worker process")
                }
                bound = true
            } else {
                latch = connecting ?: CountDownLatch(1).also { connecting = it }
            }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return worker ?: throw IllegalStateException("Python worker process did not start")
    }

    private fun unbind() {
        synchronized(lock) {
            if (bound) {
                runCatching { appContext.unbindService(connection) }
                bound = false
            }
            connecting = null
            worker = null
        }
    }

    override fun start(configDir: File, cacheDir: File, packagesDir: File) {
        val w = requireWorker()
        val error = w.start(configDir.absolutePath, cacheDir.absolutePath, packagesDir.absolutePath)
        if (error.isNotBlank()) throw IllegalStateException(error)
        val limits = com.xnotes.platform.WorkerMemoryPolicy.python(appContext)
        runCatching { w.setMemoryLimit(limits.softMb, limits.hardMb) }
        runCatching { w.ping() }
    }

    override fun reloadPackages(packagesDir: File): String =
        runCatching { requireWorker().reloadPackages(packagesDir.absolutePath) }.getOrDefault("{\"ok\":true}")

    override fun execute(sessionId: String, code: String, sandboxPath: String): String =
        requireWorker().execute(sessionId, code, sandboxPath)

    override fun cancel(sessionId: String): Boolean =
        runCatching { worker?.cancel(sessionId) ?: false }.getOrDefault(false)

    override fun reset(sessionId: String, sandboxPath: String): String =
        runCatching { requireWorker().reset(sessionId, sandboxPath) }.getOrDefault("{\"ok\":true}")

    override fun drop(sessionId: String): String =
        runCatching { worker?.drop(sessionId) ?: "{\"ok\":true}" }.getOrDefault("{\"ok\":true}")

    override fun shutdown(): String {
        val w = worker
        expectingShutdown = true
        val result = runCatching { w?.shutdown() ?: "{\"ok\":true}" }.getOrDefault("{\"ok\":true}")
        unbind()
        return result
    }

    override fun memory(): String = runCatching { worker?.memory() ?: "{}" }.getOrDefault("{}")
}
