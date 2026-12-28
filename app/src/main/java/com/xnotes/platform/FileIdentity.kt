package com.xnotes.platform

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.xnotes.core.util.FileIds
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-wide fast lookup from file URI to its stable unique id and back. Every feature that
 * connects data to a file (tasks, note links, graph, sharing) keys on the id; URIs are only a
 * transport detail and may be reused by a provider after a delete.
 */
object FileIdentity {
    private const val SIDECAR_DIR = ".xnote"
    private const val IDS_FILE = "ids.json"

    private data class Ref(val uri: String, val name: String, val isDir: Boolean, val parentDocId: String)

    private val uriToId = ConcurrentHashMap<String, String>()
    private val idToRef = ConcurrentHashMap<String, Ref>()

    /** Ids whose files live inside an encrypted vault: kept in RAM only, never written to disk. */
    private val ephemeralIds = ConcurrentHashMap.newKeySet<String>()

    @Volatile private var storeFile: File? = null
    private val persistLock = Any()
    private val persistScheduled = AtomicBoolean(false)
    @Volatile private var lastChangeNanos = 0L
    private val persistExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "file-identity").apply { isDaemon = true }
    }
    private const val PERSIST_FILE = "file_identity.json"
    private const val PERSIST_DELAY_MS = 750L

    fun newId(): String = FileIds.newId()

    /** Load the non-vault id index persisted by a previous session (fast, before any folder listing). */
    fun init(context: Context) {
        if (storeFile != null) return
        val file = File(context.applicationContext.filesDir, PERSIST_FILE)
        storeFile = file
        runCatching {
            if (!file.exists()) return@runCatching
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val entries = root.optJSONObject("entries") ?: return@runCatching
            val keys = entries.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                if (!FileIds.valid(id)) continue
                val o = entries.optJSONObject(id) ?: continue
                val uri = o.optString("u")
                if (uri.isEmpty()) continue
                val ref = Ref(uri, o.optString("n"), o.optBoolean("d", false), o.optString("p"))
                val key = canonicalKey(uri)
                if (!idToRef.containsKey(id) && !uriToId.containsKey(key)) {
                    uriToId[key] = id
                    idToRef[id] = ref
                }
            }
        }
    }

    /** Coalesce disk writes: flush once a burst of changes has been quiet for a moment. */
    private fun requestPersist() {
        if (storeFile == null) return
        lastChangeNanos = System.nanoTime()
        if (!persistScheduled.compareAndSet(false, true)) return
        schedulePersist(PERSIST_DELAY_MS)
    }

    private fun schedulePersist(delayMs: Long) {
        runCatching {
            persistExecutor.schedule({ flushPersist() }, delayMs.coerceAtLeast(1L), TimeUnit.MILLISECONDS)
        }.onFailure { persistScheduled.set(false) }
    }

    private fun flushPersist() {
        val quietMs = (System.nanoTime() - lastChangeNanos) / 1_000_000L
        if (quietMs < PERSIST_DELAY_MS) {
            // More changes arrived while waiting: keep coalescing instead of rewriting the map each tick.
            schedulePersist(PERSIST_DELAY_MS - quietMs)
            return
        }
        persistScheduled.set(false)
        val file = storeFile ?: return
        synchronized(persistLock) {
            runCatching {
                val entries = JSONObject()
                for ((id, ref) in idToRef) {
                    if (id in ephemeralIds) continue
                    entries.put(
                        id,
                        JSONObject()
                            .put("u", ref.uri)
                            .put("n", ref.name)
                            .put("d", ref.isDir)
                            .put("p", ref.parentDocId),
                    )
                }
                val text = JSONObject().put("version", 1).put("entries", entries).toString()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(text, Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.delete()
                    tmp.renameTo(file)
                }
            }
        }
        // If a change landed while the snapshot was being written, schedule the catch-up flush.
        if ((System.nanoTime() - lastChangeNanos) / 1_000_000L < PERSIST_DELAY_MS &&
            persistScheduled.compareAndSet(false, true)
        ) {
            schedulePersist(PERSIST_DELAY_MS)
        }
    }

    fun canonicalKey(uri: String): String = runCatching {
        val u = Uri.parse(uri)
        "${u.authority}|${DocumentsContract.getDocumentId(u)}"
    }.getOrDefault(uri)

    fun register(
        uri: String,
        id: String,
        name: String,
        isDir: Boolean,
        parentDocId: String = "",
        persist: Boolean = true,
    ) {
        if (!FileIds.valid(id) || uri.isEmpty()) return
        val newlyEphemeral = !persist && ephemeralIds.add(id)
        val key = canonicalKey(uri)
        val next = Ref(uri, name, isDir, parentDocId)
        val previousRef = idToRef[id]
        if (previousRef != null && canonicalKey(previousRef.uri) != key) {
            uriToId.remove(canonicalKey(previousRef.uri))
        }
        val old = uriToId.put(key, id)
        if (old != null && old != id) {
            val oldRef = idToRef[old]
            if (oldRef != null && canonicalKey(oldRef.uri) == key) idToRef.remove(old)
        }
        idToRef[id] = next
        if (newlyEphemeral || (persist && id !in ephemeralIds && (previousRef != next || (old != null && old != id)))) requestPersist()
    }

    fun idForUri(uri: String): String? = uriToId[canonicalKey(uri)]

    fun uriForId(id: String): String? = idToRef[id]?.uri

    fun nameForId(id: String): String? = idToRef[id]?.name

    fun refForId(id: String): Triple<String, String, Boolean>? = idToRef[id]?.let { Triple(it.uri, it.name, it.isDir) }

    fun parentForId(id: String): String? = idToRef[id]?.parentDocId

    fun forget(uri: String) {
        val key = canonicalKey(uri)
        val id = uriToId.remove(key) ?: return
        if (idToRef[id]?.uri?.let(::canonicalKey) == key) {
            idToRef.remove(id)
            val wasEphemeral = ephemeralIds.remove(id)
            if (!wasEphemeral) requestPersist()
        }
    }

    fun remap(oldUri: String, newUri: String, newName: String? = null) {
        val oldKey = canonicalKey(oldUri)
        val id = uriToId.remove(oldKey) ?: return
        val ref = idToRef[id]
        val name = newName ?: ref?.name.orEmpty()
        val key = canonicalKey(newUri)
        uriToId[key] = id
        idToRef[id] = Ref(newUri, name, ref?.isDir ?: false, ref?.parentDocId.orEmpty())
        if (id !in ephemeralIds) requestPersist()
    }

    /**
     * Carry every indexed file/folder below [oldPrefixUri] to its new location under [newPrefixUri]
     * (folder rename/move/trash), keeping ids intact. O(n) over indexed entries.
     */
    fun remapSubtree(oldPrefixUri: String, newPrefixUri: String, treeUri: String) {
        val oldDoc = runCatching { DocumentsContract.getDocumentId(Uri.parse(oldPrefixUri)) }.getOrNull() ?: return
        val newDoc = runCatching { DocumentsContract.getDocumentId(Uri.parse(newPrefixUri)) }.getOrNull() ?: return
        if (oldDoc == newDoc) return
        val tree = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return
        val prefix = "$oldDoc/"
        val snapshot = idToRef.entries.toList()
        for ((id, ref) in snapshot) {
            val oldKey = canonicalKey(ref.uri)
            val doc = oldKey.substringAfter('|')
            if (!doc.startsWith(prefix)) continue
            val suffix = doc.removePrefix(oldDoc)
            val childDoc = newDoc + suffix
            val childUri = runCatching { DocumentsContract.buildDocumentUriUsingTree(tree, childDoc).toString() }.getOrNull() ?: continue
            uriToId.remove(oldKey)
            uriToId[canonicalKey(childUri)] = id
            val authority = oldKey.substringBefore('|')
            idToRef[id] = ref.copy(
                uri = childUri,
                parentDocId = childDoc.substringBeforeLast('/', authority),
            )
            if (id !in ephemeralIds) requestPersist()
        }
    }

    /** Forget [uri] and every indexed id below it; returns the forgotten ids. */
    fun forgetTree(prefixUri: String): Set<String> {
        val prefixKey = canonicalKey(prefixUri)
        val prefixDoc = prefixKey.substringAfter('|')
        val prefix = "$prefixDoc/"
        val gone = HashSet<String>()
        val snapshot = idToRef.entries.toList()
        for ((id, ref) in snapshot) {
            val key = canonicalKey(ref.uri)
            val doc = key.substringAfter('|')
            if (key == prefixKey || doc.startsWith(prefix)) {
                gone.add(id)
                uriToId.remove(key)
                idToRef.remove(id)
                ephemeralIds.remove(id)
            }
        }
        uriToId.remove(prefixKey)
        if (gone.isNotEmpty()) requestPersist()
        return gone
    }

    fun adoptEmbedded(uri: String, embeddedId: String, fallbackId: String, name: String, isDir: Boolean, parentDocId: String): String {
        val key = canonicalKey(uri)
        val current = uriToId[key]
        val owner = idToRef[embeddedId]?.uri?.let(::canonicalKey)
        val chosen = when {
            FileIds.valid(embeddedId) && (owner == null || owner == key) -> embeddedId
            FileIds.valid(current) -> current!!
            FileIds.valid(fallbackId) -> fallbackId
            else -> newId()
        }
        register(uri, chosen, name, isDir, parentDocId)
        return chosen
    }

    /** Every known unique id whose file URI lies at or under [prefixUri] (folder subtree). */
    fun idsUnder(prefixUri: String): Set<String> {
        val prefixKey = canonicalKey(prefixUri)
        val prefixDoc = prefixKey.substringAfter('|')
        return idToRef.entries.filter { (_, ref) ->
            val k = canonicalKey(ref.uri)
            k == prefixKey || k.substringAfter('|').startsWith("$prefixDoc/")
        }.mapTo(HashSet()) { it.key }
    }

    fun clear() {
        uriToId.clear()
        idToRef.clear()
        ephemeralIds.clear()
    }

    /** Test seam: drop RAM state and detach from any persisted file. */
    internal fun resetForTests() {
        uriToId.clear()
        idToRef.clear()
        ephemeralIds.clear()
        storeFile = null
    }

    // --- plaintext folder sidecar I/O (non-vault); Editor wraps the same JSON with vault sealing ---

    private fun findChild(context: Context, tree: Uri, parentDocId: String, name: String, dir: Boolean): String? = runCatching {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
        context.contentResolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val n = c.getString(1) ?: continue
                val isDir = c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                if (n == name && isDir == dir) return@use id
            }
            null
        }
    }.getOrNull()

    fun readPlainFolder(context: Context, treeUri: String, parentDocId: String): FileIds.Folder? = runCatching {
        val tree = Uri.parse(treeUri)
        val side = findChild(context, tree, parentDocId, SIDECAR_DIR, dir = true) ?: return@runCatching null
        val fileId = findChild(context, tree, side, IDS_FILE, dir = false) ?: return@runCatching null
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        context.contentResolver.openInputStream(uri)?.use { FileIds.parseFolder(it.readBytes().toString(Charsets.UTF_8)) }
    }.getOrNull()

    fun writePlainFolder(context: Context, treeUri: String, parentDocId: String, folder: FileIds.Folder): Boolean = runCatching {
        val tree = Uri.parse(treeUri)
        var side = findChild(context, tree, parentDocId, SIDECAR_DIR, dir = true)
        if (side == null) {
            val made = DocumentsContract.createDocument(
                context.contentResolver,
                DocumentsContract.buildDocumentUriUsingTree(tree, parentDocId),
                DocumentsContract.Document.MIME_TYPE_DIR,
                SIDECAR_DIR,
            ) ?: return@runCatching false
            side = DocumentsContract.getDocumentId(made)
        }
        var fileId = findChild(context, tree, side, IDS_FILE, dir = false)
        if (fileId == null) {
            val made = DocumentsContract.createDocument(
                context.contentResolver,
                DocumentsContract.buildDocumentUriUsingTree(tree, side),
                "application/octet-stream",
                IDS_FILE,
            ) ?: return@runCatching false
            fileId = DocumentsContract.getDocumentId(made)
        }
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(FileIds.folderJson(folder).toByteArray(Charsets.UTF_8)) }
        true
    }.getOrDefault(false)
}
