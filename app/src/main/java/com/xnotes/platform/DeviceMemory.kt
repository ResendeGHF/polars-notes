package com.xnotes.platform

import android.app.ActivityManager
import android.content.Context
import com.xnotes.core.model.DeviceTier
import com.xnotes.core.model.DeviceTierPolicy

/** How much memory this device has, for sizing what the app keeps cached. */
object DeviceMemory {
    @Volatile private var total = -1L

    /** The device's memory in bytes, 0 when the system will not say. */
    fun total(context: Context): Long {
        if (total >= 0) return total
        val info = ActivityManager.MemoryInfo()
        val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.getMemoryInfo(info)
        return info.totalMem.coerceAtLeast(0).also { total = it }
    }

    data class Snapshot(
        val totalBytes: Long,
        val availBytes: Long,
        val lowRamDevice: Boolean,
        val tier: DeviceTier,
    )

    fun snapshot(context: Context): Snapshot {
        val info = ActivityManager.MemoryInfo()
        val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.getMemoryInfo(info)
        val totalBytes = info.totalMem.coerceAtLeast(0L)
        val lowRam = am?.isLowRamDevice == true
        return Snapshot(totalBytes, info.availMem.coerceAtLeast(0L), lowRam, DeviceTierPolicy.tier(totalBytes, lowRam))
    }
}
