package com.xnotes.platform

import android.app.Application
import android.content.Context

/**
 * Application entry point. Exists for one reason: the Onyx BOOX pen SDK touches
 * hidden Android APIs in a static initialiser ([com.onyx.android.sdk.utils.ReflectUtil]
 * calling `VMRuntime.setHiddenApiExemptions`), which third-party apps on Android 10+
 * are blocked from without a bypass. The bypass must run in [attachBaseContext] —
 * before any Activity, Service, or Onyx SDK class loads — or the SDK's coordinate
 * mapping silently returns an empty rect and no pen events are ever delivered.
 *
 * Everything is reflective so a missing/unbundled SDK or bypass library can never
 * crash startup on non-Onyx devices: worst case the Onyx path stays dormant and
 * inking falls back to the ordinary MotionEvent pipeline.
 */
class XnotesApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Only stores application context and preferences: Python stays dormant until used.
        com.xnotes.python.PythonPackageManager.init(this)
        com.xnotes.python.ComputeManager.init(this)
        runCatching { FileIdentity.init(this) }
        // Task index, alarms and opt-in calendar sync (all background work stays off unless enabled).
        runCatching { com.xnotes.tasks.TaskStore.init(this) }
        // Speech and math inference are on-device only: opt the bundled ONNX Runtime out of its
        // optional telemetry reporting. Failure here must never block app startup.
        runCatching { ai.onnxruntime.OrtEnvironment.getEnvironment().setTelemetry(false) }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        initHiddenApiBypass()
    }

    private fun initHiddenApiBypass() {
        // LSPosed HiddenApiBypass calls art::Runtime::SetHiddenApiEnforcementPolicy
        // directly via JNI, so it works even on BOOX ROMs where the VMRuntime
        // method the SDK itself tries is absent from the boot classpath.
        runCatching {
            Class.forName("org.lsposed.hiddenapibypass.HiddenApiBypass")
                .getMethod("addHiddenApiExemptions", String::class.java)
                .invoke(null, "")
        }
    }
}
