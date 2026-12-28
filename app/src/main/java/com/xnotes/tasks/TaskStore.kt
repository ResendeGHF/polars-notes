package com.xnotes.tasks

import android.content.Context
import androidx.room.Room
import com.xnotes.core.tasks.TaskBackup
import com.xnotes.core.tasks.TaskRecord
import com.xnotes.core.tasks.TaskScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Adapter implemented by the editor for note sidecar metadata (`.xnote/metadata.json`). */
interface TaskNoteMirror {
    /** [noteId] is the file's stable unique id, never its name or reusable URI. */
    fun isLocked(noteId: String): Boolean
    fun isVault(noteId: String): Boolean
    /** Current sidecar tasks for [noteId], or null when unreadable/locked. */
    fun read(noteId: String): List<TaskRecord>?
    /** Write [tasks] into [noteId]'s sidecar metadata; false when locked/failed (caller queues). */
    fun write(noteId: String, tasks: List<TaskRecord>): Boolean
    /** Resolve a pre-migration URI-keyed task to the current file's unique id. */
    fun fileIdForLegacyNoteId(legacy: String): String? = null
    /** Where the file with [fileId] currently lives, for opening it. */
    fun uriForFileId(fileId: String): String? = null
}

/**
 * Local-first task repository backed by Room. The task table is the indexed source for the
 * dashboard, file-level TODOs and Google Calendar reconciliation; linked note metadata is kept in
 * the folder's hidden metadata sidecar and a persistent queue reconciles later if a vault is locked.
 */
object TaskStore {
    private const val META_SYNC_TOKEN = "calendar_sync_token"
    private const val META_CALENDAR_ID = "calendar_id"
    private const val META_CALENDAR_EMAIL = "calendar_email"

    @Volatile private var app: Context? = null
    @Volatile private var db: TaskDatabase? = null
    @Volatile var mirror: TaskNoteMirror? = null

