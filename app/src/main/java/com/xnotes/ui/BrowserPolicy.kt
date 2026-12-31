package com.xnotes.ui

import com.xnotes.settings.Preferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure browser security/session policy shared by the floating browser, HTML pages and tests.
 *
 * Browser preferences are the single global source of truth: sessions only read them. Internet
 * access requires BOTH the global offline-only switch to be off AND the individual HTML item to
 * allow network. History/cookies are never persisted unless the item explicitly allows storage
 * and the global private-mode override is off; storage is bounded and lives only inside the
 * browser anchor item in the note file.
 */
internal object BrowserPolicy {
    const val MAX_HISTORY = 24
    const val MAX_URL_CHARS = 1024
    const val MAX_TITLE_CHARS = 120
    const val MAX_COOKIE_CHARS = 32 * 1024
    const val MAX_SESSION_JSON = 64 * 1024

    /** Both the global preference and the per-item permission must agree for internet access. */
    fun networkAllowed(prefs: Preferences, itemAllowsNetwork: Boolean): Boolean =
        !prefs.browserOfflineOnly && itemAllowsNetwork

    /** History/cookies persist only when the item asks for it and global private mode is off. */
    fun storageAllowed(prefs: Preferences, itemAllowsStorage: Boolean): Boolean =
        itemAllowsStorage && !prefs.browserPrivateMode

    /** Existing interactive HTML pages obey the same global offline-only gate. */
    fun pageNetworkAllowed(prefs: Preferences, pageAllowsNetwork: Boolean): Boolean =
        !prefs.browserOfflineOnly && pageAllowsNetwork

    fun isWebUrl(url: String): Boolean {
        val low = url.trim().lowercase()
        return low.startsWith("https://") || low.startsWith("http://")
    }

    /** Append [url] to a bounded history list at [index], dropping forward entries and oldest items. */
    fun recordVisit(history: List<String>, index: Int, url: String): Pair<List<String>, Int> {
        val clean = url.trim().take(MAX_URL_CHARS)
        if (!isWebUrl(clean)) return history to index.coerceIn(-1, history.lastIndex)
        if (history.getOrNull(index) == clean) return history to index
        val list = ArrayList<String>(minOf(MAX_HISTORY, history.size + 1))
        val keep = index.coerceIn(-1, history.lastIndex)
        for (i in 0..keep) list.add(history[i])
        list.add(clean)
        while (list.size > MAX_HISTORY) list.removeAt(0)
        return list to (list.lastIndex)
    }

    fun encodeSession(data: BrowserSessionData): String {
        val history = ArrayList<String>()
        for (raw in data.history) {
            val url = raw.trim().take(MAX_URL_CHARS)
            if (!isWebUrl(url)) continue
            history.add(url)
            if (history.size >= MAX_HISTORY) break
        }
        val index = if (history.isEmpty()) -1 else data.historyIndex.coerceIn(0, history.lastIndex)
        val cookies = JSONObject()
        var cookieChars = 0
        for ((rawUrl, rawCookie) in data.cookies) {
            val url = rawUrl.trim().take(MAX_URL_CHARS)
            val cookie = rawCookie.trim()
            if (!isWebUrl(url) || cookie.isEmpty()) continue
            if (cookieChars + cookie.length > MAX_COOKIE_CHARS) continue
            cookies.put(url, cookie.take(MAX_COOKIE_CHARS - cookieChars))
            cookieChars += cookie.length
        }
        val obj = JSONObject()
            .put("v", 1)
            .put("url", data.currentUrl.trim().take(MAX_URL_CHARS))
            .put("title", data.title.take(MAX_TITLE_CHARS))
            .put("history", JSONArray(history))
            .put("index", index)
            .put("cookies", cookies)
        if (data.anchorAllowNetwork) obj.put("anchor_network", true)
        if (data.anchorAllowStorage) obj.put("anchor_storage", true)
        val out = obj.toString()
        if (out.length <= MAX_SESSION_JSON) return out
        // Defensive fallback: keep the current page only so the note never grows unbounded.
        return JSONObject()
            .put("v", 1)
            .put("url", data.currentUrl.trim().take(MAX_URL_CHARS))
            .put("title", data.title.take(MAX_TITLE_CHARS))
            .put("history", JSONArray())
            .put("index", -1)
            .put("cookies", JSONObject())
            .toString()
    }

    fun decodeSession(json: String?): BrowserSessionData? {
        if (json.isNullOrBlank() || json.length > MAX_SESSION_JSON) return null
        return runCatching {
            val o = JSONObject(json)
            val history = ArrayList<String>()
            o.optJSONArray("history")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val u = arr.optString(i, "").trim().take(MAX_URL_CHARS)
                    if (isWebUrl(u)) history.add(u)
                    if (history.size >= MAX_HISTORY) break
                }
            }
            val cookies = HashMap<String, String>()
            var cookieChars = 0
            o.optJSONObject("cookies")?.let { c ->
                val keys = c.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val url = k.trim().take(MAX_URL_CHARS)
                    val v = c.optString(k, "").trim()
                    if (!isWebUrl(url) || v.isEmpty()) continue
                    if (cookieChars + v.length > MAX_COOKIE_CHARS) continue
                    cookies[url] = v.take(MAX_COOKIE_CHARS - cookieChars)
                    cookieChars += v.length
                }
            }
            val index = if (history.isEmpty()) -1 else o.optInt("index", history.lastIndex).coerceIn(0, history.lastIndex)
            BrowserSessionData(
                currentUrl = o.optString("url", "").trim().take(MAX_URL_CHARS),
                title = o.optString("title", "").take(MAX_TITLE_CHARS),
                history = history,
                historyIndex = index,
                cookies = cookies,
                anchorAllowNetwork = o.optBoolean("anchor_network", false),
                anchorAllowStorage = o.optBoolean("anchor_storage", false),
            )
        }.getOrNull()
    }
}

/** Bounded, note-local browser session snapshot (only written when the item allows storage). */
internal data class BrowserSessionData(
    val currentUrl: String = "",
    val title: String = "",
    val history: List<String> = emptyList(),
    val historyIndex: Int = -1,
    val cookies: Map<String, String> = emptyMap(),
    val anchorAllowNetwork: Boolean = false,
    val anchorAllowStorage: Boolean = false,
)
