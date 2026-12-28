package com.xnotes.tasks

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.xnotes.BuildConfig
import com.xnotes.platform.sync.GoogleAuth
import com.xnotes.platform.sync.GoogleException
import com.xnotes.platform.sync.Http
import com.xnotes.sync.SecureBlob
import com.xnotes.core.tasks.TaskPriority
import com.xnotes.core.tasks.TaskRecord
import com.xnotes.core.tasks.TaskScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * Opt-in two-way Google Calendar sync for calendar-compatible tasks. OAuth 2.0 uses the app's
 * own credentials (app/ bring-your-own, with the existing drive credentials as fallback). Sync is
 * incremental via syncToken, stores google_event_id / etag / last_synced_at, and resolves conflicts
 * strictly as "Google wins": remote state always overwrites local and is mirrored back to linked
 * note metadata (or queued when that note's folder is locked).
 */
object GoogleCalendarSync {
    private const val TAG = "CalendarSync"
    private const val API = "https://www.googleapis.com/calendar/v3"
    private const val META_SYNC_TOKEN = "calendar_sync_token"
    private const val META_LAST_SYNC = "calendar_last_sync"
    private const val META_PENDING_DELETES = "calendar_pending_deletes"
    private const val PRIVATE_TASK_KEY = "xnotes_task_id"

    enum class Status { OFF, SIGNING_IN, SYNCING, IDLE, ERROR }

    data class State(
        val configured: Boolean = false,
        val connected: Boolean = false,
        val status: Status = Status.OFF,
        val error: String? = null,
        val lastSync: Long = 0L,
        val pendingDeletes: Int = 0,
    ) {
        val busy: Boolean get() = status == Status.SIGNING_IN || status == Status.SYNCING
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    @Volatile private var app: Context? = null
    @Volatile private var auth: GoogleAuth? = null
    @Volatile private var pending: GoogleAuth.Pending? = null
    @Volatile private var foreground = true
    private val mutex = Mutex()
    private val main = Handler(Looper.getMainLooper())
    private var syncScheduled = false

    val configured: Boolean get() = BuildConfig.CALENDAR_CLIENT_ID.trim().isNotBlank()

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (app != null) return
        synchronized(this) {
            if (app != null) return
            app = ctx
            val blob = blob(ctx).load()
            val saved = blob?.let { runCatching { JSONObject(it) }.getOrNull() }
            val refresh = saved?.optString("refresh").orEmpty()
            if (refresh.isNotBlank()) {
                auth = googleAuth()
                _state.value = _state.value.copy(configured = configured, connected = true, status = Status.IDLE, lastSync = saved?.optLong("lastSync", 0L) ?: 0L)
            } else {
                _state.value = State(configured = configured)
            }
        }
    }

    private fun ctx(): Context = app ?: error("GoogleCalendarSync not initialised")
    private fun blob(context: Context) = SecureBlob(context, "calendar_secure", "n_notes_calendar_key")

    private fun googleAuth(): GoogleAuth? {
        val id = BuildConfig.CALENDAR_CLIENT_ID.trim()
        val secret = BuildConfig.CALENDAR_CLIENT_SECRET.trim()
        if (id.isBlank()) return null
        return GoogleAuth(id, secret, scope = GoogleAuth.CALENDAR_SCOPE)
    }

    private fun ensureAuth(): GoogleAuth? {
        auth?.let { return it }
        auth = googleAuth()
        return auth
    }

    fun appReturned() {
        foreground = true
        // Incremental check whenever the app comes back while the user enabled Calendar sync.
        requestSyncSoon(ctx(), 1200L)
    }

    fun appLeft() {
        foreground = false
    }

    fun cancelSignIn() {
        pending?.cancel()
        pending = null
        _state.value = _state.value.copy(status = if (_state.value.connected) Status.IDLE else Status.OFF)
    }

    /** Starts Google Calendar sign-in; [open] shows the consent page in the browser. */
    fun connect(open: (String) -> Unit) {
        val context = ctx()
        init(context)
        val a = ensureAuth()
        if (a == null) {
            _state.value = _state.value.copy(configured = false, status = Status.ERROR, error = "Google Calendar OAuth credentials are not configured in this build.")
            return
        }
        pending?.cancel()
        _state.value = _state.value.copy(status = Status.SIGNING_IN, error = null)
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            try {
                val p = a.begin()
                pending = p
                main.post { open(p.url) }
                val code = a.awaitCode(p, ::signInPage) { bringBack(context) }
                waitForeground(30_000L)
                val tokens = retrying { a.exchange(p, code) }
                val refresh = tokens.refresh ?: throw IOException("no refresh token")
                saveSession(refresh, tokens.access, tokens.expiresAt, _state.value.lastSync)
                _state.value = _state.value.copy(connected = true, status = Status.IDLE, error = null)
                syncNow()
            } catch (e: GoogleAuth.Refused) {
                _state.value = _state.value.copy(
                    status = if (_state.value.connected) Status.IDLE else Status.OFF,
                    error = if (e.notGranted) "Calendar access was not granted." else null,
                )
            } catch (e: Exception) {
                Log.w(TAG, "sign-in failed: $e", e)
                _state.value = _state.value.copy(
                    status = if (_state.value.connected) Status.IDLE else Status.OFF,
                    error = e.message,
                )
            } finally {
                pending = null
            }
        }
    }

    fun disconnect() {
        val context = app
        pending?.cancel()
        pending = null
        if (context != null) runCatching { blob(context).clear() }
        _state.value = State(configured = configured)
        runCatching {
            runBlocking(Dispatchers.IO) {
                TaskStore.deleteMetaBlocking(META_SYNC_TOKEN)
                TaskStore.deleteMetaBlocking(META_PENDING_DELETES)
            }
        }
    }

    private fun saveSession(refresh: String, access: String, expiresAt: Long, lastSync: Long) {
        val context = app ?: return
        val obj = JSONObject()
            .put("refresh", refresh)
            .put("access", access)
            .put("expiresAt", expiresAt)
            .put("lastSync", lastSync)
        runCatching { blob(context).save(obj.toString()) }
    }

    private fun loadSession(): JSONObject? = runCatching {
        app?.let { blob(it).load() }?.let { JSONObject(it) }
    }.getOrNull()

    @Synchronized
    private fun accessToken(force: Boolean = false): String {
        val s = loadSession() ?: throw IOException("not signed in")
        val now = System.currentTimeMillis()
        val access = s.optString("access")
        val expires = s.optLong("expiresAt", 0L)
        if (!force && access.isNotBlank() && now < expires - 30_000L) return access
        val refresh = s.optString("refresh")
        if (refresh.isBlank()) throw IOException("no refresh token")
        val a = ensureAuth() ?: throw IOException("no OAuth client")
        val tokens = a.refresh(refresh)
        saveSession(refresh, tokens.access, tokens.expiresAt, s.optLong("lastSync", _state.value.lastSync))
        return tokens.access
    }

    private fun <T> retrying(call: () -> T): T {
        var tries = 0
        while (true) {
            try {
                return call()
            } catch (e: GoogleException) {
                if (!e.passing || ++tries >= 2) throw e
                Thread.sleep(800)
            } catch (e: IOException) {
                if (++tries >= 2) throw e
                Thread.sleep(800)
            }
        }
    }

    private fun waitForeground(ms: Long) {
        val until = SystemClock.elapsedRealtime() + ms
        while (!foreground && SystemClock.elapsedRealtime() < until) Thread.sleep(200L)
    }

    private fun bringBack(context: Context) {
        main.post {
            runCatching {
                context.startActivity(
                    Intent().setComponent(ComponentName(context, "com.xnotes.MainActivity"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            }
        }
    }

    private fun signInPage(ok: Boolean): String {
        val title = if (ok) "Google Calendar connected" else "Google Calendar sign-in failed"
        val body = if (ok) "You can return to Polars." else "Please try again from Preferences."
        return "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>Polars</title><style>body{font-family:sans-serif;margin:0;min-height:100vh;display:flex;align-items:center;" +
            "justify-content:center;text-align:center;background:#16181d;color:#e8e8ea}</style></head>" +
            "<body><div><h2>$title</h2><p>$body</p></div></body></html>"
    }

    /** Debounced background sync after local task edits, only while connected and enabled. */
    fun requestSyncSoon(context: Context, delayMs: Long = 1500L) {
        val ctx = context.applicationContext
        init(ctx)
        if (!_state.value.connected) return
        if (!TaskScheduler.preferences(ctx).taskCalendarSync) return
        if (syncScheduled) return
        syncScheduled = true
        main.postDelayed({
            syncScheduled = false
            if (app != null && _state.value.connected && TaskScheduler.preferences(ctx).taskCalendarSync) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { runCatching { syncNow() } }
            }
        }, delayMs)
    }

    fun queueRemoteDelete(eventId: String?) {
        if (eventId.isNullOrBlank()) return
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            val list = pendingDeletes().toMutableSet()
            list += eventId
            savePendingDeletes(list)
            _state.value = _state.value.copy(pendingDeletes = list.size)
        }
    }

    private suspend fun pendingDeletes(): List<String> {
        val raw = runCatching { TaskStore.meta(META_PENDING_DELETES) }.getOrNull() ?: return emptyList()
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).mapNotNull { a.optString(it).ifBlank { null } }
        }.getOrDefault(emptyList())
    }

    private suspend fun savePendingDeletes(ids: Collection<String>) {
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        if (ids.isEmpty()) TaskStore.deleteMeta(META_PENDING_DELETES) else TaskStore.putMeta(META_PENDING_DELETES, arr.toString())
    }

    /** Runs a full incremental sync: pending deletes, pull (Google wins), then push local dirty changes. */
    suspend fun syncNow(): Boolean {
        val context = app ?: return false
        init(context)
        if (!_state.value.connected) return false
        if (!TaskScheduler.preferences(context).taskCalendarSync) return false
        return mutex.withLock {
            _state.value = _state.value.copy(status = Status.SYNCING, error = null)
            var ok = false
            try {
                drainPendingDeletes()
                pull()
                push()
                val now = System.currentTimeMillis()
                TaskStore.putMeta(META_LAST_SYNC, now.toString())
                loadSession()?.let { s ->
                    saveSession(s.optString("refresh"), s.optString("access"), s.optLong("expiresAt"), now)
                }
                _state.value = _state.value.copy(
                    status = Status.IDLE, error = null, lastSync = now,
                    pendingDeletes = pendingDeletes().size,
                )
                ok = true
            } catch (e: GoogleException) {
                Log.w(TAG, "sync failed: $e", e)
                if (e.signedOut) {
                    runCatching { blob(context).clear() }
                    auth = null
                    _state.value = State(configured = configured, status = Status.OFF, error = "Google Calendar session expired; connect again.")
                } else {
                    _state.value = _state.value.copy(status = Status.ERROR, error = e.message)
                }
            } catch (e: Exception) {
                Log.w(TAG, "sync failed: $e", e)
                _state.value = _state.value.copy(status = Status.ERROR, error = e.message ?: e.javaClass.simpleName)
            }
            ok
        }
    }

    private fun apiUrl(path: String): String = "$API$path"

    private fun request(method: String, url: String, body: JSONObject? = null, headers: Map<String, String> = emptyMap()): JSONObject {
        val bytes = body?.toString()?.toByteArray(Charsets.UTF_8)
        val call = { token: String ->
            Http.call(
                method, url, token, bytes,
                if (bytes != null) "application/json; charset=UTF-8" else null,
                headers, accept = setOf(404, 410, 412),
            )
        }
        var token = accessToken()
        var response = try {
            call(token)
        } catch (e: GoogleException) {
            if (e.code == 401) {
                token = accessToken(force = true)
                call(token)
            } else throw e
        }
        val json = runCatching { response.json() }.getOrNull() ?: JSONObject()
        if (response.code == 404 || response.code == 410 || response.code == 412) {
            json.put("_status", response.code)
        }
        return json
    }

    private suspend fun drainPendingDeletes() {
        val ids = pendingDeletes().toMutableList()
        if (ids.isEmpty()) return
        val left = ArrayList<String>()
        for (id in ids) {
            val encoded = Http.encode(id)
            val res = try {
                Http.call("DELETE", apiUrl("/calendars/primary/events/$encoded"), accessToken(), accept = setOf(404, 410))
            } catch (e: GoogleException) {
                if (e.signedOut || e.passing) {
                    left += id
                    if (e.signedOut) throw e
                } else {
                    // Permanently rejected delete: drop it to avoid an endless loop.
                }
                continue
            }
            if (res.code >= 500 || res.code == 429) left += id
        }
        savePendingDeletes(left)
        _state.value = _state.value.copy(pendingDeletes = left.size)
    }

    private fun parseEventTime(obj: JSONObject?): Long? {
        obj ?: return null
        val dt = obj.optString("dateTime")
        if (dt.isNotBlank()) {
            return runCatching { OffsetDateTime.parse(dt).toInstant().toEpochMilli() }
                .recoverCatching { Instant.parse(dt).toEpochMilli() }
                .getOrNull()
        }
        val date = obj.optString("date")
        if (date.isNotBlank()) {
            return runCatching {
                LocalDate.parse(date).atTime(LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrNull()
        }
        return null
    }

    private fun parseUpdated(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        return runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }
            .recoverCatching { Instant.parse(raw).toEpochMilli() }
            .getOrDefault(0L)
    }

    private fun taskIdOfEvent(event: JSONObject): String? =
        event.optJSONObject("extendedProperties")?.optJSONObject("private")?.optString(PRIVATE_TASK_KEY)?.ifBlank { null }

    private fun remoteToTask(event: JSONObject, existing: TaskRecord?, now: Long): TaskRecord? {
        val eventId = event.optString("id").ifBlank { return null }
        val taskId = taskIdOfEvent(event) ?: existing?.id ?: return null
        val start = parseEventTime(event.optJSONObject("start"))
        val end = parseEventTime(event.optJSONObject("end"))
        val duration = if (start != null && end != null && end > start) ((end - start) / 60_000L).toInt() else existing?.durationMin ?: 60
        val updated = parseUpdated(event.optString("updated"))
        return (existing ?: TaskRecord(
            id = taskId,
            title = event.optString("summary").ifBlank { "Untitled" },
            bodyMarkdown = event.optString("description"),
            scope = TaskScope.GLOBAL,
            dueAt = start,
            durationMin = duration,
            calendarSynced = true,
            createdAt = now,
        )).copy(
            id = taskId,
            title = event.optString("summary").ifBlank { existing?.title ?: "Untitled" }.take(TaskRecord.MAX_TITLE),
            bodyMarkdown = event.optString("description").take(TaskRecord.MAX_BODY),
            dueAt = start ?: existing?.dueAt,
            durationMin = duration.coerceIn(5, 1440),
            calendarSynced = true,
            googleEventId = eventId,
            googleEtag = event.optString("etag").ifBlank { null },
            lastSyncedAt = now,
            remoteUpdatedAt = updated,
            localDirty = false,
            updatedAt = maxOf(existing?.updatedAt ?: now, updated, now),
        ).normalized()
    }

    private suspend fun pull() {
        var syncToken = TaskStore.meta(META_SYNC_TOKEN)
        var fullAttempted = false
        while (true) {
            var pageToken: String? = null
            var nextSyncToken: String? = null
            var sawAny = false
            try {
                do {
                    val params = StringBuilder("maxResults=250&showDeleted=true&singleEvents=false")
                    if (pageToken != null) {
                        params.append("&pageToken=").append(Http.encode(pageToken))
                    } else if (syncToken != null) {
                        params.append("&syncToken=").append(Http.encode(syncToken))
                    } else {
                        params.append("&timeMin=").append(Http.encode("2000-01-01T00:00:00Z"))
                    }
                    val o = request("GET", apiUrl("/calendars/primary/events?$params"))
                    val status = o.optInt("_status", 0)
                    if (status == 410) throw GoogleException(410, "fullSyncRequired", "sync token expired")
                    if (status != 0) throw GoogleException(status, "", "events.list failed")
                    val items = o.optJSONArray("items") ?: JSONArray()
                    for (i in 0 until items.length()) {
                        val event = items.optJSONObject(i) ?: continue
                        val eventId = event.optString("id").ifBlank { continue }
                        val cancelled = event.optString("status") == "cancelled"
                        val existingByEvent = TaskStore.byGoogleEventId(eventId)
                        val taskId = taskIdOfEvent(event)
                        val existing = existingByEvent ?: taskId?.let { TaskStore.byId(it) }
                        if (cancelled) {
                            if (existing != null) {
                                TaskStore.applyRemoteDelete(existing.id)
                                sawAny = true
                            }
                            continue
                        }
                        if (existing == null && taskId == null) continue
                        val mapped = remoteToTask(event, existing, System.currentTimeMillis()) ?: continue
                        TaskStore.applyRemote(mapped)
                        sawAny = true
                    }
                    nextSyncToken = o.optString("nextSyncToken").ifEmpty { null }
                    pageToken = o.optString("nextPageToken").ifEmpty { null }
                } while (pageToken != null)
                if (!nextSyncToken.isNullOrBlank()) TaskStore.putMeta(META_SYNC_TOKEN, nextSyncToken!!)
                break
            } catch (e: GoogleException) {
                if (e.code == 410 && !fullAttempted) {
                    fullAttempted = true
                    syncToken = null
                    TaskStore.deleteMeta(META_SYNC_TOKEN)
                    continue
                }
                throw e
            }
        }
    }

    private fun eventBody(task: TaskRecord): JSONObject {
        val zone = ZoneId.systemDefault()
        val startMs = task.dueAt ?: System.currentTimeMillis()
        val start = Instant.ofEpochMilli(startMs).atZone(zone)
        val end = Instant.ofEpochMilli(startMs + task.durationMin * 60_000L).atZone(zone)
        val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        val startObj = JSONObject().put("dateTime", formatter.format(start)).put("timeZone", zone.id)
        val endObj = JSONObject().put("dateTime", formatter.format(end)).put("timeZone", zone.id)
        val description = buildString {
            append(task.bodyMarkdown.trim())
            if (task.completed) {
                if (isNotEmpty()) append("\n\n")
                append("[x] Completed in Polars")
            }
        }
        return JSONObject()
            .put("summary", task.title.ifBlank { "Untitled" })
            .put("description", description)
            .put("start", startObj)
            .put("end", endObj)
            .put("extendedProperties", JSONObject().put("private", JSONObject().put(PRIVATE_TASK_KEY, task.id)))
    }

    private suspend fun push() {
        val tasks = TaskStore.calendarTasksOnce()
        for (task in tasks) {
            if (!task.calendarSynced) continue
            // Never upload vault-linked/encrypted task content to Google Calendar.
            if (task.encrypted || TaskStore.isVaultNote(task.noteId)) continue
            val needsCreate = task.googleEventId.isNullOrBlank()
            if (!needsCreate && !task.localDirty) continue
            val body = eventBody(task)
            val now = System.currentTimeMillis()
            if (needsCreate) {
                val o = request("POST", apiUrl("/calendars/primary/events"), body)
                val id = o.optString("id")
                if (id.isBlank()) continue
                TaskStore.markSynced(task.id, id, o.optString("etag").ifBlank { null }, now, parseUpdated(o.optString("updated")))
            } else {
                val eventId = task.googleEventId!!
                val url = apiUrl("/calendars/primary/events/${Http.encode(eventId)}")
                val headers = task.googleEtag?.takeIf { it.isNotBlank() }?.let { mapOf("If-Match" to it) } ?: emptyMap()
                val o = request("PUT", url, body, headers)
                when (o.optInt("_status", 0)) {
                    404, 410 -> {
                        // Event was deleted on Google side: Google wins -> recreate from local? Requirement
                        // Google wins, so absence means delete local linked task.
                        TaskStore.applyRemoteDelete(task.id)
                    }
                    412 -> {
                        // Out-of-date etag: fetch the Google copy and overwrite local state.
                        val fresh = request("GET", url)
                        val status = fresh.optInt("_status", 0)
                        if (status == 404 || status == 410) {
                            TaskStore.applyRemoteDelete(task.id)
                        } else if (status == 0 && fresh.optString("id").isNotBlank()) {
                            val existing = TaskStore.byId(task.id)
                            remoteToTask(fresh, existing, System.currentTimeMillis())?.let { TaskStore.applyRemote(it) }
                        }
                    }
                    else -> {
                        TaskStore.markSynced(task.id, eventId, o.optString("etag").ifBlank { null }, now, parseUpdated(o.optString("updated")))
                    }
                }
            }
        }
    }
}
