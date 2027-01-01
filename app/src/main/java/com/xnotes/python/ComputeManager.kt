package com.xnotes.python

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

enum class KernelStatus { DORMANT, QUEUED, RUNNING, READY, STOPPING, ERROR }

/** One row in the Python engine manager: a note's logical kernel session. */
data class KernelSessionState(
    val key: String,
    val sessionId: String,
    val title: String,
    val status: KernelStatus = KernelStatus.DORMANT,
    val allowBackground: Boolean = false,
    val activeCellId: String? = null,
    val queuedCount: Int = 0,
    val lastError: String? = null,
    val generation: Int = 0,
    val lastUsedAt: Long = 0L,
    val sandboxPath: String = "",
)

private class CellTask(
    val key: String,
    val sessionId: String,
    val cellId: String,
    val code: String,
    val sandboxPath: String,
    val onComplete: (KernelResult) -> Unit,
) {
    @Volatile var cancelled = false
    @Volatile var cancelRequested = false
    @Volatile var running = false
    @Volatile var job: Job? = null
}

/**
 * Central scheduler and process manager for Python Notebook.
 *
 * One shared interpreter is owned by [PythonRuntime]; notes register logical kernel sessions
 * here. All interpreter calls are serialised on a single scheduler lane (the GIL is global),
 * while each session keeps its own namespace, execution queue, counters and sandbox.
 */
object ComputeManager {
    private const val PREFS = "python_compute"
    private const val IDLE_RECLAIM_MS = 15 * 60_000L
    private const val FOREGROUND_STOP_DELAY_MS = 1_500L

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val tasksByKey = ConcurrentHashMap<String, MutableList<CellTask>>()
    private val taskLock = Any()
    private val sessionLock = Any()

    private lateinit var appContext: Context
    private lateinit var prefs: android.content.SharedPreferences
    private var initialized = false

    @Volatile private var remoteBackend: RemoteKernelBackend? = null
    val runtime: PythonRuntime by lazy {
        PythonRuntime(remoteBackend ?: UnavailableKernelBackend("Python compute manager is not initialised"))
    }
    private val _sessions = MutableStateFlow<List<KernelSessionState>>(emptyList())
    val sessions: StateFlow<List<KernelSessionState>> = _sessions.asStateFlow()
    private val _autoReclaimIdle = MutableStateFlow(false)
    val autoReclaimIdle: StateFlow<Boolean> = _autoReclaimIdle.asStateFlow()

