# xnotes R8 / ProGuard rules.
#
# Release builds run R8 (isMinifyEnabled = true). Almost everything is safe to shrink and rename:
# the app uses no reflection, and the .xnote bundle and JSON stores key off string literals, never
# class or field names. Only the cases below would break, so only they are kept. Keep this list
# tight: broad -keep rules cost APK size and, by pinning names, are the usual reproducibility risk.

# --- PdfBox-Android (com.tom-roush:pdfbox-android) ----------------------------------------------
# PdfBox loads fonts, glyph lists and CMaps reflectively from its own bundled resources, so its
# classes must survive shrinking and keep their names. It also references desktop java.awt / javax
# types that do not exist on Android, on code paths the app never reaches; silence those so R8's
# missing-class checks don't fail the build.
-keep class com.tom_roush.** { *; }
-dontwarn com.tom_roush.**
-dontwarn java.awt.**
-dontwarn javax.**
-dontwarn org.apache.**
# OpenPGP and Argon2id. PGP walks these classes by name.
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# --- Persisted model enums ----------------------------------------------------------------------
# Saved enums match on their explicit `id` string (a literal, so R8-safe), but PageSize also falls
# back to Enum.name(). Keep the core enums whole so renaming can never change a name written to, or
# read back from, a saved document — the .xnote format must stay forward/backward compatible.
-keep enum com.xnotes.core.** { *; }

# --- ONNX Runtime (handwritten maths model) -------------------------------------------------------
# The native library calls back into its Java classes through JNI by name.
-keep class ai.onnxruntime.** { *; }

# --- Chaquopy / Python runtime --------------------------------------------------------------------
# The Python bridge is loaded reflectively from PythonRuntime.kt so host JVM tests can avoid
# loading the native runtime; keep the bridge and PyObject attribute-call surface unrenamed.
-keep class com.chaquo.python.** { *; }
-keep class com.xnotes.python.** { *; }
-dontwarn com.chaquo.python.**

# --- PDFium JNI ---------------------------------------------------------------------------------
# pdf_jni.cpp reads CancelToken.isCancelled by name while a render runs.
-keepclassmembers class com.xnotes.platform.CancelToken { boolean isCancelled; }

# --- Onyx BOOX pen SDK (vendored AARs in app/libs) + hidden-API bypass -----------------
# The entry points are referenced directly, but the SDK reaches its own internals
# through reflection (and the bypass through JNI), which R8 cannot trace.
-keep class com.onyx.android.sdk.pen.TouchHelper { *; }
-keep class com.onyx.android.sdk.pen.RawInputCallback { *; }
-keep class com.onyx.android.sdk.pen.data.TouchPointList { *; }
-keep class com.onyx.android.sdk.data.note.TouchPoint { *; }
-keep class org.lsposed.hiddenapibypass.HiddenApiBypass { *; }
-dontwarn com.onyx.android.sdk.**
-dontwarn org.lsposed.hiddenapibypass.**

# --- Jetpack low-latency ink (graphics-core + input-motionprediction) -----------------
# Small androidx libraries; keep their entry points whole. The front-buffered renderer
# and the motion predictor reach platform internals (SurfaceControl, system prediction)
# that R8 cannot trace renames through.
-keep class androidx.graphics.lowlatency.CanvasFrontBufferedRenderer { *; }
-keep class androidx.graphics.lowlatency.CanvasFrontBufferedRenderer$Callback { *; }
-keep class androidx.input.motionprediction.MotionEventPredictor { *; }
-dontwarn androidx.graphics.lowlatency.**
-dontwarn androidx.input.motionprediction.**
