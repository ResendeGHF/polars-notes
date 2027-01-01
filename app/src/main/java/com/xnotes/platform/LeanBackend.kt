package com.xnotes.platform

/**
 * Backend tiers for the Lean 4 studio (the online playground is intentionally not included):
 * - On-device built-in (default): the bundled arm64 Lean 4 runtime (blank URL), or an on-device
 *   loopback `ws://127.0.0.1:8080` server.
 * - Companion PC / cloud: a remote `wss://` lean4web/LSP bridge, or a loopback port-forward.
 *
 * The mode is derived from the validated endpoint so existing notes need no manifest change.
 * Legacy `offline` / blank modes fall back to the default on-device built-in runtime.
 */
object LeanBackend {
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
        if (url.isEmpty()) return MODE_ON_DEVICE
        if (explicitMode == MODE_COMPANION || explicitMode == MODE_ON_DEVICE) return explicitMode
        return if (isLoopback(url)) MODE_ON_DEVICE else MODE_COMPANION
    }

    /** Legacy `offline` / blank / unknown values migrate to the default on-device built-in mode. */
    fun sanitizeMode(raw: String?): String = if (raw == MODE_COMPANION) MODE_COMPANION else MODE_ON_DEVICE

    /** Null when the endpoint is valid/empty, else a short user-facing reason. */
    fun validationError(raw: String): String? {
        val url = normalizeEndpoint(raw)
        if (url.isEmpty()) return null
        return runCatching { LeanLspClient.parseEndpoint(url) }.exceptionOrNull()?.message
    }
}
