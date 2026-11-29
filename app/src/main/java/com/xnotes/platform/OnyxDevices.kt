package com.xnotes.platform

import android.os.Build

/**
 * Onyx BOOX device detection for the low-latency pen path (see `OnyxPen`).
 *
 * The Onyx `TouchHelper` SDK only produces events on BOOX hardware: it reads the
 * Wacom I2C digitizer (`/dev/input/eventX`, `onyx_emp_Wacom I2C Digitizer`) through a
 * bundled native reader. Anywhere else `TouchHelper.create` either throws or never
 * delivers a callback, so every Onyx entry point is gated on [isOnyx] first and
 * falls back to the ordinary MotionEvent pipeline when it is false.
 *
 * Matched conservatively on manufacturer/brand ("Onyx") and model/device ("boox"):
 * a false negative only costs latency on one BOOX model, while a false positive
 * (e.g. matching Samsung's "Note" naming) would needlessly reroute inking.
 */
object OnyxDevices {

    /** True on Onyx BOOX e-ink hardware, where the pen SDK can deliver raw events. */
    val isOnyx: Boolean by lazy {
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val brand = Build.BRAND.orEmpty()
        val model = Build.MODEL.orEmpty()
        val device = Build.DEVICE.orEmpty()
        manufacturer.equals("Onyx", ignoreCase = true) ||
            brand.contains("onyx", ignoreCase = true) ||
            brand.contains("boox", ignoreCase = true) ||
            model.contains("boox", ignoreCase = true) ||
            device.contains("boox", ignoreCase = true)
    }
}
