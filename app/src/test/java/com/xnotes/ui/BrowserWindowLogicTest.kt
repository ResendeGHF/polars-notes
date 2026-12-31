package com.xnotes.ui

import com.xnotes.settings.Preferences
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserWindowLogicTest {
    @Test fun secureDefaultsAreHttpsOnlyPrivateByDefaultCookiesAndJsBridgeFree() {
        val p = Preferences()
        assertTrue(p.browserOfflineOnly)
        assertTrue(p.browserHttpsOnly)
        assertTrue(p.browserSafeBrowsing)
        assertTrue(p.browserJavaScript)
        assertFalse(p.browserThirdPartyCookies)
        assertFalse(p.browserPrivateMode)
        assertTrue(p.browserHomepage.startsWith("https://"))
        assertEquals("ddg", p.browserSearchEngine)
    }

    @Test fun browserSettingsRoundTripAndRejectUnsafeStoredValues() {
        val custom = Preferences(
            browserHomepage = "https://example.org/start",
            browserSearchEngine = "brave",
            browserOfflineOnly = false,
            browserHttpsOnly = false,
            browserJavaScript = false,
            browserThirdPartyCookies = true,
            browserPrivateMode = true,
            browserSafeBrowsing = false,
        )
        val back = Preferences.fromJson(custom.toJson())
        assertEquals("https://example.org/start", back.browserHomepage)
        assertEquals("brave", back.browserSearchEngine)
        assertFalse(back.browserOfflineOnly)
        assertFalse(back.browserHttpsOnly)
        assertFalse(back.browserJavaScript)
        assertTrue(back.browserThirdPartyCookies)
        assertTrue(back.browserPrivateMode)
        assertFalse(back.browserSafeBrowsing)

        val unsafe = Preferences.fromJson(
            JSONObject()
                .put("browser_homepage", "javascript:alert(1)")
                .put("browser_search_engine", "evil"),
        )
        assertEquals(Preferences.BROWSER_DEFAULT_HOMEPAGE, unsafe.browserHomepage)
        assertEquals("ddg", unsafe.browserSearchEngine)
        assertTrue(unsafe.browserOfflineOnly)
    }

    @Test fun inputBareHostsQueriesAndHomepageResolvePredictably() {
        val p = Preferences()
        assertEquals("https://duckduckgo.com/?q=kotlin%20polars", browserInputToUrl("kotlin polars", p))
        assertEquals("https://example.com/a", browserInputToUrl("example.com/a", p))
        assertEquals("https://example.com", browserInputToUrl("https://example.com", p))
        assertEquals("about:blank", browserInputToUrl("about:blank", p))
        assertEquals("https://duckduckgo.com/", browserInputToUrl("   ", p))
        val google = Preferences(browserSearchEngine = "google")
        assertEquals("https://www.google.com/search?q=xnotes", browserInputToUrl("xnotes", google))
    }

    @Test fun urlPolicyAllowsOnlySecureWebAndBlank() {
        val strict = Preferences()
        assertTrue(isAllowedBrowserUrl("https://example.com/path", strict))
        assertFalse(isAllowedBrowserUrl("http://example.com/", strict))
        assertFalse(isAllowedBrowserUrl("javascript:alert(1)", strict))
        assertFalse(isAllowedBrowserUrl("file:///etc/passwd", strict))
        assertFalse(isAllowedBrowserUrl("content://x", strict))
        assertFalse(isAllowedBrowserUrl("intent://x", strict))
        assertTrue(isAllowedBrowserUrl("about:blank", strict))
        assertFalse(isAllowedBrowserUrl("about:config", strict))
        assertTrue(isAllowedBrowserUrl("http://example.com/", Preferences(browserHttpsOnly = false)))
    }
}
