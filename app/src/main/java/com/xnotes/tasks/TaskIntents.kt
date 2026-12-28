package com.xnotes.tasks

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Pending navigation request from a task notification (open dashboard, task or linked note). */
object TaskIntents {
    const val EXTRA_TASK_ID = "com.xnotes.tasks.OPEN_TASK"
    const val EXTRA_NOTE_ID = "com.xnotes.tasks.OPEN_NOTE"

    data class Request(val taskId: String? = null, val noteId: String? = null)

    private val _request = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = _request

    fun handle(intent: Intent?) {
        intent ?: return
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
