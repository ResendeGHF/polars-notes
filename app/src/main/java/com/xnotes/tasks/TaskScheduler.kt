package com.xnotes.tasks

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.xnotes.MainActivity
import com.xnotes.R
import com.xnotes.core.tasks.TaskRecord
import com.xnotes.platform.JsonStore
import com.xnotes.settings.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Opt-in background alarms and periodic sync for tasks (zero work while the preference is off). */
object TaskScheduler {
    const val WORK_NAME = "polars-task-periodic-sync"
    internal const val NEXT_REQUEST = 71001
    private const val SNOOZE_REQUEST_BASE = 81000
    private const val SNOOZE_MS = 15 * 60 * 1000L
    private const val CHANNEL_PREFIX = "task_due_"
    private const val PREFS_NOTIFIED = "task_notified_v1"
    private const val KEY_LAST_NOTIFIED = "last_"

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun preferences(context: Context): Preferences = runCatching {
        Preferences.fromJson(JsonStore.settings(context).read().optJSONObject("prefs"))
    }.getOrDefault(Preferences())

    /** Schedule or cancel everything according to the Background Sync & Alarms preference. */
    fun refresh(context: Context, prefsOverride: Preferences? = null) {
        val ctx = context.applicationContext
        val prefs = prefsOverride ?: preferences(ctx)
        val enabled = prefs.taskBackgroundSync
        runCatching {
            val wm = WorkManager.getInstance(ctx)
            if (enabled) {
                val req = PeriodicWorkRequest.Builder(TaskSyncWorker::class.java, 15, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
            } else {
                wm.cancelUniqueWork(WORK_NAME)
            }
        }
        if (!enabled) {
            cancelAllAlarms(ctx)
            return
        }
        bgScope.launch {
            val tasks = runCatching { TaskStore.visibleTasks(TaskStore.allBlocking()) }.getOrDefault(emptyList())
            scheduleNext(ctx, tasks)
        }
    }

    private fun alarmManager(ctx: Context): AlarmManager? = ctx.getSystemService(AlarmManager::class.java)

    private fun nextPendingIntent(ctx: Context, requestCode: Int, taskId: String): PendingIntent {
        val intent = Intent(ctx, TaskAlarmReceiver::class.java).apply {
            action = TaskAlarmReceiver.ACTION_DUE
            putExtra(TaskAlarmReceiver.EXTRA_TASK_ID, taskId)
            putExtra(TaskAlarmReceiver.EXTRA_REQUEST, requestCode)
        }
        return PendingIntent.getBroadcast(ctx, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun cancelNextAlarm(ctx: Context) {
        runCatching {
            alarmManager(ctx)?.cancel(nextPendingIntent(ctx, NEXT_REQUEST, ""))
        }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("task_scheduler", Context.MODE_PRIVATE)

    private fun rememberRequest(ctx: Context, requestCode: Int) {
        if (requestCode == NEXT_REQUEST) return
        val old = prefs(ctx).getStringSet("requests", emptySet()).orEmpty()
        prefs(ctx).edit().putStringSet("requests", old + requestCode.toString()).apply()
    }

    internal fun forgetRequest(ctx: Context, requestCode: Int) {
        if (requestCode == NEXT_REQUEST) return
        val old = prefs(ctx).getStringSet("requests", emptySet()).orEmpty()
        prefs(ctx).edit().putStringSet("requests", old - requestCode.toString()).apply()
    }

    private fun cancelAllAlarms(ctx: Context) {
        cancelNextAlarm(ctx)
        runCatching {
            val am = alarmManager(ctx)
            val stored = prefs(ctx).getStringSet("requests", emptySet()).orEmpty()
            for (raw in stored) {
                val code = raw.toIntOrNull() ?: continue
                am?.cancel(nextPendingIntent(ctx, code, ""))
            }
            prefs(ctx).edit().remove("requests").apply()
        }
    }

    fun scheduleNext(ctx: Context, tasks: List<TaskRecord>) {
        val now = System.currentTimeMillis()
        val next = tasks.filter { !it.completed && it.dueAt != null && it.dueAt > now }
            .minByOrNull { it.dueAt!! }
        cancelNextAlarm(ctx)
        if (next == null) return
        setAlarm(ctx, next.dueAt!!, NEXT_REQUEST, next.id)
    }

    fun snooze(ctx: Context, taskId: String, minutes: Int = 15) {
        val at = System.currentTimeMillis() + minutes.coerceIn(1, 240) * 60_000L
        val request = SNOOZE_REQUEST_BASE + (abs(taskId.hashCode()) % 10_000)
        rememberRequest(ctx, request)
        setAlarm(ctx, at, request, taskId)
    }

    private fun setAlarm(ctx: Context, at: Long, requestCode: Int, taskId: String) {
        val am = alarmManager(ctx) ?: return
        val pi = nextPendingIntent(ctx, requestCode, taskId)
        runCatching {
            val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            if (exact) {
                if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                else am.setExact(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                else am.set(AlarmManager.RTC_WAKEUP, at, pi)
            }
        }
    }

    internal fun channelId(ctx: Context, prefs: Preferences): String =
        CHANNEL_PREFIX + (prefs.taskAlarmSound?.hashCode()?.let { abs(it).toString() } ?: "default")

    private fun ensureChannel(ctx: Context, prefs: Preferences): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val id = channelId(ctx, prefs)
        if (nm != null && nm.getNotificationChannel(id) == null) {
            val channel = NotificationChannel(id, ctx.getString(R.string.task_channel_name), NotificationManager.IMPORTANCE_HIGH).apply {
                description = ctx.getString(R.string.task_channel_desc)
                enableVibration(true)
                val sound = prefs.taskAlarmSound?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                if (sound != null) {
                    setSound(sound, AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                } else {
                    setSound(android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION), AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                }
            }
            nm.createNotificationChannel(channel)
        }
        return id
    }

    internal fun showDueNotification(ctx: Context, task: TaskRecord) {
        val prefs = preferences(ctx)
        val channelId = ensureChannel(ctx, prefs)
        val open = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(TaskIntents.EXTRA_TASK_ID, task.id)
            task.noteId?.let { putExtra(TaskIntents.EXTRA_NOTE_ID, it) }
        }
        TaskIntents.authorize(ctx, open)
        val openPi = PendingIntent.getActivity(
            ctx, task.id.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(action: String, request: Int) = PendingIntent.getBroadcast(
            ctx, request, Intent(ctx, TaskAlarmReceiver::class.java).apply {
                this.action = action
                putExtra(TaskAlarmReceiver.EXTRA_TASK_ID, task.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val done = action(TaskAlarmReceiver.ACTION_DONE, 1000 + (abs(task.id.hashCode()) % 100_000))
        val snooze = action(TaskAlarmReceiver.ACTION_SNOOZE, 200_000 + (abs(task.id.hashCode()) % 100_000))
        val openAction = PendingIntent.getActivity(
            ctx, 300_000 + (abs(task.id.hashCode()) % 100_000), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = task.title.ifBlank { ctx.getString(R.string.task_untitled) }
        val text = buildString {
            append(ctx.getString(R.string.task_due_title))
            if (task.priority != com.xnotes.core.tasks.TaskPriority.MEDIUM) {
                append(" · ")
                append(ctx.getString(R.string.task_priority_label, task.priority.key.replaceFirstChar { it.uppercase() }))
            }
        }
        if (task.noteTitle != null) text.let { }
        val builder = NotificationCompat.Builder(ctx, channelId)
            .setSmallIcon(R.drawable.ic_notification_mic)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(buildString {
                append(title).append('\n').append(text)
                if (task.noteTitle != null) append('\n').append(ctx.getString(R.string.task_linked_note_label, task.noteTitle))
            }))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(ctx, channelId)
                    .setSmallIcon(R.drawable.ic_notification_mic)
                    .setContentTitle(ctx.getString(R.string.task_due_title))
                    .setContentText(ctx.getString(R.string.task_untitled))
                    .build(),
            )
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, ctx.getString(R.string.task_action_done), done)
            .addAction(0, ctx.getString(R.string.task_action_snooze), snooze)
            .apply { if (task.noteId != null) addAction(0, ctx.getString(R.string.task_action_open_note), openAction) }
        val nm = ctx.getSystemService(NotificationManager::class.java)
        runCatching { nm?.notify(task.id.hashCode(), builder.build()) }
        // Mark as notified so a foreground refresh does not duplicate the alert.
        runCatching {
            ctx.getSharedPreferences(PREFS_NOTIFIED, Context.MODE_PRIVATE).edit()
                .putLong(KEY_LAST_NOTIFIED + task.id, System.currentTimeMillis()).apply()
        }
    }

    internal fun cancelNotification(ctx: Context, taskId: String) {
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.cancel(taskId.hashCode()) }
    }
}

/** Fires when a task's due alarm rings, including Snooze/Done/Open actions. */
class TaskAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val ctx = context.applicationContext
        val action = intent?.action ?: return
        val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: ""
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                TaskStore.init(ctx)
                when (action) {
                    ACTION_DONE -> {
                        if (taskId.isNotBlank()) TaskStore.toggleCompleted(taskId, true)
                        TaskScheduler.cancelNotification(ctx, taskId)
                        TaskScheduler.refresh(ctx)
                    }
                    ACTION_SNOOZE -> {
                        TaskScheduler.cancelNotification(ctx, taskId)
                        if (taskId.isNotBlank()) TaskScheduler.snooze(ctx, taskId)
                    }
                    ACTION_DUE -> {
                        val prefs = TaskScheduler.preferences(ctx)
                        if (!prefs.taskBackgroundSync) return@launch
                        TaskScheduler.forgetRequest(ctx, intent.getIntExtra(EXTRA_REQUEST, TaskScheduler.NEXT_REQUEST))
                        val task = if (taskId.isNotBlank()) TaskStore.byId(taskId)?.takeIf { t ->
                            t.noteId == null || runCatching { TaskStore.mirror?.isLocked(t.noteId) != true }.getOrDefault(true)
                        } else null
                        if (task != null && !task.completed) {
                            TaskScheduler.showDueNotification(ctx, task)
                        }
                        // After firing, schedule the next pending alarm.
                        TaskScheduler.refresh(ctx, prefs)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DUE = "com.xnotes.tasks.action.DUE"
        const val ACTION_DONE = "com.xnotes.tasks.action.DONE"
        const val ACTION_SNOOZE = "com.xnotes.tasks.action.SNOOZE"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_REQUEST = "request_code"
    }
}

/** Re-arms alarms after reboot, app update or clock/timezone change, only while enabled. */
class TaskBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        // Only system lifecycle broadcasts the manifest declares are accepted.
        if (action !in setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
            )
        ) return
        val ctx = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (TaskScheduler.preferences(ctx).taskBackgroundSync) {
                    TaskStore.init(ctx)
                    TaskScheduler.refresh(ctx)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Periodic background sync (Google Calendar + local housekeeping) controlled by the user's opt-in. */
class TaskSyncWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        val prefs = TaskScheduler.preferences(ctx)
        if (!prefs.taskBackgroundSync) return Result.success()
        TaskStore.init(ctx)
        return runCatching {
            runBlocking(Dispatchers.IO) {
                TaskStore.drainQueue()
                if (prefs.taskCalendarSync) GoogleCalendarSync.syncNow()
            }
            Result.success()
        }.getOrElse { if (runAttemptCount < 3) Result.retry() else Result.success() }
    }
}
