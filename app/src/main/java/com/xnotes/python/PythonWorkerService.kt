package com.xnotes.python

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log

/**
 * Owns Chaquopy inside `android:process=":python"`. The UI process never loads libpython,
 * NumPy, SciPy, SymPy or Matplotlib; if this process crashes or Android's LMK kills it, the
 * app's notes and the UI survive and the worker can be started again on demand.
 */
class PythonWorkerService : Service() {
    private val backend = ChaquopyKernelBackend()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val binder = object : IPythonWorker.Stub() {
        override fun start(configDir: String, cacheDir: String, packagesDir: String): String =
            runCatching {
                generation.incrementAndGet()
                backend.context = applicationContext
                backend.start(java.io.File(configDir), java.io.File(cacheDir), java.io.File(packagesDir))
                ""
            }.getOrElse { t ->
                Log.w(TAG, "Python worker start failed", t)
                t.message ?: t.javaClass.simpleName
            }

        override fun reloadPackages(packagesDir: String): String =
            runCatching { backend.reloadPackages(java.io.File(packagesDir)) }
                .getOrElse { "{\"ok\":false,\"error\":${org.json.JSONObject.quote(it.message ?: it.javaClass.simpleName)}}" }

        override fun execute(sessionId: String, code: String, sandboxPath: String): String =
            runCatching { backend.execute(sessionId, code, sandboxPath) }.getOrElse { t ->
                org.json.JSONObject()
                    .put("ok", false)
                    .put("error", t.message ?: t.javaClass.simpleName)
                    .put("outputs", org.json.JSONArray())
                    .put("variables", org.json.JSONArray())
                    .toString()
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
