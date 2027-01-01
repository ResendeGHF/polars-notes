package com.xnotes.python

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
 * Owns Chaquopy inside `android:process=":python"`. The UI process never loads libpython,
 * NumPy, SciPy, SymPy or Matplotlib; if this process crashes or Android's LMK kills it, the
 * app's notes and the UI survive and the worker can be started again on demand.
 */
class PythonWorkerService : Service() {
    private val backend = ChaquopyKernelBackend()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var configDir: File? = null
    @Volatile private var hardLimitKb = 0L
    private val activeExecutions = AtomicInteger(0)

    private val binder = object : IPythonWorker.Stub() {
        override fun start(configDir: String, cacheDir: String, packagesDir: String): String =
            runCatching {
                generation.incrementAndGet()
                backend.context = applicationContext
                this@PythonWorkerService.configDir = java.io.File(configDir)
                runCatching { File(configDir, "worker_exit_reason").delete() }
                backend.start(java.io.File(configDir), java.io.File(cacheDir), java.io.File(packagesDir))
                ""
            }.getOrElse { t ->
                Log.w(TAG, "Python worker start failed", t)
                t.message ?: t.javaClass.simpleName
            }

        override fun setMemoryLimit(softMb: Int, hardMb: Int) {
            hardLimitKb = hardMb.coerceAtLeast(64).toLong() * 1024L
            runCatching { backend.setMemoryLimit(softMb.coerceAtLeast(32), hardMb.coerceAtLeast(64)) }
                .onFailure { Log.w(TAG, "Unable to install Python soft memory guard", it) }
        }

        override fun reloadPackages(packagesDir: String): String =
            runCatching { backend.reloadPackages(java.io.File(packagesDir)) }
                .getOrElse { "{\"ok\":false,\"error\":${org.json.JSONObject.quote(it.message ?: it.javaClass.simpleName)}}" }

        override fun execute(sessionId: String, code: String, sandboxPath: String): String {
            activeExecutions.incrementAndGet()
            try {
                return runCatching { backend.execute(sessionId, code, sandboxPath) }.getOrElse { t ->
                    org.json.JSONObject()
                        .put("ok", false)
                        .put("error", t.message ?: t.javaClass.simpleName)
                        .put("outputs", org.json.JSONArray())
                        .put("variables", org.json.JSONArray())
                        .toString()
                }
            } finally {
                activeExecutions.decrementAndGet()
            }
        }

        override fun cancel(sessionId: String): Boolean = runCatching { backend.cancel(sessionId) }.getOrDefault(false)

        override fun reset(sessionId: String, sandboxPath: String): String =
            runCatching { backend.reset(sessionId, sandboxPath) }
                .getOrElse { "{\"ok\":false,\"error\":${org.json.JSONObject.quote(it.message ?: it.javaClass.simpleName)}}" }

        override fun drop(sessionId: String): String =
            runCatching { backend.drop(sessionId) }
                .getOrElse { "{\"ok\":false,\"error\":${org.json.JSONObject.quote(it.message ?: it.javaClass.simpleName)}}" }

        override fun shutdown(): String {
            val result = runCatching { backend.shutdown() }
                .getOrElse { "{\"ok\":false,\"error\":${org.json.JSONObject.quote(it.message ?: it.javaClass.simpleName)}}" }
            // Let the Binder reply reach the UI, then release the whole interpreter's native memory.
            val token = generation.incrementAndGet()
            mainHandler.postDelayed({ if (generation.get() == token) leaveProcess() }, SHUTDOWN_GRACE_MS)
            return result
        }

        override fun memory(): String = runCatching { backend.memory() }.getOrDefault("{}")

        override fun ping() = Unit
    }

    override fun onCreate() {
        super.onCreate()
        // Hard watchdog independent of Python: if the interpreter is stuck inside a native C call
        // and cannot raise MemoryError, release the worker process so the UI can recover.
        Thread({
            while (true) {
                try {
                    Thread.sleep(500L)
                } catch (_: InterruptedException) {
                    break
                }
                val limit = hardLimitKb
                if (limit <= 0L || activeExecutions.get() <= 0) continue
                val rssKb = readRssKb()
                if (rssKb > limit) {
                    runCatching {
                        configDir?.let { File(it, "worker_exit_reason").writeText("Python memory limit exceeded") }
                    }
                    Log.w(TAG, "Python worker RSS ${rssKb}KB exceeded hard limit ${limit}KB")
                    Process.killProcess(Process.myPid())
                    break
                }
            }
        }, "python-memory-watchdog").apply {
            isDaemon = true
            start()
        }
    }

    private fun readRssKb(): Long = runCatching {
        val parts = File("/proc/self/statm").readText().trim().split(' ')
        val pages = parts.getOrNull(1)?.toLongOrNull() ?: 0L
        pages * 4L
    }.getOrDefault(0L)

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        runCatching { backend.context = applicationContext; backend.shutdown() }
        super.onDestroy()
    }

    private fun leaveProcess() {
        stopSelf()
        Handler(Looper.getMainLooper()).postDelayed({ Process.killProcess(Process.myPid()) }, 250)
    }

    companion object {
        private const val TAG = "PythonWorkerService"
        private const val SHUTDOWN_GRACE_MS = 600L
        /** Cancels a pending shutdown kill when the user starts a new engine before the grace period ends. */
        private val generation = java.util.concurrent.atomic.AtomicInteger(0)
    }
}
