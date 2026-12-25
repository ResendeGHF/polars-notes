package com.xnotes.platform.sync

import com.xnotes.core.sync.Cloud
import com.xnotes.core.sync.CloudException
import com.xnotes.core.sync.RemoteItem
import com.xnotes.core.sync.SyncPaths
import com.xnotes.sync.CloudStorage
import com.xnotes.sync.SyncHttpException
import com.xnotes.sync.filen.FilenException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Adapts a third-party [CloudStorage] (Nextcloud, Filen, Dropbox, WebDAV) to the same [Cloud]
 * contract Drive uses. It stores everything under one `Polars` folder on the account root unless
 * [directRoot] is set (WebDAV's URL already names the sync folder), walks folders by path because
 * those services have no Drive change feed, and identifies versions by each service's own revision
 * (Nextcloud ETag, Dropbox rev, Filen UUID).
 */
internal class StorageCloud(
    private val storage: CloudStorage,
    private val serviceRootId: String,
    private val store: SyncStore,
    private val directRoot: Boolean = false,
) : Cloud {

    private val filesById = HashMap<String, CloudStorage.RemoteFile>()
    private val filesByPath = HashMap<String, CloudStorage.RemoteFile>()
    private val foldersByPath = HashMap<String, String>()
    private val itemsByPath = HashMap<String, RemoteItem>()
    private val itemsById = HashMap<String, RemoteItem>()

    @Volatile private var cachedRoot: String? = null

    private fun rootId(): String {
        val known = store.appFolder
        if (known != null) {
            cachedRoot = known
            return known
        }
        val root = if (directRoot) {
            serviceRootId
        } else {
            findOrCreateAppFolder()
        }
        store.appFolder = root
        cachedRoot = root
        return root
    }

    private fun findOrCreateAppFolder(): String {
        val found = runCatching { storage.list(serviceRootId).folders.firstOrNull { it.name.equals(APP_FOLDER, ignoreCase = true) }?.id }.getOrNull()
        return found ?: storage.ensureFolderPath(serviceRootId, listOf(APP_FOLDER))
    }

    @Synchronized
    override fun ensureAppFolder(check: Boolean): Boolean = mapped {
        val known = store.appFolder
        if (directRoot) {
            val changed = known != null && known != serviceRootId
            store.appFolder = serviceRootId
            cachedRoot = serviceRootId
            return@mapped changed
        }
        if (!check && known != null) {
            cachedRoot = known
            return@mapped false
        }
        val resolved = findOrCreateAppFolder()
        val changed = known != null && known != resolved
        store.appFolder = resolved
        cachedRoot = resolved
        if (changed) clearCaches()
        changed
    }

    @Synchronized
    override fun list(): List<RemoteItem> = mapped {
        val root = rootId()
        clearCaches()
        foldersByPath[""] = root
        val out = ArrayList<RemoteItem>()
        fun walk(folderId: String, path: String, depth: Int) {
            if (depth > MAX_DEPTH) return
            val listing = storage.list(folderId)
            for (folder in listing.folders) {
                val p = SyncPaths.join(path, folder.name)
                foldersByPath[SyncPaths.key(p)] = folder.id
                val item = RemoteItem(folder.id, p, true)
                out += item
                itemsById[folder.id] = item
                walk(folder.id, p, depth + 1)
            }
            for (file in listing.files) {
                val p = SyncPaths.join(path, file.name)
                val item = remoteOf(file, p)
                filesById[file.id] = file
                filesByPath[SyncPaths.key(p)] = file
                itemsByPath[SyncPaths.key(p)] = item
                itemsById[file.id] = item
                out += item
            }
        }
        walk(root, "", 0)
        out
    }

    /** These services have no cheap delta feed: a refresh always relists the tree. */
    override fun changed(): Boolean = true

    @Synchronized
    override fun get(id: String, path: String): RemoteItem? = mapped {
        // A replaced file keeps its path but changes its service version id: the path's current file is the head.
        itemsByPath[SyncPaths.key(path)]?.takeIf { !it.folder }
            ?: itemsById[id]?.let { if (it.path == path) it else it.copy(path = path) }
    }

    @Synchronized
    override fun upload(
        path: String,
        over: String?,
        source: File,
        cover: ByteArray?,
        device: String,
        progress: (Long) -> Unit,
        cancelled: () -> Boolean,
    ): RemoteItem = mapped {
        if (cancelled()) throw IOException("cancelled")
        val total = source.length()
        val parent = SyncPaths.parent(path)
        val name = SyncPaths.name(path)
        val parentId = folderId(parent)
        // Replacing a planned version must target that exact version; a new file must not overwrite one already there.
        val replacing = if (over != null) {
            filesById[over] ?: filesByPath[SyncPaths.key(path)]?.takeIf { it.id == over }
                ?: throw CloudException(CloudException.Kind.GONE, "file not found")
        } else {
            filesByPath[SyncPaths.key(path)]
        }
        progress(0L)
        val uploaded = try {
            storage.upload(parentId, name, source, source.lastModified(), replacing, onlyIfNew = over == null)
        } catch (e: Exception) {
            throw mapException(e)
        }
        if (cancelled()) throw IOException("cancelled")
        if (replacing != null && replacing.id != uploaded.id) {
            runCatching { storage.trashFile(replacing.id) }
            filesById.remove(replacing.id)
            itemsById.remove(replacing.id)
        }
        progress(total)
        val item = RemoteItem(
            id = uploaded.id, path = path, folder = false, md5 = "", revision = uploaded.id,
            size = total, modified = uploaded.lastModified, created = uploaded.lastModified, device = device,
        )
        itemsByPath[SyncPaths.key(path)] = item
        itemsById[uploaded.id] = item
        // No concrete RemoteFile is known for the new version; download() relists if it ever needs one.
        filesById.remove(uploaded.id)
        filesByPath.remove(SyncPaths.key(path))
        item
    }

    @Synchronized
    override fun download(id: String, revision: String?, out: OutputStream, progress: (Long) -> Unit) = mapped {
        var file = filesById[id]
        if (file == null) {
            // A just-uploaded item, or a record from an earlier session: relist once to get its RemoteFile.
            list()
            file = filesById[id]
        }
        if (file == null) throw CloudException(CloudException.Kind.GONE, "file not found")
        val temp = File.createTempFile("sync-dl-", ".bin")
        try {
            storage.download(file, temp)
            val total = temp.length().let { if (it > 0L) it else file.size }
            var done = 0L
            temp.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (total > 0L) progress(done)
                }
            }
            if (total <= 0L) progress(done)
        } finally {
            temp.delete()
        }
    }

    @Synchronized
    override fun move(id: String, from: String, to: String) = mapped {
        val file = filesById[id] ?: filesByPath[SyncPaths.key(from)] ?: run {
            list()
            filesById[id] ?: filesByPath[SyncPaths.key(from)]
        } ?: throw CloudException(CloudException.Kind.GONE, "file not found")
        val parentId = folderId(SyncPaths.parent(to))
        val name = SyncPaths.name(to)
        val native = try {
            storage.move(file, parentId, name, onlyIfNew = true)
        } catch (e: Exception) {
            throw mapException(e)
        }
        if (native != null) {
            filesById.remove(file.id)
            filesByPath.remove(SyncPaths.key(from))
            val item = RemoteItem(native.id, to, false, md5 = "", revision = native.id, size = file.size, modified = native.lastModified, created = native.lastModified)
            itemsByPath[SyncPaths.key(to)] = item
            itemsById[native.id] = item
            itemsByPath.remove(SyncPaths.key(from))
            itemsById.remove(file.id)
            return@mapped
        }
        // Fallback: copy the bytes to the new path and trash the old version.
        val temp = File.createTempFile("sync-mv-", ".bin")
        try {
            storage.download(file, temp)
            val uploaded = storage.upload(parentId, name, temp, file.lastModified, null, onlyIfNew = true)
            runCatching { storage.trashFile(file.id) }
            itemsByPath.remove(SyncPaths.key(from))
            itemsById.remove(file.id)
            filesById.remove(file.id)
            filesByPath.remove(SyncPaths.key(from))
            val item = RemoteItem(uploaded.id, to, false, md5 = "", revision = uploaded.id, size = temp.length(), modified = uploaded.lastModified, created = uploaded.lastModified)
            itemsByPath[SyncPaths.key(to)] = item
            itemsById[uploaded.id] = item
        } finally {
            temp.delete()
        }
    }

    @Synchronized
    override fun delete(id: String) = mapped {
        try {
            storage.trashFile(id)
        } catch (e: Exception) {
            val mapped = mapException(e)
            if (mapped is CloudException && mapped.kind == CloudException.Kind.GONE) return@mapped
            throw mapped
        }
        filesById.remove(id)
        itemsById[id]?.let { itemsByPath.remove(SyncPaths.key(it.path)) }
        itemsById.remove(id)
    }

    override fun revisions(id: String): List<Cloud.Revision> = emptyList()

    override fun deleteRevision(id: String, revision: String) {}

    @Synchronized
    override fun removeFolder(path: String, id: String): Boolean = mapped {
        val listing = try {
            storage.list(id)
        } catch (e: Exception) {
            val mapped = mapException(e)
            if (mapped is CloudException && mapped.kind == CloudException.Kind.GONE) return@mapped true
            throw mapped
        }
        if (listing.files.isNotEmpty() || listing.folders.isNotEmpty()) return@mapped false
        try {
            storage.trashFolder(id)
        } catch (e: Exception) {
            val mapped = mapException(e)
            if (!(mapped is CloudException && mapped.kind == CloudException.Kind.GONE)) throw mapped
        }
        foldersByPath.remove(SyncPaths.key(path))
        itemsById.remove(id)
        true
    }

    @Synchronized
    override fun quota(): Cloud.Quota? = runCatching { storage.quota() }.getOrNull()?.let { Cloud.Quota(it.first, it.second) }

    @Synchronized
    override fun forget() = clearCaches()

    private fun clearCaches() {
        filesById.clear()
        filesByPath.clear()
        foldersByPath.clear()
        itemsByPath.clear()
        itemsById.clear()
    }

    /** The remote folder id for a relative folder path, creating missing folders while listing. */
    private fun folderId(path: String): String {
        if (path.isEmpty()) return rootId()
        val key = SyncPaths.key(path)
        foldersByPath[key]?.let { return it }
        val cached = cachedRoot ?: rootId()
        val segments = path.split('/').filter { it.isNotEmpty() }
        val id = try {
            storage.ensureFolderPath(cached, segments)
        } catch (e: Exception) {
            throw mapException(e)
        }
        foldersByPath[key] = id
        return id
    }

    private fun remoteOf(file: CloudStorage.RemoteFile, path: String) = RemoteItem(
        id = file.id, path = path, folder = false, md5 = "", revision = file.id,
        size = file.size, modified = file.lastModified, created = file.lastModified,
    )

    private inline fun <T> mapped(block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        throw mapException(e)
    }

    private fun mapException(e: Exception): Exception = when (e) {
        is CloudException -> e
        is SyncHttpException -> {
            val kind = when (e.status) {
                401, 403 -> CloudException.Kind.SIGNED_OUT
                404, 410 -> CloudException.Kind.GONE
                507 -> CloudException.Kind.FULL
                408, 423, 429 -> CloudException.Kind.BUSY
                in 500..599 -> CloudException.Kind.BUSY
                else -> CloudException.Kind.REFUSED
            }
            CloudException(kind, e.message ?: "request refused").apply { initCause(e) }
        }
        is FilenException -> {
            val msg = e.message.orEmpty()
            val kind = when {
                msg.contains("401") || msg.contains("sign in", true) || msg.contains("session", true) -> CloudException.Kind.SIGNED_OUT
                msg.contains("quota", true) || msg.contains("full", true) -> CloudException.Kind.FULL
                msg.contains("404") || msg.contains("not found", true) -> CloudException.Kind.GONE
                msg.contains("500") || msg.contains("502") || msg.contains("503") || msg.contains("504") -> CloudException.Kind.BUSY
                else -> CloudException.Kind.REFUSED
            }
            CloudException(kind, msg.ifEmpty { "Filen refused" }).apply { initCause(e) }
        }
        is IOException -> {
            val msg = e.message.orEmpty()
            when {
                msg.contains("Changed in the cloud", true) -> CloudException(CloudException.Kind.REFUSED, msg).apply { initCause(e) }
                msg.contains("HTTP 5", true) || msg.contains("HTTP 429", true) -> CloudException(CloudException.Kind.BUSY, msg).apply { initCause(e) }
                msg.contains("HTTP 401", true) || msg.contains("Wrong user name", true) -> CloudException(CloudException.Kind.SIGNED_OUT, msg).apply { initCause(e) }
                msg.contains("quota", true) || msg.contains("storage is full", true) -> CloudException(CloudException.Kind.FULL, msg).apply { initCause(e) }
                else -> e
            }
        }
        else -> e
    }

    companion object {
        const val APP_FOLDER = "Polars"
        private const val MAX_DEPTH = 64
    }
}
