package com.xnotes.tasks

import com.xnotes.core.tasks.TaskColors
import com.xnotes.core.tasks.TaskMarkdown
import com.xnotes.core.tasks.TaskPriority
import com.xnotes.core.tasks.TaskRecord
import com.xnotes.core.tasks.TaskScope
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * LLM tool implementations for the task manager. These are exposed through the existing Math Studio
 * VLM tool catalog and per-tool Allow/Ask/Deny policy broker.
 */
object TaskApi {
    val names: Set<String> = setOf(
        "create_calendar_event",
        "create_rich_todo",
        "query_todos",
        "update_todo_status",
    )

    suspend fun execute(name: String, args: JSONObject): JSONObject? {
        if (name !in names) return null
        return try {
            when (name) {
                "create_calendar_event" -> createCalendarEvent(args)
                "create_rich_todo" -> createRichTodo(args)
                "query_todos" -> queryTodos(args)
                "update_todo_status" -> updateStatus(args)
                else -> null
            }
        } catch (t: Throwable) {
            JSONObject().put("ok", false).put("tool", name).put("error", t.message ?: t.javaClass.simpleName)
        }
    }

    private fun ok(vararg pairs: Pair<String, Any?>): JSONObject = JSONObject().apply {
        put("ok", true)
        for ((k, v) in pairs) if (v != null) put(k, v)
    }

    private fun priorityOf(raw: String?): TaskPriority {
        val key = raw?.trim()?.lowercase().orEmpty()
        return when (key) {
            "urgent", "critical", "p0", "0" -> TaskPriority.URGENT
            "high", "p1", "1" -> TaskPriority.HIGH
            "medium", "normal", "p2", "2" -> TaskPriority.MEDIUM
            "low", "p3", "3" -> TaskPriority.LOW
            else -> TaskPriority.fromKey(key)
        }
    }

    private suspend fun createCalendarEvent(args: JSONObject): JSONObject {
        val title = args.optString("title").trim()
        if (title.isBlank()) return JSONObject().put("ok", false).put("error", "title is required")
        val dateRaw = args.optString("date").trim()
        val timeRaw = args.optString("time").trim()
        val zone = ZoneId.systemDefault()
        val dueAt: Long? = when {
            dateRaw.isNotBlank() -> runCatching {
                val date = LocalDate.parse(dateRaw)
                val time = if (timeRaw.isNotBlank()) LocalTime.parse(timeRaw) else LocalTime.of(9, 0)
                LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli()
            }.getOrNull()
            else -> null
        }
        if (dateRaw.isNotBlank() && dueAt == null) {
            return JSONObject().put("ok", false).put("error", "date must be YYYY-MM-DD and time HH:MM")
        }
        val priority = priorityOf(args.optString("priority"))
        val duration = args.optInt("duration", 60).takeIf { it > 0 } ?: 60
        val now = System.currentTimeMillis()
        val task = TaskRecord(
            id = "task_" + UUID.randomUUID().toString(),
            title = title,
            bodyMarkdown = "",
            scope = TaskScope.GLOBAL,
            dueAt = dueAt ?: now,
            durationMin = duration,
            priority = priority,
            colorArgb = TaskColors.forPriority(priority),
            calendarSynced = true,
            localDirty = true,
            createdAt = now,
            updatedAt = now,
        ).normalized()
        val saved = TaskStore.upsert(task, mirrorNote = true, touch = true)
        return ok("task_id" to saved.id, "task" to saved.toJson(), "calendar_synced" to true)
    }

    private suspend fun createRichTodo(args: JSONObject): JSONObject {
        val title = args.optString("title").trim()
        if (title.isBlank()) return JSONObject().put("ok", false).put("error", "title is required")
        val body = args.optString("markdown_body").let { if (it.isBlank()) args.optString("body_markdown") else it }
        val linkedRaw = args.optString("linked_note_id").ifBlank { args.optString("note_id") }.ifBlank { null }
        val linkedNote = resolveNoteId(linkedRaw)
        val dueRaw = when {
            args.has("due_timestamp") && !args.isNull("due_timestamp") -> args.optLong("due_timestamp", 0L)
            args.has("due_at") && !args.isNull("due_at") -> args.optLong("due_at", 0L)
            else -> 0L
        }
        val dueAt = dueRaw.takeIf { it > 0L }?.let { if (it < 100_000_000_000L) it * 1000L else it }
        val priority = priorityOf(args.optString("priority"))
        val tags = ArrayList<String>()
        args.optJSONArray("tags")?.let { a -> for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let { tags += it } }
        if (tags.isEmpty()) args.optString("tags").split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { tags += it }
        val now = System.currentTimeMillis()
        val noteTitle = linkedNote?.let { displayTitleOf(it) }
        val richBody = if (linkedNote != null) TaskMarkdown.ensureNoteLink(body, noteTitle ?: "Linked note", linkedNote) else body
        val task = TaskRecord(
            id = "task_" + UUID.randomUUID().toString(),
            title = title,
            bodyMarkdown = richBody,
            scope = if (linkedNote != null) TaskScope.FILE else TaskScope.GLOBAL,
            noteId = linkedNote,
            noteTitle = noteTitle,
            dueAt = dueAt,
            durationMin = args.optInt("duration", 60).takeIf { it > 0 } ?: 60,
            priority = priority,
            tags = tags,
            colorArgb = TaskColors.forPriority(priority),
            calendarSynced = false,
            createdAt = now,
            updatedAt = now,
        ).normalized()
        val saved = TaskStore.upsert(task, mirrorNote = true, touch = true)
        return ok("task_id" to saved.id, "task" to saved.toJson(), "calendar_synced" to false)
    }

