package com.xnotes.platform.sync

import com.xnotes.core.sync.Cloud
import com.xnotes.core.sync.CloudException
import com.xnotes.core.sync.RemoteItem
import com.xnotes.core.sync.SyncPaths
import com.xnotes.core.util.DocumentKind
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Drive as sync's [Cloud]: everything under one "Polars" folder at the top of My Drive, by path.
 * Existing folders named "xnotes" are adopted and renamed once so records and files keep their ids.
 * Google's refusals come out as [CloudException]s; a dropped connection stays a plain IOException.
 */
internal class DriveCloud(private val api: DriveApi, private val store: SyncStore) : Cloud {

    /** The last listing's own items by id, for their covers and parents. */
    @Volatile private var drive: Map<String, DriveApi.Item> = emptyMap()

    /** Drive's folders by path key, the earliest where two share a path; with those made since. */
    private val folders = ConcurrentHashMap<String, String>()

    /**
     * Finds the app folder, or makes it; [check] asks Drive that the one known is still there. True
     * when it is not the one the records were made against, as after the user deleted it on Drive.
     * An existing legacy "xnotes" folder is kept (and renamed to "Polars") so upgrades do not fork sync.
     */
    override fun ensureAppFolder(check: Boolean): Boolean = drive {
        val known = store.appFolder
        if (known != null) {
            if (!check && store.appFolderBranded) return@drive false
            val item = api.get(known)
            if (item != null) {
                if (item.name == LEGACY_APP_FOLDER) {
                    val renamed = runCatching { api.update(known, name = APP_FOLDER) }.getOrNull()
                    store.appFolderBranded = renamed?.name == APP_FOLDER
                } else {
                    store.appFolderBranded = true
                }
                return@drive false
            }
        }
        var found = api.findFolder(APP_FOLDER)
        if (found == null) {
            val legacy = api.findFolder(LEGACY_APP_FOLDER)
            if (legacy != null) {
                found = runCatching { api.update(legacy.id, name = APP_FOLDER) }.getOrNull() ?: legacy
            }
        }
        val folder = found ?: api.createFolder(APP_FOLDER, "root", mapOf(DriveApi.PROP_ROOT to "1"))
        store.appFolder = folder.id
        store.appFolderBranded = folder.name == APP_FOLDER
        store.pageToken = null
        folders.clear()
        known != null && known != folder.id
    }

    override fun list(): List<RemoteItem> = drive {
        val top = store.appFolder ?: throw IOException("no app folder")
        val token = api.startPageToken()
        val all = api.listAll()
        val byId = all.associateBy { it.id }
        val items = ArrayList<RemoteItem>()
        val seen = HashMap<String, DriveApi.Item>()
        for (item in all) {
            if (item.id == top || item.trashed) continue
            val path = pathOf(item, byId, top) ?: continue
            items += remoteOf(item, path)
            if (item.folder) {
                val k = SyncPaths.key(path)
                val had = seen[k]
                if (had == null || item.created < had.created) seen[k] = item
            }
        }
        drive = byId
        folders.clear()
        for ((k, f) in seen) folders[k] = f.id
        store.pageToken = token
        items
    }

    override fun changed(): Boolean = drive {
        val token = store.pageToken ?: return@drive true
        val (count, next) = api.changes(token)
        store.pageToken = next
        count > 0
    }

    override fun get(id: String, path: String): RemoteItem? = drive { api.get(id)?.let { remember(it); remoteOf(it, path) } }

    override fun upload(path: String, over: String?, source: File, cover: ByteArray?, device: String, progress: (Long) -> Unit, cancelled: () -> Boolean): RemoteItem = drive {
        val name = SyncPaths.name(path)
        val total = source.length()
        val props = mapOf(DriveApi.PROP_DEVICE to device)
        val sent = if (over == null) {
            api.upload(null, name, folderId(SyncPaths.parent(path)), mimeOf(name), props, cover, source, { progress((it * total).toLong()) }, cancelled)
        } else {
            api.upload(over, null, null, mimeOf(name), props, cover, source, { progress((it * total).toLong()) }, cancelled)
        }
        remember(sent)
        remoteOf(sent, path)
    }

