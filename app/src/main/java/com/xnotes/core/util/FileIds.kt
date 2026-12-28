package com.xnotes.core.util

import org.json.JSONObject
import java.util.UUID

/**
 * Stable per-file identity rules shared by the explorer, tasks, links, graph and companion
 * sharing. A file's id is minted when the file is created (and embedded in `.pnote`/`.pcanva`
 * manifests when possible); renames and moves carry the same id, while a deleted file's id is
 * never handed to a new file with the same name.
 */
object FileIds {
    private const val MAX_ID = 96

    fun newId(): String = UUID.randomUUID().toString()

    fun valid(id: String?): Boolean = !id.isNullOrBlank() && id.length <= MAX_ID && id.none { it.isWhitespace() }

    data class Entry(
        val id: String,
        val modified: Long = -1L,
        val size: Long = -1L,
        val isDir: Boolean = false,
    )

    data class Live(
        val name: String,
        val modified: Long,
        val size: Long,
        val isDir: Boolean,
    )

    data class Folder(
        val selfId: String = "",
        val entries: Map<String, Entry> = emptyMap(),
    )

    data class Reconciled(
        val folder: Folder,
        val idsByName: Map<String, String>,
        val changed: Boolean,
    )

    private fun matches(entry: Entry, live: Live): Boolean {
        if (entry.isDir != live.isDir) return false
        if (live.isDir) return true
        if (entry.modified < 0L) return true
        return entry.modified == live.modified && entry.size == live.size
    }

    /**
     * Match the folder's stored name->id records against the current listing. Same-name files
     * whose fingerprint moved get a fresh id (a deleted file's replacement must not inherit its
     * identity); a stored record matching a different live name follows a rename. Folders match
     * by name, and a folder moved/renamed elsewhere keeps its own sidecar [dirSelfId] identity
     * when that id is not already used here. O(n) over maps; [dirSelfId] is only consulted for
     * otherwise-unmatched folders (rare), never for every directory.
     */
    fun reconcile(
        stored: Folder,
        live: List<Live>,
        dirSelfId: (String) -> String = { "" },
        mint: () -> String = ::newId,
    ): Reconciled {
        val remaining = HashMap<String, Entry>(stored.entries)
        val out = LinkedHashMap<String, Entry>()
        val ids = HashMap<String, String>()
        var changed = false

        // First pass: exact name + matching fingerprint.
        for (item in live) {
            val old = remaining[item.name] ?: continue
            if (!matches(old, item)) continue
            remaining.remove(item.name)
            val updated = Entry(old.id, item.modified, item.size, item.isDir)
            out[item.name] = updated
            ids[item.name] = old.id
            if (updated != old) changed = true
        }
        // Second pass: file rename by fingerprint (never for directories).
        for (item in live) {
            if (item.name in out || item.isDir) continue
            val match = remaining.entries.firstOrNull { !it.value.isDir && matches(it.value, item) }
            if (match != null) {
                remaining.remove(match.key)
                val updated = Entry(match.value.id, item.modified, item.size, false)
                out[item.name] = updated
                ids[item.name] = match.value.id
                changed = true
            }
        }
        // Third pass: unmatched folders keep their own ids.json self id (rename/move across folders).
        val used = HashSet<String>()
        for (e in out.values) used.add(e.id)
        for (item in live) {
            if (item.name in out || !item.isDir) continue
            val self = dirSelfId(item.name).takeIf { valid(it) } ?: continue
            if (self in used) continue
            remaining.entries.firstOrNull { it.value.isDir && it.value.id == self }?.let { remaining.remove(it.key) }
            out[item.name] = Entry(self, item.modified, item.size, true)
            ids[item.name] = self
            used.add(self)
            changed = true
        }
        // Fourth pass: genuinely new files/folders get fresh ids.
        for (item in live) {
            if (item.name in out) continue
            val entry = Entry(mint(), item.modified, item.size, item.isDir)
            out[item.name] = entry
            ids[item.name] = entry.id
            changed = true
        }
        if (remaining.isNotEmpty()) changed = true
        if (stored.entries.keys != out.keys) changed = true
        return Reconciled(Folder(stored.selfId, out), ids, changed)
    }

    fun parseFolder(text: String?): Folder? {
        if (text.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(text)
            val files = root.optJSONObject("files") ?: JSONObject()
            val entries = LinkedHashMap<String, Entry>()
            val keys = files.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val o = files.optJSONObject(name) ?: continue
                val id = o.optString("id").trim()
                if (!valid(id)) continue
                entries[name] = Entry(id, o.optLong("m", -1L), o.optLong("s", -1L), o.optBoolean("d", false))
            }
            Folder(root.optString("self").takeIf { valid(it) } ?: "", entries)
        }.getOrNull()
    }

    fun folderJson(folder: Folder): String {
        val files = JSONObject()
        for ((name, e) in folder.entries) {
            files.put(
                name,
                JSONObject().put("id", e.id).put("m", e.modified).put("s", e.size).put("d", e.isDir),
            )
        }
        return JSONObject().put("version", 2).put("self", folder.selfId).put("files", files).toString()
    }
}
