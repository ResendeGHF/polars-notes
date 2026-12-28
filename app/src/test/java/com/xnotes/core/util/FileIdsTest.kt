package com.xnotes.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileIdsTest {

    @Test fun sameNameSameFingerprintKeepsId() {
        val stored = FileIds.Folder("self", mapOf("note.pnote" to FileIds.Entry("id-1", 100L, 50L, false)))
        val rec = FileIds.reconcile(stored, listOf(FileIds.Live("note.pnote", 100L, 50L, false))) { "new" }
        assertEquals("id-1", rec.idsByName["note.pnote"])
        assertFalse(rec.changed)
    }

    @Test fun sameNameReplacementGetsFreshId() {
        val stored = FileIds.Folder("self", mapOf("note.pnote" to FileIds.Entry("old-id", 100L, 50L, false)))
        // A deleted file recreated with the same name has a new timestamp/size.
        val rec = FileIds.reconcile(stored, listOf(FileIds.Live("note.pnote", 200L, 60L, false))) { "fresh-id" }
        assertEquals("fresh-id", rec.idsByName["note.pnote"])
        assertNotEquals("old-id", rec.idsByName["note.pnote"])
        assertTrue(rec.changed)
        assertTrue(rec.folder.entries["note.pnote"]?.id == "fresh-id")
    }

    @Test fun renameCarriesTheOldIdByFingerprint() {
        val stored = FileIds.Folder("self", mapOf("old.pnote" to FileIds.Entry("id-1", 100L, 50L, false)))
        val rec = FileIds.reconcile(stored, listOf(FileIds.Live("new.pnote", 100L, 50L, false))) { "new-id" }
        assertEquals("id-1", rec.idsByName["new.pnote"])
    }

    @Test fun renamedFolderKeepsItsOwnSelfId() {
        val stored = FileIds.Folder("self", mapOf("Old" to FileIds.Entry("folder-id", 5L, 0L, true)))
        val rec = FileIds.reconcile(
            stored,
            listOf(FileIds.Live("Moved", 5L, 0L, true)),
            dirSelfId = { "folder-id" },
            mint = { "fresh" },
        )
        assertEquals("folder-id", rec.idsByName["Moved"])
    }

    @Test fun sameNameFolderStaysStableWhenContentChanges() {
        val stored = FileIds.Folder("self", mapOf("Folder" to FileIds.Entry("folder-id", 5L, 0L, true)))
        val rec = FileIds.reconcile(
            stored,
            listOf(FileIds.Live("Folder", 9L, 0L, true)),
            dirSelfId = { "folder-id" },
            mint = { "fresh-folder" },
        )
        assertEquals("folder-id", rec.idsByName["Folder"])
    }

    @Test fun folderMovedInWithOwnSidecarKeepsItsId() {
        val stored = FileIds.Folder("self", emptyMap())
        val rec = FileIds.reconcile(
            stored,
            listOf(FileIds.Live("Imported", 9L, 0L, true)),
            dirSelfId = { "imported-folder-id" },
            mint = { "fresh-folder" },
        )
        assertEquals("imported-folder-id", rec.idsByName["Imported"])
    }

    @Test fun brandNewFolderGetsFreshId() {
        val rec = FileIds.reconcile(
            FileIds.Folder("self", emptyMap()),
            listOf(FileIds.Live("New", 0L, 0L, true)),
            dirSelfId = { "" },
            mint = { "fresh-folder" },
        )
        assertEquals("fresh-folder", rec.idsByName["New"])
    }

    @Test fun folderAndFileJsonRoundTrip() {
        val folder = FileIds.Folder(
            "folder-self",
            mapOf(
                "a.pnote" to FileIds.Entry("id-a", 11L, 22L, false),
                "Sub" to FileIds.Entry("id-sub", -1L, -1L, true),
            ),
        )
        val text = FileIds.folderJson(folder)
        val back = FileIds.parseFolder(text)
        assertEquals(folder, back)
        assertEquals(null, FileIds.parseFolder("not json"))
    }
}
