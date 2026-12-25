package com.xnotes.platform.sync

import com.xnotes.core.sync.Cloud
import com.xnotes.core.sync.CloudException
import com.xnotes.core.sync.SyncPaths
import com.xnotes.sync.CloudStorage
import com.xnotes.sync.SyncHttpException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/** The third-party storage adapter behaves like the Drive cloud for the shared Syncer. */
class StorageCloudTest {
    private class FakeStorage : CloudStorage {
        class Node(var id: String, var parent: String, var name: String, val folder: Boolean, var bytes: ByteArray? = null, var modified: Long = 1000L) {
            fun file() = object : CloudStorage.RemoteFile {
                override val id get() = this@Node.id
                override val name get() = this@Node.name
                override val size get() = bytes?.size?.toLong() ?: 0L
                override val lastModified get() = this@Node.modified
                override val hash: String? get() = null
            }
        }

        val nodes = LinkedHashMap<String, Node>().apply { put("root", Node("root", "", "", true)) }
        var next = 0
        var failWith: SyncHttpException? = null

        private fun children(folderId: String) = nodes.values.filter { it.parent == folderId }
        private fun check() { failWith?.let { throw it } }

        override fun list(folderId: String): CloudStorage.Listing {
            check()
            if (nodes[folderId] == null) throw SyncHttpException(404, "missing folder")
            return CloudStorage.Listing(
                children(folderId).filter { it.folder }.map { CloudStorage.RemoteFolder(it.id, it.name) },
                children(folderId).filter { !it.folder }.map { it.file() },
            )
        }

        override fun createFolder(parentId: String, name: String): String {
            check()
            val id = "d${++next}"
            nodes[id] = Node(id, parentId, name, true)
            return id
        }

        override fun ensureFolderPath(parentId: String, segments: List<String>): String {
            var at = parentId
            for (seg in segments) {
                at = children(at).firstOrNull { it.folder && it.name.equals(seg, ignoreCase = true) }?.id ?: createFolder(at, seg)
            }
            return at
        }

        private fun current(parentId: String, name: String) = children(parentId).firstOrNull { !it.folder && it.name.equals(name, ignoreCase = true) }

        override fun upload(parentId: String, name: String, file: File, lastModified: Long, replacing: CloudStorage.RemoteFile?, onlyIfNew: Boolean): CloudStorage.Uploaded {
            check()
            val cur = current(parentId, name)
            if (replacing != null && cur?.id != replacing.id) throw SyncHttpException(412, "Changed in the cloud meanwhile, it syncs again on the next run")
            if (onlyIfNew && replacing == null && cur != null) throw SyncHttpException(412, "already exists")
            if (cur != null) nodes.remove(cur.id)
            val id = "f${++next}"
            nodes[id] = Node(id, parentId, name, false, file.readBytes(), lastModified)
            return CloudStorage.Uploaded(id, lastModified)
        }

        override fun download(file: CloudStorage.RemoteFile, to: File) {
            check()
            val n = nodes[file.id] ?: throw SyncHttpException(404, "gone")
            to.writeBytes(n.bytes ?: ByteArray(0))
        }

        override fun trashFile(id: String) {
            check()
            nodes.remove(id)
        }

        override fun trashFolder(id: String) {
            check()
            nodes.remove(id)
        }

        override fun hash(file: File): String = "hash"

        override fun move(file: CloudStorage.RemoteFile, newParentId: String, newName: String, onlyIfNew: Boolean): CloudStorage.Uploaded {
            check()
            val n = nodes[file.id] ?: throw SyncHttpException(404, "gone")
            if (onlyIfNew && current(newParentId, newName) != null) throw SyncHttpException(412, "already exists")
            nodes.remove(n.id)
            val id = "f${++next}"
            nodes[id] = Node(id, newParentId, newName, false, n.bytes, n.modified)
            return CloudStorage.Uploaded(id, n.modified)
        }
    }

    private fun store(): Pair<File, SyncStore> {
        val dir = Files.createTempDirectory("storage-cloud").toFile()
        return dir to SyncStore(File(dir, "sync")).also { it.load() }
    }

