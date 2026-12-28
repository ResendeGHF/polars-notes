package com.xnotes.core.tasks

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskModelsTest {
    @Test fun taskRecordRoundTripsThroughJsonAndNormalizes() {
        val task = TaskRecord(
            id = "task_1",
            title = "  Write report  ",
            bodyMarkdown = "- [ ] draft\r\n- [x] outline",
            scope = TaskScope.FILE,
            noteId = "doc/note1.pnote",
            noteTitle = "Project",
            dueAt = 1_800_000_000_000L,
            durationMin = 45,
            completed = false,
            priority = TaskPriority.HIGH,
            tags = listOf(" work ", "work", "", "urgent"),
            colorArgb = TaskColors.forPriority(TaskPriority.HIGH),
            calendarSynced = true,
            externalUrl = "https://example.com/report",
            googleEventId = "evt_1",
            googleEtag = "\"etag\"",
            lastSyncedAt = 123L,
            remoteUpdatedAt = 456L,
            localDirty = true,
            createdAt = 100L,
            updatedAt = 200L,
        ).normalized()
        assertEquals("Write report", task.title)
        assertEquals("- [ ] draft\n- [x] outline", task.bodyMarkdown)
        assertEquals(listOf("work", "urgent"), task.tags)
        val restored = TaskRecord.fromJson(task.toJson())
        assertEquals(task.copy(updatedAt = restored!!.updatedAt), restored)
        assertEquals("evt_1", restored.googleEventId)
        assertEquals("\"etag\"", restored.googleEtag)
        assertEquals(123L, restored.lastSyncedAt)
        assertEquals(456L, restored.remoteUpdatedAt)
    }

    @Test fun invalidOrOversizedRecordsAreRejectedAndClamped() {
        assertNull(TaskRecord.fromJson(null))
        assertNull(TaskRecord.fromJson(JSONObject().put("title", "no id")))
        val huge = JSONObject()
            .put("id", "x")
            .put("title", "t".repeat(TaskRecord.MAX_TITLE + 50))
            .put("duration_min", 99999)
            .put("tags", JSONArray().put("a").put("b"))
        val parsed = TaskRecord.fromJson(huge)
        assertNotNull(parsed)
        assertEquals(TaskRecord.MAX_TITLE, parsed!!.title.length)
        assertEquals(1440, parsed.durationMin)
        assertEquals(listOf("a", "b"), parsed.tags)
    }

    @Test fun markdownChecklistTogglesAndAppends() {
        var body = TaskMarkdown.appendChecklistItem("", "Buy milk")
        body = TaskMarkdown.appendChecklistItem(body, "Call Ana")
        assertEquals("- [ ] Buy milk\n- [ ] Call Ana", body)
        val items = TaskMarkdown.checklist(body)
        assertEquals(2, items.size)
        assertEquals(listOf("Buy milk", "Call Ana"), TaskMarkdown.uncheckedItems(body))
        body = TaskMarkdown.setChecked(body, 1, true)
        assertEquals("- [ ] Buy milk\n- [x] Call Ana", body)
        assertEquals(listOf("Buy milk"), TaskMarkdown.uncheckedItems(body))
        assertTrue(TaskMarkdown.ensureNoteLink("", "Plan", "doc").contains("[[Plan]]"))
    }

    @Test fun backupExportParseAndConflictSafeMerge() {
        val older = TaskRecord(id = "a", title = "Local task", updatedAt = 100L)
        val newer = older.copy(title = "Remote rename", updatedAt = 200L)
        val extra = TaskRecord(id = "b", title = "New remote", calendarSynced = true, updatedAt = 150L)
        val json = TaskBackup.export(listOf(older), exportedAt = 999L)
        val parsed = TaskBackup.parse(json)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.tasks.size)
        assertNull(TaskBackup.parse("not json"))
        assertNull(TaskBackup.parse("""{"format":"other","tasks":[]}"""))
        val merged = TaskBackup.merge(listOf(older), listOf(newer, extra))
        assertEquals(2, merged.tasks.size)
        assertEquals(1, merged.updated)
        assertEquals(1, merged.added)
        assertEquals("Remote rename", merged.tasks.first { it.id == "a" }.title)
        val stale = TaskBackup.merge(listOf(newer), listOf(older))
        assertEquals("Remote rename", stale.tasks.single().title)
        assertEquals(1, stale.keptLocal)
    }

    @Test fun encryptedBackupRoundTripsAndRejectsWrongPassword() {
        val json = TaskBackup.export(listOf(TaskRecord(id = "secret", title = "Private", updatedAt = 5L)))
        val encrypted = TaskBackupCrypto.encrypt(json, "correct horse".toCharArray())
        assertTrue(TaskBackupCrypto.isEncrypted(encrypted))
        assertFalse(TaskBackupCrypto.isEncrypted(json))
        assertFalse(encrypted.contains("Private"))
        assertEquals(json, TaskBackupCrypto.decrypt(encrypted, "correct horse".toCharArray()))
        assertNull(TaskBackupCrypto.decrypt(encrypted, "wrong".toCharArray()))
        assertNull(TaskBackupCrypto.decrypt("POLARS-TASKS-ENC-v1:garbage", "correct horse".toCharArray()))
        assertFalse(TaskBackupCrypto.encrypt(json, "a".toCharArray()) == encrypted)
    }

    @Test fun priorityColorsAndOrdering() {
        assertEquals("urgent", TaskPriority.fromKey("urgent").key)
        assertEquals(TaskPriority.MEDIUM, TaskPriority.fromKey("bogus"))
        assertTrue(TaskPriority.URGENT.rank < TaskPriority.HIGH.rank)
        assertEquals(TaskColors.forPriority(TaskPriority.URGENT), TaskColors.PALETTE[0])
        assertEquals("https://example.com/x", TaskRecord(id = "u", title = "u", externalUrl = " https://example.com/x ").normalized().externalUrl)
    }
}
