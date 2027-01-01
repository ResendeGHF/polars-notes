package com.xnotes.python

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

/** Lifecycle of the single shared Python VM. */
enum class PythonEngineState { OFF, STARTING, READY, RUNNING, STOPPING, ERROR }

/** Observable engine status painted in the Compute badge and manager. */
data class PythonEngineInfo(
    val state: PythonEngineState = PythonEngineState.OFF,
    val error: String? = null,
    val ramKb: Long = 0L,
    val objects: Int = 0,
    val sessionCount: Int = 0,
    val memoryEstimated: Boolean = false,
    val pythonVersion: String = "",
    val implementation: String = "",
    val moduleCount: Int = 0,
    val packagesDir: String = "",
)

/** The tiny surface the scheduler needs from the embedded interpreter. */
interface KernelBackend {
    /** Boots the interpreter and loads the kernel module. Must not be called at app start. */
    fun start(configDir: File, cacheDir: File, packagesDir: File)
    /** Installs soft/hard RSS guards in the isolated interpreter. */
    fun setMemoryLimit(softMb: Int, hardMb: Int) {}
    /** Adds/updates the managed pure-Python package path and evicts replaced modules. */
    fun reloadPackages(packagesDir: File): String = "{\"ok\":true}"
    /** Executes one cell synchronously; returns the kernel's JSON protocol string. */
    fun execute(sessionId: String, code: String, sandboxPath: String): String
    /** Asynchronously asks the running cell to raise KeyboardInterrupt. */
    fun cancel(sessionId: String): Boolean
    /** Clears one logical namespace without unloading the VM. */
    fun reset(sessionId: String, sandboxPath: String): String
    /** Drops one logical namespace and its cached figures. */
    fun drop(sessionId: String): String
    /** Clears all namespaces and collects memory; safe to call when already stopped. */
    fun shutdown(): String
    /** Returns the kernel's JSON memory report. */
    fun memory(): String
}

/**
 * Reflection bridge to Chaquopy. Kept reflective so JVM unit tests (which do not load the
 * Android Python libraries) can exercise the scheduler and lifecycle with a fake backend.
 */
class ChaquopyKernelBackend : KernelBackend {
    @Volatile
    var context: Context? = null

    private var module: Any? = null

    private fun call(name: String, vararg args: Any?): Any? {
        val mod = module ?: throw IllegalStateException("Python kernel module is not loaded")
        val method = mod.javaClass.getMethod("callAttr", String::class.java, Array<Any>::class.java)
        return method.invoke(mod, name, args)
    }

    private fun callString(name: String, vararg args: Any?): String =
        call(name, *args)?.toString() ?: ""

    private fun callBool(name: String, vararg args: Any?): Boolean {
        val obj = call(name, *args) ?: return false
        return try {
            obj.javaClass.getMethod("toBoolean").invoke(obj) as? Boolean ?: false
        } catch (_: Throwable) {
            obj.toString().equals("True", ignoreCase = true)
        }
    }

    override fun start(configDir: File, cacheDir: File, packagesDir: File) {
        val ctx = context ?: throw IllegalStateException("Python engine context was not initialised")
        val pythonClass = Class.forName("com.chaquo.python.Python")
        val isStarted = pythonClass.getMethod("isStarted").invoke(null) as? Boolean ?: false
        if (!isStarted) {
            val platformClass = Class.forName("com.chaquo.python.Python\$Platform")
            val androidPlatformClass = Class.forName("com.chaquo.python.android.AndroidPlatform")
            val platform = androidPlatformClass.getConstructor(Context::class.java).newInstance(ctx)
            pythonClass.getMethod("start", platformClass).invoke(null, platform)
        }
        val instance = pythonClass.getMethod("getInstance").invoke(null)
        module = instance.javaClass.getMethod("getModule", String::class.java).invoke(instance, "xnotes_kernel")
        callString("configure", configDir.absolutePath, cacheDir.absolutePath, packagesDir.absolutePath)
    }

