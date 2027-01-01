package com.xnotes.platform

import org.json.JSONObject

/** Memory snapshot emitted by the isolated Lean worker while a session is active. */
data class LeanWorkerMemory(
    val pssBytes: Long = 0L,
    val anonBytes: Long = 0L,
    val rssBytes: Long = 0L,
    val softLimitBytes: Long = 0L,
    val hardLimitBytes: Long = 0L,
    val warning: Boolean = false,
    val limitReached: Boolean = false,
    val processes: Int = 0,
)

object LeanWorkerMemoryCodec {
    fun encode(m: LeanWorkerMemory): String = JSONObject()
        .put("pssBytes", m.pssBytes)
        .put("anonBytes", m.anonBytes)
        .put("rssBytes", m.rssBytes)
        .put("softLimitBytes", m.softLimitBytes)
        .put("hardLimitBytes", m.hardLimitBytes)
        .put("warning", m.warning)
        .put("limitReached", m.limitReached)
        .put("processes", m.processes)
        .toString()

    fun decode(json: String): LeanWorkerMemory {
        val o = JSONObject(json)
        return LeanWorkerMemory(
            pssBytes = o.optLong("pssBytes", 0L),
            anonBytes = o.optLong("anonBytes", 0L),
            rssBytes = o.optLong("rssBytes", 0L),
            softLimitBytes = o.optLong("softLimitBytes", 0L),
            hardLimitBytes = o.optLong("hardLimitBytes", 0L),
            warning = o.optBoolean("warning", false),
            limitReached = o.optBoolean("limitReached", false),
            processes = o.optInt("processes", 0),
        )
    }
}
