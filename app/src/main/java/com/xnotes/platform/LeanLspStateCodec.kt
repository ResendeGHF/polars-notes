package com.xnotes.platform

import org.json.JSONArray
import org.json.JSONObject

/** Binder-friendly serialization of [LeanLspState] for the isolated Lean worker callback. */
object LeanLspStateCodec {
    fun encode(state: LeanLspState): String {
        val diagnostics = JSONArray()
        for (d in state.diagnostics) {
            diagnostics.put(
                JSONObject()
                    .put("line", d.line)
                    .put("character", d.character)
                    .put("severity", d.severity)
                    .put("message", d.message),
            )
        }
        return JSONObject()
            .put("status", state.status)
            .put("diagnostics", diagnostics)
            .put("goal", state.goal)
            .put("message", state.message ?: JSONObject.NULL)
            .put("checked", state.checked)
            .toString()
    }

    fun decode(json: String): LeanLspState {
        val o = JSONObject(json)
        val diagnostics = ArrayList<LeanDiagnostic>()
        o.optJSONArray("diagnostics")?.let { array ->
            for (i in 0 until array.length()) {
                val d = array.optJSONObject(i) ?: continue
                diagnostics.add(
                    LeanDiagnostic(
                        line = d.optInt("line", 0),
                        character = d.optInt("character", 0),
                        severity = d.optInt("severity", 1),
                        message = d.optString("message", ""),
                    ),
                )
            }
        }
        return LeanLspState(
            status = o.optString("status", "error"),
            diagnostics = diagnostics,
            goal = o.optString("goal", ""),
            message = if (o.isNull("message")) null else o.optString("message", ""),
            checked = o.optBoolean("checked", false),
        )
    }
}


/** Binder serialization for a go-to-definition response (null when Lean found none). */
object LeanDefinitionCodec {
    fun encode(location: LeanDefinitionLocation?): String {
        if (location == null) return "null"
        return JSONObject()
            .put("uri", location.uri)
            .put("line", location.line)
            .put("character", location.character)
            .toString()
    }

    fun decode(json: String): LeanDefinitionLocation? {
        if (json.isBlank() || json.trim() == "null") return null
        val o = JSONObject(json)
        val uri = o.optString("uri", "")
        if (uri.isBlank()) return null
        return LeanDefinitionLocation(uri, o.optInt("line", 0), o.optInt("character", 0))
    }
}
