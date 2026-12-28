package com.xnotes.tasks

import android.content.Context
import android.content.Intent
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Pending navigation request from a task notification (open dashboard, task or linked note). */
object TaskIntents {
    const val EXTRA_TASK_ID = "com.xnotes.tasks.OPEN_TASK"
    const val EXTRA_NOTE_ID = "com.xnotes.tasks.OPEN_NOTE"
    private const val EXTRA_TOKEN = "com.xnotes.tasks.NAV_TOKEN"
    private const val PREFS = "task_nav_auth"
    private const val KEY_TOKEN = "token"
    @Volatile private var cachedToken: String? = null

    private fun token(context: Context): String {
        cachedToken?.let { return it }
        synchronized(this) {
            cachedToken?.let { return it }
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            var t = prefs.getString(KEY_TOKEN, null)
            if (t.isNullOrBlank() || t.length < 32) {
                val raw = ByteArray(24)
                SecureRandom().nextBytes(raw)
                t = raw.joinToString("") { "%02x".format(it) }
                prefs.edit().putString(KEY_TOKEN, t).apply()
            }
            cachedToken = t
            return t
        }
    }

    /** Stamp an in-app navigation intent with the unguessable per-install token. */
    fun authorize(context: Context, intent: Intent): Intent =
        intent.putExtra(EXTRA_TOKEN, token(context))

    data class Request(val taskId: String? = null, val noteId: String? = null)

    private val _request = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = _request

    fun handle(context: Context, intent: Intent?) {
        intent ?: return
        val supplied = intent.getStringExtra(EXTRA_TOKEN) ?: return
        val expected = token(context)
        if (!MessageDigest.isEqual(supplied.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))) return
        val task = intent.getStringExtra(EXTRA_TASK_ID)
        val note = intent.getStringExtra(EXTRA_NOTE_ID)
        if (!task.isNullOrBlank() || !note.isNullOrBlank()) {
            _request.value = Request(task?.takeIf { it.isNotBlank() }, note?.takeIf { it.isNotBlank() })
        }
    }

    fun consume(): Request? {
        val r = _request.value
        _request.value = null
        return r
    }
}
