package com.xnotes.python

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.xnotes.R

/**
 * Keeps an opted-in notebook kernel running while the app is in the background and shows the
 * live execution notification. Its single action is exactly "Stop": it cancels the active task
 * through [ComputeManager.cancelTasks], preserving variables and cached cell outputs.
 */
class KernelForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SESSION -> {
                val key = intent.getStringExtra(EXTRA_KEY)
                if (!key.isNullOrBlank()) ComputeManager.cancelTasks(key)
                return START_NOT_STICKY
            }
            else -> {
                val key = latestKey.ifEmpty { intent?.getStringExtra(EXTRA_KEY).orEmpty() }
                val title = latestTitle.ifEmpty { intent?.getStringExtra(EXTRA_TITLE).orEmpty() }
                val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
                val notification = runCatching { build(this, key, title) }
                    .onFailure { Log.w(TAG, "Unable to build foreground notification", it) }
                    .getOrNull()
                val shown = notification != null && runCatching {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
                }.recoverCatching { first ->
                    // Some vendor builds reject a typed start when the global FGS allowance is
                    // temporarily exhausted; the two-argument overload still satisfies the
                    // startForegroundService() contract using the manifest type.
                    Log.w(TAG, "Typed startForeground failed; retrying without explicit type", first)
                    if (Build.VERSION.SDK_INT >= 29) {
                        startForeground(NOTIFICATION_ID, notification)
                    } else throw first
                }.onFailure { Log.w(TAG, "Unable to enter foreground", it) }.isSuccess
                if (shown) {
                    onForegroundShown(this)
                } else {
                    // Never leave the system waiting for a startForeground() that failed.
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        onServiceDestroyed()
    }

    companion object {
        private const val TAG = "KernelForegroundService"
        private const val CHANNEL = "python_compute"
        private const val NOTIFICATION_ID = 7301
        private const val ACTION_START = "com.xnotes.python.action.START"
        private const val ACTION_STOP_SESSION = "com.xnotes.python.action.STOP_SESSION"
        private const val EXTRA_KEY = "note_key"
        private const val EXTRA_TITLE = "note_title"

        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
        // Lifecycle flags are only mutated on the main thread. requested stays true until the
        // service is actually destroyed; calling startForegroundService() again while a stop is
        // still in flight creates a second obligation that Android punishes with a fatal timeout.
        @Volatile private var requested = false
        private var foregroundShown = false
        private var stopping = false
        private var stopWhenShown = false
        private var latestKey = ""
        private var latestTitle = ""

        /** True while a foreground service instance is starting, running, or stopping. */
        fun isRequested(): Boolean = requested

        fun startOrUpdate(context: Context, key: String, title: String) {
            val app = context.applicationContext
            val action = Runnable { startOrUpdateOnMain(app, key, title) }
            if (Looper.myLooper() == Looper.getMainLooper()) action.run() else mainHandler.post(action)
        }

        private fun startOrUpdateOnMain(context: Context, key: String, title: String) {
            runCatching { ensureChannel(context) }.onFailure { Log.w(TAG, "Unable to create notification channel", it) }
            latestKey = key
            latestTitle = title
            stopWhenShown = false
            if (!requested) {
                val intent = Intent(context, KernelForegroundService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_KEY, key)
                    putExtra(EXTRA_TITLE, title)
                }
                requested = true
                val ok = runCatching { ContextCompat.startForegroundService(context, intent) }
                    .onFailure { Log.w(TAG, "Unable to request foreground service", it) }
                    .isSuccess
                if (!ok) requested = false
            } else if (!stopping && foregroundShown) {
                // Already foreground: refresh in place instead of creating another
                // startForegroundService() obligation.
                runCatching {
                    context.getSystemService(NotificationManager::class.java)
                        ?.notify(NOTIFICATION_ID, build(context, key, title))
                }
            }
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            val action = Runnable { stopOnMain(app) }
            if (Looper.myLooper() == Looper.getMainLooper()) action.run() else mainHandler.post(action)
        }

        private fun stopOnMain(context: Context) {
            if (!requested || stopping) return
            if (foregroundShown) {
                stopping = true
                foregroundShown = false
                stopWhenShown = false
                runCatching { context.stopService(Intent(context, KernelForegroundService::class.java)) }
            } else {
                // startForegroundService() was called but onStartCommand hasn't run yet.
                // Let it enter the foreground first; onForegroundShown() will then stopSelf().
                stopWhenShown = true
            }
        }

        private fun onForegroundShown(service: KernelForegroundService) {
            foregroundShown = true
            if (stopWhenShown) {
                stopWhenShown = false
                stopping = true
                foregroundShown = false
                service.stopSelf()
            }
        }

        private fun onServiceDestroyed() {
            requested = false
            foregroundShown = false
            stopping = false
            stopWhenShown = false
            latestKey = ""
            latestTitle = ""
            mainHandler.post { ComputeManager.onForegroundServiceDestroyed() }
        }

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) != null) return
            val channel = NotificationChannel(
                CHANNEL,
                context.getString(R.string.python_compute_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
            channel.setShowBadge(false)
            nm.createNotificationChannel(channel)
        }

        private fun build(context: Context, key: String, title: String): Notification {
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
            val stop = Intent(context, KernelForegroundService::class.java).apply {
                action = ACTION_STOP_SESSION
                putExtra(EXTRA_KEY, key)
            }
            val stopPending = PendingIntent.getService(
                context,
                (key.ifBlank { "python" }).hashCode(),
                stop,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val label = title.ifBlank { context.getString(R.string.python_notebook) }
            return NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification_mic)
                .setContentTitle(context.getString(R.string.python_compute_running_title))
                .setContentText(context.getString(R.string.python_compute_running_text, label))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(open)
                .addAction(0, context.getString(R.string.python_notification_stop), stopPending)
                .build()
        }
    }
}
