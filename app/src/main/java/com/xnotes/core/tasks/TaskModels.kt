package com.xnotes.core.tasks

import org.json.JSONArray
import org.json.JSONObject

/** Priority tiers for agenda tasks; urgent/high/local rich work can be grouped and colour-coded. */
enum class TaskPriority(val rank: Int, val key: String) {
    URGENT(0, "urgent"),
    HIGH(1, "high"),
    MEDIUM(2, "medium"),
    LOW(3, "low");

    companion object {
        fun fromKey(raw: String?): TaskPriority = entries.firstOrNull { it.key == raw } ?: MEDIUM
        fun fromRank(rank: Int): TaskPriority = entries.firstOrNull { it.rank == rank } ?: MEDIUM
    }
}

/** What a task belongs to: the Dashboard/Agenda, or one note's metadata. */
enum class TaskScope(val key: String) {
    GLOBAL("global"),
    FILE("file");

    companion object {
        fun fromKey(raw: String?): TaskScope = if (raw == FILE.key) FILE else GLOBAL
    }
}

/**
 * One local-first task / calendar event. Rich tasks may carry a Markdown body with numbered and
 * checkbox lists, internal note links and external URLs; Google Calendar-synced tasks are stored
 * with the same shape but the composer keeps them free of local-only fields.
 */
