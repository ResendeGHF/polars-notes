package com.xnotes.platform.sync

import android.content.Context
import com.xnotes.R
import com.xnotes.core.sync.Cloud
import com.xnotes.sync.CloudService
import com.xnotes.sync.dropbox.DropboxService
import com.xnotes.sync.filen.FilenService
import com.xnotes.sync.nextcloud.NextcloudService
import com.xnotes.sync.webdav.WebDavService
import java.io.File

/** The sync destinations Polars supports. The selected id persists in [com.xnotes.settings.Preferences]. */
enum class SyncProvider(val id: String, val labelRes: Int) {
    GDRIVE("gdrive", R.string.sync_drive),
    NEXTCLOUD("nextcloud", R.string.sync_nextcloud),
    FILEN("filen", R.string.sync_filen),
    DROPBOX("dropbox", R.string.sync_dropbox),
    WEBDAV("webdav", R.string.sync_webdav);

    val isDrive: Boolean get() = this == GDRIVE

    /** The third-party service behind this provider, or null for Google Drive. */
    val service: CloudService?
        get() = when (this) {
            NEXTCLOUD -> NextcloudService
            FILEN -> FilenService
            DROPBOX -> DropboxService
            WEBDAV -> WebDavService
            GDRIVE -> null
        }

    fun account(context: Context): String? = if (isDrive) null else service?.account(context)

    fun signOut(context: Context) {
        service?.signOut(context)
    }

    /** Each service has its own records/store; Drive keeps the historical root `sync` directory. */
    fun storeDir(root: File): File = if (isDrive) File(root, "sync") else File(root, "sync-$id")

    /** WebDAV's URL already names the sync folder; the other services get a Polars folder under their root. */
    val directRoot: Boolean get() = this == WEBDAV

    fun buildCloud(context: Context, store: SyncStore): Cloud? {
        val svc = service ?: return null
        val account = svc.account(context) ?: return null
        if (account.isEmpty()) return null
        val storage = runCatching { svc.storage(context) }.getOrNull() ?: return null
        val root = svc.rootFolderId(context)
        return StorageCloud(storage, root, store, directRoot = directRoot)
    }

    companion object {
        fun fromId(id: String?): SyncProvider = entries.firstOrNull { it.id == id } ?: GDRIVE
    }
}
