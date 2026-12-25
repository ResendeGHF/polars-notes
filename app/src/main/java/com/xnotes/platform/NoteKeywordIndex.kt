package com.xnotes.platform

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.provider.DocumentsContract
import com.xnotes.core.search.NoteKeywords
import java.util.Locale

/**
 * Search index for note names and keywords.
 *
 * The portable source of truth remains each folder's `.xnote/metadata.json` sidecar. This
 * database is an app-private, rebuildable search accelerator: it stores one compact row per
 * file plus a normalized term dictionary, Unicode trigram map and integer posting lists.
 * Querying intersects posting lists for the rarest trigram of each token, so a search does
 * not walk folders, read sidecars or scan note files and scales to very large libraries.
 * Encrypted-vault entries never reach this database: they live only in RAM while unlocked.
 */
class NoteKeywordIndex(context: Context) : SQLiteOpenHelper(context, "note_keywords.db", null, 1) {

    /** One shared substring match returned by [search]. */
    data class Hit(
        val documentUri: String,
        val name: String,
        val size: Long,
        val modified: Long,
        val created: Long,
        val parentDocId: String,
        val colorHex: String?,
        val abstractText: String,
        val keywords: List<String>,
    )

    /** One file from a folder listing, ready to index. */
    data class Source(
        val documentUri: String,
        val docId: String,
        val parentDocId: String,
        val name: String,
        val size: Long,
        val modified: Long,
        val created: Long,
        val colorHex: String?,
        val abstractText: String,
        val keywords: List<String>,
    )

    private data class OldRow(
        val id: Long,
        val uri: String,
        val treeUri: String,
        val docId: String,
        val parentId: String,
        val name: String,
        val size: Long,
        val modified: Long,
        val created: Long,
        val color: String,
        val abstractText: String,
        val keywords: String,
    )

    private class VaultRow(
        val authority: String,
        val vaultId: String,
        val treeUri: String,
        val source: Source,
        val terms: Set<String>,
    )

    /** RAM-only rows for unlocked encrypted folders; never written to disk. */
    private val vaultRows = LinkedHashMap<String, VaultRow>()
    private val vaultFolderFp = HashMap<String, Long>()

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        runCatching { db.execSQL("PRAGMA cache_size=-16384") }
        runCatching { db.execSQL("PRAGMA temp_store=MEMORY") }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE notes (
            id INTEGER PRIMARY KEY,
            uri TEXT NOT NULL UNIQUE,
            authority TEXT NOT NULL,
            tree_uri TEXT NOT NULL,
            doc_id TEXT NOT NULL,
            parent_id TEXT NOT NULL,
            name TEXT NOT NULL,
            size INTEGER NOT NULL,
            modified INTEGER NOT NULL,
            created INTEGER NOT NULL,
            color TEXT NOT NULL,
            abstract TEXT NOT NULL,
            keywords TEXT NOT NULL,
            fp INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX idx_notes_scope ON notes(authority, doc_id)")
        db.execSQL("CREATE INDEX idx_notes_parent ON notes(authority, parent_id)")
        db.execSQL("CREATE TABLE terms (term_id INTEGER PRIMARY KEY, term TEXT NOT NULL UNIQUE, uses INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE grams (gram TEXT NOT NULL PRIMARY KEY, uses INTEGER NOT NULL) WITHOUT ROWID")
        db.execSQL("CREATE TABLE term_grams (gram TEXT NOT NULL, term_id INTEGER NOT NULL, PRIMARY KEY(gram, term_id)) WITHOUT ROWID")
        db.execSQL("CREATE INDEX idx_term_grams_term ON term_grams(term_id)")
        db.execSQL("CREATE TABLE postings (term_id INTEGER NOT NULL, doc INTEGER NOT NULL, PRIMARY KEY(term_id, doc)) WITHOUT ROWID")
        db.execSQL("CREATE TABLE folders (authority TEXT NOT NULL, parent_id TEXT NOT NULL, fp INTEGER NOT NULL, PRIMARY KEY(authority, parent_id)) WITHOUT ROWID")
        db.execSQL("CREATE TABLE warmed (authority TEXT NOT NULL PRIMARY KEY) WITHOUT ROWID")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // The database is a rebuildable cache: recreate it cleanly on any schema change.
        db.execSQL("DROP TABLE IF EXISTS postings")
        db.execSQL("DROP TABLE IF EXISTS term_grams")
        db.execSQL("DROP TABLE IF EXISTS grams")
        db.execSQL("DROP TABLE IF EXISTS terms")
        db.execSQL("DROP TABLE IF EXISTS notes")
        db.execSQL("DROP TABLE IF EXISTS folders")
        db.execSQL("DROP TABLE IF EXISTS warmed")
        onCreate(db)
    }

