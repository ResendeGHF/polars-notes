package com.xnotes.ui

import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.MathStudioInstanceItem
import com.xnotes.core.model.Rgba
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/** Lightweight descriptor of a placed Math Studio instance, returned by the VLM list tool. */
internal data class MathStudioInstanceRef(
    val id: String,
    val name: String,
    val tab: String = "",
)

/** Parses the optional VLM arguments shared by Math Studio tools. */
internal object MathStudioInstanceArgs {
    fun str(args: JSONObject, vararg keys: String): String? {
        for (key in keys) {
            if (!args.has(key) || args.isNull(key)) continue
            val value = args.optString(key, "").trim()
            if (value.isNotEmpty()) return value
        }
        return null
    }
}

/**
 * Naming rules for LLM/VLM-created Math Studio instances. Every automatic instance still gets a
 * task-specific name instead of the generic "Math Studio" label, and explicit model names are
 * normalized without truncating useful words away.
 */
internal object MathStudioInstanceNaming {
    const val MAX_NAME_CHARS = 80
    private val whitespace = Regex("\\s+")
    private val colorNames = MathStudioInstanceItem.COLOR_NAMES

    fun clean(raw: String?): String? =
        raw?.replace(whitespace, " ")?.trim()?.take(MAX_NAME_CHARS)?.takeIf { it.isNotEmpty() }

    /** Parse a palette index/name; unknown values fall back to automatic palette assignment. */
    fun colorIndex(args: JSONObject): Int? {
        if (!args.has("color") || args.isNull("color")) return null
        return when (val raw = args.opt("color")) {
            is Number -> raw.toInt().takeIf { it in colorNames.indices }
            else -> {
                val text = raw?.toString()?.trim()?.lowercase().orEmpty()
                text.toIntOrNull()?.takeIf { it in colorNames.indices }
                    ?: colorNames.indexOf(text).takeIf { it >= 0 }
                    ?: run {
                        val hex = if (text.startsWith("#")) text else "#$text"
                        MathStudioInstanceItem.PALETTE.indexOfFirst {
                            Rgba.toHex(it).equals(hex, ignoreCase = true)
                        }.takeIf { it >= 0 }
                    }
            }
        }
    }

    /** A descriptive fallback for a tool call that did not go through math_studio_create_instance. */
    fun defaultName(tool: String, args: JSONObject, specTitle: String): String {
        val given = clean(MathStudioInstanceArgs.str(args, "instance_name", "instance_title"))
        if (given != null) return given
        fun arg(key: String): String = clean(args.optString(key).ifBlank { null }).orEmpty()
        fun firstArray(key: String): String {
            val array: JSONArray? = args.optJSONArray(key)
            if (array == null) return ""
            for (i in 0 until array.length()) {
                val value = clean(array.optString(i))
                if (!value.isNullOrEmpty()) return value
            }
            return ""
        }
        fun prefixed(prefix: String, detail: String): String =
            if (detail.isBlank()) prefix else clean("$prefix: ${detail.take(38)}") ?: prefix

        val raw = when (tool) {
            "math_calculator_evaluate", "math_calculator_insert_result" ->
                prefixed("Calculation", arg("expression"))
            "math_calculator_clear" -> "Calculator Scratchpad"

            "math_solver_solve" -> prefixed("Solver", arg("input"))
            "math_solver_insert_result" -> "Solver Result"

            "math_graph2d_configure", "math_graph2d_insert" ->
                prefixed("2D Graph", firstArray("expressions").ifBlank { arg("complex") }.ifBlank { arg("implicit") })
            "math_graph3d_configure", "math_graph3d_insert" ->
                prefixed("3D Graph", firstArray("expressions").ifBlank { arg("complex") })

            "math_fields_configure", "math_fields_insert" ->
                prefixed("Fields", firstArray("scalar2").ifBlank { firstArray("vector2") }.ifBlank { firstArray("scalar3") })

            "math_calculus_compute", "math_calculus_insert_result" ->
                prefixed("Calculus", arg("expression").ifBlank { arg("ode_expression") })

            "math_symbolic_compute", "math_symbolic_insert_result" ->
                prefixed("Symbolic", arg("expression"))

            "math_units_convert" -> prefixed("Unit Conversion", arg("value") + arg("from"))

            "math_data_import_csv", "math_data_configure", "math_data_insert" ->
                prefixed("Data Analysis", arg("title").ifBlank { arg("name") })

            "math_matrix_add", "math_matrix_set_cells", "math_matrix_evaluate",
            "math_matrix_remove", "math_matrix_insert_result" ->
                prefixed("Matrix", arg("name").ifBlank { arg("expression") })

            "math_python_start_engine",
            "math_python_add_cell",
            "math_python_set_cell_code",
            "math_python_run_cell",
            "math_python_run_all" -> pythonName(arg("code"))

            else -> prefixed(specTitle.ifBlank { "Math Studio" }, "")
        }
        return clean(raw) ?: "Math Studio Session"
    }