    override fun setMemoryLimit(softMb: Int, hardMb: Int) {
        callString("set_memory_limit_mb", softMb, hardMb)
    }

    override fun reloadPackages(packagesDir: File): String = callString("sync_packages", packagesDir.absolutePath)

    override fun execute(sessionId: String, code: String, sandboxPath: String): String =
        callString("execute", sessionId, code, sandboxPath)

    override fun cancel(sessionId: String): Boolean = callBool("cancel", sessionId)

    override fun reset(sessionId: String, sandboxPath: String): String = callString("reset_session", sessionId, sandboxPath)

    override fun drop(sessionId: String): String = callString("drop_session", sessionId)

    override fun shutdown(): String {
        return try {
            callString("shutdown_all")
        } finally {
            // Drop the Java reference to the Python module so its globals can be collected.
            module = null
        }
    }

    override fun memory(): String = callString("memory_info")
}

/** Offline fallback used only by tests and if the native interpreter failed to boot. */
class UnavailableKernelBackend(private val reason: String) : KernelBackend {
    override fun start(configDir: File, cacheDir: File, packagesDir: File) = throw IllegalStateException(reason)
    override fun execute(sessionId: String, code: String, sandboxPath: String): String = throw IllegalStateException(reason)
    override fun cancel(sessionId: String): Boolean = false
    override fun reset(sessionId: String, sandboxPath: String): String = "{\"ok\":true}"
    override fun drop(sessionId: String): String = "{\"ok\":true}"
    override fun shutdown(): String = "{\"ok\":true}"
    override fun memory(): String = "{\"sessions\":0,\"variables\":0,\"rssKb\":0,\"objects\":0}"
}

/**
 * Owns the shared interpreter's lifecycle. STARTING/STOPPING are serialised by the
 * scheduler, so [startBlocking] and [shutdownBlocking] are only invoked on that lane.
 */
class PythonRuntime(private val backend: KernelBackend) {
    private val _info = MutableStateFlow(PythonEngineInfo())
    val info: StateFlow<PythonEngineInfo> = _info.asStateFlow()

    @Volatile
    private var booted = false

    val isBooted: Boolean get() = booted

    fun startBlocking(configDir: File, cacheDir: File, packagesDir: File): Boolean {
        if (booted) {
            if (_info.value.state == PythonEngineState.OFF || _info.value.state == PythonEngineState.ERROR) {
                _info.value = _info.value.copy(state = PythonEngineState.READY, error = null, memoryEstimated = false)
            }
            return true
        }
        _info.value = _info.value.copy(state = PythonEngineState.STARTING, error = null, ramKb = 0L, objects = 0, memoryEstimated = false)
        return try {
            configDir.mkdirs()
            cacheDir.mkdirs()
            packagesDir.mkdirs()
            backend.start(configDir, cacheDir, packagesDir)
            booted = true
            _info.value = _info.value.copy(
                state = PythonEngineState.READY,
                error = null,
                packagesDir = packagesDir.absolutePath,
            )
            true
        } catch (t: Throwable) {
            booted = false
            _info.value = _info.value.copy(
                state = PythonEngineState.ERROR,
                error = t.message ?: t.javaClass.simpleName,
                ramKb = 0L,
                objects = 0,
            )
            false
        }
    }

    fun beginTask() {
        if (booted) _info.value = _info.value.copy(state = PythonEngineState.RUNNING)
    }

    fun endTask() {
        if (booted && _info.value.state == PythonEngineState.RUNNING) {
            _info.value = _info.value.copy(state = PythonEngineState.READY)
        }
    }

    fun markStopping() {
        _info.value = _info.value.copy(state = PythonEngineState.STOPPING)
    }