    override fun download(id: String, revision: String?, out: OutputStream, progress: (Long) -> Unit) = drive {
        api.download(id, out, revision, progress)
    }

    override fun move(id: String, from: String, to: String) = drive {
        val item = drive[id] ?: api.get(id) ?: throw CloudException(CloudException.Kind.GONE, "gone")
        val oldParent = item.parents.firstOrNull()
        val newParent = folderId(SyncPaths.parent(to))
        val name = SyncPaths.name(to)
        val moved = api.update(
            id, name = name.takeIf { it != item.name }, addParent = newParent.takeIf { it != oldParent }, removeParent = oldParent?.takeIf { it != newParent },
        )
        remember(moved)
    }

    override fun delete(id: String) = drive { api.delete(id) }

    override fun revisions(id: String): List<Cloud.Revision> = drive { api.revisions(id).map { Cloud.Revision(it.id, it.md5) } }

    override fun deleteRevision(id: String, revision: String) = drive { api.deleteRevision(id, revision) }

    /** An emptied folder goes to Drive's trash, not for good: deleting a folder would delete files in it xnotes cannot see. */
    override fun removeFolder(path: String, id: String): Boolean = drive {
        if (api.hasChildren(id)) return@drive false
        api.update(id, trashed = true)
        folders.remove(SyncPaths.key(path))
        true
    }

    /** The link to the cover Drive keeps for the file [id], as last listed. */
    override fun thumbnailLink(id: String): String? = drive[id]?.thumbnail

    override fun thumbnail(link: String): ByteArray? = api.thumbnail(link)

    override fun quota(): Cloud.Quota? = runCatching { api.about() }.getOrNull()?.let { Cloud.Quota(it.usage, it.limit) }

    /** Forgets what Drive held, as after signing out. */
    override fun forget() {
        drive = emptyMap()
        folders.clear()
    }

    // --- helpers ---

    private fun remember(item: DriveApi.Item) {
        drive = drive + (item.id to item)
    }

    /** The Drive folder at [path], made with any missing above it. */
    private fun folderId(path: String): String {
        if (path.isEmpty()) return store.appFolder ?: throw IOException("no app folder")
        val key = SyncPaths.key(path)
        folders[key]?.let { return it }
        val parent = folderId(SyncPaths.parent(path))
        val made = api.createFolder(SyncPaths.name(path), parent)
        remember(made)
        folders[key] = made.id
        return made.id
    }

    private fun pathOf(item: DriveApi.Item, byId: Map<String, DriveApi.Item>, top: String): String? {
        val names = ArrayList<String>()
        var at = item
        repeat(64) {
            if (at.name.isEmpty() || '/' in at.name) return null
            names += at.name
            val parent = at.parents.firstOrNull() ?: return null
            if (parent == top) return names.asReversed().joinToString("/")
            at = byId[parent]?.takeIf { !it.trashed } ?: return null
        }
        return null
    }

    private fun remoteOf(item: DriveApi.Item, path: String) = RemoteItem(
        item.id, path, item.folder, item.md5, item.revision, item.size, item.modified, item.created, item.properties[DriveApi.PROP_DEVICE].orEmpty(),
    )

    private fun mimeOf(name: String): String = when {
        DocumentKind.ofName(name) == DocumentKind.PDF -> "application/pdf"
        name.endsWith(".json") -> "application/json"
        else -> "application/octet-stream"
    }

    /** [call], with Google's refusals told apart by what the pass does about them. */
    private inline fun <T> drive(call: () -> T): T = try {
        call()
    } catch (e: GoogleException) {
        val kind = when {
            e.signedOut -> CloudException.Kind.SIGNED_OUT
            e.full -> CloudException.Kind.FULL
            e.passing -> CloudException.Kind.BUSY
            e.notFound -> CloudException.Kind.GONE
            else -> CloudException.Kind.REFUSED
        }
        throw CloudException(kind, e.message ?: "refused").apply { initCause(e) }
    }

    companion object {
        const val APP_FOLDER = "Polars"
        const val LEGACY_APP_FOLDER = "xnotes"
    }
}
