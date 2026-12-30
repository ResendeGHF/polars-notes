package com.xnotes.platform

/**
 * Backend tiers for the Lean 4 studio (the online playground is intentionally not included):
 * - Offline: no server; local editing/status only.
 * - Companion PC / cloud: a remote `wss://` lean4web/LSP bridge, or a loopback port-forward.
 * - On-device offline: Termux + proot-distro running a loopback `ws://127.0.0.1:...` server.
 *
 * The mode is derived from the validated endpoint so existing notes need no manifest change.
 */
object LeanBackend {
    const val MODE_OFFLINE = "offline"
    const val MODE_COMPANION = "companion"
    const val MODE_ON_DEVICE = "on_device"

    const val LOCAL_FORWARD_URL = "ws://127.0.0.1:3000/websocket/mathlib"
    const val ON_DEVICE_URL = "ws://127.0.0.1:8080/websocket/mathlib"

    /** Accept pasted http(s) URLs by mapping them to ws(s) before endpoint validation. */
    fun normalizeEndpoint(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return ""
        return when {
            text.startsWith("https://", ignoreCase = true) -> "wss://" + text.substring(8)
            text.startsWith("http://", ignoreCase = true) -> "ws://" + text.substring(7)
            else -> text
        }
    }

    fun isLoopback(raw: String): Boolean {
        val url = normalizeEndpoint(raw)
        if (url.isEmpty()) return false
        val uri = runCatching { LeanLspClient.parseEndpoint(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return host == "localhost" || host == "127.0.0.1" || host == "::1"
    }

    fun modeFor(raw: String, explicitMode: String = ""): String {
        val url = normalizeEndpoint(raw)
        if (url.isEmpty()) return if (explicitMode == MODE_ON_DEVICE) MODE_ON_DEVICE else MODE_OFFLINE
        if (explicitMode == MODE_COMPANION || explicitMode == MODE_ON_DEVICE) return explicitMode
        return if (isLoopback(url)) MODE_ON_DEVICE else MODE_COMPANION
    }

    fun sanitizeMode(raw: String?): String = when (raw) {
        MODE_COMPANION -> MODE_COMPANION
        MODE_ON_DEVICE -> MODE_ON_DEVICE
        else -> MODE_OFFLINE
    }

    /** Null when the endpoint is valid/empty, else a short user-facing reason. */
    fun validationError(raw: String): String? {
        val url = normalizeEndpoint(raw)
        if (url.isEmpty()) return null
        return runCatching { LeanLspClient.parseEndpoint(url) }.exceptionOrNull()?.message
    }
}