    /** Optional callbacks wired by the notification/sync layer. */
    @Volatile var onTasksChanged: ((Context) -> Unit)? = null
    @Volatile var onCalendarLocalChange: ((Context) -> Unit)? = null
    @Volatile var onLocalDelete: ((TaskRecord) -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _tasks = MutableStateFlow<List<TaskRecord>>(emptyList())
    val tasks: StateFlow<List<TaskRecord>> = _tasks

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    @Synchronized
    fun init(context: Context) {
        if (db != null) return
        val ctx = context.applicationContext
        app = ctx
        val database = Room.databaseBuilder(ctx, TaskDatabase::class.java, "tasks.db")
            .fallbackToDestructiveMigration()
            .build()
        db = database
        scope.launch {
            database.tasks().observeAll().collect { list ->
                _tasks.value = list.map { decode(it) }
            }
        }
        _ready.value = true
        // Recover timers/sync for tasks saved before this launch.
        runCatching {
            GoogleCalendarSync.init(ctx)
            onTasksChanged = { TaskScheduler.refresh(it) }
            onCalendarLocalChange = { GoogleCalendarSync.requestSyncSoon(it) }
            onLocalDelete = { rec -> GoogleCalendarSync.queueRemoteDelete(rec.googleEventId) }
            TaskScheduler.refresh(ctx)
        }
        // Drain any metadata mutations queued while a vault was locked.
        scope.launch { runCatching { drainQueue() } }
    }

    private fun db(): TaskDatabase = db ?: error("TaskStore not initialised")
    private fun ctx(): Context = app ?: error("TaskStore not initialised")
    fun appContext(): Context = ctx()

    // --- encoding/decoding ---

    private fun encryptIf(text: String, encrypted: Boolean): String =
        if (!encrypted || text.isEmpty()) text else runCatching { TaskCrypto.encrypt(text) }.getOrDefault("")

    private fun decryptIf(text: String, encrypted: Boolean): String =
        if (!encrypted || text.isEmpty()) text else runCatching { TaskCrypto.decrypt(text) }.getOrDefault("")

    private fun encode(r: TaskRecord, encrypted: Boolean): TaskEntity {
        val tagsJson = JSONArray().apply { r.tags.forEach { put(it) } }.toString()
        return TaskEntity(
            id = r.id,
            title = encryptIf(r.title, encrypted),
            bodyMarkdown = encryptIf(r.bodyMarkdown, encrypted),
            scope = r.scope.key,
            noteId = r.noteId?.let { encryptIf(it, encrypted) },
            noteTitle = r.noteTitle?.let { encryptIf(it, encrypted) },
            encrypted = encrypted,
            dueAt = r.dueAt,
            durationMin = r.durationMin,
            completed = r.completed,
            priority = r.priority.key,
            tags = encryptIf(tagsJson, encrypted),
            colorArgb = r.colorArgb,
            calendarSynced = r.calendarSynced,
            externalUrl = r.externalUrl?.let { encryptIf(it, encrypted) },
            localDirty = r.localDirty,
            googleEventId = r.googleEventId,
            googleEtag = r.googleEtag,
            lastSyncedAt = r.lastSyncedAt,
            remoteUpdatedAt = r.remoteUpdatedAt,
            createdAt = r.createdAt,
            updatedAt = r.updatedAt,
        )
    }

    private fun decode(e: TaskEntity): TaskRecord {
        val enc = e.encrypted
        val tagsRaw = decryptIf(e.tags, enc)
        val tags = runCatching {
            val arr = JSONArray(tagsRaw)
            (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }
        }.getOrDefault(emptyList())
        val title = decryptIf(e.title, enc).ifBlank { if (enc) "[Encrypted task]" else "" }
        return TaskRecord(
            id = e.id,
            title = title,
            bodyMarkdown = decryptIf(e.bodyMarkdown, enc),
            scope = TaskScope.fromKey(e.scope),
            noteId = e.noteId?.let { decryptIf(it, enc) },
            noteTitle = e.noteTitle?.let { decryptIf(it, enc) },
            dueAt = e.dueAt,
            durationMin = e.durationMin,
            completed = e.completed,
            priority = com.xnotes.core.tasks.TaskPriority.fromKey(e.priority),
            tags = tags,
            colorArgb = e.colorArgb,
            calendarSynced = e.calendarSynced,
            externalUrl = e.externalUrl?.let { decryptIf(it, enc) },
            encrypted = enc,
            googleEventId = e.googleEventId,
            googleEtag = e.googleEtag,
            lastSyncedAt = e.lastSyncedAt,
            remoteUpdatedAt = e.remoteUpdatedAt,
            localDirty = e.localDirty,
            createdAt = e.createdAt,
            updatedAt = e.updatedAt,
        )
    }

    private fun isVault(noteId: String?): Boolean =
        noteId != null && runCatching { mirror?.isVault(noteId) == true }.getOrDefault(false)

    fun isVaultNote(noteId: String?): Boolean = isVault(noteId)

    private fun bump(record: TaskRecord, existing: TaskEntity?, touch: Boolean): TaskRecord {
        val r = record.normalized()
        val stamp = if (touch) maxOf(System.currentTimeMillis(), (existing?.updatedAt ?: r.updatedAt) + 1L) else r.updatedAt
        return r.copy(
            createdAt = if (r.createdAt > 0L) r.createdAt else (existing?.createdAt ?: stamp),
            updatedAt = if (stamp > 0L) stamp else System.currentTimeMillis(),
        )
    }

    // --- public queries ---

    suspend fun allOnce(): List<TaskRecord> = db().tasks().all().map { decode(it) }

    suspend fun byId(id: String): TaskRecord? = db().tasks().byId(id)?.let { decode(it) }

    suspend fun forNoteOnce(noteId: String): List<TaskRecord> =
        db().tasks().all().map { decode(it) }.filter { it.noteId == noteId }

    suspend fun byGoogleEventId(eventId: String): TaskRecord? = db().tasks().byGoogleEvent(eventId)?.let { decode(it) }

    /** Tasks visible in global UI/tools: hides tasks linked to locked encrypted folders. */
    fun visibleTasks(list: List<TaskRecord>): List<TaskRecord> {
        val m = mirror ?: return list
        return list.filter { t -> t.noteId == null || !runCatching { m.isLocked(t.noteId) }.getOrDefault(true) }
    }

    suspend fun calendarTasksOnce(): List<TaskRecord> =
        db().tasks().calendarTasks().map { decode(it) }
            .filter { !it.encrypted && (it.noteId == null || !isVault(it.noteId)) }

    suspend fun meta(key: String): String? = db().tasks().meta(key)
    suspend fun putMeta(key: String, value: String) = db().tasks().putMeta(TaskMetaEntity(key, value))
    suspend fun deleteMeta(key: String) = db().tasks().deleteMeta(key)

    fun allBlocking(): List<TaskRecord> = runBlocking(Dispatchers.IO) { allOnce() }
    fun forNoteBlocking(noteId: String): List<TaskRecord> = runBlocking(Dispatchers.IO) { forNoteOnce(noteId) }
    fun calendarBlocking(): List<TaskRecord> = runBlocking(Dispatchers.IO) { calendarTasksOnce() }
    fun byIdBlocking(id: String): TaskRecord? = runBlocking(Dispatchers.IO) { byId(id) }
    fun metaBlocking(key: String): String? = runBlocking(Dispatchers.IO) { meta(key) }
    fun putMetaBlocking(key: String, value: String) = runBlocking(Dispatchers.IO) { putMeta(key, value) }
    fun deleteMetaBlocking(key: String) = runBlocking(Dispatchers.IO) { deleteMeta(key) }

    // --- mutations ---

    /** Insert or update a task. Local edits bump [updatedAt] and mirror linked-note metadata. */
    suspend fun upsert(record: TaskRecord, mirrorNote: Boolean = true, touch: Boolean = true, fromSync: Boolean = false): TaskRecord {
        val existing = db().tasks().byId(record.id)
        val now = System.currentTimeMillis()
        val vault = isVault(record.noteId)
        var next = bump(record, existing, touch)
        val turningSyncOff = !fromSync && existing?.googleEventId != null &&
            (!next.calendarSynced || vault)
        if (fromSync) {
            next = next.copy(encrypted = vault)
        } else {
            next = next.copy(
                encrypted = vault || next.encrypted,
                localDirty = next.calendarSynced && !vault,
            )
        }
        if (vault) {
            // Vault-linked tasks are never eligible for Google Calendar upload.
            next = next.copy(
                encrypted = true,
                calendarSynced = false,
                localDirty = false,
                googleEventId = null,
                googleEtag = null,
                lastSyncedAt = 0L,
                remoteUpdatedAt = 0L,
            )
        } else if (turningSyncOff) {
            next = next.copy(googleEventId = null, googleEtag = null, lastSyncedAt = 0L, remoteUpdatedAt = 0L, localDirty = false)
        }
        val entity = encode(next, next.encrypted || vault)
        db().tasks().upsert(entity)
        val saved = decode(entity)
        if (mirrorNote && saved.noteId != null) {
            val op = when {
                existing == null -> "CREATE"
                existing.completed != entity.completed -> "TOGGLE_COMPLETE"
                else -> "UPDATE"
            }
            mirrorNote(saved.noteId, op, saved.id)
        }
        if (!fromSync) {
            notifyChanged()
            if (turningSyncOff) runCatching { GoogleCalendarSync.queueRemoteDelete(existing?.googleEventId) }
            if (saved.calendarSynced || existing?.googleEventId != null) runCatching { onCalendarLocalChange?.invoke(ctx()) }
        }
        return saved
    }

    suspend fun toggleCompleted(id: String, completed: Boolean): TaskRecord? {
        val existing = db().tasks().byId(id) ?: return null
        val record = decode(existing)
        return upsert(record.copy(completed = completed), touch = true)
    }

    suspend fun delete(id: String) {
        val existing = db().tasks().byId(id) ?: return
        val record = decode(existing)
        db().tasks().delete(id)
        record.noteId?.let { mirrorNote(it, "DELETE", id) }
        runCatching { onLocalDelete?.invoke(record) }
        notifyChanged()
        if (record.calendarSynced || record.googleEventId != null) runCatching { onCalendarLocalChange?.invoke(ctx()) }
    }

    suspend fun deleteForNote(noteId: String) {
        val ids = db().tasks().all().filter { decode(it).noteId == noteId }.map { it.id }
        for (id in ids) db().tasks().delete(id)
        notifyChanged()
    }

    fun deleteForNoteBlocking(noteId: String) {
        if (db == null) return
        runCatching { runBlocking(Dispatchers.IO) { deleteForNote(noteId) } }
    }

    /** Move legacy URI-keyed task links to stable file ids once, so recreated files cannot inherit them. */
    suspend fun migrateLegacyNoteIds() {
        val m = mirror ?: return
        val all = runCatching { db().tasks().all().toList() }.getOrNull() ?: return
        val queued = runCatching { db().tasks().queue() }.getOrDefault(emptyList())
        for (entity in all) {
            val rec = decode(entity)
            val nid = rec.noteId ?: continue
            if (!nid.contains('/') && !nid.contains(':')) continue
            val fid = runCatching { m.fileIdForLegacyNoteId(nid) }.getOrNull()?.takeIf { com.xnotes.core.util.FileIds.valid(it) } ?: continue
            if (fid == nid) continue
            val updated = rec.copy(noteId = fid)
            db().tasks().upsert(encode(updated, updated.encrypted))
            // The queued metadata mutations for the old reference must target the same uuid.
            for (row in queued) {
                val plain = runCatching { TaskCrypto.decrypt(row.noteId) }.getOrDefault(row.noteId)
                if (plain != nid) continue
                val nextNote = if (TaskCrypto.isEncrypted(row.noteId) || isVault(fid)) {
                    runCatching { TaskCrypto.encrypt(fid) }.getOrNull() ?: continue
                } else fid
                db().tasks().enqueue(row.copy(noteId = nextNote))
            }
        }
    }

    /** Sync one note's file-level TODOs into/out of its metadata sidecar. */
    suspend fun syncNoteFromSidecar(noteId: String) {
        val m = mirror ?: return
        val remote = withContext(Dispatchers.IO) {
            if (m.isLocked(noteId)) return@withContext null
            m.read(noteId)
        } ?: return
        val existing = forNoteOnce(noteId)
        val byId = existing.associateBy { it.id }.toMutableMap()
        var changed = false
        val remoteIds = HashSet<String>()
        for (remoteTask in remote) {
            val task = remoteTask.normalized().copy(
                scope = if (remoteTask.scope == TaskScope.FILE) TaskScope.FILE else TaskScope.GLOBAL,
                noteId = noteId,
            )
            remoteIds += task.id
            val local = byId[task.id]
            when {
                local == null -> {
                    val entity = encode(bump(task, null, touch = false), isVault(noteId) || task.encrypted)
                    db().tasks().upsert(entity)
                    changed = true
                }
                task.updatedAt > local.updatedAt -> {
                    val entity = encode(bump(task, db().tasks().byId(task.id), touch = false), isVault(noteId) || task.encrypted)
                    db().tasks().upsert(entity)
                    changed = true
                }
            }
        }
        // Deleted in the file metadata -> remove locally as well (two-way sync).
        for (local in existing) if (local.id !in remoteIds) {
            db().tasks().delete(local.id)
            changed = true
        }
        if (changed) notifyChanged()
    }

    /** Write the DB's current tasks for [noteId] into its sidecar, or queue the mutation if locked. */
    suspend fun mirrorNote(noteId: String, op: String = "UPDATE", taskId: String? = null) {
        val tasks = forNoteOnce(noteId)
        val m = mirror
        val written = withContext(Dispatchers.IO) {
            m != null && !m.isLocked(noteId) && runCatching { m.write(noteId, tasks) }.getOrDefault(false)
        }
        if (written) {
            deleteQueueForNote(noteId)
        } else {
            enqueue(noteId, op, taskId)
        }
    }

    private suspend fun deleteQueueForNote(noteId: String) {
        val rows = db().tasks().queue()
        for (row in rows) {
            val id = runCatching { TaskCrypto.decrypt(row.noteId) }.getOrDefault(row.noteId)
            if (id == noteId) db().tasks().deleteQueue(row.id)
        }
    }

    private suspend fun enqueue(noteId: String, op: String, taskId: String?) {
        val payload = JSONObject().put("op", op).put("task_id", taskId ?: JSONObject.NULL).put("at", System.currentTimeMillis()).toString()
        val encrypted = isVault(noteId) || runCatching { mirror?.isLocked(noteId) == true }.getOrDefault(false)
        val storedPayload = if (encrypted) runCatching { TaskCrypto.encrypt(payload) }.getOrNull() ?: return else payload
        val storedNote = if (encrypted) runCatching { TaskCrypto.encrypt(noteId) }.getOrNull() ?: return else noteId
        db().tasks().enqueue(TaskQueueEntity(noteId = storedNote, payload = storedPayload, createdAt = System.currentTimeMillis()))
    }

    /**
     * Drain queued metadata mutations once a vault is unlocked or the app returns to the foreground.
     * Returns how many notes were reconciled.
     */
    suspend fun drainQueue(): Int {
        val m = mirror ?: return 0
        val rows = db().tasks().queue()
        if (rows.isEmpty()) return 0
        var done = 0
        for ((noteId, events) in rows.groupBy { runCatching { TaskCrypto.decrypt(it.noteId) }.getOrDefault(it.noteId) }) {
            if (withContext(Dispatchers.IO) { m.isLocked(noteId) }) continue
            val tasks = forNoteOnce(noteId)
            val ok = withContext(Dispatchers.IO) { runCatching { m.write(noteId, tasks) }.getOrDefault(false) }
            if (ok) {
                for (event in events) db().tasks().deleteQueue(event.id)
                done += events.size
            }
        }
        if (done > 0) notifyChanged()
        return done
    }

    /** Merge sidecar metadata for every note known to the database; used after a vault unlock. */
    suspend fun reconcileKnownNotes() {
        val m = mirror ?: return
        val noteIds = allOnce().mapNotNull { it.noteId }.toSet()
        for (noteId in noteIds) {
            runCatching { syncNoteFromSidecar(noteId) }
            runCatching { mirrorNote(noteId) }
        }
        drainQueue()
    }

    /** Remove a task because the linked Google event was cancelled/deleted (no remote delete queued). */
    suspend fun applyRemoteDelete(id: String) {
        val existing = db().tasks().byId(id) ?: return
        val record = decode(existing)
        db().tasks().delete(id)
        record.noteId?.let { mirrorNote(it) }
        notifyChanged()
    }

    suspend fun applyRemote(record: TaskRecord): TaskRecord {
        val existing = db().tasks().byId(record.id)
        val vault = isVault(record.noteId)
        var next = record.normalized().copy(encrypted = vault || record.encrypted)
        if (vault) next = next.copy(
            calendarSynced = false, localDirty = false, googleEventId = null, googleEtag = null,
            lastSyncedAt = 0L, remoteUpdatedAt = 0L,
        )
        val entity = encode(bump(next, existing, touch = false), next.encrypted)
        db().tasks().upsert(entity)
        val saved = decode(entity)
        saved.noteId?.let { mirrorNote(it) }
        notifyChanged()
        return saved
    }

    suspend fun markSynced(
        id: String,
        googleEventId: String?,
        googleEtag: String?,
        lastSyncedAt: Long,
        remoteUpdatedAt: Long,
    ) {
        val existing = db().tasks().byId(id) ?: return
        val r = decode(existing).copy(
            googleEventId = googleEventId,
            googleEtag = googleEtag,
            lastSyncedAt = lastSyncedAt,
            remoteUpdatedAt = remoteUpdatedAt,
            localDirty = false,
        )
        db().tasks().upsert(encode(r, existing.encrypted))
        notifyChanged()
    }

    // --- backup/restore ---

    /** Locked encrypted-folder tasks are omitted so their decrypted fields never enter a plaintext export. */
    suspend fun exportJson(): String = TaskBackup.export(
        visibleTasks(allOnce()).filter { !it.encrypted && (it.noteId == null || !isVault(it.noteId)) },
    )

    suspend fun importJson(raw: String): TaskBackup.MergeResult? {
        val parsed = TaskBackup.parse(raw) ?: return null
        val existing = allOnce()
        val merged = TaskBackup.merge(existing, parsed.tasks)
        val current = existing.associateBy { it.id }
        val affectedNotes = HashSet<String>()
        for (task in merged.tasks) {
            val old = current[task.id]
            if (old == null || task.updatedAt > old.updatedAt) {
                val vault = isVault(task.noteId)
                val clean = if (vault) task.copy(
                    calendarSynced = false, localDirty = false, googleEventId = null, googleEtag = null,
                    lastSyncedAt = 0L, remoteUpdatedAt = 0L,
                ) else task.copy(localDirty = task.calendarSynced)
                val entity = encode(bump(clean, db().tasks().byId(task.id), touch = false), vault || task.encrypted)
                db().tasks().upsert(entity)
                task.noteId?.let { affectedNotes += it }
            }
        }
        for (noteId in affectedNotes) mirrorNote(noteId)
        runCatching { migrateLegacyNoteIds() }
        notifyChanged()
        runCatching { onCalendarLocalChange?.invoke(ctx()) }
        return merged
    }

    suspend fun purgeAll() {
        val all = allOnce()
        val notes = all.mapNotNull { it.noteId }.toSet()
        for (t in all) db().tasks().delete(t.id)
        for (noteId in notes) mirrorNote(noteId)
        notifyChanged()
    }

    private fun notifyChanged() {
        val c = app ?: return
        runCatching { onTasksChanged?.invoke(c) }
    }

    internal fun resetMirrorQueueForTests() {
        mirror = null
    }
}
