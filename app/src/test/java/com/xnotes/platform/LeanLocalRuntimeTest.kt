package com.xnotes.platform

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files

class LeanLocalRuntimeTest {
    @Test fun stdioFramingRoundTripsAndRejectsOversizedMessages() {
        val one = "{\"jsonrpc\":\"2.0\",\"id\":1}".toByteArray()
        val two = "{}".toByteArray()
        val bytes = LeanStdioFraming.encode(one) + LeanStdioFraming.encode(two)
        val input = ByteArrayInputStream(bytes)
        assertArrayEquals(one, LeanStdioFraming.readMessage(input))
        assertArrayEquals(two, LeanStdioFraming.readMessage(input))
        assertNull(LeanStdioFraming.readMessage(input))
        assertEquals(12, LeanStdioFraming.contentLength("Content-Type: x\r\ncontent-length: 12\r\n"))
        assertNull(LeanStdioFraming.contentLength("Content-Length: nope"))
        val tooLarge = "Content-Length: ${LeanStdioFraming.MAX_MESSAGE_BYTES + 1}\r\n\r\n".toByteArray()
        assertNull(LeanStdioFraming.readMessage(ByteArrayInputStream(tooLarge)))
        assertNull(LeanStdioFraming.readMessage(ByteArrayInputStream("Content-Length: 5\r\n\r\nab".toByteArray())))
    }

    @Test fun findsLeanLibraryRootWithNestedOrWrappedLayout() {
        val parent = Files.createTempDirectory("lean-local-test").toFile().apply { deleteOnExit() }
        val root = File(parent, "a").apply { mkdirs() }
        File(root, "lib/lean/Init").mkdirs()
        File(root, "lib/lean/Init/Prelude.olean").writeText("x")
        assertEquals(File(root, "lib/lean"), LeanLocalRuntime.findLeanLibRoot(root))

        val wrapped = File(parent, "b").apply { mkdirs() }
        File(wrapped, "lean/lib/lean/Std").mkdirs()
        File(wrapped, "lean/lib/lean/Std.olean").writeText("x")
        assertEquals(File(wrapped, "lean/lib/lean"), LeanLocalRuntime.findLeanLibRoot(wrapped))
        assertNull(LeanLocalRuntime.findLeanLibRoot(File(parent, "missing")))
    }

    @Test fun onDeviceBuiltInIsDefaultAndLegacyOfflineMigrates() {
        assertEquals(LeanBackend.MODE_ON_DEVICE, LeanBackend.modeFor("", ""))
        assertEquals(LeanBackend.MODE_ON_DEVICE, LeanBackend.modeFor("", LeanBackend.MODE_ON_DEVICE))
        assertEquals(LeanBackend.MODE_ON_DEVICE, LeanBackend.modeFor("", "offline"))
        assertEquals(LeanBackend.MODE_ON_DEVICE, LeanBackend.sanitizeMode("offline"))
        assertEquals(LeanBackend.MODE_ON_DEVICE, LeanBackend.sanitizeMode(""))
        assertEquals(LeanBackend.MODE_COMPANION, LeanBackend.sanitizeMode(LeanBackend.MODE_COMPANION))
        assertEquals(
            LeanBackend.MODE_COMPANION,
            LeanBackend.modeFor("ws://127.0.0.1:3000/websocket/mathlib", LeanBackend.MODE_COMPANION),
        )
    }
}
