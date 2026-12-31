package com.xnotes.ui

import com.xnotes.settings.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserPolicyTest {
    @Test fun networkRequiresBothGlobalOfflineSwitchAndItemPermission() {
        val secure = Preferences()
        assertTrue(secure.browserOfflineOnly)
        assertFalse(BrowserPolicy.networkAllowed(secure, itemAllowsNetwork = true))
        assertFalse(BrowserPolicy.networkAllowed(secure, itemAllowsNetwork = false))

        val globalOnline = secure.copy(browserOfflineOnly = false)
        assertTrue(BrowserPolicy.networkAllowed(globalOnline, itemAllowsNetwork = true))
        assertFalse("item must also allow internet", BrowserPolicy.networkAllowed(globalOnline, itemAllowsNetwork = false))

        assertFalse(BrowserPolicy.pageNetworkAllowed(secure, true))
        assertTrue(BrowserPolicy.pageNetworkAllowed(globalOnline, true))
        assertFalse(BrowserPolicy.pageNetworkAllowed(globalOnline, false))
    }

    @Test fun storageRequiresItemPermissionAndGlobalPrivateModeOff() {
        val normal = Preferences()
        assertFalse(BrowserPolicy.storageAllowed(normal, false))
        assertTrue(BrowserPolicy.storageAllowed(normal, true))
        val private = normal.copy(browserPrivateMode = true)
        assertFalse("private mode overrides item storage", BrowserPolicy.storageAllowed(private, true))
    }

    @Test fun historyIsBoundedDeduplicatedAndDropsForwardEntries() {
        val (h1, i1) = BrowserPolicy.recordVisit(emptyList(), -1, "https://a.test/")
        assertEquals(listOf("https://a.test/"), h1)
        assertEquals(0, i1)
        val (h2, i2) = BrowserPolicy.recordVisit(h1, i1, "https://a.test/")
        assertEquals(h1, h2)
        assertEquals(0, i2)
        val (h3, i3) = BrowserPolicy.recordVisit(h2, i2, "https://b.test/")
        assertEquals(listOf("https://a.test/", "https://b.test/"), h3)
        assertEquals(1, i3)
        val (back, backIndex) = BrowserPolicy.recordVisit(h3, 0, "https://c.test/")
        assertEquals(listOf("https://a.test/", "https://c.test/"), back)
        assertEquals(1, backIndex)
        var history = emptyList<String>()
        var index = -1
        for (n in 0 until BrowserPolicy.MAX_HISTORY + 5) {
            val (next, ni) = BrowserPolicy.recordVisit(history, index, "https://site.test/$n")
            history = next
            index = ni
        }
        assertEquals(BrowserPolicy.MAX_HISTORY, history.size)
        assertEquals("https://site.test/${BrowserPolicy.MAX_HISTORY + 4}", history.last())
        assertEquals(history.lastIndex, index)
        val (same, sameIndex) = BrowserPolicy.recordVisit(history, index, "data:text/html,hi")
        assertEquals(history, same)
        assertEquals(index, sameIndex)
    }

    @Test fun sessionJsonRoundTripsAndStaysBounded() {
        val data = BrowserSessionData(
            currentUrl = "https://leanprover-community.github.io/lean4web/",
            title = "Lean 4 Web",
            history = listOf("https://example.com/", "https://leanprover-community.github.io/lean4web/"),
            historyIndex = 1,
            cookies = mapOf("https://leanprover-community.github.io/lean4web/" to "session=abc; theme=dark"),
            anchorAllowNetwork = true,
            anchorAllowStorage = true,
        )
        val json = BrowserPolicy.encodeSession(data)
        assertTrue(json.length <= BrowserPolicy.MAX_SESSION_JSON)
        val back = BrowserPolicy.decodeSession(json)
        assertNotNull(back)
        assertEquals(data.currentUrl, back!!.currentUrl)
        assertEquals(data.title, back.title)
        assertEquals(data.history, back.history)
        assertEquals(data.historyIndex, back.historyIndex)
        assertEquals(data.cookies, back.cookies)
        assertTrue(back.anchorAllowNetwork)
        assertTrue(back.anchorAllowStorage)
        assertNull(BrowserPolicy.decodeSession("{bad"))
        assertNull(BrowserPolicy.decodeSession("x".repeat(BrowserPolicy.MAX_SESSION_JSON + 1)))

        val hugeCookies = (0 until 500).associate {
            "https://site$it.test/" to "cookie=${"x".repeat(500)}"
        }
        val bounded = BrowserPolicy.encodeSession(
            BrowserSessionData(
                currentUrl = "https://site.test/",
                history = (0 until 200).map { "https://site.test/$it" },
                historyIndex = 199,
                cookies = hugeCookies,
            ),
        )
        assertTrue(bounded.length <= BrowserPolicy.MAX_SESSION_JSON)
        val decoded = BrowserPolicy.decodeSession(bounded)!!
        assertEquals(BrowserPolicy.MAX_HISTORY, decoded.history.size)
        assertTrue(decoded.cookies.values.sumOf { it.length } <= BrowserPolicy.MAX_COOKIE_CHARS)
    }
}