data class TaskRecord(
    val id: String,
    val title: String,
    val bodyMarkdown: String = "",
    val scope: TaskScope = TaskScope.GLOBAL,
    val noteId: String? = null,
    val noteTitle: String? = null,
    val dueAt: Long? = null,
    val durationMin: Int = 60,
    val completed: Boolean = false,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val tags: List<String> = emptyList(),
    val colorArgb: Int = TaskColors.DEFAULT,
    val calendarSynced: Boolean = false,
    val externalUrl: String? = null,
    /** True when linked to a note inside an encrypted folder; sensitive fields are encrypted at rest. */
    val encrypted: Boolean = false,
    val googleEventId: String? = null,
    val googleEtag: String? = null,
    val lastSyncedAt: Long = 0L,
    val remoteUpdatedAt: Long = 0L,
    /** Local edit not yet pushed to Google Calendar. */
    val localDirty: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    /** A calendar event is one clean title + time + description; rich local-only data is not sent. */
    fun calendarEventDescription(): String = bodyMarkdown.trim()

    fun normalized(): TaskRecord {
        val cleanTitle = title.trim().take(MAX_TITLE)
        val cleanBody = bodyMarkdown.replace("\r\n", "\n").take(MAX_BODY)
        val cleanTags = tags.map { it.trim() }.filter { it.isNotEmpty() }
            .map { it.take(MAX_TAG) }.distinctBy { it.lowercase() }.take(MAX_TAGS)
        val now = System.currentTimeMillis()
        return copy(
            title = cleanTitle,
            bodyMarkdown = cleanBody,
            noteId = noteId?.trim()?.ifBlank { null },
            noteTitle = noteTitle?.trim()?.take(MAX_NOTE_TITLE)?.ifBlank { null },
            durationMin = durationMin.coerceIn(5, 1440),
            tags = cleanTags,
            externalUrl = externalUrl?.trim()?.take(MAX_URL)?.ifBlank { null },
            createdAt = if (createdAt > 0L) createdAt else now,
            updatedAt = if (updatedAt > 0L) updatedAt else now,
        )
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("body_markdown", bodyMarkdown)
        .put("scope", scope.key)
        .apply {
            noteId?.let { put("note_id", it) }
            noteTitle?.let { put("note_title", it) }
            dueAt?.let { put("due_at", it) }
        }
        .put("duration_min", durationMin)
        .put("completed", completed)
        .put("priority", priority.key)
        .put("tags", JSONArray().apply { tags.forEach { put(it) } })
        .put("color_argb", colorArgb)
        .put("calendar_synced", calendarSynced)
        .apply {
            externalUrl?.let { put("external_url", it) }
            googleEventId?.let { put("google_event_id", it) }
            googleEtag?.let { put("google_etag", it) }
        }
        .put("encrypted", encrypted)
        .put("last_synced_at", lastSyncedAt)
        .put("remote_updated_at", remoteUpdatedAt)
        .put("local_dirty", localDirty)
        .put("created_at", createdAt)
        .put("updated_at", updatedAt)

    companion object {
        const val MAX_TITLE = 500
        const val MAX_BODY = 50_000
        const val MAX_TAGS = 32
        const val MAX_TAG = 48
        const val MAX_NOTE_TITLE = 240
        const val MAX_URL = 2_048

        fun fromJson(o: JSONObject?): TaskRecord? {
            o ?: return null
            val id = o.optString("id").trim()
            if (id.isEmpty() || id.length > 96) return null
            val title = o.optString("title").take(MAX_TITLE)
            val tagsArr = o.optJSONArray("tags")
            val tags = if (tagsArr == null) emptyList() else (0 until minOf(tagsArr.length(), MAX_TAGS))
                .mapNotNull { tagsArr.optString(it).ifBlank { null } }
            val due = if (o.has("due_at") && !o.isNull("due_at")) o.optLong("due_at").takeIf { it > 0L } else null
            return TaskRecord(
                id = id,
                title = title,
                bodyMarkdown = o.optString("body_markdown").take(MAX_BODY),
                scope = TaskScope.fromKey(o.optString("scope")),
                noteId = o.optString("note_id").ifBlank { null },
                noteTitle = o.optString("note_title").ifBlank { null },
                dueAt = due,
                durationMin = o.optInt("duration_min", 60).coerceIn(5, 1440),
                completed = o.optBoolean("completed", false),
                priority = TaskPriority.fromKey(o.optString("priority")),
                tags = tags,
                colorArgb = o.optInt("color_argb", TaskColors.DEFAULT),
                calendarSynced = o.optBoolean("calendar_synced", false),
                externalUrl = o.optString("external_url").ifBlank { null },
                encrypted = o.optBoolean("encrypted", false),
                googleEventId = o.optString("google_event_id").ifBlank { null },
                googleEtag = o.optString("google_etag").ifBlank { null },
                lastSyncedAt = o.optLong("last_synced_at", 0L),
                remoteUpdatedAt = o.optLong("remote_updated_at", 0L),
                localDirty = o.optBoolean("local_dirty", false),
                createdAt = o.optLong("created_at", 0L),
                updatedAt = o.optLong("updated_at", 0L),
            ).normalized()
        }
    }
}

/** Priority/badge colours used by the dashboard, cards, graph and notifications. */
object TaskColors {
    const val DEFAULT = 0xFF3B82F6.toInt()
    val PALETTE: List<Int> = listOf(
        0xFFEF4444.toInt(), // red
        0xFFF59E0B.toInt(), // amber
        0xFF3B82F6.toInt(), // blue
        0xFF10B981.toInt(), // emerald
        0xFF8B5CF6.toInt(), // violet
        0xFFEC4899.toInt(), // pink
        0xFF14B8A6.toInt(), // teal
        0xFF64748B.toInt(), // slate
    )

    fun forPriority(priority: TaskPriority): Int = when (priority) {
        TaskPriority.URGENT -> 0xFFEF4444.toInt()
        TaskPriority.HIGH -> 0xFFF59E0B.toInt()
        TaskPriority.MEDIUM -> 0xFF3B82F6.toInt()
        TaskPriority.LOW -> 0xFF10B981.toInt()
    }
}

/** Markdown checkbox helpers shared by the composer preview and task cards. */
object TaskMarkdown {
    private val TODO = Regex("""^(\s*)[-*]\s+\[([ xX])\]\s+(.*)$""")

    data class ChecklistItem(
        val lineIndex: Int,
        val checked: Boolean,
        val text: String,
        val indent: String,
    )

    fun checklist(body: String): List<ChecklistItem> =
        body.replace("\r\n", "\n").lines().mapIndexedNotNull { index, line ->
            val m = TODO.matchEntire(line) ?: return@mapIndexedNotNull null
            ChecklistItem(index, m.groupValues[2].lowercase() == "x", m.groupValues[3], m.groupValues[1])
        }

    fun setChecked(body: String, lineIndex: Int, checked: Boolean): String {
        val lines = body.replace("\r\n", "\n").split("\n").toMutableList()
        if (lineIndex !in lines.indices) return body
        val m = TODO.matchEntire(lines[lineIndex]) ?: return body
        lines[lineIndex] = "${m.groupValues[1]}- [${if (checked) "x" else " "}] ${m.groupValues[3]}"
        return lines.joinToString("\n")
    }

    /** Add a fresh checkbox item at the end of a Markdown body, preserving existing lines. */
    fun appendChecklistItem(body: String, text: String): String {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return body
        val base = body.trimEnd()
        return if (base.isEmpty()) "- [ ] $clean" else "$base\n- [ ] $clean"
    }

    /** Every task/check line is a separate actionable item; useful to split rich checklists. */
    fun uncheckedItems(body: String): List<String> = checklist(body).filter { !it.checked }.map { it.text.trim() }.filter { it.isNotEmpty() }

    /** Append internal note links / URLs referenced by a task into a clean Markdown index. */
    fun ensureNoteLink(body: String, noteTitle: String, noteId: String): String {
        val link = "[[$noteTitle]]"
        if (body.contains(link)) return body
        return if (body.isBlank()) "- Note: $link" else "${body.trimEnd()}\n- Note: $link"
    }
}

/** Full JSON backup/restore for tasks, and merge-by-id conflict-safe restore. */
object TaskBackup {
    const val FORMAT = "polars-tasks"
    const val VERSION = 1
    const val MAX_TASKS = 10_000

    class Parsed(val tasks: List<TaskRecord>)
    class MergeResult(
        val tasks: List<TaskRecord>,
        val added: Int,
        val updated: Int,
        val keptLocal: Int,
    )

    fun export(tasks: List<TaskRecord>, exportedAt: Long = System.currentTimeMillis()): String {
        val arr = JSONArray()
        for (t in tasks.take(MAX_TASKS)) arr.put(t.toJson())
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exported_at", exportedAt)
            .put("tasks", arr)
            .toString(2)
    }

    fun parse(raw: String): Parsed? = runCatching {
        val root = JSONObject(raw)
        if (root.optString("format") != FORMAT) return null
        val arr = root.optJSONArray("tasks") ?: return null
        if (arr.length() > MAX_TASKS) return null
        val out = ArrayList<TaskRecord>(arr.length())
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val t = TaskRecord.fromJson(arr.optJSONObject(i)) ?: continue
            if (seen.add(t.id)) out += t
        }
        Parsed(out)
    }.getOrNull()

    /** Merge imported tasks into [existing]: newer [updatedAt] wins per id, local-only tasks are kept. */
    fun merge(existing: List<TaskRecord>, incoming: List<TaskRecord>): MergeResult {
        val byId = LinkedHashMap<String, TaskRecord>(existing.size + incoming.size)
        for (t in existing) byId[t.id] = t
        var added = 0
        var updated = 0
        var kept = 0
        for (inc in incoming) {
            val cur = byId[inc.id]
            if (cur == null) {
                byId[inc.id] = inc
                added++
            } else if (inc.updatedAt > cur.updatedAt) {
                byId[inc.id] = inc
                updated++
            } else if (cur != inc) {
                kept++
            }
        }
        return MergeResult(byId.values.toList(), added, updated, kept)
    }
}
