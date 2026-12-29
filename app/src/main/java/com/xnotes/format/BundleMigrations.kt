package com.xnotes.format

import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.Document
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.keepBorrowedTemplateSettings
import com.xnotes.core.stroke.StrokeSimplify

/**
 * Version metadata and the orderly upgrade of `.pnote` / `.pcanva` manifests.
 *
 * Every bundle manifest carries [format] and [version] plus the app's `writer` versionCode. The
 * writer always stamps the current schema version; readers accept every older version and run one
 * migration step per schema jump, so a data-structure change never strands an existing user note.
 * Unknown newer versions are rejected instead of silently misread; additive keys inside a
 * supported version remain forgiving as before.
 */
internal object BundleMigrations {
    const val NOTE_VERSION = 3
    const val CANVAS_VERSION = 3

    /** Writers at/after this versionCode reduce ink samples at pen-up; older ink is compacted once at load. */
    const val SIMPLIFIED_SINCE = 43

    /** Writers at/after this versionCode give a page its own template settings; older notes copy them in at load. */
    const val OWN_TEMPLATE_SETTINGS_SINCE = 67

    /** Missing/zero version fields are legacy v1 manifests. */
    fun normalized(version: Int): Int = if (version <= 0) 1 else version

    fun requireNoteVersion(version: Int) {
        val v = normalized(version)
        if (v > NOTE_VERSION) throw XNoteFormatException("Unsupported note format version $v")
    }

    fun requireCanvasVersion(version: Int) {
        val v = normalized(version)
        if (v > CANVAS_VERSION) throw XCanvasFormatException("Unsupported canvas format version $v")
    }

    /**
     * Upgrade [doc] from [fromVersion] to [NOTE_VERSION], reporting how long legacy ink compaction
     * took (0 when no compaction ran). Migrations are pure model transforms; the caller writes the
     * current version on the next save.
     */
    fun migrateNote(
        doc: Document,
        fromVersion: Int,
        writer: Int,
        onCompactMs: (Long) -> Unit = {},
    ) {
        var version = normalized(fromVersion)
        requireNoteVersion(version)
        while (version < NOTE_VERSION) {
            when (version) {
                1 -> {
                    // v1 stored full pen-up ink and had no per-page template settings. Both are
                    // model-only upgrades: the next save writes the compacted/new form.
                    if (writer < SIMPLIFIED_SINCE && StrokeSimplify.enabled) {
                        val started = System.nanoTime()
                        doc.compactedOnLoad = true
                        for (page in doc.pages) {
                            for (item in page.items) {
                                if (item !is Stroke || item.straight) continue
                                val slim = StrokeSimplify.simplify(
                                    item.samples, item.geometry().halfWidths, StrokeSimplify.LEGACY_EPS,
                                    item.smoothScale, item.config.directionStrength,
                                )
                                if (slim.size != item.samples.size) item.setSamples(slim)
                                item.invalidate() // also frees the geometry built for the width channel
                            }
                        }
                        onCompactMs((System.nanoTime() - started) / 1_000_000L)
                    }
                    if (writer < OWN_TEMPLATE_SETTINGS_SINCE) doc.keepBorrowedTemplateSettings()
                    // v2 paint layer metadata records each layer PNG's pixel size (w/h) so opening
                    // a painting no longer probes every asset; v1 files resolve those dimensions by
                    // probe during materialisation in DocumentCodec/CanvasCodec.
                }
                2 -> {
                    // v3 adds an optional serialized audio transcript per audio item; v2 items
                    // simply open with no cached transcript until transcribed.
                }
            }
            version++
        }
        doc.formatVersion = version
    }

    /** Upgrade [doc] from [fromVersion] to [CANVAS_VERSION]. */
    fun migrateCanvas(doc: InfiniteDocument, fromVersion: Int, @Suppress("UNUSED_PARAMETER") writer: Int) {
        var version = normalized(fromVersion)
        requireCanvasVersion(version)
        while (version < CANVAS_VERSION) {
            when (version) {
                1 -> {
                    // v2 records each paint layer PNG's pixel size in the layer metadata; v1
                    // canvases probe the extracted asset while materialising the paint item.
                }
                2 -> {
                    // v3 adds the optional serialized audio transcript field.
                }
            }
            version++
        }
        doc.formatVersion = version
    }
}
