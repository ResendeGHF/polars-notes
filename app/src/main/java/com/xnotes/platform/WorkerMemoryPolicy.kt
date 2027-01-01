package com.xnotes.platform

import android.content.Context
import com.xnotes.core.model.DeviceTier
import kotlin.math.max
import kotlin.math.min

data class LeanMemoryLimits(
    val softWarnMb: Int,
    val hardKillMb: Int,
    val leanCapMb: Int,
    val maxHeartbeats: Int,
) {
    val softWarnBytes: Long get() = softWarnMb.toLong() * 1024L * 1024L
    val hardKillBytes: Long get() = hardKillMb.toLong() * 1024L * 1024L
}

data class PythonMemoryLimits(val softMb: Int, val hardMb: Int)

/** Device-aware worker limits, computed once when an engine starts. */
object WorkerMemoryPolicy {
    fun lean(context: Context): LeanMemoryLimits {
        val snap = DeviceMemory.snapshot(context)
        val totalMb = (if (snap.totalBytes > 0L) snap.totalBytes else 4L shl 30) / (1024L * 1024L)
        val availMb = (if (snap.availBytes > 0L) snap.availBytes else snap.totalBytes / 2).coerceAtLeast(1L) / (1024L * 1024L)
        val soft = max(384L, min((totalMb * 0.28).toLong(), (availMb * 0.80).toLong()))
        val hard = max(768L, min(4096L, (totalMb * 0.45).toLong()))
        val cap = hard + 256L
        return LeanMemoryLimits(
            softWarnMb = soft.toInt(),
            hardKillMb = hard.toInt(),
            leanCapMb = min(8192L, cap).toInt(),
            maxHeartbeats = if (snap.tier == DeviceTier.COMPACT) 120_000 else 200_000,
        )
    }

    fun python(context: Context): PythonMemoryLimits {
        val snap = DeviceMemory.snapshot(context)
        val totalMb = (if (snap.totalBytes > 0L) snap.totalBytes else 4L shl 30) / (1024L * 1024L)
        val availMb = (if (snap.availBytes > 0L) snap.availBytes else snap.totalBytes / 2).coerceAtLeast(1L) / (1024L * 1024L)
        val soft = max(512L, min((totalMb * 0.22).toLong(), (availMb * 0.60).toLong()))
        val hard = max(soft + 256L, min(3072L, (totalMb * 0.32).toLong()))
        return PythonMemoryLimits(softMb = soft.toInt(), hardMb = hard.toInt())
    }
}
