package com.xnotes.sync

import java.io.IOException

/** An HTTP failure from a third-party sync service, carrying the status for the shared sync to classify. */
class SyncHttpException(val status: Int, message: String) : IOException(message)

internal fun httpStatusMessage(service: String, status: Int, body: String = ""): String = when (status) {
    401, 403 -> "$service sign-in expired, sign in again"
    404, 410 -> "$service: file not found"
    409, 412 -> "Changed in the cloud meanwhile, it syncs again on the next run"
    507 -> "$service storage is full"
    429 -> "$service is busy, try again later"
    else -> "$service answered HTTP $status" + if (body.isNotBlank()) " ${body.take(200)}" else ""
}