    private fun pythonName(code: String): String {
        val lower = code.lowercase()
        return when {
            "matplotlib" in lower || "plt." in lower || ".plot(" in lower -> "Python Plot"
            "polars" in lower || "numpy" in lower || "np." in lower || "dataframe" in lower -> "Python Data"
            "sympy" in lower || "symbolic" in lower -> "Python Symbolic Math"
            else -> "Python Notebook"
        }
    }
}

/** Workspace-routing rules for Math Studio VLM tools. */
internal object MathStudioToolRouting {
    /** Tools that create a new named instance when no instance is already active in this request. */
    private val autoInstanceTools = setOf(
        "math_calculator_evaluate", "math_calculator_clear", "math_calculator_insert_result",
        "math_solver_solve", "math_solver_insert_result",
        "math_graph2d_configure", "math_graph2d_insert",
        "math_graph3d_configure", "math_graph3d_insert",
        "math_fields_configure", "math_fields_insert",
        "math_calculus_compute", "math_calculus_insert_result",
        "math_symbolic_compute", "math_symbolic_insert_result",
        "math_units_convert",
        "math_data_import_csv", "math_data_configure", "math_data_insert",
        "math_matrix_add", "math_matrix_set_cells", "math_matrix_evaluate",
        "math_matrix_remove", "math_matrix_insert_result",
        "math_python_start_engine", "math_python_add_cell", "math_python_set_cell_code",
        "math_python_run_cell", "math_python_run_all",
    )

    /** Tools that never touch or persist a workspace. */
    private val pureTools = setOf("math_catalog_search", "math_studio_list_instances")

    fun autoCreatesInstance(name: String): Boolean = name in autoInstanceTools
    fun isPure(name: String): Boolean = name in pureTools || name.startsWith("math_lean_") || name.startsWith("math_html_") || name.startsWith("math_mermaid_")

    fun tabOrNull(raw: String?): String? {
        val normalized = raw?.trim()?.uppercase()?.replace('-', '_')?.replace(' ', '_') ?: return null
        return MathTab.entries.firstOrNull { it.name == normalized }?.name
    }

    fun isNoteAlias(raw: String): Boolean {
        val value = raw.trim().lowercase()
        return value == "note" || value == "main" || value == "studio" ||
            value == "note_studio" || value == "regular" || value == "default"
    }
}

/**
 * Chooses a free spot for a new Math Studio instance near the requested centre so automatic
 * instances created in the same request never stack invisibly on top of each other.
 */
internal object MathStudioInstanceLayout {
    fun avoidOverlap(
        base: Rect,
        bounds: Rect?,
        occupied: List<Rect>,
        gap: Double = 10.0,
        maxRings: Int = 8,
    ): Rect {
        fun clamp(r: Rect): Rect {
            if (bounds == null) return r
            val maxX = (bounds.right - r.w).coerceAtLeast(bounds.left)
            val maxY = (bounds.bottom - r.h).coerceAtLeast(bounds.top)
            return Rect(
                r.x.coerceIn(bounds.left, maxX),
                r.y.coerceIn(bounds.top, maxY),
                r.w,
                r.h,
            )
        }
        val start = clamp(base)
        if (occupied.none { it.intersects(start) }) return start
        val stepX = base.w + gap
        val stepY = base.h + gap * 2.0 + base.h * 0.25
        for (ring in 1..maxRings) {
            for (dy in -ring..ring) {
                for (dx in -ring..ring) {
                    if (maxOf(abs(dx), abs(dy)) != ring) continue
                    val candidate = clamp(
                        Rect(base.x + dx * stepX, base.y + dy * stepY, base.w, base.h),
                    )
                    if (candidate.intersects(start) || occupied.any { it.intersects(candidate) }) continue
                    return candidate
                }
            }
        }
        return start
    }
}

/** Request-local Math Studio target: one workspace is reused across related tool calls. */
internal class MathStudioToolSession {
    var currentInstance: com.xnotes.core.model.MathStudioInstanceItem? = null
    var currentIsNote: Boolean = false
    var pendingTab: String? = null
}
