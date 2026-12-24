package com.xnotes.core.text

import org.json.JSONObject

/**
 * Vision-model assisted tuning of the scan-to-strokes parameters: what to ask
 * for and how to read the answer. Pure Kotlin (no Android imports) so the
 * prompt contract and the parser are pinned by JVM unit tests; the HTTP call
 * itself is [com.xnotes.platform.VlmClient.askRaw] and only ever sends the
 * current page render to the provider the user configured in Settings.
 *
 * The model is shown the page photo side by side with the current edges
 * preview (the black-on-white ink mask the tracer skeletonizes), and answers
 * with a JSON object naming only the settings it wants changed. Every field
 * is optional: [TraceTune] carries null for anything the model left out, and
 * the dialog applies just the non-null fields (clamped to the sliders'
 * ranges). Automatic modes are never used: every AI recipe is normalized to
 * manual thresholding and no auto-enhance, even when the model omits those
 * keys or the dialog was previously following automatic modes, so a recipe
 * stays exactly as prescribed.
 */
object VlmTraceTune {

    /** One tunable setting per nullable field; null means "leave it alone". */
    data class TraceTune(
        val autoThreshold: Boolean? = null,
        val threshold: Int? = null,
        val brightness: Int? = null,
        val contrast: Int? = null,
        val denoise: Int? = null,
        val removeLines: Boolean? = null,
        val printedText: Boolean? = null,
        val invert: Boolean? = null,
        val enhance: Boolean? = null,
        val quarterTurns: Int? = null,
    ) {
        fun isEmpty(): Boolean =
            autoThreshold == null && threshold == null && brightness == null &&
                contrast == null && denoise == null && removeLines == null &&
                printedText == null && invert == null && enhance == null &&
                quarterTurns == null
    }

    /**
     * The instruction sent with the photo + edges-preview image. It names the
     * exact JSON contract (keys, ranges, what each setting does) and asks for
     * JSON only, so the answer parses without a second model call. [current]
     * is a human-readable summary of the dialog's present settings.
     *
     * The two panels are labelled in the image itself: LEFT is "PHOTO" (the
     * scanned page), RIGHT is "EDGES" (black = kept ink, white = dropped).
     */
    fun promptFor(current: String): String =
        """You tune a document-trace filter. The LEFT panel ("PHOTO") is the scanned page; the RIGHT panel ("EDGES") is what the tracer currently extracts (black = kept ink, white = dropped).
Goal: EDGES must keep every text letter (including dots, accents, diacritics), every hand-drawn underline and emphasis mark, and every illustration/diagram line, while dropping ALL pre-printed paper furniture: ruled lines, grid/graph squares, margin lines, date/score boxes, header/footer bands, printed logos, page borders, punch holes, plus speckles, shadows and margin dirt.
Current settings: $current
Rules:
- Output ONLY a flat JSON object. No fences, no explanations, no commentary.
- REQUIRED keys (always include all three): "threshold" 1..254, "brightness" -100..100, "contrast" 50..200. Concrete numbers, tuned to THIS page.
- "auto_threshold" and "enhance" MUST be false (or omitted, which is treated as false). Never use automatic modes: give explicit values instead. Ink is darker than "threshold".
- Optional keys:
  "denoise": 0..60. Drops ink blobs smaller than this many pixels. Remove dust WITHOUT eating dots and accents.
  "remove_lines": boolean. True removes paper furniture so only handwriting and drawings trace: ruled lines, grid squares, margin lines, date/score boxes, logos, footers. Set true whenever ANY of that is visible in PHOTO, even faintly. Hand-drawn underlines and emphasis strokes are content: keep them.
  "printed_text": boolean. True for typeset/printed pages (keeps neighbouring letters separate); false for handwriting (bridges faint pen lifts).
  "invert": boolean. True ONLY when the ink is LIGHTER than the page (whiteboard photo, dark paper).
  "quarter_turns": 0..3. Clockwise 90-degree steps to make the page upright (0 = already upright).
- When unsure whether a faint mark is content or noise, keep it.
- Before answering, re-check the EDGES panel for leftover straight grid/line pixels or pre-printed boxes: if any remain, set "remove_lines" true and adjust "threshold"/"denoise" until only text and drawings would remain.
- Example: {"threshold": 140, "brightness": 5, "contrast": 120, "auto_threshold": false, "denoise": 6, "remove_lines": true, "printed_text": false, "enhance": false, "quarter_turns": 0}""".trimIndent()