    fun shutdownBlocking(): Boolean {
        if (!booted) {
            _info.value = PythonEngineInfo(state = PythonEngineState.OFF, error = null)
            return true
        }
        _info.value = _info.value.copy(state = PythonEngineState.STOPPING)
        return try {
            runCatching { backend.shutdown() }
            booted = false
            _info.value = PythonEngineInfo(state = PythonEngineState.OFF, error = null)
            true
        } catch (t: Throwable) {
            booted = false
            _info.value = PythonEngineInfo(
                state = PythonEngineState.OFF,
                error = t.message ?: t.javaClass.simpleName,
            )
            true
        }
    }

    /** The isolated worker process died (crash or Android LMK). Keep the UI alive and allow restart. */
    fun markWorkerLost(reason: String) {
        booted = false
        _info.value = PythonEngineInfo(
            state = PythonEngineState.ERROR,
            error = reason,
            ramKb = 0L,
            objects = 0,
            sessionCount = _info.value.sessionCount,
            packagesDir = _info.value.packagesDir,
        )
    }

    fun reloadPackagesBlocking(packagesDir: File): Boolean {
        if (!booted) return true
        return runCatching {
            backend.reloadPackages(packagesDir)
            refreshMemoryBlocking()
            true
        }.getOrDefault(false)
    }

    /** Executes on the scheduler lane; returns the backend JSON or a synthetic error JSON. */
    fun executeBlocking(sessionId: String, code: String, sandboxPath: String): String {
        if (!booted) return "{\"ok\":false,\"error\":\"Python engine is not running\",\"outputs\":[],\"variables\":[]}"
        return try {
            backend.execute(sessionId, code, sandboxPath)
        } catch (t: Throwable) {
            JSONObject()
                .put("ok", false)
                .put("error", t.message ?: t.javaClass.simpleName)
                .put("outputs", org.json.JSONArray())
                .put("variables", org.json.JSONArray())
                .toString()
        }
    }

    fun cancelBlocking(sessionId: String): Boolean = runCatching { backend.cancel(sessionId) }.getOrDefault(false)

    fun resetBlocking(sessionId: String, sandboxPath: String): Boolean {
        if (!booted) return true
        return runCatching { backend.reset(sessionId, sandboxPath); true }.getOrDefault(false)
    }

    fun dropBlocking(sessionId: String): Boolean {
        if (!booted) return true
        return runCatching { backend.drop(sessionId); true }.getOrDefault(false)
    }

    fun refreshMemoryBlocking() {
        if (!booted) {
            if (_info.value.state == PythonEngineState.OFF) {
                _info.value = _info.value.copy(ramKb = 0L, objects = 0, memoryEstimated = false)
            }
            return
        }
        val raw = runCatching { backend.memory() }.getOrNull() ?: return
        runCatching {
            val o = JSONObject(raw)
            _info.value = _info.value.copy(
                ramKb = o.optLong("rssKb", 0L),
                objects = o.optInt("objects", 0),
                sessionCount = o.optInt("sessions", _info.value.sessionCount),
                memoryEstimated = false,
                pythonVersion = o.optString("pythonVersion", _info.value.pythonVersion),
                implementation = o.optString("implementation", _info.value.implementation),
                moduleCount = o.optInt("modules", _info.value.moduleCount),
                packagesDir = o.optString("packagesDir", _info.value.packagesDir),
            )
        }
    }

    fun setSessionCount(count: Int) {
        _info.value = _info.value.copy(sessionCount = count)
    }

    /** Live process RSS update from the host side, usable while a cell is executing. */
    fun updateRam(ramKb: Long) {
        val current = _info.value
        if (!booted && current.state == PythonEngineState.OFF) return
        if (current.state == PythonEngineState.OFF || current.state == PythonEngineState.STARTING || current.state == PythonEngineState.STOPPING) return
        if (ramKb <= 0L || ramKb == current.ramKb) return
        _info.value = current.copy(ramKb = ramKb, memoryEstimated = false)
    }
}