    /** Replace the indexed view of one folder from a fresh [browseChildren] listing. */
    @Synchronized
    fun syncFolder(
        authority: String,
        treeUri: String,
        parentDocId: String,
        sources: List<Source>,
        vaultId: String?,
    ) {
        if (authority.isEmpty()) return
        if (vaultId != null) {
            syncVaultFolder(authority, vaultId, treeUri, parentDocId, sources)
            return
        }
        val folderFp = folderFingerprint(authority, treeUri, sources)
        val db = writableDatabase
        val knownFolderFp = db.rawQuery(
            "SELECT fp FROM folders WHERE authority=? AND parent_id=?",
            arrayOf(authority, parentDocId),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        if (knownFolderFp == folderFp) return
        db.beginTransaction()
        try {
            val existing = HashMap<String, Pair<Long, Long>>() // docId -> (row id, fingerprint)
            db.rawQuery(
                "SELECT id, doc_id, fp FROM notes WHERE authority=? AND parent_id=?",
                arrayOf(authority, parentDocId),
            ).use { c ->
                while (c.moveToNext()) existing[c.getString(1)] = c.getLong(0) to c.getLong(2)
            }
            val seen = HashSet<String>(sources.size)
            for (source in sources) {
                if (!seen.add(source.docId)) continue
                val fp = fingerprint(authority, treeUri, source)
                val old = existing[source.docId]
                if (old != null && old.second == fp) continue
                if (old == null) {
                    insertSource(db, authority, treeUri, source, fp)
                } else {
                    val oldRow = readRow(db, old.first)
                    if (oldRow == null) insertSource(db, authority, treeUri, source, fp)
                    else updateSource(db, oldRow, authority, treeUri, source, fp)
                }
            }
            for ((docId, old) in existing) {
                if (docId !in seen) {
                    val row = readRow(db, old.first)
                    if (row != null) deleteRow(db, row)
                }
            }
            db.execSQL(
                "INSERT OR REPLACE INTO folders(authority, parent_id, fp) VALUES(?, ?, ?)",
                arrayOf<Any>(authority, parentDocId, folderFp),
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun syncVaultFolder(
        authority: String,
        vaultId: String,
        treeUri: String,
        parentDocId: String,
        sources: List<Source>,
    ) {
        val fpKey = "$authority|$vaultId|$parentDocId"
        val folderFp = folderFingerprint(authority, treeUri, sources)
        if (vaultFolderFp[fpKey] == folderFp) return
        val seen = HashSet<String>(sources.size)
        for (source in sources) {
            if (!seen.add(source.docId)) continue
            val key = "$authority|${source.docId}"
            vaultRows[key] = VaultRow(
                authority,
                vaultId,
                treeUri,
                source.copy(parentDocId = parentDocId),
                NoteKeywords.termsFor(source.name, source.keywords),
            )
        }
        val doomed = vaultRows.entries.filter { (_, row) ->
            row.authority == authority && row.vaultId == vaultId &&
                row.source.parentDocId == parentDocId && row.source.docId !in seen
        }.map { it.key }
        for (key in doomed) vaultRows.remove(key)
        vaultFolderFp[fpKey] = folderFp
    }

    private fun folderFingerprint(authority: String, treeUri: String, sources: List<Source>): Long {
        var acc = -3750763034362895579L
        var count = 0L
        for (source in sources) {
            val fp = fingerprint(authority, treeUri, source)
            acc += fp * 1099511628211L
            acc = acc xor java.lang.Long.rotateLeft(fp, 29)
            count++
        }
        acc = acc xor (count * 1099511628211L)
        acc = (acc xor treeUri.hashCode().toLong()) * 1099511628211L
        return acc
    }

    private fun fingerprint(authority: String, treeUri: String, source: Source): Long {
        var h = -3750763034362895579L // FNV-1a 64-bit offset basis
        fun mix(value: Long) {
            h = (h xor value) * 1099511628211L
        }
        fun mix(value: String) = mix(value.hashCode().toLong())
        mix(authority); mix(treeUri); mix(source.documentUri); mix(source.docId)
        mix(source.parentDocId); mix(source.name); mix(source.size)
        mix(source.modified); mix(source.created)
        mix(source.colorHex.orEmpty()); mix(source.abstractText)
        mix(NoteKeywords.encodeKeywords(source.keywords))
        return h
    }

    private fun readRow(db: SQLiteDatabase, id: Long): OldRow? =
        db.rawQuery(
            "SELECT id, uri, tree_uri, doc_id, parent_id, name, size, modified, created, color, abstract, keywords FROM notes WHERE id=?",
            arrayOf(id.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return null
            OldRow(
                c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4),
                c.getString(5), c.getLong(6), c.getLong(7), c.getLong(8), c.getString(9),
                c.getString(10), c.getString(11),
            )
        }

    private fun insertSource(db: SQLiteDatabase, authority: String, treeUri: String, source: Source, fp: Long) {
        val keywords = NoteKeywords.encodeKeywords(source.keywords)
        val values = ContentValues().apply {
            put("uri", source.documentUri)
            put("authority", authority)
            put("tree_uri", treeUri)
            put("doc_id", source.docId)
            put("parent_id", source.parentDocId)
            put("name", source.name)
            put("size", source.size)
            put("modified", source.modified)
            put("created", source.created)
            put("color", source.colorHex.orEmpty())
            put("abstract", source.abstractText)
            put("keywords", keywords)
            put("fp", fp)
        }
        val doc = db.insertOrThrow("notes", null, values)
        for (term in NoteKeywords.termsFor(source.name, source.keywords)) addPosting(db, term, doc)
    }

    private fun updateSource(
        db: SQLiteDatabase,
        old: OldRow,
        authority: String,
        treeUri: String,
        source: Source,
        fp: Long,
    ) {
        val newKeywords = NoteKeywords.encodeKeywords(source.keywords)
        val searchChanged = old.name != source.name || old.keywords != newKeywords
        if (searchChanged) {
            val oldTerms = NoteKeywords.termsFor(old.name, NoteKeywords.decodeKeywords(old.keywords))
            val newTerms = NoteKeywords.termsFor(source.name, source.keywords)
            for (term in oldTerms) if (term !in newTerms) removePosting(db, term, old.id)
            for (term in newTerms) if (term !in oldTerms) addPosting(db, term, old.id)
        }
        val values = ContentValues().apply {
            put("uri", source.documentUri)
            put("authority", authority)
            put("tree_uri", treeUri)
            put("doc_id", source.docId)
            put("parent_id", source.parentDocId)
            put("name", source.name)
            put("size", source.size)
            put("modified", source.modified)
            put("created", source.created)
            put("color", source.colorHex.orEmpty())
            put("abstract", source.abstractText)
            put("keywords", newKeywords)
            put("fp", fp)
        }
        db.update("notes", values, "id=?", arrayOf(old.id.toString()))
    }

    private fun deleteRow(db: SQLiteDatabase, row: OldRow) {
        for (term in NoteKeywords.termsFor(row.name, NoteKeywords.decodeKeywords(row.keywords))) {
            removePosting(db, term, row.id)
        }
        db.delete("notes", "id=?", arrayOf(row.id.toString()))
    }

    private fun addPosting(db: SQLiteDatabase, term: String, doc: Long) {
        val termId = ensureTerm(db, term)
        db.execSQL("INSERT OR IGNORE INTO postings(term_id, doc) VALUES(?, ?)", arrayOf<Any>(termId, doc))
    }

    private fun removePosting(db: SQLiteDatabase, term: String, doc: Long) {
        val termId = db.rawQuery("SELECT term_id FROM terms WHERE term=?", arrayOf(term)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        } ?: return
        db.delete("postings", "term_id=? AND doc=?", arrayOf(termId.toString(), doc.toString()))
        releaseTerm(db, termId, term)
    }

    private fun ensureTerm(db: SQLiteDatabase, term: String): Long {
        db.rawQuery("SELECT term_id FROM terms WHERE term=?", arrayOf(term)).use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                db.execSQL("UPDATE terms SET uses = uses + 1 WHERE term_id=?", arrayOf<Any>(id))
                return id
            }
        }
        val id = db.insertOrThrow("terms", null, ContentValues().apply {
            put("term", term)
            put("uses", 1)
        })
        for (gram in NoteKeywords.grams(term)) {
            val bumped = db.rawQuery("SELECT uses FROM grams WHERE gram=?", arrayOf(gram)).use { c ->
                if (!c.moveToFirst()) null else c.getLong(0)
            }
            if (bumped == null) {
                db.execSQL("INSERT INTO grams(gram, uses) VALUES(?, 1)", arrayOf(gram))
            } else {
                db.execSQL("UPDATE grams SET uses = uses + 1 WHERE gram=?", arrayOf(gram))
            }
            db.execSQL("INSERT OR IGNORE INTO term_grams(gram, term_id) VALUES(?, ?)", arrayOf<Any>(gram, id))
        }
        return id
    }

    private fun releaseTerm(db: SQLiteDatabase, termId: Long, term: String) {
        val uses = db.rawQuery("SELECT uses FROM terms WHERE term_id=?", arrayOf(termId.toString())).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }
        if (uses > 1) {
            db.execSQL("UPDATE terms SET uses = uses - 1 WHERE term_id=?", arrayOf<Any>(termId))
            return
        }
        val grams = ArrayList<String>()
        db.rawQuery("SELECT gram FROM term_grams WHERE term_id=?", arrayOf(termId.toString())).use { c ->
            while (c.moveToNext()) grams.add(c.getString(0))
        }
        db.delete("term_grams", "term_id=?", arrayOf(termId.toString()))
        for (gram in grams) {
            val left = db.rawQuery("SELECT uses FROM grams WHERE gram=?", arrayOf(gram)).use { c ->
                if (c.moveToFirst()) c.getLong(0) else 0L
            }
            if (left <= 1) db.delete("grams", "gram=?", arrayOf(gram))
            else db.execSQL("UPDATE grams SET uses = uses - 1 WHERE gram=?", arrayOf(gram))
        }
        db.delete("terms", "term_id=?", arrayOf(termId.toString()))
    }

    /** All indexed matches in the subtree rooted at [startDocId], or empty when no term can match. */
    @Synchronized
    fun search(authority: String, startDocId: String, query: String): List<Hit> {
        val tokens = NoteKeywords.tokens(query)
        if (tokens.isEmpty() || authority.isEmpty()) return emptyList()
        val out = ArrayList<Hit>()
        searchPersistent(authority, startDocId, tokens, out)
        searchVault(authority, startDocId, tokens, out)
        return out
    }

    private fun searchPersistent(authority: String, startDocId: String, tokens: List<String>, out: MutableList<Hit>) {
        val db = readableDatabase
        val clauses = ArrayList<String>(tokens.size)
        val args = ArrayList<String>()
        for (token in tokens) {
            val cps = token.codePointCount(0, token.length)
            if (cps < 3) {
                // Short queries cannot use a trigram prefix directly; instead scan the much
                // smaller distinct-trigram dictionary for windows containing the token, plus
                // the handful of terms shorter than three code points.
                clauses.add(
                    "SELECT id FROM (" +
                        "SELECT DISTINCT p.doc AS id FROM term_grams g " +
                        "JOIN terms t ON t.term_id = g.term_id JOIN postings p ON p.term_id = g.term_id " +
                        "WHERE instr(g.gram, ?) > 0 AND instr(t.term, ?) > 0 " +
                        "UNION " +
                        "SELECT DISTINCT p.doc AS id FROM terms t JOIN postings p ON p.term_id = t.term_id " +
                        "WHERE length(t.term) < 3 AND instr(t.term, ?) > 0)",
                )
                args.add(token)
                args.add(token)
                args.add(token)
            } else {
                val gram = rarestGram(db, token) ?: return
                clauses.add(
                    "SELECT DISTINCT p.doc AS id FROM term_grams g " +
                        "JOIN terms t ON t.term_id = g.term_id JOIN postings p ON p.term_id = g.term_id " +
                        "WHERE g.gram = ? AND instr(t.term, ?) > 0",
                )
                args.add(gram)
                args.add(token)
            }
        }
        val compound = if (clauses.size == 1) clauses[0] else clauses.joinToString(" INTERSECT ")
        args.add(authority)
        args.add(startDocId)
        args.add("$startDocId/")
        args.add("${startDocId}0")
        val sql = "SELECT n.uri, n.name, n.size, n.modified, n.created, n.parent_id, n.color, n.abstract, n.keywords " +
            "FROM ($compound) m CROSS JOIN notes n ON n.id = m.id " +
            "WHERE n.authority = ? AND (n.doc_id = ? OR (n.doc_id >= ? AND n.doc_id < ?))"
        db.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Hit(
                        documentUri = c.getString(0),
                        name = c.getString(1),
                        size = c.getLong(2),
                        modified = c.getLong(3),
                        created = c.getLong(4),
                        parentDocId = c.getString(5),
                        colorHex = c.getString(6).ifEmpty { null },
                        abstractText = c.getString(7),
                        keywords = NoteKeywords.decodeKeywords(c.getString(8)),
                    ),
                )
            }
        }
    }

    private fun rarestGram(db: SQLiteDatabase, token: String): String? {
        val grams = NoteKeywords.grams(token)
        if (grams.isEmpty()) return null
        val placeholders = grams.joinToString(",") { "?" }
        var best: String? = null
        var bestUses = Long.MAX_VALUE
        db.rawQuery("SELECT gram, uses FROM grams WHERE gram IN ($placeholders)", grams.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                val uses = c.getLong(1)
                if (uses < bestUses) {
                    best = c.getString(0)
                    bestUses = uses
                }
            }
        }
        return best
    }

    private fun searchVault(authority: String, startDocId: String, tokens: List<String>, out: MutableList<Hit>) {
        if (vaultRows.isEmpty()) return
        for (row in vaultRows.values) {
            if (row.authority != authority || !within(row.source.docId, startDocId)) continue
            if (!tokens.all { token -> row.terms.any { it.contains(token) } }) continue
            val s = row.source
            out.add(
                Hit(
                    documentUri = s.documentUri,
                    name = s.name,
                    size = s.size,
                    modified = s.modified,
                    created = s.created,
                    parentDocId = s.parentDocId,
                    colorHex = s.colorHex,
                    abstractText = s.abstractText,
                    keywords = s.keywords,
                ),
            )
        }
    }

    /** Carry indexed rows across a rename or move, mirroring [DocKeys.moved] semantics. */
    @Synchronized
    fun moved(oldUri: String, newUri: String, newName: String?) {
        val oldDocId = documentIdOf(oldUri) ?: return
        val newDocId = documentIdOf(newUri) ?: return
        val oldAuth = authorityOf(oldUri)
        val newAuth = authorityOf(newUri)
        if (oldAuth.isEmpty() || newAuth.isEmpty()) return
        val newTree = treeUriOf(newUri, oldUri)
        val newParent = newDocId.substringBeforeLast('/', "")
        val db = writableDatabase
        db.beginTransaction()
        try {
            val rows = ArrayList<OldRow>()
            db.rawQuery(
                "SELECT id, uri, tree_uri, doc_id, parent_id, name, size, modified, created, color, abstract, keywords " +
                    "FROM notes WHERE authority=? AND doc_id=?",
                arrayOf(oldAuth, oldDocId),
            ).use { c ->
                while (c.moveToNext()) rows.add(
                    OldRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getLong(6), c.getLong(7), c.getLong(8), c.getString(9), c.getString(10), c.getString(11)),
                )
            }
            db.rawQuery(
                "SELECT id, uri, tree_uri, doc_id, parent_id, name, size, modified, created, color, abstract, keywords " +
                    "FROM notes WHERE authority=? AND doc_id >= ? AND doc_id < ?",
                arrayOf(oldAuth, "$oldDocId/", "${oldDocId}0"),
            ).use { c ->
                while (c.moveToNext()) rows.add(
                    OldRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getLong(6), c.getLong(7), c.getLong(8), c.getString(9), c.getString(10), c.getString(11)),
                )
            }
            for (row in rows) {
                val isRoot = row.docId == oldDocId
                val movedDocId = movedId(row.docId, oldDocId, newDocId)
                val movedParent = if (isRoot) newParent else movedId(row.parentId, oldDocId, newDocId)
                val movedName = if (isRoot && newName != null) newName else row.name
                val movedUri = documentUri(newTree, movedDocId) ?: row.uri
                val values = ContentValues().apply {
                    put("uri", movedUri)
                    put("authority", newAuth)
                    put("tree_uri", newTree)
                    put("doc_id", movedDocId)
                    put("parent_id", movedParent)
                    put("name", movedName)
                    put("fp", 0L) // next listing recomputes; moved rows are rare and must not skip
                }
                if (movedName != row.name) {
                    val oldTerms = NoteKeywords.termsFor(row.name, NoteKeywords.decodeKeywords(row.keywords))
                    val newTerms = NoteKeywords.termsFor(movedName, NoteKeywords.decodeKeywords(row.keywords))
                    for (term in oldTerms) if (term !in newTerms) removePosting(db, term, row.id)
                    for (term in newTerms) if (term !in oldTerms) addPosting(db, term, row.id)
                }
                db.update("notes", values, "id=?", arrayOf(row.id.toString()))
            }
            invalidateFolderFps(db, oldAuth, oldDocId, newDocId)
            invalidateFolderFps(db, newAuth, newDocId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        vaultFolderFp.clear()
        val movedVault = ArrayList<Pair<String, VaultRow>>()
        val doomed = ArrayList<String>()
        for ((key, row) in vaultRows) {
            if (row.authority != oldAuth || !within(row.source.docId, oldDocId)) continue
            val isRoot = row.source.docId == oldDocId
            val movedDocId = movedId(row.source.docId, oldDocId, newDocId)
            val movedName = if (isRoot && newName != null) newName else row.source.name
            val movedParent = if (isRoot) newParent else movedId(row.source.parentDocId, oldDocId, newDocId)
            val movedUri = documentUri(newTree, movedDocId) ?: row.source.documentUri
            val source = row.source.copy(
                documentUri = movedUri,
                docId = movedDocId,
                parentDocId = movedParent,
                name = movedName,
            )
            doomed.add(key)
            movedVault.add("$newAuth|$movedDocId" to VaultRow(newAuth, row.vaultId, newTree, source, NoteKeywords.termsFor(movedName, source.keywords)))
        }
        for (key in doomed) vaultRows.remove(key)
        for ((key, row) in movedVault) vaultRows[key] = row
    }

    /** Remove every indexed file at or below [docId] (deleted, trashed, or pruned). */
    @Synchronized
    fun removeTree(authority: String, docId: String) {
        if (authority.isEmpty() || docId.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val rows = ArrayList<OldRow>()
            db.rawQuery(
                "SELECT id, uri, tree_uri, doc_id, parent_id, name, size, modified, created, color, abstract, keywords " +
                    "FROM notes WHERE authority=? AND (doc_id=? OR (doc_id >= ? AND doc_id < ?))",
                arrayOf(authority, docId, "$docId/", "${docId}0"),
            ).use { c ->
                while (c.moveToNext()) rows.add(
                    OldRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getLong(6), c.getLong(7), c.getLong(8), c.getString(9), c.getString(10), c.getString(11)),
                )
            }
            for (row in rows) deleteRow(db, row)
            invalidateFolderFps(db, authority, docId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val doomed = vaultRows.entries.filter { (_, row) ->
            row.authority == authority && within(row.source.docId, docId)
        }.map { it.key }
        for (key in doomed) vaultRows.remove(key)
        vaultFolderFp.clear()
    }

    private fun invalidateFolderFps(db: SQLiteDatabase, authority: String, vararg docIds: String) {
        for (id in docIds) {
            if (id.isEmpty()) continue
            val parent = id.substringBeforeLast('/', "")
            val args = if (parent.isEmpty()) {
                arrayOf(authority, id, "$id/", "${id}0")
            } else {
                arrayOf(authority, id, parent, "$id/", "${id}0")
            }
            val sql = if (parent.isEmpty()) {
                "authority=? AND (parent_id=? OR (parent_id>=? AND parent_id<?))"
            } else {
                "authority=? AND (parent_id=? OR parent_id=? OR (parent_id>=? AND parent_id<?))"
            }
            db.delete("folders", sql, args)
        }
    }

    /**
     * Drop rows belonging to folders that no longer exist, after a full-tree walk visited
     * exactly [visitedFolders]. Only call this with the complete set from a root walk.
     */
    @Synchronized
    fun pruneFolders(authority: String, visitedFolders: Set<String>) {
        if (authority.isEmpty()) return
        val stale = ArrayList<Long>()
        val db = writableDatabase
        db.rawQuery("SELECT id, parent_id FROM notes WHERE authority=?", arrayOf(authority)).use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) !in visitedFolders) stale.add(c.getLong(0))
            }
        }
        if (stale.isNotEmpty()) {
            db.beginTransaction()
            try {
                for (id in stale) readRow(db, id)?.let { deleteRow(db, it) }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        val staleFolders = ArrayList<String>()
        db.rawQuery("SELECT parent_id FROM folders WHERE authority=?", arrayOf(authority)).use { c ->
            while (c.moveToNext()) {
                val parent = c.getString(0)
                if (parent !in visitedFolders) staleFolders.add(parent)
            }
        }
        if (staleFolders.isNotEmpty()) {
            db.beginTransaction()
            try {
                for (parent in staleFolders) db.delete("folders", "authority=? AND parent_id=?", arrayOf(authority, parent))
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        val doomed = vaultRows.entries.filter { (_, row) ->
            row.authority == authority && row.source.parentDocId !in visitedFolders
        }.map { it.key }
        for (key in doomed) vaultRows.remove(key)
        vaultFolderFp.keys.removeAll { it.startsWith("$authority|") }
    }

    /** Remove non-vault rows for one document URI (used when an entry is moved to a hidden sidecar). */
    @Synchronized
    fun dropUri(uri: String) {
        val authority = authorityOf(uri)
        val docId = documentIdOf(uri) ?: return
        removeTree(authority, docId)
    }

    @Synchronized
    fun dropVault(vaultId: String) {
        val doomed = vaultRows.entries.filter { it.value.vaultId == vaultId }.map { it.key }
        for (key in doomed) vaultRows.remove(key)
        vaultFolderFp.keys.removeAll { it.contains("|$vaultId|") }
    }

    @Synchronized
    fun isWarmed(authority: String): Boolean {
        if (authority.isEmpty()) return false
        return readableDatabase.rawQuery("SELECT 1 FROM warmed WHERE authority=?", arrayOf(authority)).use { c -> c.moveToFirst() }
    }

    @Synchronized
    fun markWarmed(authority: String) {
        if (authority.isEmpty()) return
        writableDatabase.execSQL("INSERT OR IGNORE INTO warmed(authority) VALUES(?)", arrayOf(authority))
    }

    /** Mark every authority cold again so the next search re-walks and reconciles sidecars. */
    @Synchronized
    fun invalidateWarm() {
        runCatching { writableDatabase.delete("warmed", null, null) }
    }

    @Synchronized
    fun clear() {
        runCatching {
            val db = writableDatabase
            db.beginTransaction()
            try {
                db.delete("postings", null, null)
                db.delete("term_grams", null, null)
                db.delete("grams", null, null)
                db.delete("terms", null, null)
                db.delete("notes", null, null)
                db.delete("folders", null, null)
                db.delete("warmed", null, null)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        vaultRows.clear()
        vaultFolderFp.clear()
    }

    private fun within(docId: String, top: String): Boolean = docId == top || docId.startsWith("$top/")

    private fun movedId(value: String, from: String, to: String): String = when {
        value == from -> to
        value.startsWith("$from/") -> to + value.substring(from.length)
        else -> value
    }

    private fun authorityOf(uri: String): String = runCatching { Uri.parse(uri).authority.orEmpty() }.getOrDefault("")

    private fun documentIdOf(uri: String): String? =
        runCatching { DocumentsContract.getDocumentId(Uri.parse(uri)) }.getOrNull()

    private fun documentUri(treeUri: String, docId: String): String? =
        runCatching { DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), docId).toString() }.getOrNull()

    private fun treeUriOf(newUri: String, fallback: String): String {
        return runCatching {
            val uri = Uri.parse(newUri)
            val treeId = uri.pathSegments.let { s ->
                val i = s.indexOf("tree")
                if (i >= 0 && i + 1 < s.size) s[i + 1] else null
            }
            if (treeId != null && uri.authority != null) {
                DocumentsContract.buildTreeDocumentUri(uri.authority, treeId).toString()
            } else {
                fallback.substringBefore("/document/").takeIf { it != fallback } ?: fallback
            }
        }.getOrDefault(fallback)
    }
}