    /**
     * Enforce the no-automatic-modes rule on a parsed [tune]: every AI recipe
     * runs with manual thresholding and without auto-enhance, including when
     * the model omitted those keys or the dialog was previously in automatic
     * mode. A missing threshold uses [fallbackThreshold] (the page's Otsu
     * level) only when `auto_threshold: true` was explicitly requested; other
     * omitted values stay omitted and keep following the dialog. Never throws.
     */
    fun normalizeManual(tune: TraceTune, fallbackThreshold: Int): TraceTune {
        val threshold = tune.threshold ?: if (tune.autoThreshold == true) fallbackThreshold.coerceIn(1, 254) else null
        return tune.copy(autoThreshold = false, threshold = threshold, enhance = false)
    }

    /**
     * Read the model's answer into a [TraceTune], or null when it holds no
     * usable setting. Tolerates fences and surrounding prose: the first `{`
     * to the last `}` is the object, unknown keys are ignored, and every
     * value is clamped to its slider range. Never throws.
     */
    fun parseRecommendation(raw: String): TraceTune? {
        val body = runCatching {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            raw.substring(start, end + 1)
        }.getOrNull() ?: return null

        fun bool(key: String): Boolean? {
            val m = Regex("\"$key\"\\s*:\\s*(true|false)").find(body) ?: return null
            return m.groupValues[1] == "true"
        }

        fun int(key: String, lo: Int, hi: Int): Int? {
            val m = Regex("\"$key\"\\s*:\\s*(-?\\d+)").find(body) ?: return null
            return m.groupValues[1].toIntOrNull()?.coerceIn(lo, hi)
        }

        fun fromJson(obj: JSONObject): TraceTune {
            fun jsonBool(key: String): Boolean? = when (val v = obj.opt(key)) {
                is Boolean -> v
                is String -> v.trim().lowercase().let { if (it == "true") true else if (it == "false") false else null }
                is Number -> if (v.toDouble() == 0.0) false else true
                else -> null
            }
            fun jsonInt(key: String, lo: Int, hi: Int): Int? = when (val v = obj.opt(key)) {
                is Number -> v.toDouble().let { if (it.isFinite()) kotlin.math.round(it).toInt() else null }
                is String -> v.trim().toIntOrNull() ?: v.trim().toDoubleOrNull()?.let { kotlin.math.round(it) }?.toInt()
                else -> null
            }?.coerceIn(lo, hi)
            return TraceTune(
                autoThreshold = jsonBool("auto_threshold"),
                threshold = jsonInt("threshold", 1, 254),
                brightness = jsonInt("brightness", -100, 100),
                contrast = jsonInt("contrast", 50, 200),
                denoise = jsonInt("denoise", 0, 60),
                removeLines = jsonBool("remove_lines"),
                printedText = jsonBool("printed_text"),
                invert = jsonBool("invert"),
                enhance = jsonBool("enhance"),
                quarterTurns = jsonInt("quarter_turns", 0, 3),
            )
        }

        val parsed = runCatching { fromJson(JSONObject(body)) }.getOrNull()
        val tune = parsed ?: TraceTune(
            autoThreshold = bool("auto_threshold"),
            threshold = int("threshold", 1, 254),
            brightness = int("brightness", -100, 100),
            contrast = int("contrast", 50, 200),
            denoise = int("denoise", 0, 60),
            removeLines = bool("remove_lines"),
            printedText = bool("printed_text"),
            invert = bool("invert"),
            enhance = bool("enhance"),
            quarterTurns = int("quarter_turns", 0, 3),
        )
        return if (tune.isEmpty()) null else tune
    }
}
