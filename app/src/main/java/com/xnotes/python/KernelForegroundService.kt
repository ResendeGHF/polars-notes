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
import android.os.IBinder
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
                val key = intent?.getStringExtra(EXTRA_KEY).orEmpty()
                val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
                val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
                runCatching {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, build(this, key, title), type)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
    }

    companion object {
        private const val CHANNEL = "python_compute"
        private const val NOTIFICATION_ID = 7301
        private const val ACTION_START = "com.xnotes.python.action.START"
        private const val ACTION_STOP_SESSION = "com.xnotes.python.action.STOP_SESSION"
        private const val EXTRA_KEY = "note_key"
        private const val EXTRA_TITLE = "note_title"

        fun startOrUpdate(context: Context, key: String, title: String) {
            ensureChannel(context)
            val intent = Intent(context, KernelForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_KEY, key)
                putExtra(EXTRA_TITLE, title)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, KernelForegroundService::class.java)) }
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
