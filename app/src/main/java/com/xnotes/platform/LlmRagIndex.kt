package com.xnotes.platform

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.xnotes.core.chat.LlmRag
import com.xnotes.core.text.LlmText
import org.json.JSONArray

/**
 * Local SQLite index backing the chatbot optimisations: per-note chunks with small hashed
 * embeddings for RAG, lightweight note metadata for lazy tool loading, and text extracted once
 * from page images. Data stays app-private; vault notes are kept out of this on-disk index.
 */
class LlmRagIndex(context: Context) : SQLiteOpenHelper(context, "llm_rag.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        create(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 1) create(db)
    }

    private fun create(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS docs (
                uri TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                keywords TEXT NOT NULL,
                abstract TEXT NOT NULL,
                modified INTEGER NOT NULL
            )""",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS chunks (
                uri TEXT NOT NULL,
                ord INTEGER NOT NULL,
                text TEXT NOT NULL,
                vector BLOB NOT NULL,
                PRIMARY KEY(uri, ord)
            )""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_chunks_uri ON chunks(uri)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS images (
                key TEXT PRIMARY KEY,
                uri TEXT NOT NULL,
                page INTEGER NOT NULL,
                summary TEXT NOT NULL,
                created INTEGER NOT NULL
            )""",
        )
    }

    /** True when no note chunks have been embedded yet (metadata-only rows do not count). */
    @Synchronized
    fun isEmpty(): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM chunks LIMIT 1", null).use { it.moveToFirst().not() }

    /** Replace one note's chunks and embedding vectors, preserving tags unless [keywords] is given. */
    @Synchronized
    fun replaceNote(
        uri: String,
        title: String,
        keywords: List<String>?,
        abstractText: String?,
        text: String,
        chunkSize: Int,
        modified: Long = System.currentTimeMillis(),
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val existingKeywords = if (keywords == null) readKeywords(db, uri) else null
            val existingAbstract = if (abstractText == null) readAbstract(db, uri) else null
            val tags = keywords ?: existingKeywords ?: emptyList()
            val abstract = abstractText ?: existingAbstract ?: ""
            db.delete("chunks", "uri = ?", arrayOf(uri))
            val doc = ContentValues().apply {
                put("uri", uri)
                put("title", title.take(240))
                put("keywords", JSONArray(tags).toString())
                put("abstract", abstract.take(4000))
                put("modified", modified)
            }
            db.insertWithOnConflict("docs", null, doc, SQLiteDatabase.CONFLICT_REPLACE)
            val chunks = LlmRag.chunkNote(uri, title, text, tags, chunkSize, LlmRag.EMBED_DIMS)
            for ((ord, chunk) in chunks.withIndex()) {
                val row = ContentValues().apply {
                    put("uri", uri)
                    put("ord", ord)
                    put("text", chunk.text)
                    put("vector", LlmRag.serializeVector(chunk.embedding))
                }
                db.insertWithConflict("chunks", row)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun SQLiteDatabase.insertWithConflict(table: String, values: ContentValues) {
        insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun readKeywords(db: SQLiteDatabase, uri: String): List<String>? =
        db.rawQuery("SELECT keywords FROM docs WHERE uri = ?", arrayOf(uri)).use { c ->
            if (!c.moveToFirst()) return null
            runCatching {
                val arr = JSONArray(c.getString(0).orEmpty())
                (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
            }.getOrDefault(emptyList())
        }

    private fun readAbstract(db: SQLiteDatabase, uri: String): String? =
        db.rawQuery("SELECT abstract FROM docs WHERE uri = ?", arrayOf(uri)).use { c ->
            if (c.moveToFirst()) c.getString(0).orEmpty() else null
        }

    @Synchronized
    fun updateMetadata(uri: String, title: String, keywords: List<String>, abstractText: String, modified: Long) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("title", title.take(240))
            put("keywords", JSONArray(keywords).toString())
            put("abstract", abstractText.take(4000))
            put("modified", modified)
        }
        val updated = db.update("docs", values, "uri = ?", arrayOf(uri))
        if (updated == 0) {
            values.put("uri", uri)
            db.insertWithOnConflict("docs", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    @Synchronized
    fun removeNote(uri: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("chunks", "uri = ?", arrayOf(uri))
            db.delete("docs", "uri = ?", arrayOf(uri))
            db.delete("images", "uri = ?", arrayOf(uri))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Carry a note's indexed chunks/metadata and image cache over after a rename or move. */
    @Synchronized
    fun remap(oldUri: String, newUri: String, newName: String? = null) {
        if (oldUri == newUri) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("chunks", "uri = ?", arrayOf(newUri))
            db.delete("docs", "uri = ?", arrayOf(newUri))
            db.delete("images", "uri = ?", arrayOf(newUri))
            db.execSQL("UPDATE chunks SET uri = ? WHERE uri = ?", arrayOf(newUri, oldUri))
            db.execSQL("UPDATE images SET uri = ? WHERE uri = ?", arrayOf(newUri, oldUri))
            val title = newName?.let { com.xnotes.core.util.Paths.stem(it) }
            val values = ContentValues().apply {
                put("uri", newUri)
                if (title != null) put("title", title.take(240))
            }
            if (title != null) {
                db.update("docs", values, "uri = ?", arrayOf(oldUri))
            }
            db.execSQL("UPDATE docs SET uri = ? WHERE uri = ?", arrayOf(newUri, oldUri))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun allChunks(): List<LlmRag.NoteChunk> {
        val out = ArrayList<LlmRag.NoteChunk>()
        val db = readableDatabase
        db.rawQuery(
            "SELECT c.uri, d.title, c.text, c.vector, d.keywords FROM chunks c " +
                "JOIN docs d ON d.uri = c.uri ORDER BY c.uri, c.ord",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val uri = c.getString(0) ?: continue
                val keywords = runCatching {
                    val arr = JSONArray(c.getString(4).orEmpty())
                    (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
                }.getOrDefault(emptyList())
                out += LlmRag.NoteChunk(
                    noteId = uri,
                    title = c.getString(1).orEmpty(),
                    text = c.getString(2).orEmpty(),
                    keywords = keywords,
                    embedding = runCatching { LlmRag.deserializeVector(c.getBlob(3) ?: ByteArray(0)) }
                        .getOrDefault(FloatArray(0)),
                )
                if (out.size >= MAX_INDEXED_CHUNKS) break
            }
        }
        return out
    }

    @Synchronized
    fun metadata(limit: Int = LlmRag.MAX_NOTES_METADATA): List<LlmRag.NotePointer> {
        val out = ArrayList<LlmRag.NotePointer>()
        readableDatabase.rawQuery(
            "SELECT uri, title, keywords, abstract, modified FROM docs ORDER BY modified DESC LIMIT ?",
            arrayOf(limit.coerceIn(1, 500).toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val keywords = runCatching {
                    val arr = JSONArray(c.getString(2).orEmpty())
                    (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
                }.getOrDefault(emptyList())
                out += LlmRag.NotePointer(
                    id = c.getString(0).orEmpty(),
                    title = c.getString(1).orEmpty(),
                    keywords = keywords,
                    modified = c.getLong(4),
                    abstractText = c.getString(3).orEmpty(),
                )
            }
        }
        return out
    }

    @Synchronized
    fun noteText(uri: String): String? {
        val text = buildString {
            readableDatabase.rawQuery("SELECT text FROM chunks WHERE uri = ? ORDER BY ord", arrayOf(uri)).use { c ->
                while (c.moveToNext()) {
                    if (isNotEmpty()) append("\n\n")
                    append(c.getString(0).orEmpty())
                }
            }
        }.take(LlmText.MAX_INPUT_CHARS)
        return text.takeIf { it.isNotBlank() }
    }

    /** Drop all cached rows (used when the granted notebook root changes). */
    @Synchronized
    fun clear() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("chunks", null, null)
            db.delete("docs", null, null)
            db.delete("images", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun imageSummary(key: String): String? =
        readableDatabase.rawQuery("SELECT summary FROM images WHERE key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }

    @Synchronized
    fun putImageSummary(uri: String, page: Int, key: String, summary: String) {
        val values = ContentValues().apply {
            put("key", key)
            put("uri", uri)
            put("page", page)
            put("summary", summary.take(4000))
            put("created", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("images", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    companion object {
        private const val MAX_INDEXED_CHUNKS = 20_000
    }
}
