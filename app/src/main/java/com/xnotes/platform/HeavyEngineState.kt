package com.xnotes.platform

import android.content.Context
import com.xnotes.core.model.DeviceTier
import java.util.concurrent.atomic.AtomicInteger

/** Tracks whether the studio currently owns a Lean worker session (in this UI process). */
object LeanEngineState {
    private val activeSessions = AtomicInteger(0)

    fun sessionStarted() {
        activeSessions.incrementAndGet()
    }

    fun sessionClosed() {
        activeSessions.updateAndGet { current -> if (current > 0) current - 1 else 0 }
    }

    fun isActive(): Boolean = activeSessions.get() > 0
}

/** Policy for running Lean and Python side by side (or not) to avoid Android LMK kills. */
object HeavyEnginePolicy {
    /**
     * Compact devices only get one heavy engine at a time. On larger devices both may run unless
     * free memory has already fallen into the danger zone.
     */
    fun shouldSerialize(context: Context): Boolean {
        val snapshot = DeviceMemory.snapshot(context)
        return snapshot.tier == DeviceTier.COMPACT ||
            (snapshot.availBytes in 1L..1_200_000_000L)
    }
}
