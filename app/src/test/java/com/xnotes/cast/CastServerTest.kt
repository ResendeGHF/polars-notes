package com.xnotes.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.Socket

class CastServerTest {
    @Test fun servesTheViewerPagePingAndNotFoundOnLoopback() {
        val server = CastServer(CastServer.viewerPage("ENDED", "HINT")) {}
        server.start(InetAddress.getByName("127.0.0.1"))
        try {
            val port = server.port
            assertTrue(port > 0)
            val page = request(port, "/")
            assertTrue(page.startsWith("HTTP/1.1 200 OK"))
            assertTrue(page.contains("ENDED"))
            assertTrue(page.contains("HINT"))
            assertTrue(request(port, "/ping").startsWith("HTTP/1.1 200 OK"))
            assertTrue(request(port, "/nope").startsWith("HTTP/1.1 404 Not Found"))
        } finally {
            server.stop()
        }
    }

    @Test fun castQualityAdaptsToEncodeTimeAndStaysBounded() {
        assertEquals(62, nextCastQuality(66, 60L))
        assertEquals(80, nextCastQuality(78, 10L))
        assertEquals(78, nextCastQuality(78, 25L))
        assertEquals(Cast.JPEG_QUALITY_MIN, nextCastQuality(Cast.JPEG_QUALITY_MIN, 90L))
        assertEquals(Cast.JPEG_QUALITY_MAX, nextCastQuality(Cast.JPEG_QUALITY_MAX, 1L))
    }

    private fun request(port: Int, path: String): String =
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5000
            socket.getOutputStream().write("GET $path HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
            socket.getOutputStream().flush()
            socket.getInputStream().readBytes().toString(Charsets.UTF_8)
        }
}
