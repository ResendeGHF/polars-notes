package com.xnotes.platform

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * The note-link index behind the Graph screen: which files link to which, kept current on every
 * save and on moves/deletes. Every endpoint is the file's stable unique id, never its name or
 * reusable SAF URI, so a renamed note keeps its edges and a deleted note's replacement cannot
 * inherit them. This is a rebuildable cache (excluded from backup); notes own their links.
 */
class NoteLinkIndex(context: Context) : SQLiteOpenHelper(context, "note_links.db", null, 3) {

    /** One outgoing link row, keyed by stable file ids. */
    data class Edge(
        val sourceId: String,
        val sourcePage: Int,
        val targetId: String,
        val targetName: String,
        val targetPages: List<Int>,
        val label: String,
        val colorArgb: Int,
    )

    override fun onCreate(db: SQLiteDatabase) {
        createSchema(db)
    }

    private fun createSchema(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE links (
            source_id TEXT NOT NULL,
            source_name TEXT NOT NULL,
            source_page INTEGER NOT NULL,
            target_id TEXT NOT NULL,
            target_name TEXT NOT NULL,
            target_pages TEXT NOT NULL,
            label TEXT NOT NULL,
            color INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX idx_links_source ON links (source_id)")
        db.execSQL("CREATE INDEX idx_links_target ON links (target_id)")
        db.execSQL("CREATE TABLE files (id TEXT PRIMARY KEY, uri TEXT NOT NULL, name TEXT NOT NULL, mtime INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Rebuildable cache: old URI-keyed rows cannot be trusted after the identity switch.
        db.execSQL("DROP TABLE IF EXISTS links")
        db.execSQL("DROP TABLE IF EXISTS files")
        db.execSQL("DROP TABLE IF EXISTS scan")
        createSchema(db)
    }

    /** Replace every outgoing link of [sourceId] with [links] (a save with no links clears it). */
    fun setLinks(sourceId: String, sourceUri: String, sourceName: String, links: List<com.xnotes.core.links.ParsedLink>) {
        if (sourceId.isBlank()) return
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("links", "source_id = ?", arrayOf(sourceId))
            val file = ContentValues().apply {
                put("id", sourceId)
                put("uri", sourceUri)
                put("name", sourceName)
                put("mtime", -1L)
            }
            writableDatabase.insertWithOnConflict("files", null, file, SQLiteDatabase.CONFLICT_IGNORE)
            for (link in links) {
                val values = ContentValues().apply {
                    put("source_id", sourceId)
                    put("source_name", sourceName)
                    put("source_page", link.sourcePage)
                    put("target_id", link.targetId)
                    put("target_name", link.targetName)
                    put("target_pages", link.targetPages.joinToString(","))
                    put("label", link.label)
                    put("color", link.colorArgb)
                }
                writableDatabase.insert("links", null, values)
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    /** Every known outgoing link, grouped by source id. */
    fun allEdges(): Map<String, List<Edge>> {
        val out = HashMap<String, MutableList<Edge>>()
        readableDatabase.rawQuery(
            "SELECT source_id, source_page, target_id, target_name, target_pages, label, color FROM links",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val source = c.getString(0) ?: continue
                val edge = Edge(
                    sourceId = source,
                    sourcePage = c.getInt(1),
                    targetId = c.getString(2).orEmpty(),
                    targetName = c.getString(3).orEmpty(),
                    targetPages = c.getString(4).orEmpty().split(",").mapNotNull { it.toIntOrNull() },
                    label = c.getString(5).orEmpty(),
                    colorArgb = c.getInt(6),
                )
                out.getOrPut(source) { ArrayList() }.add(edge)
            }
        }
        return out
    }

    fun remap(oldId: String, newId: String, newName: String?) {
        if (oldId == newId) return
        writableDatabase.beginTransaction()
        try {
            writableDatabase.execSQL("UPDATE links SET source_id = ? WHERE source_id = ?", arrayOf(newId, oldId))
            if (newName != null) {
                writableDatabase.execSQL("UPDATE links SET source_name = ? WHERE source_id = ?", arrayOf(newName, newId))
            }
            writableDatabase.execSQL("UPDATE links SET target_id = ? WHERE target_id = ?", arrayOf(newId, oldId))
            if (newName != null) {
                writableDatabase.execSQL("UPDATE links SET target_name = ? WHERE target_id = ?", arrayOf(newName, newId))
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    /** Drop every row mentioning [id] (a permanently deleted file). */
    fun remove(id: String) {
        writableDatabase.delete("links", "source_id = ? OR target_id = ?", arrayOf(id, id))
        writableDatabase.delete("files", "id = ?", arrayOf(id))
    }

    /** Drop rows for files no longer listed (deleted elsewhere, trashed). */
    fun prune(knownIds: Set<String>) {
        val current = HashSet<String>()
        readableDatabase.rawQuery("SELECT id FROM files", null).use { c ->
            while (c.moveToNext()) current.add(c.getString(0).orEmpty())
        }
        for (id in current) {
            if (id !in knownIds) {
                writableDatabase.delete("links", "source_id = ?", arrayOf(id))
                writableDatabase.delete("files", "id = ?", arrayOf(id))
            }
        }
    }

    fun scanMtime(id: String): Long? =
        readableDatabase.rawQuery("SELECT mtime FROM files WHERE id = ?", arrayOf(id)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }

    fun setScanMtime(id: String, mtime: Long) {
        writableDatabase.execSQL("UPDATE files SET mtime = ? WHERE id = ?", arrayOf(mtime.toString(), id))
    }

    /** Remember [id]'s display [name] and current [uri] without disturbing its scan mark. */
    fun touchFile(id: String, uri: String, name: String) {
        val values = ContentValues().apply {
            put("id", id)
            put("uri", uri)
            put("name", name)
            put("mtime", -1L)
        }
        if (writableDatabase.insertWithOnConflict("files", null, values, SQLiteDatabase.CONFLICT_IGNORE) < 0) {
            writableDatabase.execSQL("UPDATE files SET name = ?, uri = ? WHERE id = ?", arrayOf(name, uri, id))
        }
    }

    /** Drop the scan mark so the next graph pass re-reads the file (used right after a save). */
    fun markDirty(id: String) {
        writableDatabase.execSQL("UPDATE files SET mtime = -1 WHERE id = ?", arrayOf(id))
    }

    /** Every known file, for an instant first paint without any folder walk. */
    data class FileEntry(val id: String, val uri: String, val name: String)

    fun allFiles(): List<FileEntry> =
        readableDatabase.rawQuery("SELECT id, uri, name FROM files ORDER BY name COLLATE NOCASE", null).use { c ->
            val out = ArrayList<FileEntry>(c.count)
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                out.add(FileEntry(id, c.getString(1).orEmpty(), c.getString(2).orEmpty()))
            }
            out
        }
}