    val engine: StateFlow<PythonEngineInfo> get() = runtime.info

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serialDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "xnotes-python-scheduler").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private var pollJob: Job? = null
    private var foregroundStopRunnable: Runnable? = null

    /** Called from Application.onCreate: only stores context/preferences, never starts Python. */
    fun init(context: Context) {
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            val remote = RemoteKernelBackend(appContext).also { it.onDied = { onPythonWorkerDied() } }
            remoteBackend = remote
            prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _autoReclaimIdle.value = prefs.getBoolean("auto_reclaim_idle", false)
            initialized = true
        }
    }

    /** Polling only runs while the engine is booted, so shutdown leaves no periodic wake-up. */
    private fun ensurePolling() {
        if (!initialized || !runtime.isBooted) return
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (true) {
                delay(1500L)
                if (!runtime.isBooted) break
                val info = runtime.info.value
                if (info.state == PythonEngineState.READY || info.state == PythonEngineState.RUNNING) {
                    // Read the process RSS directly so the badge stays live even while a long
                    // Python call is occupying the interpreter lane.
                    val rssKb = runCatching {
                        val parts = File("/proc/self/statm").readText().trim().split(' ')
                        if (parts.size > 1) parts[1].toLong() * 4L else 0L
                    }.getOrDefault(0L)
                    if (rssKb > 0L) runtime.updateRam(rssKb)
                    val anyRunning = _sessions.value.any { it.status == KernelStatus.RUNNING || it.status == KernelStatus.QUEUED }
                    if (!anyRunning) {
                        scope.launch(serialDispatcher) {
                            runtime.refreshMemoryBlocking()
                            if (_autoReclaimIdle.value) reclaimIdleSessions()
                        }
                    }
                }
            }
        }
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun reclaimIdleSessions() {
        if (synchronized(taskLock) { tasksByKey.values.any { it.isNotEmpty() } }) return
        val now = System.currentTimeMillis()
        val idle = _sessions.value.filter {
            it.status == KernelStatus.READY && now - it.lastUsedAt > IDLE_RECLAIM_MS && it.lastUsedAt > 0L
        }
        for (session in idle) {
            runtime.dropBlocking(session.sessionId)
            updateSession(session.key) {
                it.copy(status = KernelStatus.DORMANT, activeCellId = null, queuedCount = 0, generation = it.generation + 1, lastUsedAt = now)
            }
        }
        if (idle.isNotEmpty()) runtime.setSessionCount(_sessions.value.count { it.status != KernelStatus.DORMANT })
    }

    // ------------------------------------------------------------------ paths & session metadata

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sessionIdFor(key: String): String = "s_" + sha256(key).take(24)

    fun sandboxDirFor(key: String): File {
        val dir = File(appContext.filesDir, "python_notes/${sha256(key).take(16)}/sandbox")
        dir.mkdirs()
        return dir
    }

    fun configDir(): File = File(appContext.filesDir, "python_notes/_engine/config").apply { mkdirs() }
    fun cacheDir(): File = File(appContext.filesDir, "python_notes/_engine/cache").apply { mkdirs() }
    fun packagesDir(): File = File(appContext.filesDir, "python_notes/packages/site-packages").apply { mkdirs() }

    /** Called after the package manager installs, updates or removes a pure-Python package. */
    fun onPackagesChanged() {
        if (!initialized) return
        scope.launch(serialDispatcher) {
            if (runtime.isBooted) {
                runtime.reloadPackagesBlocking(packagesDir())
                runtime.refreshMemoryBlocking()
            }
        }
    }

    private fun readBackgroundPref(id: String): Boolean? =
        if (prefs.contains("bg_$id")) prefs.getBoolean("bg_$id", false) else null

    private fun writeBackgroundPref(id: String, enabled: Boolean) {
        prefs.edit().putBoolean("bg_$id", enabled).apply()
    }

    /** Register or refresh a note's session row. Does not boot the interpreter. */
    fun register(key: String, title: String, sandboxPath: String, defaultBackground: Boolean = false): KernelSessionState {
        if (!initialized) return KernelSessionState(key, sessionIdFor(key), title, sandboxPath = sandboxPath)
        val id = sessionIdFor(key)
        val existing = _sessions.value.firstOrNull { it.key == key }
        if (existing != null) {
            val engineReady = runtime.info.value.state == PythonEngineState.READY || runtime.info.value.state == PythonEngineState.RUNNING
            val updated = existing.copy(
                title = title.ifBlank { existing.title },
                sandboxPath = sandboxPath.ifBlank { existing.sandboxPath },
                status = if (engineReady && (existing.status == KernelStatus.DORMANT || existing.status == KernelStatus.ERROR)) KernelStatus.READY else existing.status,
                lastError = if (engineReady && existing.status == KernelStatus.ERROR) null else existing.lastError,
            )
            if (updated != existing) updateSession(key) { updated }
            return updated
        }
        val bg = readBackgroundPref(id) ?: defaultBackground.also { writeBackgroundPref(id, it) }
        val engineState = runtime.info.value.state
        val initialStatus = when {
            engineState == PythonEngineState.READY || engineState == PythonEngineState.RUNNING -> KernelStatus.READY
            engineState == PythonEngineState.ERROR -> KernelStatus.ERROR
            else -> KernelStatus.DORMANT
        }
        val state = KernelSessionState(
            key = key,
            sessionId = id,
            title = title.ifBlank { key },
            status = initialStatus,
            allowBackground = bg,
            sandboxPath = sandboxPath,
            lastUsedAt = System.currentTimeMillis(),
        )
        synchronized(sessionLock) {
            if (_sessions.value.none { it.key == key }) _sessions.value = _sessions.value + state
        }
        File(sandboxPath).mkdirs()
        return state
    }

    private fun updateSession(key: String, transform: (KernelSessionState) -> KernelSessionState) {
        synchronized(sessionLock) {
            var changed: KernelSessionState? = null
            _sessions.value = _sessions.value.map { current ->
                if (current.key == key) {
                    val next = transform(current)
                    changed = next
                    next
                } else current
            }
            if (changed != null) onSessionChanged(changed!!)
        }
    }

    private fun updateAllSessions(transform: (KernelSessionState) -> KernelSessionState) {
        synchronized(sessionLock) {
            _sessions.value = _sessions.value.map { current ->
                val next = transform(current)
                onSessionChanged(next)
                next
            }
        }
    }

    private fun onSessionChanged(session: KernelSessionState) {
        // Foreground notification is updated from the scheduler lane / main-safe API below.
    }

    fun setAllowBackground(key: String, enabled: Boolean) {
        if (!initialized) return
        val session = _sessions.value.firstOrNull { it.key == key } ?: return
        writeBackgroundPref(session.sessionId, enabled)
        updateSession(key) { it.copy(allowBackground = enabled) }
        updateForegroundService()
    }

    fun setTitle(key: String, title: String) {
        if (!initialized) return
        if (title.isBlank()) return
        if (_sessions.value.any { it.key == key && it.title != title }) {
            updateSession(key) { it.copy(title = title) }
            updateForegroundService()
        }
    }

    fun setAutoReclaimIdle(enabled: Boolean) {
        if (!initialized) return
        prefs.edit().putBoolean("auto_reclaim_idle", enabled).apply()
        _autoReclaimIdle.value = enabled
    }

    // ------------------------------------------------------------------ engine lifecycle

    /** Boots the shared VM on demand (not at app launch unless this is called). */
    fun startEngine() {
        if (!initialized) return
        val state = runtime.info.value.state
        if (state == PythonEngineState.READY || state == PythonEngineState.RUNNING || state == PythonEngineState.STARTING) return
        if (state == PythonEngineState.STOPPING) return
        scope.launch(serialDispatcher) {
            val now = runtime.info.value.state
            if (now == PythonEngineState.READY || now == PythonEngineState.RUNNING) return@launch
            val ok = runtime.startBlocking(configDir(), cacheDir(), packagesDir())
            if (ok) {
                updateAllSessions { s ->
                    if (s.status == KernelStatus.DORMANT || s.status == KernelStatus.ERROR) s.copy(status = KernelStatus.READY, lastError = null) else s
                }
                runtime.setSessionCount(_sessions.value.count { it.status != KernelStatus.DORMANT })
                runtime.refreshMemoryBlocking()
                ensurePolling()
                updateForegroundService()
            } else {
                val err = runtime.info.value.error
                updateAllSessions { s ->
                    if (s.status == KernelStatus.DORMANT || s.status == KernelStatus.READY) s.copy(status = KernelStatus.ERROR, lastError = err) else s
                }
            }
        }
    }

    /** VLM canvas calculations call this the moment they need numerical Python. */
    fun ensureEngineStartedForCalculation() = startEngine()

    fun isEngineRunning(): Boolean = initialized && runCatching { runtime.isBooted }.getOrDefault(false)

    fun hasActiveCells(): Boolean = synchronized(taskLock) { tasksByKey.values.any { it.isNotEmpty() } }

    /** The :python process crashed or was killed. Notes and saved outputs stay untouched. */
    internal fun onPythonWorkerDied() {
        if (!initialized) return
        val marker = File(configDir(), "worker_exit_reason")
        val markerReason = runCatching { marker.takeIf { it.isFile }?.readText()?.trim() }.getOrNull()?.takeIf { it.isNotBlank() }
        runCatching { marker.delete() }
        val reason = markerReason ?: "Python worker stopped (possibly due to device memory limits)"
        runtime.markWorkerLost(reason)
        stopPolling()
        updateAllSessions { s ->
            if (s.status == KernelStatus.DORMANT) s
            else s.copy(status = KernelStatus.ERROR, activeCellId = null, queuedCount = 0, lastError = reason)
        }
        updateForegroundService()
    }

    fun resumeSession(key: String) {
        if (!initialized) return
        val session = _sessions.value.firstOrNull { it.key == key } ?: return
        val state = runtime.info.value.state
        if (state == PythonEngineState.READY || state == PythonEngineState.RUNNING) {
            if (session.status == KernelStatus.DORMANT || session.status == KernelStatus.ERROR || session.status == KernelStatus.STOPPING) {
                updateSession(key) { it.copy(status = KernelStatus.READY, lastError = null) }
            }
        } else {
            updateSession(key) { it.copy(status = KernelStatus.DORMANT, lastError = null) }
            startEngine()
        }
    }

    // ------------------------------------------------------------------ execution

    fun submitCell(
        key: String,
        cellId: String,
        code: String,
        sandboxPath: String,
        onComplete: (KernelResult) -> Unit,
    ) {
        if (!initialized) {
            onComplete(KernelResult(ok = false, execCount = 0, error = "Python compute manager is not initialised"))
            return
        }
        val session = _sessions.value.firstOrNull { it.key == key } ?: register(key, key, sandboxPath)
        val task = CellTask(key, session.sessionId, cellId, code, sandboxPath, onComplete)
        val (runningHere, queuedTotal) = synchronized(taskLock) {
            tasksByKey.getOrPut(key) { mutableListOf() }.add(task)
            val running = tasksByKey[key]?.any { it.running } == true
            running to tasksByKey.values.sumOf { it.size }
        }
        updateSession(key) { s ->
            s.copy(
                status = if (runningHere) KernelStatus.RUNNING else KernelStatus.QUEUED,
                queuedCount = queuedTotal,
                lastError = null,
                lastUsedAt = System.currentTimeMillis(),
            )
        }
        runtime.setSessionCount(_sessions.value.count { it.status != KernelStatus.DORMANT })
        task.job = scope.launch(serialDispatcher) {
            try {
                if (task.cancelled) return@launch
                // Boot lazily on the first run too, so a cell can be queued right after opening.
                if (!runtime.isBooted) {
                    val ok = runtime.startBlocking(configDir(), cacheDir(), packagesDir())
                    if (!ok) {
                        finishTask(task, KernelResult(ok = false, execCount = 0, error = runtime.info.value.error ?: "Python engine failed to start"))
                        return@launch
                    }
                    updateAllSessions { s ->
                        if (s.status == KernelStatus.DORMANT || s.status == KernelStatus.ERROR) s.copy(status = KernelStatus.READY, lastError = null) else s
                    }
                    runtime.refreshMemoryBlocking()
                    ensurePolling()
                }
                if (task.cancelled) return@launch
                task.running = true
                val sid = _sessions.value.firstOrNull { it.key == key }?.sessionId ?: task.sessionId
                val queuedNow = synchronized(taskLock) { tasksByKey.values.sumOf { l -> l.size } }
                updateSession(key) {
                    it.copy(
                        status = KernelStatus.RUNNING,
                        activeCellId = cellId,
                        queuedCount = queuedNow,
                        lastUsedAt = System.currentTimeMillis(),
                    )
                }
                runtime.setSessionCount(_sessions.value.count { it.status != KernelStatus.DORMANT })
                runtime.beginTask()
                updateForegroundService()
                val raw = runtime.executeBlocking(sid, code, task.sandboxPath)
                var result = KernelResult.parse(raw, cancelRequested = task.cancelRequested)
                if (task.cancelRequested || task.cancelled) {
                    result = result.copy(ok = false, error = "Cancelled", cancelled = true)
                }
                runtime.endTask()
                finishTask(task, result)
            } catch (ce: CancellationException) {
                if (!task.cancelled) finishTask(task, KernelResult.cancelled(cellId))
                throw ce
            } catch (t: Throwable) {
                runtime.endTask()
                finishTask(task, KernelResult(ok = false, execCount = 0, error = t.message ?: t.javaClass.simpleName))
            }
        }
    }

    private fun finishTask(task: CellTask, result: KernelResult) {
        val remaining = synchronized(taskLock) {
            val list = tasksByKey[task.key]
            list?.remove(task)
            if (list != null && list.isEmpty()) tasksByKey.remove(task.key, list)
            list?.size ?: 0
        }
        task.running = false
        updateSession(task.key) { s ->
            if (remaining > 0) {
                s.copy(status = KernelStatus.QUEUED, activeCellId = null, queuedCount = remaining, lastUsedAt = System.currentTimeMillis())
            } else {
                val error = if (!result.ok && !result.cancelled) result.error else null
                s.copy(
                    status = if (!runtime.isBooted) KernelStatus.ERROR else KernelStatus.READY,
                    activeCellId = null,
                    queuedCount = 0,
                    lastError = error,
                    lastUsedAt = System.currentTimeMillis(),
                )
            }
        }
        updateForegroundService()
        if (remaining == 0) {
            runtime.endTask()
        }
        mainHandler.post { task.onComplete(result) }
    }

    /** Cancels the queued/running task(s) for one note. Running Python gets KeyboardInterrupt. */
    fun cancelTasks(key: String) {
        val snapshot = synchronized(taskLock) { tasksByKey[key]?.toList().orEmpty() }
        if (snapshot.isEmpty()) return
        var runningSession: String? = null
        var cancelledQueued = false
        val queuedCancelled = ArrayList<CellTask>()
        for (task in snapshot) {
            if (task.running) {
                task.cancelRequested = true
                runningSession = task.sessionId
            } else {
                task.cancelled = true
                task.job?.cancel()
                queuedCancelled.add(task)
                cancelledQueued = true
                mainHandler.post { task.onComplete(KernelResult.cancelled(task.cellId)) }
            }
        }
        val remaining = synchronized(taskLock) {
            val l = tasksByKey[key]
            if (l != null && queuedCancelled.isNotEmpty()) {
                l.removeAll(queuedCancelled.toSet())
                if (l.isEmpty()) tasksByKey.remove(key, l)
            }
            tasksByKey[key]?.size ?: 0
        }
        if (runningSession != null) {
            val sid = runningSession
            scope.launch(Dispatchers.IO) { runtime.cancelBlocking(sid) }
            updateSession(key) { it.copy(status = KernelStatus.RUNNING, queuedCount = remaining) }
        } else if (cancelledQueued) {
            updateSession(key) {
                it.copy(
                    status = if (remaining > 0) KernelStatus.QUEUED else KernelStatus.READY,
                    activeCellId = null,
                    queuedCount = remaining,
                )
            }
            updateForegroundService()
        }
    }

    // ------------------------------------------------------------------ per-session memory controls

    /** Restart/clear memory: drops the namespace and execution counter, keeping the note's files. */
    fun restartSession(key: String) {
        if (!initialized) return
        cancelTasks(key)
        val session = _sessions.value.firstOrNull { it.key == key } ?: return
        val sandbox = session.sandboxPath.ifBlank { sandboxDirFor(key).absolutePath }
        updateSession(key) {
            it.copy(status = kernelReadyStatus(), activeCellId = null, queuedCount = 0, lastError = null, generation = it.generation + 1, lastUsedAt = System.currentTimeMillis())
        }
        scope.launch(serialDispatcher) {
            runtime.dropBlocking(session.sessionId)
            runtime.resetBlocking(session.sessionId, sandbox)
            runtime.refreshMemoryBlocking()
            runtime.setSessionCount(_sessions.value.count { it.status != KernelStatus.DORMANT })
        }
    }

    /** Shut down one note's kernel session (namespace freed, sandbox files kept). */
    fun shutdownSession(key: String) {
        if (!initialized) return
        cancelTasks(key)
        val session = _sessions.value.firstOrNull { it.key == key } ?: return
        updateSession(key) {
            it.copy(status = KernelStatus.DORMANT, activeCellId = null, queuedCount = 0, lastError = null, generation = it.generation + 1)
        }
        scope.launch(serialDispatcher) {
            runtime.dropBlocking(session.sessionId)
            runtime.refreshMemoryBlocking()
            runtime.setSessionCount(_sessions.value.count { it.status != KernelStatus.DORMANT })
        }
        updateForegroundService()
    }

    /** Master power switch: stops all tasks, clears all namespaces and collects memory. */
    fun shutdownAll(onDone: (() -> Unit)? = null) {
        if (!initialized) {
            onDone?.invoke()
            return
        }
        val keys = _sessions.value.map { it.key }
        for (key in keys) cancelTasks(key)
        runtime.markStopping()
        stopPolling()
        foregroundStopRunnable?.let { mainHandler.removeCallbacks(it); foregroundStopRunnable = null }
        KernelForegroundService.stop(appContext)
        scope.launch(serialDispatcher) {
            runtime.shutdownBlocking()
            updateAllSessions {
                it.copy(status = KernelStatus.DORMANT, activeCellId = null, queuedCount = 0, generation = it.generation + 1, lastError = null)
            }
            synchronized(taskLock) { tasksByKey.clear() }
            if (onDone != null) mainHandler.post { onDone() }
        }
    }

    private fun kernelReadyStatus(): KernelStatus =
        if (runtime.isBooted && runtime.info.value.state != PythonEngineState.STOPPING) KernelStatus.READY else KernelStatus.DORMANT

    // ------------------------------------------------------------------ foreground service

    private fun updateForegroundService() {
        if (!initialized) return
        val sync = Runnable { syncForegroundService() }
        if (Looper.myLooper() == Looper.getMainLooper()) sync.run() else mainHandler.post(sync)
    }

    private fun activeBackgroundSession(): KernelSessionState? = _sessions.value.firstOrNull {
        it.allowBackground && (it.status == KernelStatus.RUNNING || it.status == KernelStatus.QUEUED)
    }

    private fun syncForegroundService() {
        if (!initialized) return
        val active = activeBackgroundSession()
        if (active != null && runtime.isBooted) {
            foregroundStopRunnable?.let { mainHandler.removeCallbacks(it); foregroundStopRunnable = null }
            KernelForegroundService.startOrUpdate(appContext, active.key, active.title)
            return
        }
        // Keep the service through short gaps between queued/fast cells. Calling stopService
        // immediately after startForegroundService, before the service can call startForeground,
        // makes Android kill the process with ForegroundServiceDidNotStartInTimeException.
        if (foregroundStopRunnable == null && KernelForegroundService.isRequested()) {
            val stop = Runnable {
                foregroundStopRunnable = null
                val stillActive = activeBackgroundSession()
                if (stillActive != null && runtime.isBooted) {
                    syncForegroundService()
                } else {
                    KernelForegroundService.stop(appContext)
                }
            }
            foregroundStopRunnable = stop
            mainHandler.postDelayed(stop, FOREGROUND_STOP_DELAY_MS)
        }
    }

    internal fun onForegroundServiceDestroyed() {
        if (!initialized) return
        updateForegroundService()
    }
}