    /** Resolve a note reference (stable file id, or a legacy URI from an older prompt) to its unique id. */
    private suspend fun resolveNoteId(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val looksLikeUri = value.contains("://")
        if (!looksLikeUri) return value.takeIf { com.xnotes.core.util.FileIds.valid(it) }
        val mapped = runCatching { TaskStore.mirror?.fileIdForLegacyNoteId(value) }.getOrNull()
        return mapped?.takeIf { com.xnotes.core.util.FileIds.valid(it) }
    }

    /** User-facing title of a linked note, resolved from its unique id (never parsed out of a name/URI). */
    private fun displayTitleOf(noteId: String): String {
        val name = com.xnotes.platform.FileIdentity.nameForId(noteId)
        if (!name.isNullOrBlank()) return com.xnotes.core.util.DocumentKind.stripSuffix(name)
        return "Linked note"
    }

    private suspend fun queryTodos(args: JSONObject): JSONObject {
        val scope = args.optString("scope").trim().lowercase()
        val noteId = resolveNoteId(args.optString("note_id").ifBlank { args.optString("linked_note_id") })
        var from: Long? = null
        var to: Long? = null
        val range = args.optJSONObject("date_range")
        if (range != null) {
            if (range.has("from") || range.has("start")) from = range.optLong("from", range.optLong("start", 0L)).takeIf { it > 0L }
            if (range.has("to") || range.has("end")) to = range.optLong("to", range.optLong("end", 0L)).takeIf { it > 0L }
        } else {
            val rangeStr = args.optString("date_range").trim()
            if (rangeStr.contains("..")) {
                val parts = rangeStr.split("..", limit = 2)
                from = parseDateOrMillis(parts.getOrNull(0))?.takeIf { it > 0L }
                to = parseDateOrMillis(parts.getOrNull(1))?.takeIf { it > 0L }
            }
        }
        if (from == null && args.has("from")) from = parseDateOrMillis(args.optString("from"))
        if (to == null && args.has("to")) to = parseDateOrMillis(args.optString("to"))
        var list = TaskStore.visibleTasks(TaskStore.allOnce())
        if (scope == "global" || scope == "agenda" || scope == "dashboard") list = list.filter { it.scope == TaskScope.GLOBAL }
        else if (scope == "file" || scope == "note") list = list.filter { it.scope == TaskScope.FILE }
        if (noteId != null) list = list.filter { it.noteId == noteId }
        if (from != null) list = list.filter { (it.dueAt ?: Long.MIN_VALUE) >= from!! }
        if (to != null) list = list.filter { (it.dueAt ?: Long.MAX_VALUE) <= to!! }
        if (args.has("completed") && !args.isNull("completed")) {
            val want = args.optBoolean("completed")
            list = list.filter { it.completed == want }
        }
        val arr = JSONArray()
        list.take(200).forEach { arr.put(it.toJson()) }
        return ok("count" to list.size, "tasks" to arr)
    }

    private fun parseDateOrMillis(raw: String?): Long? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        s.toLongOrNull()?.let { return if (it < 100_000_000_000L) it * 1000L else it }
        return runCatching {
            val date = LocalDate.parse(s.take(10))
            val zone = ZoneId.systemDefault()
            if (s.length > 10 && s.contains('T')) {
                java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli()
            } else {
                date.atStartOfDay(zone).toInstant().toEpochMilli()
            }
        }.getOrNull()
    }

    private suspend fun updateStatus(args: JSONObject): JSONObject {
        val taskId = args.optString("task_id").ifBlank { args.optString("id") }.trim()
        if (taskId.isBlank()) return JSONObject().put("ok", false).put("error", "task_id is required")
        val completed = if (args.has("completed")) args.optBoolean("completed") else args.optString("status").lowercase() in setOf("done", "completed", "complete", "true")
        val updated = TaskStore.toggleCompleted(taskId, completed)
            ?: return JSONObject().put("ok", false).put("error", "Task not found: $taskId")
        if (updated.calendarSynced) {
            runCatching { GoogleCalendarSync.requestSyncSoon(com.xnotes.tasks.TaskStore.appContext()) }
        }
        return ok("task_id" to updated.id, "completed" to updated.completed, "task" to updated.toJson())
    }
}
