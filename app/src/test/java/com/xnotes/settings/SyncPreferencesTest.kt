package com.xnotes.settings

import com.xnotes.platform.sync.SyncProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPreferencesTest {
    @Test fun syncServiceDefaultsToDriveAndRoundTripsEachSelectableService() {
        assertEquals("gdrive", Preferences().syncService)
        for (p in SyncProvider.entries) {
            assertEquals(p.id, Preferences.fromJson(Preferences(syncService = p.id).toJson()).syncService)
        }
        assertEquals("gdrive", Preferences.fromJson(JSONObject().put("sync_service", "not-a-service")).syncService)
        val backup = SettingsBackup.merged(JSONObject(), SettingsBackup.portable(Settings(prefs = Preferences(syncService = "nextcloud")).toJson()))
        assertEquals("nextcloud", Settings.fromJson(backup).prefs.syncService)
    }

    @Test fun providerIdsMatchTheirServicesAndHaveDistinctStores() {
        assertEquals(5, SyncProvider.entries.size)
        assertTrue(SyncProvider.fromId("weird") == SyncProvider.GDRIVE)
        assertEquals(SyncProvider.WEBDAV, SyncProvider.fromId("webdav"))
        assertTrue(SyncProvider.WEBDAV.directRoot)
        assertEquals("nextcloud", SyncProvider.NEXTCLOUD.service?.id)
        assertEquals("filen", SyncProvider.FILEN.service?.id)
        assertEquals("dropbox", SyncProvider.DROPBOX.service?.id)
        assertEquals("webdav", SyncProvider.WEBDAV.service?.id)
        val dirs = SyncProvider.entries.map { it.storeDir(java.io.File("/tmp/sync")).path }
        assertEquals(dirs.size, dirs.distinct().size)
    }
}
