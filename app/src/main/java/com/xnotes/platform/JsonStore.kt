package com.xnotes.platform

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Reads and atomically writes a single UTF-8 JSON file (PAL §11). Failure
 * tolerant: a missing/corrupt file yields an empty object; a failed write is
 * swallowed (settings are a convenience and must never crash the app).
 */
class JsonStore(private val file: File) {

    fun read(): JSONObject = try {
        if (file.exists()) JSONObject(file.readText(Charsets.UTF_8)) else JSONObject()
    } catch (_: Exception) {
        JSONObject()
    }

    fun write(obj: JSONObject) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(obj.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (_: Exception) {
            // ignore — settings persistence is best-effort
        }
    }

    companion object {
        /** The app's per-user settings file under the private config directory. */
        fun settings(context: Context): JsonStore =
            JsonStore(File(File(context.filesDir, "config"), "settings.json"))

        /**
         * Note/folder metadata lives under noBackupFilesDir so Android cloud backup and
         * device-to-device transfer can never copy document ids, names, paths or URIs.
         */
        private fun metadata(context: Context, name: String): JsonStore =
            JsonStore(File(File(context.noBackupFilesDir, "config"), name))

        /** Per-note view state (zoom/scroll) for folder notes. */
        fun viewStates(context: Context): JsonStore = metadata(context, "view_states.json")

        /** App-tracked creation times for explorer items. */
        fun createdTimes(context: Context): JsonStore = metadata(context, "created_times.json")

        /** Which documents carry which colour, learned while browsing; powers the instant colour filter. */
        fun colorIndex(context: Context): JsonStore = metadata(context, "color_index.json")

        /** Where playback stood in each recording. */
        fun audioPositions(context: Context): JsonStore = metadata(context, "audio_positions.json")

        /** Page counts and PDF flags the explorer read from notes. */
        fun docMeta(context: Context): JsonStore = metadata(context, "doc_meta.json")

        /** Folder item counts, by folder identity and mtime. */
        fun folderCounts(context: Context): JsonStore = metadata(context, "folder_counts.json")

        /** Last-seen folder listings (names + free metadata). */
        fun folderListings(context: Context): JsonStore = metadata(context, "folder_listings.json")
    }
}