    @Test fun appFolderListingUploadDownloadMoveDeleteAndFolderRemovalWork() {
        val (dir, store) = store()
        try {
            val storage = FakeStorage()
            val cloud = StorageCloud(storage, "root", store)
            assertFalse(cloud.ensureAppFolder(check = false))
            assertNotNull(store.appFolder)
            val root = storage.nodes[store.appFolder]!!
            assertEquals("Polars", root.name)

            val src = File(dir, "a.xnote").apply { writeText("hello") }
            val progress = ArrayList<Long>()
            val sent = cloud.upload("Notes/a.xnote", null, src, null, "Tablet", { progress += it }, { false })
            assertTrue(sent.id.isNotEmpty())
            assertTrue(progress.isNotEmpty())

            val listed = cloud.list()
            assertTrue(listed.any { it.folder && it.path == "Notes" })
            val remote = listed.single { !it.folder && it.path == "Notes/a.xnote" }
            assertEquals(sent.id, remote.id)
            assertEquals(remote.id, remote.revision)
            assertEquals("", remote.md5)
            assertNotNull(cloud.get(remote.id, "Notes/a.xnote"))

            val downloaded = ByteArrayOutputStream()
            cloud.download(remote.id, null, downloaded) {}
            assertEquals("hello", downloaded.toString(Charsets.UTF_8.name()))

            cloud.move(remote.id, "Notes/a.xnote", "Notes/b.xnote")
            val moved = cloud.list().single { !it.folder && it.path == "Notes/b.xnote" }
            assertEquals("b.xnote", storage.nodes[moved.id]!!.name)

            // Overwriting the same path replaces it and leaves one file.
            val src2 = File(dir, "b.xnote").apply { writeText("world") }
            val next = cloud.upload("Notes/b.xnote", moved.id, src2, null, "Tablet", {}, { false })
            assertEquals(next.id, cloud.get(moved.id, "Notes/b.xnote")?.id)
            assertEquals(next.id, cloud.get(next.id, "Notes/b.xnote")?.id)
            val after = cloud.list().filter { !it.folder && it.path == "Notes/b.xnote" }
            assertEquals(1, after.size)
            assertEquals(next.id, after.single().id)

            assertFalse(cloud.removeFolder("Notes", storage.nodes.values.single { it.folder && it.name == "Notes" }.id))
            cloud.delete(next.id)
            assertTrue(cloud.removeFolder("Notes", storage.nodes.values.single { it.folder && it.name == "Notes" }.id))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun aChangedAppFolderAsksRecordsToRestartAndDirectRootUsesTheConfiguredFolder() {
        val (dir, store) = store()
        try {
            val storage = FakeStorage()
            val old = storage.createFolder("root", "Polars")
            store.appFolder = "old-deleted-id"
            val cloud = StorageCloud(storage, "root", store)
            assertTrue(cloud.ensureAppFolder(check = true))
            assertEquals(old, store.appFolder)
            assertFalse(cloud.ensureAppFolder(check = true))

            val direct = StorageCloud(storage, "folder-id", store, directRoot = true)
            assertTrue("a different direct root restarts records", direct.ensureAppFolder(check = false))
            assertEquals("folder-id", store.appFolder)
            assertFalse(direct.ensureAppFolder(check = true))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun serviceRefusalsBecomeCloudExceptionsWithTheRightKind() {
        val (dir, store) = store()
        try {
            val storage = FakeStorage()
            val cloud = StorageCloud(storage, "root", store)
            cloud.ensureAppFolder(check = false)
            storage.failWith = SyncHttpException(401, "sign in again")
            try {
                cloud.list()
                fail("expected CloudException")
            } catch (e: CloudException) {
                assertEquals(CloudException.Kind.SIGNED_OUT, e.kind)
            }
            storage.failWith = SyncHttpException(507, "full")
            try {
                cloud.upload("a.xnote", null, File(dir, "x").apply { writeText("x") }, null, "", {}, { false })
                fail("expected CloudException")
            } catch (e: CloudException) {
                assertEquals(CloudException.Kind.FULL, e.kind)
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
