package com.xnotes.platform.sync

import com.xnotes.BuildConfig

/**
 * Google Cloud OAuth Desktop app credentials for Drive sync. Values are injected at build time
 * from the untracked root file drive-credentials.properties (see
 * drive-credentials.example.properties), so no credentials are committed to the repository.
 * With empty values, Connect explains that the build has no Drive client.
 */
object DriveConfig {
    val CLIENT_ID: String = BuildConfig.DRIVE_CLIENT_ID.trim()
    val CLIENT_SECRET: String = BuildConfig.DRIVE_CLIENT_SECRET.trim()

    val configured: Boolean get() = CLIENT_ID.isNotBlank()
}
