package com.xnotes.core.model

import com.xnotes.platform.MathlibManifest

/** Device memory class used to choose conservative pre-flight thresholds. */
enum class DeviceTier { COMPACT, STANDARD, HIGH }

object DeviceTierPolicy {
    fun tier(totalMemBytes: Long, lowRamDevice: Boolean): DeviceTier = when {
        lowRamDevice || (totalMemBytes in 1 until 3_500_000_000L) -> DeviceTier.COMPACT
        totalMemBytes >= 6_500_000_000L -> DeviceTier.HIGH
        else -> DeviceTier.STANDARD
    }

    /** Extracted-closure size at which we ask before checking a large import graph. */
    fun heavyImportThresholdBytes(tier: DeviceTier): Long = when (tier) {
        DeviceTier.COMPACT -> 200L * 1024 * 1024
        DeviceTier.STANDARD -> 500L * 1024 * 1024
        DeviceTier.HIGH -> 1024L * 1024 * 1024
    }
}

/** Imports found in one Lean file, ignoring comments and string literals. */
data class LeanImportScan(
    val imports: List<String>,
    val broadImports: List<String>,
    val mathlibImports: List<String>,
) {
    val exactMathlib: Boolean get() = imports.contains("Mathlib")
    val usesMathlib: Boolean get() = mathlibImports.isNotEmpty()
    val hasBroadHub: Boolean get() = broadImports.isNotEmpty()
}

/** Lean import-header scanner. All work is O(source length), with no disk or process access. */
object LeanImports {
    private val IMPORT_RE = Regex(
        """^[ \t]*(?:(?:public|private|meta)[ \t]+)*import[ \t]+([A-Za-z_][A-Za-z0-9_'.]*)""",
    )

    fun scan(source: String): LeanImportScan {
        // Mask comments and strings using the editor's Lean-aware tokenizer, preserving line breaks.
        val chars = source.toCharArray()
        for (span in LeanSyntax.spans(source)) {
            if (span.kind != LeanTokenKind.COMMENT && span.kind != LeanTokenKind.STRING) continue
            for (i in span.start until minOf(span.end, chars.size)) {
                if (chars[i] != '\n' && chars[i] != '\r') chars[i] = ' '
            }
        }
        val masked = String(chars)
        val imports = ArrayList<String>()
        val seen = HashSet<String>()
        var start = 0
        while (start <= masked.length) {
            val nl = masked.indexOf('\n', start)
            val end = if (nl < 0) masked.length else nl
            val match = IMPORT_RE.find(masked.substring(start, end))
            val name = match?.groupValues?.getOrNull(1).orEmpty()
            if (name.isNotEmpty() && seen.add(name)) imports.add(name)
            if (nl < 0) break
            start = nl + 1
        }
        val broad = imports.filter { isBroadHub(it) }
        val mathlib = imports.filter { it == "Mathlib" || it.startsWith("Mathlib.") }
        return LeanImportScan(imports, broad, mathlib)
    }

    private fun isBroadHub(name: String): Boolean {
        if (name == "Mathlib" || name == "Mathlib.Tactic") return true
        return name.startsWith("Mathlib.") && name.endsWith(".All")
    }

    /** One-tap replacements offered for a broad Mathlib import, limited to modules in the pack. */
    fun quickFixes(manifest: MathlibManifest?): List<String> {
        val preferred = listOf(
            "Mathlib.Tactic.Ring",
            "Mathlib.Tactic.Linarith",
            "Mathlib.Tactic.NormNum",
            "Mathlib.Data.Real.Basic",
        )
        val modules = manifest?.modules ?: return preferred
        return preferred.filter { modules.containsKey(it) }
    }
}
