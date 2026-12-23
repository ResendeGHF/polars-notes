package com.xnotes.platform.sync

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The Drive app folder is branded Polars, with a one-time in-place rename of legacy xnotes folders. */
class DriveCloudBrandTest {
    private var server: TestServer? = null
    private val dir: File = Files.createTempDirectory("drive-cloud-brand").toFile()

    @After fun clean() {
        server?.close()
        dir.deleteRecursively()
    }

    private fun folder(id: String, name: String) =
        """{"id":"$id","name":"$name","mimeType":"application/vnd.google-apps.folder","parents":["root"],"properties":{"xnotesRoot":"1"}}"""

    @Test fun aKnownLegacyFolderIsRenamedInPlaceOnceAndStaysRecognised() {
        val store = SyncStore(File(dir, "sync")).apply {
            appFolder = "old"
            appFolderBranded = false
        }
        var renames = 0
        var currentName = "xnotes"
        val s = TestServer { req ->
            when {
                req.method == "GET" && req.path == "/drive/v3/files/old" -> TestServer.Resp(200, folder("old", currentName))
                req.method == "POST" && req.path == "/drive/v3/files/old" -> {
                    assertEquals("PATCH", req.header("x-http-method-override"))
                    assertEquals("Polars", JSONObject(req.text).getString("name"))
                    renames++
                    currentName = "Polars"
                    TestServer.Resp(200, folder("old", currentName))
                }
                else -> TestServer.Resp(404)
            }
        }
        server = s
        val cloud = DriveCloud(
            DriveApi({ "token" }, api = "${s.base}/drive/v3", uploads = "${s.base}/upload/drive/v3"),
            store,
        )
        assertFalse(cloud.ensureAppFolder(check = false))
        assertEquals(1, renames)
        assertEquals("old", store.appFolder)
        assertTrue(store.appFolderBranded)

        // The remembered flag avoids a Drive read on each ordinary pass.
        assertFalse(cloud.ensureAppFolder(check = false))
        assertEquals(1, renames)

        // A full read verifies the known id is still there but does not rename it again.
        assertFalse(cloud.ensureAppFolder(check = true))
        assertEquals(1, renames)

        store.save()
        val reloaded = SyncStore(File(dir, "sync")).also { it.load() }
        assertEquals("old", reloaded.appFolder)
        assertTrue(reloaded.appFolderBranded)
    }

    @Test fun aNewDeviceAdoptsAndRenamesAnExistingLegacyFolder() {
        val store = SyncStore(File(dir, "sync"))
        val s = TestServer { req ->
            when {
                req.method == "GET" && req.path == "/drive/v3/files" -> {
                    if (req.query.contains("Polars")) TestServer.Resp(200, """{"files":[]}""")
                    else {
                        assertTrue(req.query, req.query.contains("xnotes"))
                        TestServer.Resp(200, """{"files":[${folder("legacy", "xnotes")}]}""")
                    }
                }
                req.method == "POST" && req.path == "/drive/v3/files/legacy" -> {
                    assertEquals("Polars", JSONObject(req.text).getString("name"))
                    TestServer.Resp(200, folder("legacy", "Polars"))
                }
                else -> TestServer.Resp(404)
            }
        }
        server = s
        val cloud = DriveCloud(
            DriveApi({ "token" }, api = "${s.base}/drive/v3", uploads = "${s.base}/upload/drive/v3"),
            store,
        )
        assertFalse(cloud.ensureAppFolder(check = false))
        assertEquals("legacy", store.appFolder)
        assertTrue(store.appFolderBranded)
    }

    @Test fun aFreshAccountGetsAFolderNamedPolars() {
        val store = SyncStore(File(dir, "sync"))
        var createdName: String? = null
        val s = TestServer { req ->
            when {
                req.method == "GET" && req.path == "/drive/v3/files" -> TestServer.Resp(200, """{"files":[]}""")
                req.method == "POST" && req.path == "/drive/v3/files" -> {
                    val body = JSONObject(req.text)
                    createdName = body.getString("name")
                    assertEquals("application/vnd.google-apps.folder", body.getString("mimeType"))
                    assertEquals("root", body.getJSONArray("parents").getString(0))
                    TestServer.Resp(200, folder("fresh", "Polars"))
                }
                else -> TestServer.Resp(404)
            }
        }
        server = s
        val cloud = DriveCloud(
            DriveApi({ "token" }, api = "${s.base}/drive/v3", uploads = "${s.base}/upload/drive/v3"),
            store,
        )
        assertFalse(cloud.ensureAppFolder(check = false))
        assertEquals("Polars", createdName)
        assertEquals("fresh", store.appFolder)
        assertTrue(store.appFolderBranded)
    }

    @Test fun aDeletedKnownFolderResolvesToNewFolderAndAsksRecordsToRestart() {
        val store = SyncStore(File(dir, "sync")).apply {
            appFolder = "gone"
            appFolderBranded = true
        }
        val s = TestServer { req ->
            when {
                req.method == "GET" && req.path == "/drive/v3/files/gone" -> TestServer.Resp(404, """{"error":{"code":404,"message":"File not found"}}""")
                req.method == "GET" && req.path == "/drive/v3/files" && req.query.contains("Polars") ->
                    TestServer.Resp(200, """{"files":[${folder("new", "Polars")}]}""")
                else -> TestServer.Resp(404)
            }
        }
        server = s
        val cloud = DriveCloud(
            DriveApi({ "token" }, api = "${s.base}/drive/v3", uploads = "${s.base}/upload/drive/v3"),
            store,
        )
        assertTrue(cloud.ensureAppFolder(check = true))
        assertEquals("new", store.appFolder)
        assertTrue(store.appFolderBranded)
    }
}
